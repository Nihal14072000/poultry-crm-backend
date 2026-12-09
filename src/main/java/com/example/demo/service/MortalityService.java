package com.example.demo.service;

import com.example.demo.entity.ActiveRecord;
import com.example.demo.entity.CreatedRecord;
import com.example.demo.entity.Mortality;
import com.example.demo.repository.MortalityRepository;
import com.example.demo.security.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
public class MortalityService extends CrudService<Mortality> {
    private static final Logger log = LoggerFactory.getLogger(MortalityService.class);
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(".jpg", ".jpeg", ".png", ".webp", ".gif");

    private final MortalityRepository repository;
    private final Path storageDir;
    private final String oracleParBaseUrl;
    private final HttpClient httpClient;

    public MortalityService(
            MortalityRepository repository,
            @Value("${mortality.storage-dir:./storage/mortalities}") String storageDir,
            @Value("${mortality.oracle-par-url:}") String oracleParUrl
    ) {
        super(repository, Mortality::setId);
        this.repository = repository;
        this.storageDir = Path.of(storageDir).toAbsolutePath().normalize();
        String trimmed = oracleParUrl == null ? "" : oracleParUrl.trim();
        this.oracleParBaseUrl = trimmed.isEmpty() ? "" : (trimmed.endsWith("/") ? trimmed : trimmed + "/");
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
    }

    public record LoadedImage(Resource resource, MediaType mediaType) {}

    @Override
    @Transactional
    public Mortality create(Mortality mortality) {
        if (mortality.getWeight() == null) {
            mortality.setWeight(BigDecimal.ZERO);
        }
        return super.create(mortality);
    }

    @Override
    @Transactional
    public Optional<Mortality> update(Integer id, Mortality mortality) {
        Optional<Mortality> existing = super.findById(id);
        if (existing.isEmpty()) {
            return Optional.empty();
        }
        Mortality current = existing.get();
        if (mortality.getWeight() == null) {
            mortality.setWeight(BigDecimal.ZERO);
        }
        if (mortality.getImagePath() == null) {
            mortality.setImagePath(current.getImagePath());
        }
        return super.update(id, mortality);
    }

    @Transactional
    public Optional<Mortality> storeImage(Integer id, MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Please select an image file to upload.");
        }
        String extension = resolveImageExtension(file);
        Optional<Mortality> existing = findById(id);
        if (existing.isEmpty()) {
            return Optional.empty();
        }
        Mortality mortality = existing.get();
        long tenantId = TenantContext.requireTenantId();
        String filename = tenantId + "_" + id + "_" + UUID.randomUUID() + extension;
        String storedKey;
        if (!oracleParBaseUrl.isEmpty()) {
            storedKey = "mortalities/" + filename;
            uploadToOracleBucket(storedKey, file.getBytes(), mediaTypeForExtension(extension));
        } else {
            Files.createDirectories(storageDir);
            Path target = storageDir.resolve(filename).normalize();
            if (!target.startsWith(storageDir)) {
                throw new IllegalArgumentException("Invalid image storage path.");
            }
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
            storedKey = filename;
        }
        String previousPath = mortality.getImagePath();
        mortality.setImagePath(storedKey);
        Optional<Mortality> saved = super.update(id, mortality);
        if (oracleParBaseUrl.isEmpty() && previousPath != null && !previousPath.isBlank() && !previousPath.equals(storedKey)) {
            Path oldTarget = storageDir.resolve(previousPath).normalize();
            if (oldTarget.startsWith(storageDir)) {
                Files.deleteIfExists(oldTarget);
            }
        }
        return saved;
    }

    @Transactional(readOnly = true)
    public Optional<LoadedImage> loadImage(Integer id) throws IOException {
        Optional<Mortality> existing = findById(id);
        if (existing.isEmpty()) {
            return Optional.empty();
        }
        Mortality mortality = existing.get();
        if (!ActiveRecord.isActiveRecord(mortality)
                || mortality.getImagePath() == null
                || mortality.getImagePath().isBlank()) {
            return Optional.empty();
        }
        if (!oracleParBaseUrl.isEmpty()) {
            return downloadFromOracleBucket(mortality.getImagePath());
        }
        Path target = storageDir.resolve(mortality.getImagePath()).normalize();
        if (!target.startsWith(storageDir) || !Files.exists(target)) {
            return Optional.empty();
        }
        Resource resource = new UrlResource(target.toUri());
        String probed = Files.probeContentType(target);
        MediaType mediaType = probed != null ? MediaType.parseMediaType(probed) : MediaType.APPLICATION_OCTET_STREAM;
        return Optional.of(new LoadedImage(resource, mediaType));
    }

    private void uploadToOracleBucket(String objectKey, byte[] bytes, String contentType) throws IOException {
        URI uri = URI.create(oracleParBaseUrl + encodeObjectKey(objectKey));
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", contentType)
                .PUT(HttpRequest.BodyPublishers.ofByteArray(bytes))
                .build();
        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IOException("Oracle Object Storage upload failed with HTTP " + response.statusCode());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Oracle Object Storage upload interrupted.", e);
        }
    }

    private Optional<LoadedImage> downloadFromOracleBucket(String objectKey) throws IOException {
        URI uri = URI.create(oracleParBaseUrl + encodeObjectKey(objectKey));
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(30))
                .GET()
                .build();
        try {
            HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() == 404) {
                return Optional.empty();
            }
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IOException("Oracle Object Storage download failed with HTTP " + response.statusCode());
            }
            String contentType = response.headers().firstValue("Content-Type").orElse(MediaType.APPLICATION_OCTET_STREAM_VALUE);
            return Optional.of(new LoadedImage(new ByteArrayResource(response.body()), MediaType.parseMediaType(contentType)));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Oracle Object Storage download interrupted.", e);
        }
    }

    private String encodeObjectKey(String objectKey) {
        String[] segments = objectKey.split("/");
        StringBuilder encoded = new StringBuilder();
        for (int i = 0; i < segments.length; i++) {
            if (i > 0) {
                encoded.append('/');
            }
            encoded.append(URLEncoder.encode(segments[i], StandardCharsets.UTF_8).replace("+", "%20"));
        }
        return encoded.toString();
    }

    private String mediaTypeForExtension(String extension) {
        return switch (extension) {
            case ".jpg", ".jpeg" -> MediaType.IMAGE_JPEG_VALUE;
            case ".png" -> MediaType.IMAGE_PNG_VALUE;
            case ".webp" -> "image/webp";
            case ".gif" -> MediaType.IMAGE_GIF_VALUE;
            default -> MediaType.APPLICATION_OCTET_STREAM_VALUE;
        };
    }

    private String resolveImageExtension(MultipartFile file) {
        String original = file.getOriginalFilename();
        if (original != null) {
            int dot = original.lastIndexOf('.');
            if (dot >= 0) {
                String ext = original.substring(dot).toLowerCase(Locale.ROOT);
                if (ALLOWED_EXTENSIONS.contains(ext)) {
                    return ext;
                }
            }
        }
        String contentType = file.getContentType();
        if (contentType != null) {
            return switch (contentType.toLowerCase(Locale.ROOT)) {
                case "image/jpeg", "image/jpg" -> ".jpg";
                case "image/png" -> ".png";
                case "image/webp" -> ".webp";
                case "image/gif" -> ".gif";
                default -> throw new IllegalArgumentException("Only JPG, PNG, WEBP, or GIF images are supported.");
            };
        }
        throw new IllegalArgumentException("Only JPG, PNG, WEBP, or GIF images are supported.");
    }

    @Transactional(readOnly = true)
    public List<Mortality> findByTripId(Integer tripId) {
        long tenantId = TenantContext.requireTenantId();
        List<Mortality> mortalities = CreatedRecord.newestFirst(repository.findByTripId(tripId).stream()
                .filter(ActiveRecord::isActiveRecord)
                .filter(m -> java.util.Objects.equals(m.getTenantId(), tenantId))
                .toList());
        log.info("Retrieved {} active mortality records for tripId={}", mortalities.size(), tripId);
        return mortalities;
    }
}
