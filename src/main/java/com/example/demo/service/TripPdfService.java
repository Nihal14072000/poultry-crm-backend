package com.example.demo.service;

import com.example.demo.dto.DeliveryRetrieveResponse;
import com.example.demo.dto.SupplierPickupRetrieveResponse;
import com.example.demo.dto.TripDeliveryDetailsResponse;
import com.example.demo.dto.TripRetrieveResponse;
import com.example.demo.dto.VendorDeliveryRetrieveResponse;
import com.example.demo.entity.*;
import com.example.demo.report.TradeRegisterPdfRenderer;
import com.example.demo.report.TripPdfRenderer;
import com.example.demo.report.TripPdfRenderer.*;
import com.example.demo.repository.*;
import com.example.demo.security.TenantContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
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
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class TripPdfService {
    public static final String FILL_RATES_MESSAGE = "Fill up all the rates to fetch PDF.";

    private final TripPdfRepository tripPdfRepository;
    private final TripDeliveryDetailsService tripDeliveryDetailsService;
    private final OrderTypeRepository orderTypeRepository;
    private final TenantRepository tenantRepository;
    private final TenantConfService tenantConfService;
    private final UserAccountRepository userAccounts;
    private final EmployeeRepository employees;
    private final RoleService roleService;
    private final BuyingPartyRepository buyingPartyRepository;
    private final SellingPartyRepository sellingPartyRepository;
    private final TripPdfRenderer pdfRenderer;
    private final String oracleParBaseUrl;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public record LoadedTripPdf(byte[] bytes, String filename, int regenerationCount) {}

    public TripPdfService(
            TripPdfRepository tripPdfRepository,
            TripDeliveryDetailsService tripDeliveryDetailsService,
            OrderTypeRepository orderTypeRepository,
            TenantRepository tenantRepository,
            TenantConfService tenantConfService,
            UserAccountRepository userAccounts,
            EmployeeRepository employees,
            RoleService roleService,
            BuyingPartyRepository buyingPartyRepository,
            SellingPartyRepository sellingPartyRepository,
            TripPdfRenderer pdfRenderer,
            @Value("${mortality.oracle-par-url:}") String oracleParUrl
    ) {
        this.tripPdfRepository = tripPdfRepository;
        this.tripDeliveryDetailsService = tripDeliveryDetailsService;
        this.orderTypeRepository = orderTypeRepository;
        this.tenantRepository = tenantRepository;
        this.tenantConfService = tenantConfService;
        this.userAccounts = userAccounts;
        this.employees = employees;
        this.roleService = roleService;
        this.buyingPartyRepository = buyingPartyRepository;
        this.sellingPartyRepository = sellingPartyRepository;
        this.pdfRenderer = pdfRenderer;
        String trimmed = oracleParUrl == null ? "" : oracleParUrl.trim();
        this.oracleParBaseUrl = trimmed.isEmpty() ? "" : (trimmed.endsWith("/") ? trimmed : trimmed + "/");
    }

    @Transactional
    public LoadedTripPdf getOrGenerate(Integer tripId) {
        long tenantId = requireFeatureAndAdmin();
        Optional<TripPdf> existingOpt = tripPdfRepository.findByTenantIdAndTripIdAndIsDeletedFalse(tenantId, tripId);
        if (existingOpt.isPresent()) {
            TripPdf existing = existingOpt.get();
            try {
                byte[] bytes = readPdfBytes(existing.getPdfPath());
                String filename = "trip-" + tripId + ".pdf";
                return new LoadedTripPdf(bytes, filename, existing.getRegenerationCount() == null ? 0 : existing.getRegenerationCount());
            } catch (IOException ignored) {
                // If file is missing on disk, regenerate below
            }
        }
        return generateAndSave(tenantId, tripId, existingOpt.orElse(null), false);
    }

    @Transactional
    public LoadedTripPdf regenerate(Integer tripId) {
        long tenantId = requireFeatureAndAdmin();
        TripPdf existing = tripPdfRepository.findByTenantIdAndTripIdAndIsDeletedFalse(tenantId, tripId).orElse(null);
        return generateAndSave(tenantId, tripId, existing, true);
    }

    private LoadedTripPdf generateAndSave(long tenantId, Integer tripId, TripPdf existing, boolean isRegenerate) {
        TripDeliveryDetailsResponse details = tripDeliveryDetailsService.retrieve(tripId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found."));

        TripPdfPayload payload = buildPayload(tenantId, details);
        if (payload.totalSales().compareTo(BigDecimal.ZERO) <= 0
                || payload.totalPurchase().compareTo(BigDecimal.ZERO) <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, FILL_RATES_MESSAGE);
        }

        byte[] pdfBytes = pdfRenderer.render(payload);
        String previousPath = existing != null ? existing.getPdfPath() : null;
        String storedPath = storePdf(tenantId, tripId, pdfBytes);

        LocalDateTime now = LocalDateTime.now();
        TripPdf entity = existing != null ? existing : new TripPdf();
        entity.setTenantId(tenantId);
        entity.setTripId(tripId);
        entity.setPdfPath(storedPath);
        entity.setIsActive(true);
        entity.setIsDeleted(false);
        if (entity.getCreatedAt() == null) {
            entity.setCreatedAt(now);
        }
        if (isRegenerate) {
            entity.setRegenerationCount((entity.getRegenerationCount() == null ? 0 : entity.getRegenerationCount()) + 1);
        } else if (entity.getRegenerationCount() == null) {
            entity.setRegenerationCount(0);
        }
        entity.setUpdatedAt(now);
        TripPdf saved = tripPdfRepository.save(entity);

        if (previousPath != null && !previousPath.equals(storedPath)) {
            deleteStoredPdf(previousPath);
        }

        String safeTrip = (payload.tripNumber() == null || payload.tripNumber().isBlank()
                ? "trip-" + tripId
                : payload.tripNumber()).replaceAll("[^a-zA-Z0-9._-]+", "_");
        return new LoadedTripPdf(pdfBytes, safeTrip + ".pdf", saved.getRegenerationCount() == null ? 0 : saved.getRegenerationCount());
    }

    TripPdfPayload buildPayload(long tenantId, TripDeliveryDetailsResponse details) {
        TripRetrieveResponse trip = details.getTrip();
        Map<Integer, String> orderTypeNames = new HashMap<>();
        for (OrderType ot : orderTypeRepository.findAll()) {
            if (ot.getId() != null) {
                orderTypeNames.put(ot.getId(), ot.getName());
            }
        }

        List<PickupLine> pickups = new ArrayList<>();
        BigDecimal totalPurchase = BigDecimal.ZERO;
        int loadedBirds = 0;
        BigDecimal loadedWeight = BigDecimal.ZERO;

        for (SupplierPickupRetrieveResponse sp : safeList(details.getSupplierPickups())) {
            if (!isActive(sp.getIsActive(), sp.getIsDeleted())) continue;
            String supplierName = sp.getBuyingParty() != null ? sp.getBuyingParty().getName() : "Supplier";
            for (Order order : safeList(sp.getActualOrders())) {
                if (!isActive(order.getIsActive(), order.getIsDeleted())) continue;
                String otName = orderTypeNames.getOrDefault(order.getOrderTypeId(), "Item");
                int qty = order.getQty() == null ? 0 : order.getQty();
                BigDecimal wt = order.getWeight() == null ? BigDecimal.ZERO : order.getWeight();
                BigDecimal rate = order.getRate() == null ? BigDecimal.ZERO : order.getRate();
                BigDecimal amt = resolveOrderAmount(order, otName);
                pickups.add(new PickupLine(supplierName, otName, qty, wt, rate, amt));
                totalPurchase = totalPurchase.add(amt);
                loadedBirds += qty;
                if (TradeRegisterPdfRenderer.isBroiler(otName)) {
                    loadedWeight = loadedWeight.add(wt);
                }
            }
        }

        List<DeliveryLine> deliveries = new ArrayList<>();
        BigDecimal totalSales = BigDecimal.ZERO;
        int deliveredBirds = 0;
        BigDecimal deliveredWeight = BigDecimal.ZERO;

        for (DeliveryRetrieveResponse del : safeList(details.getDeliveries())) {
            if (!isActive(del.getIsActive(), del.getIsDeleted())) continue;
            for (VendorDeliveryRetrieveResponse vd : safeList(del.getVendorDeliveries())) {
                if (!isActive(vd.getIsActive(), vd.getIsDeleted())) continue;
                String customerName = vd.getSellingParty() != null ? vd.getSellingParty().getName() : "Customer";
                String billNo = vd.getBillNumber() == null ? "—" : vd.getBillNumber();
                for (Order order : safeList(vd.getActualOrders())) {
                    if (!isActive(order.getIsActive(), order.getIsDeleted())) continue;
                    String otName = orderTypeNames.getOrDefault(order.getOrderTypeId(), "Item");
                    int qty = order.getQty() == null ? 0 : order.getQty();
                    BigDecimal wt = order.getWeight() == null ? BigDecimal.ZERO : order.getWeight();
                    BigDecimal rate = order.getRate() == null ? BigDecimal.ZERO : order.getRate();
                    BigDecimal amt = resolveOrderAmount(order, otName);
                    deliveries.add(new DeliveryLine(customerName, billNo, otName, qty, wt, rate, amt));
                    totalSales = totalSales.add(amt);
                    deliveredBirds += qty;
                    if (TradeRegisterPdfRenderer.isBroiler(otName)) {
                        deliveredWeight = deliveredWeight.add(wt);
                    }
                }
            }
        }

        deliveries.sort((a, b) -> compareBillNumbers(a.billNumber(), b.billNumber()));

        int mortalityBirds = 0;
        BigDecimal mortalityWeight = BigDecimal.ZERO;
        for (Mortality m : safeList(details.getMortalities())) {
            if (!isActive(m.getIsActive(), m.getIsDeleted())) continue;
            mortalityBirds += m.getCombinedMortality() == null ? 0 : m.getCombinedMortality();
            if (m.getWeight() != null) {
                mortalityWeight = mortalityWeight.add(m.getWeight());
            }
        }

        List<ExpenseLine> expenses = new ArrayList<>();
        BigDecimal totalExpenses = BigDecimal.ZERO;
        for (Expenses e : safeList(details.getExpenses())) {
            if (!isActive(e.getIsActive(), e.getIsDeleted())) continue;
            BigDecimal amt = e.getAmount() == null ? BigDecimal.ZERO : e.getAmount();
            totalExpenses = totalExpenses.add(amt);
            expenses.add(new ExpenseLine(e.getExpenseDate(), e.getCategory(), e.getNote(), amt));
        }

        Map<Integer, String> buyingNames = new HashMap<>();
        Map<Integer, String> sellingNames = new HashMap<>();
        List<PaymentLine> payments = new ArrayList<>();
        BigDecimal paymentReceived = BigDecimal.ZERO;

        for (Payment p : safeList(details.getPayments())) {
            if (!isActive(p.getIsActive(), p.getIsDeleted())) continue;
            BigDecimal amt = p.getAmount() == null ? BigDecimal.ZERO : p.getAmount();
            if ("BUYER_RECEIPT".equalsIgnoreCase(p.getPaymentType()) && "COMPLETED".equalsIgnoreCase(p.getStatus())) {
                paymentReceived = paymentReceived.add(amt);
            }
            String partyName = resolvePaymentPartyName(p, buyingNames, sellingNames);
            String typeLabel = "BUYER_RECEIPT".equalsIgnoreCase(p.getPaymentType()) ? "Receipt" : "Payout";
            payments.add(new PaymentLine(partyName, typeLabel, p.getPaymentMethod(), p.getExternalReference(), p.getPaymentDate(), p.getStatus(), amt));
        }

        BigDecimal paymentDue = totalSales.subtract(paymentReceived).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        BigDecimal profit = totalSales.subtract(totalPurchase).subtract(totalExpenses).setScale(2, RoundingMode.HALF_UP);

        String defaultTenantName = tenantRepository.findById(tenantId).map(Tenant::getName).orElse("Poultry CRM");
        String companyName = tenantConfService.findStringConfig(tenantId, "ledger_company_name").orElse(defaultTenantName);
        String companyAddress = tenantConfService.findStringConfig(tenantId, "company_address").orElse("");
        String companyLogoPath = tenantConfService.findStringConfig(tenantId, "company_logo_path").orElse(null);

        return new TripPdfPayload(
                companyName,
                companyAddress,
                companyLogoPath,
                trip.getTripNumber(),
                trip.getDate(),
                trip.getStatus(),
                trip.getTripType(),
                trip.getVehicle() != null ? trip.getVehicle().getName() : null,
                trip.getDriver() != null ? trip.getDriver().getName() : null,
                trip.getLabour() != null ? trip.getLabour().getName() : null,
                trip.getSupervisor() != null ? trip.getSupervisor().getName() : null,
                trip.getRoute(),
                totalSales.setScale(2, RoundingMode.HALF_UP),
                totalPurchase.setScale(2, RoundingMode.HALF_UP),
                totalExpenses.setScale(2, RoundingMode.HALF_UP),
                paymentReceived.setScale(2, RoundingMode.HALF_UP),
                paymentDue,
                profit,
                pickups,
                deliveries,
                loadedBirds,
                loadedWeight.setScale(2, RoundingMode.HALF_UP),
                deliveredBirds,
                deliveredWeight.setScale(2, RoundingMode.HALF_UP),
                mortalityBirds,
                mortalityWeight.setScale(2, RoundingMode.HALF_UP),
                payments,
                expenses
        );
    }

    private String resolvePaymentPartyName(Payment p, Map<Integer, String> buyingNames, Map<Integer, String> sellingNames) {
        if (p.getSellingPartyId() != null) {
            return sellingNames.computeIfAbsent(p.getSellingPartyId(),
                    id -> sellingPartyRepository.findById(id).map(SellingParty::getName).orElse("Customer #" + id));
        }
        if (p.getBuyingPartyId() != null) {
            return buyingNames.computeIfAbsent(p.getBuyingPartyId(),
                    id -> buyingPartyRepository.findById(id).map(BuyingParty::getName).orElse("Supplier #" + id));
        }
        return "—";
    }

    private static BigDecimal resolveOrderAmount(Order order, String orderTypeName) {
        if (order.getTotal() != null) {
            return order.getTotal().setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal rate = order.getRate() == null ? BigDecimal.ZERO : order.getRate();
        BigDecimal basis = TradeRegisterPdfRenderer.isBroiler(orderTypeName)
                ? (order.getWeight() == null ? BigDecimal.ZERO : order.getWeight())
                : BigDecimal.valueOf(order.getQty() == null ? 0 : order.getQty());
        return basis.multiply(rate).setScale(2, RoundingMode.HALF_UP);
    }

    private static int compareBillNumbers(String rawA, String rawB) {
        String a = rawA == null || "—".equals(rawA.trim()) ? "" : rawA.trim();
        String b = rawB == null || "—".equals(rawB.trim()) ? "" : rawB.trim();
        if (a.isEmpty()) return b.isEmpty() ? 0 : 1;
        if (b.isEmpty()) return -1;

        int i = 0, j = 0;
        while (i < a.length() && j < b.length()) {
            char ca = a.charAt(i);
            char cb = b.charAt(j);
            if (Character.isDigit(ca) && Character.isDigit(cb)) {
                int iStart = i, jStart = j;
                while (i < a.length() && Character.isDigit(a.charAt(i))) i++;
                while (j < b.length() && Character.isDigit(b.charAt(j))) j++;
                String numA = a.substring(iStart, i).replaceFirst("^0+(?!$)", "");
                String numB = b.substring(jStart, j).replaceFirst("^0+(?!$)", "");
                if (numA.length() != numB.length()) return Integer.compare(numA.length(), numB.length());
                int cmp = numA.compareTo(numB);
                if (cmp != 0) return cmp;
            } else {
                int cmp = Character.compare(Character.toLowerCase(ca), Character.toLowerCase(cb));
                if (cmp != 0) return cmp;
                i++;
                j++;
            }
        }
        return Integer.compare(a.length() - i, b.length() - j);
    }

    private static boolean isActive(Boolean active, Boolean deleted) {
        return !Boolean.FALSE.equals(active) && !Boolean.TRUE.equals(deleted);
    }

    private static <T> List<T> safeList(List<T> items) {
        return items == null ? List.of() : items;
    }

    private long requireFeatureAndAdmin() {
        long tenantId = TenantContext.requireTenantId();
        tenantConfService.requireFeatureEnabled(TenantConfService.TRIP_PDF_ENABLED);
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required.");
        }
        UserAccount account = userAccounts.findByUsername(auth.getName()).orElse(null);
        if (account != null && Objects.equals(account.getTenantId() == null ? TenantContext.DEFAULT_TENANT_ID : account.getTenantId(), tenantId)) {
            if (account.getRole() == AppRole.ADMIN) {
                return tenantId;
            }
            Employee employee = account.getEmployeeId() == null
                    ? null
                    : employees.findById(account.getEmployeeId()).orElse(null);
            String resolvedRole = roleService.resolveRole(account, employee).map(Role::getName).orElse("");
            if ("Organization Admin".equalsIgnoreCase(resolvedRole)) {
                return tenantId;
            }
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only Organization Admins can generate trip PDFs.");
    }

    private String storePdf(long tenantId, Integer tripId, byte[] bytes) {
        if (oracleParBaseUrl.isEmpty()) {
            throw new IllegalStateException("Oracle Object Storage PAR URL is not configured.");
        }
        String key = "trip-pdfs/" + tenantId + "/" + tripId + "/trip-" + tripId + "-" + System.currentTimeMillis() + ".pdf";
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
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Failed to upload trip PDF to Oracle storage (HTTP " + resp.statusCode() + ").");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Oracle storage upload interrupted.", e);
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Failed to upload trip PDF to Oracle storage.", e);
        }
    }

    private byte[] readPdfBytes(String storedPath) throws IOException {
        if (oracleParBaseUrl.isEmpty() || storedPath == null || storedPath.isBlank()) {
            throw new IOException("Oracle Object Storage PAR URL or key is missing.");
        }
        URI uri = URI.create(oracleParBaseUrl + encodeObjectKey(storedPath));
        HttpRequest req = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(20)).GET().build();
        try {
            HttpResponse<byte[]> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofByteArray());
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                return resp.body();
            }
            throw new IOException("Oracle download failed with HTTP " + resp.statusCode());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Oracle download interrupted", e);
        }
    }

    private void deleteStoredPdf(String storedPath) {
        if (oracleParBaseUrl.isEmpty() || storedPath == null || storedPath.isBlank()) return;
        try {
            URI uri = URI.create(oracleParBaseUrl + encodeObjectKey(storedPath));
            HttpRequest req = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).DELETE().build();
            httpClient.send(req, HttpResponse.BodyHandlers.discarding());
        } catch (Exception ignored) {
        }
    }

    private static String encodeObjectKey(String key) {
        String[] parts = key.split("/");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) sb.append('/');
            sb.append(URLEncoder.encode(parts[i], StandardCharsets.UTF_8).replace("+", "%20"));
        }
        return sb.toString();
    }
}
