package com.example.demo.service;

import com.example.demo.dto.DeliveryInvoiceDto;
import com.example.demo.entity.*;
import com.example.demo.report.DeliveryInvoicePdfRenderer;
import com.example.demo.repository.*;
import com.example.demo.security.TenantContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class DeliveryInvoiceService {
    private final DeliveryInvoiceRepository invoiceRepository;
    private final TripRepository tripRepository;
    private final VendorDeliveryRepository vendorDeliveryRepository;
    private final SellingPartyRepository sellingPartyRepository;
    private final EmployeeRepository employeeRepository;
    private final OrderRepository orderRepository;
    private final OrderTypeRepository orderTypeRepository;
    private final PaymentRepository paymentRepository;
    private final TenantRepository tenantRepository;
    private final TripPartyRelationRepository tripPartyRelationRepository;
    private final PartyOrderRelationService partyOrderRelationService;
    private final RouteRepository routeRepository;
    private final DeliveryInvoicePdfRenderer pdfRenderer;
    private final TenantConfService tenantConfService;
    private final Path localStorageDir;
    private final String oracleParBaseUrl;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public DeliveryInvoiceService(
            DeliveryInvoiceRepository invoiceRepository,
            TripRepository tripRepository,
            VendorDeliveryRepository vendorDeliveryRepository,
            SellingPartyRepository sellingPartyRepository,
            EmployeeRepository employeeRepository,
            OrderRepository orderRepository,
            OrderTypeRepository orderTypeRepository,
            PaymentRepository paymentRepository,
            TenantRepository tenantRepository,
            TripPartyRelationRepository tripPartyRelationRepository,
            PartyOrderRelationService partyOrderRelationService,
            DeliveryInvoicePdfRenderer pdfRenderer,
            TenantConfService tenantConfService,
            @Value("${mortality.oracle-par-url:}") String oracleParUrl
    ) {
        this(invoiceRepository, tripRepository, vendorDeliveryRepository, sellingPartyRepository,
                employeeRepository, orderRepository, orderTypeRepository, paymentRepository,
                tenantRepository, tripPartyRelationRepository, partyOrderRelationService,
                null, pdfRenderer, tenantConfService, oracleParUrl);
    }

    @Autowired
    public DeliveryInvoiceService(
            DeliveryInvoiceRepository invoiceRepository,
            TripRepository tripRepository,
            VendorDeliveryRepository vendorDeliveryRepository,
            SellingPartyRepository sellingPartyRepository,
            EmployeeRepository employeeRepository,
            OrderRepository orderRepository,
            OrderTypeRepository orderTypeRepository,
            PaymentRepository paymentRepository,
            TenantRepository tenantRepository,
            TripPartyRelationRepository tripPartyRelationRepository,
            PartyOrderRelationService partyOrderRelationService,
            RouteRepository routeRepository,
            DeliveryInvoicePdfRenderer pdfRenderer,
            TenantConfService tenantConfService,
            @Value("${mortality.oracle-par-url:}") String oracleParUrl
    ) {
        this.invoiceRepository = invoiceRepository;
        this.tripRepository = tripRepository;
        this.vendorDeliveryRepository = vendorDeliveryRepository;
        this.sellingPartyRepository = sellingPartyRepository;
        this.employeeRepository = employeeRepository;
        this.orderRepository = orderRepository;
        this.orderTypeRepository = orderTypeRepository;
        this.paymentRepository = paymentRepository;
        this.tenantRepository = tenantRepository;
        this.tripPartyRelationRepository = tripPartyRelationRepository;
        this.partyOrderRelationService = partyOrderRelationService;
        this.routeRepository = routeRepository;
        this.pdfRenderer = pdfRenderer;
        this.tenantConfService = tenantConfService;
        this.localStorageDir = Paths.get("./storage/invoices").toAbsolutePath().normalize();
        String trimmed = oracleParUrl == null ? "" : oracleParUrl.trim();
        this.oracleParBaseUrl = trimmed.isEmpty() ? "" : (trimmed.endsWith("/") ? trimmed : trimmed + "/");
    }

    @Transactional(readOnly = true)
    public List<DeliveryInvoiceDto> listByTrip(Integer tripId) {
        tenantConfService.requireFeatureEnabled(TenantConfService.DELIVERY_INVOICE_ENABLED);
        long tenantId = TenantContext.requireTenantId();
        List<DeliveryInvoice> rows = invoiceRepository.findByTenantIdAndTripIdAndIsDeletedFalse(tenantId, tripId);
        Map<Integer, SellingParty> parties = new HashMap<>();
        for (DeliveryInvoice inv : rows) {
            parties.computeIfAbsent(inv.getSellingPartyId(),
                    id -> sellingPartyRepository.findById(id).orElse(null));
        }
        return rows.stream().map(inv -> toDto(inv, parties.get(inv.getSellingPartyId()))).toList();
    }

    @Transactional
    public DeliveryInvoiceDto generateOrRegenerate(Integer tripId, Integer vendorDeliveryId) {
        tenantConfService.requireFeatureEnabled(TenantConfService.DELIVERY_INVOICE_ENABLED);
        long tenantId = TenantContext.requireTenantId();
        PreparedInvoice prepared = prepareInvoice(tenantId, tripId, vendorDeliveryId, null);

        Optional<DeliveryInvoice> existingOpt = invoiceRepository
                .findByTenantIdAndTripIdAndVendorDeliveryIdAndIsDeletedFalse(tenantId, tripId, vendorDeliveryId);
        if (existingOpt.isPresent() && prepared.dataHash().equals(existingOpt.get().getDataHash())) {
            return toDto(existingOpt.get(), prepared.party());
        }

        DeliveryInvoicePdfRenderer.InvoicePayload payload = prepared.payload();
        byte[] pdfBytes = pdfRenderer.render(payload);
        String previousPdfPath = existingOpt.map(DeliveryInvoice::getPdfPath).orElse(null);
        String storedPath = storePdf(tenantId, tripId, vendorDeliveryId, pdfBytes);

        LocalDateTime now = LocalDateTime.now();
        DeliveryInvoice entity = existingOpt.orElseGet(DeliveryInvoice::new);
        entity.setTenantId(tenantId);
        entity.setTripId(tripId);
        entity.setVendorDeliveryId(vendorDeliveryId);
        entity.setSellingPartyId(prepared.party().getId());
        entity.setInvoiceNumber(payload.invoiceNumber());
        entity.setDataHash(prepared.dataHash());
        entity.setPdfPath(storedPath);
        entity.setTotalBillAmount(payload.totalBillAmount());
        entity.setOutstandingBalance(payload.outstandingBalance());
        entity.setAmountReceived(payload.amountReceived());
        entity.setBalanceDue(payload.balanceDue());
        int currentRegenCount = entity.getRegenerationCount() == null ? 0 : entity.getRegenerationCount();
        entity.setRegenerationCount(existingOpt.isPresent() ? currentRegenCount + 1 : 0);
        entity.setIsActive(true);
        entity.setIsDeleted(false);
        if (entity.getCreatedAt() == null) entity.setCreatedAt(now);
        entity.setUpdatedAt(now);

        DeliveryInvoice saved = invoiceRepository.save(entity);
        if (previousPdfPath != null && !previousPdfPath.isBlank() && !previousPdfPath.equals(storedPath)) {
            deleteStoredPdf(previousPdfPath);
        }
        return toDto(saved, prepared.party());
    }

    @Transactional(readOnly = true)
    public LoadedPdf loadPdf(Integer invoiceId) {
        tenantConfService.requireFeatureEnabled(TenantConfService.DELIVERY_INVOICE_ENABLED);
        long tenantId = TenantContext.requireTenantId();
        DeliveryInvoice invoice = invoiceRepository.findByIdAndTenantIdAndIsDeletedFalse(invoiceId, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Invoice not found"));
        try {
            byte[] bytes = readPdfBytes(invoice.getPdfPath());
            String safeName = invoice.getInvoiceNumber().replaceAll("[^a-zA-Z0-9._-]+", "_") + ".pdf";
            return new LoadedPdf(bytes, safeName);
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to read invoice PDF", e);
        }
    }

    private String storePdf(long tenantId, Integer tripId, Integer vendorDeliveryId, byte[] bytes) {
        String key = "invoices/" + tenantId + "/" + tripId + "/vd-" + vendorDeliveryId + "-" + System.currentTimeMillis() + ".pdf";
        if (!oracleParBaseUrl.isEmpty()) {
            try {
                URI uri = URI.create(oracleParBaseUrl + encodeObjectKey(key));
                HttpRequest req = HttpRequest.newBuilder(uri)
                        .timeout(Duration.ofSeconds(20))
                        .header("Content-Type", "application/pdf")
                        .PUT(HttpRequest.BodyPublishers.ofByteArray(bytes))
                        .build();
                HttpResponse<Void> resp = httpClient.send(req, HttpResponse.BodyHandlers.discarding());
                if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                    return key;
                }
            } catch (Exception ignored) {
                // Fall back to local storage if Oracle PAR is unreachable
            }
        }
        try {
            Path target = localStorageDir.resolve(key).normalize();
            Files.createDirectories(target.getParent());
            Files.write(target, bytes);
            return target.toString();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to store invoice PDF", e);
        }
    }

    private byte[] readPdfBytes(String storedPath) throws IOException {
        if (!oracleParBaseUrl.isEmpty() && storedPath != null && !storedPath.contains(":\\") && !storedPath.startsWith("/")) {
            URI uri = URI.create(oracleParBaseUrl + encodeObjectKey(storedPath));
            HttpRequest req = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(20)).GET().build();
            try {
                HttpResponse<byte[]> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofByteArray());
                if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                    return resp.body();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Oracle download interrupted", e);
            }
        }
        return Files.readAllBytes(Paths.get(storedPath));
    }

    private void deleteStoredPdf(String storedPath) {
        if (storedPath == null || storedPath.isBlank() || "ON_THE_FLY".equals(storedPath)) {
            return;
        }
        if (!oracleParBaseUrl.isEmpty() && !storedPath.contains(":\\") && !storedPath.startsWith("/")) {
            try {
                URI uri = URI.create(oracleParBaseUrl + encodeObjectKey(storedPath));
                HttpRequest req = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(15)).DELETE().build();
                httpClient.send(req, HttpResponse.BodyHandlers.discarding());
                return;
            } catch (Exception ignored) {
                // Best-effort cleanup of previous remote object
            }
        }
        try {
            Files.deleteIfExists(Paths.get(storedPath));
        } catch (Exception ignored) {
            // Best-effort cleanup of previous local file
        }
    }

    private String encodeObjectKey(String key) {
        String[] segments = key.split("/");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < segments.length; i++) {
            if (i > 0) sb.append('/');
            sb.append(URLEncoder.encode(segments[i], StandardCharsets.UTF_8).replace("+", "%20"));
        }
        return sb.toString();
    }

    private PreparedInvoice prepareInvoice(
            long tenantId,
            Integer tripId,
            Integer vendorDeliveryId,
            String invoiceNumberOverride
    ) {
        Trip trip = tripRepository.findById(tripId)
                .filter(t -> Objects.equals(t.getTenantId(), tenantId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found"));

        VendorDelivery delivery = vendorDeliveryRepository.findById(vendorDeliveryId)
                .filter(d -> Objects.equals(d.getTenantId(), tenantId) && !Boolean.TRUE.equals(d.getIsDeleted()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Vendor delivery not found"));

        SellingParty party = sellingPartyRepository.findById(delivery.getSellingPartyId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Delivery party not found"));

        List<Order> orders = partyOrderRelationService.findActiveOrders(
                tripId, party.getId(), PartyOrderRelationService.VENDOR_DELIVERY_PARTY_TYPE);
        if (orders.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Record actual delivered items for " + party.getName() + " before generating an invoice.");
        }

        Map<Integer, String> orderTypeNames = new HashMap<>();
        orderTypeRepository.findAll().forEach(ot -> orderTypeNames.put(ot.getId(), ot.getName()));

        List<DeliveryInvoicePdfRenderer.InvoiceLine> lines = new ArrayList<>();
        BigDecimal totalBillAmount = BigDecimal.ZERO;
        int slNo = 1;
        for (Order o : orders) {
            int qty = o.getQty() == null ? 0 : o.getQty();
            BigDecimal weight = o.getWeight() == null ? BigDecimal.ZERO : o.getWeight();
            BigDecimal rate = o.getRate() == null ? BigDecimal.ZERO : o.getRate();
            BigDecimal lineAmt = o.getTotal() != null
                    ? o.getTotal().setScale(2, RoundingMode.HALF_UP)
                    : weight.multiply(rate).setScale(2, RoundingMode.HALF_UP);
            if (qty <= 0 && weight.compareTo(BigDecimal.ZERO) <= 0) continue;
            if (rate.compareTo(BigDecimal.ZERO) <= 0 || lineAmt.compareTo(BigDecimal.ZERO) <= 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Fill up the rates to fetch PDF.");
            }
            String label = orderTypeNames.getOrDefault(o.getOrderTypeId(), "Order #" + o.getOrderTypeId());
            lines.add(new DeliveryInvoicePdfRenderer.InvoiceLine(slNo++, label, qty, weight, lineAmt));
            totalBillAmount = totalBillAmount.add(lineAmt);
        }

        if (lines.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Enter at least one positive quantity or weight before generating an invoice.");
        }
        if (totalBillAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Fill up the rates to fetch PDF.");
        }

        List<Payment> partyPayments = paymentRepository.findActiveByTripIdOrderByCreateDateDesc(tripId).stream()
                .filter(p -> Objects.equals(p.getTenantId(), tenantId))
                .filter(p -> Objects.equals(p.getSellingPartyId(), party.getId()))
                .toList();

        BigDecimal upiReceived = partyPayments.stream()
                .filter(p -> "UPI".equalsIgnoreCase(p.getPaymentMethod()))
                .map(p -> p.getAmount() == null ? BigDecimal.ZERO : p.getAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);

        BigDecimal cashReceived = partyPayments.stream()
                .filter(p -> "CASH".equalsIgnoreCase(p.getPaymentMethod()))
                .map(p -> p.getAmount() == null ? BigDecimal.ZERO : p.getAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);

        BigDecimal otherReceived = partyPayments.stream()
                .filter(p -> !"UPI".equalsIgnoreCase(p.getPaymentMethod()) && !"CASH".equalsIgnoreCase(p.getPaymentMethod()))
                .map(p -> p.getAmount() == null ? BigDecimal.ZERO : p.getAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);

        BigDecimal amountReceived = upiReceived.add(cashReceived).add(otherReceived)
                .setScale(2, RoundingMode.HALF_UP);

        BigDecimal allOrdersTotal = sumForParty(
                orderRepository.sumActiveOrderTotalsByPartyType(tenantId, PartyOrderRelationService.VENDOR_DELIVERY_PARTY_TYPE),
                party.getId());
        BigDecimal allCompletedPayments = sumForParty(
                paymentRepository.sumCompletedPaymentsBySellingParty(tenantId),
                party.getId());
        BigDecimal openingBalance = party.getOutstanding() == null
                ? BigDecimal.ZERO
                : BigDecimal.valueOf(party.getOutstanding()).setScale(2, RoundingMode.HALF_UP);
        BigDecimal liveDue = openingBalance.add(allOrdersTotal).subtract(allCompletedPayments);

        BigDecimal outstandingBalance = amountReceived.add(liveDue).subtract(totalBillAmount)
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalWithOutstanding = totalBillAmount.add(outstandingBalance).setScale(2, RoundingMode.HALF_UP);

        BigDecimal deduction = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal balanceDue = totalWithOutstanding.subtract(deduction).subtract(amountReceived)
                .setScale(2, RoundingMode.HALF_UP);

        String supervisorName = trip.getSupervisorId() == null ? "—"
                : employeeRepository.findById(trip.getSupervisorId()).map(Employee::getName).orElse("—");
        String orgName = tenantRepository.findById(tenantId).map(Tenant::getName).orElse("BILAL TRADING ASSOCIATE");
        LocalDate invoiceDate = trip.getDate() != null ? trip.getDate() : LocalDate.now();

        String invoiceNumber = resolveOrGenerateBillNumber(trip, delivery, tenantId, invoiceNumberOverride);

        String dataHash = computeDataHash(
                invoiceNumber, tripId, vendorDeliveryId, party.getId(), invoiceDate, supervisorName,
                lines, totalBillAmount, outstandingBalance, upiReceived, cashReceived, otherReceived);

        DeliveryInvoicePdfRenderer.InvoicePayload payload = new DeliveryInvoicePdfRenderer.InvoicePayload(
                orgName,
                invoiceNumber,
                invoiceDate,
                party.getName(),
                party.getLocation(),
                party.getContact(),
                supervisorName,
                lines,
                totalBillAmount,
                outstandingBalance,
                totalWithOutstanding,
                deduction,
                upiReceived,
                cashReceived,
                otherReceived,
                amountReceived,
                balanceDue
        );
        return new PreparedInvoice(party, payload, dataHash);
    }

    private record PreparedInvoice(
            SellingParty party,
            DeliveryInvoicePdfRenderer.InvoicePayload payload,
            String dataHash
    ) {}

    public record LoadedPdf(byte[] bytes, String filename) {}

    private String resolveOrGenerateBillNumber(
            Trip trip,
            VendorDelivery delivery,
            long tenantId,
            String invoiceNumberOverride
    ) {
        if (delivery.getBillNumber() != null && !delivery.getBillNumber().isBlank()) {
            return delivery.getBillNumber().trim();
        }
        if (invoiceNumberOverride != null && !invoiceNumberOverride.isBlank()) {
            return invoiceNumberOverride.trim();
        }
        Route route = resolveTripRouteForUpdate(trip, tenantId);
        if (route == null || route.getBillPrefix() == null || route.getBillPrefix().isBlank()) {
            return "NA";
        }
        long nextSeq = (route.getBillSequence() == null ? 0L : route.getBillSequence()) + 1L;
        route.setBillSequence(nextSeq);
        routeRepository.save(route);

        String generated = route.getBillPrefix().trim().toUpperCase(Locale.ROOT)
                + String.format("%04d", nextSeq);
        delivery.setBillNumber(generated);
        vendorDeliveryRepository.save(delivery);
        return generated;
    }

    private Route resolveTripRouteForUpdate(Trip trip, long tenantId) {
        if (routeRepository == null) {
            return null;
        }
        if (trip.getRouteId() != null) {
            Optional<Route> byId = routeRepository.findByIdAndTenantIdForUpdate(trip.getRouteId(), tenantId);
            if (byId.isPresent()) {
                return byId.get();
            }
        }
        if (trip.getRoute() != null && !trip.getRoute().isBlank()) {
            Optional<Route> byName = routeRepository
                    .findFirstByTenantIdAndNameIgnoreCaseAndIsDeletedFalse(tenantId, trip.getRoute().trim());
            if (byName.isPresent()) {
                Route found = byName.get();
                return routeRepository.findByIdAndTenantIdForUpdate(found.getId(), tenantId).orElse(found);
            }
        }
        return null;
    }

    private String computeDataHash(
            String invoiceNumber,
            Integer tripId,
            Integer vendorDeliveryId,
            Integer partyId,
            LocalDate invoiceDate,
            String supervisorName,
            List<DeliveryInvoicePdfRenderer.InvoiceLine> lines,
            BigDecimal totalBillAmount,
            BigDecimal outstandingBalance,
            BigDecimal upiReceived,
            BigDecimal cashReceived,
            BigDecimal otherReceived
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append(invoiceNumber).append('|').append(tripId).append('|').append(vendorDeliveryId).append('|').append(partyId).append('|')
                .append(invoiceDate).append('|').append(supervisorName).append('|')
                .append(totalBillAmount.toPlainString()).append('|')
                .append(outstandingBalance.toPlainString()).append('|')
                .append(upiReceived.toPlainString()).append('|')
                .append(cashReceived.toPlainString()).append('|')
                .append(otherReceived.toPlainString());
        for (DeliveryInvoicePdfRenderer.InvoiceLine line : lines) {
            sb.append(';').append(line.particulars()).append(':')
                    .append(line.nos()).append(':')
                    .append(line.kgs().setScale(2, RoundingMode.HALF_UP).toPlainString()).append(':')
                    .append(line.amount().setScale(2, RoundingMode.HALF_UP).toPlainString());
        }
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(sb.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : digest) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to hash invoice payload", e);
        }
    }

    private BigDecimal sumForParty(List<Object[]> rows, Integer partyId) {
        if (rows == null || partyId == null) return BigDecimal.ZERO;
        for (Object[] row : rows) {
            if (row.length >= 2 && row[0] instanceof Number id && id.intValue() == partyId) {
                return row[1] instanceof BigDecimal value
                        ? value.setScale(2, RoundingMode.HALF_UP)
                        : BigDecimal.valueOf(((Number) row[1]).doubleValue()).setScale(2, RoundingMode.HALF_UP);
            }
        }
        return BigDecimal.ZERO;
    }

    private DeliveryInvoiceDto toDto(DeliveryInvoice inv, SellingParty party) {
        return DeliveryInvoiceDto.builder()
                .id(inv.getId())
                .tripId(inv.getTripId())
                .vendorDeliveryId(inv.getVendorDeliveryId())
                .sellingPartyId(inv.getSellingPartyId())
                .sellingPartyName(party != null ? party.getName() : null)
                .sellingPartyPhone(party != null ? party.getContact() : null)
                .invoiceNumber(inv.getInvoiceNumber())
                .totalBillAmount(inv.getTotalBillAmount())
                .outstandingBalance(inv.getOutstandingBalance())
                .amountReceived(inv.getAmountReceived())
                .balanceDue(inv.getBalanceDue())
                .pdfPath(inv.getPdfPath())
                .regenerationCount(inv.getRegenerationCount() != null ? inv.getRegenerationCount() : 0)
                .updatedAt(inv.getUpdatedAt())
                .build();
    }
}
