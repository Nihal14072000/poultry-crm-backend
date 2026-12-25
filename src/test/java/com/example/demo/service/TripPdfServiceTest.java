package com.example.demo.service;

import com.example.demo.dto.*;
import com.example.demo.entity.*;
import com.example.demo.report.TripPdfRenderer;
import com.example.demo.repository.*;
import com.example.demo.security.TenantContext;
import com.example.demo.service.TripPdfService.LoadedTripPdf;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class TripPdfServiceTest {
    private TripPdfRepository tripPdfRepository;
    private TripDeliveryDetailsService tripDeliveryDetailsService;
    private OrderTypeRepository orderTypeRepository;
    private TenantRepository tenantRepository;
    private TenantConfService tenantConfService;
    private UserAccountRepository userAccounts;
    private EmployeeRepository employees;
    private RoleService roleService;
    private BuyingPartyRepository buyingPartyRepository;
    private SellingPartyRepository sellingPartyRepository;
    private TripPdfService service;
    private HttpServer mockOracleServer;
    private Map<String, byte[]> mockOracleObjects;

    @BeforeEach
    void setUp() throws IOException {
        TenantContext.setTenantId(1L);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("admin", "pw", List.of()));

        tripPdfRepository = mock(TripPdfRepository.class);
        tripDeliveryDetailsService = mock(TripDeliveryDetailsService.class);
        orderTypeRepository = mock(OrderTypeRepository.class);
        tenantRepository = mock(TenantRepository.class);
        tenantConfService = mock(TenantConfService.class);
        userAccounts = mock(UserAccountRepository.class);
        employees = mock(EmployeeRepository.class);
        roleService = mock(RoleService.class);
        buyingPartyRepository = mock(BuyingPartyRepository.class);
        sellingPartyRepository = mock(SellingPartyRepository.class);

        UserAccount admin = new UserAccount();
        admin.setTenantId(1L);
        admin.setUsername("admin");
        admin.setRole(AppRole.ADMIN);
        when(userAccounts.findByUsername("admin")).thenReturn(Optional.of(admin));

        OrderType broiler = new OrderType();
        broiler.setId(1);
        broiler.setName("Broiler");
        when(orderTypeRepository.findAll()).thenReturn(List.of(broiler));

        Tenant tenant = new Tenant();
        tenant.setName("EasyLedger Poultry");
        when(tenantRepository.findById(1L)).thenReturn(Optional.of(tenant));

        mockOracleObjects = new ConcurrentHashMap<>();
        mockOracleServer = HttpServer.create(new InetSocketAddress(0), 0);
        mockOracleServer.createContext("/o/", exchange -> {
            String key = exchange.getRequestURI().getPath().substring(3);
            switch (exchange.getRequestMethod()) {
                case "PUT" -> {
                    mockOracleObjects.put(key, exchange.getRequestBody().readAllBytes());
                    exchange.sendResponseHeaders(200, -1);
                }
                case "GET" -> {
                    byte[] body = mockOracleObjects.get(key);
                    if (body == null) {
                        exchange.sendResponseHeaders(404, -1);
                    } else {
                        exchange.sendResponseHeaders(200, body.length);
                        exchange.getResponseBody().write(body);
                    }
                }
                case "DELETE" -> {
                    mockOracleObjects.remove(key);
                    exchange.sendResponseHeaders(204, -1);
                }
                default -> exchange.sendResponseHeaders(405, -1);
            }
            exchange.close();
        });
        mockOracleServer.start();
        String baseUrl = "http://localhost:" + mockOracleServer.getAddress().getPort() + "/o/";

        service = new TripPdfService(
                tripPdfRepository,
                tripDeliveryDetailsService,
                orderTypeRepository,
                tenantRepository,
                tenantConfService,
                userAccounts,
                employees,
                roleService,
                buyingPartyRepository,
                sellingPartyRepository,
                new TripPdfRenderer(),
                baseUrl
        );
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
        if (mockOracleServer != null) {
            mockOracleServer.stop(0);
        }
    }

    @Test
    void rejectsWhenSalesOrPickupRatesAreMissing() {
        when(tripPdfRepository.findByTenantIdAndTripIdAndIsDeletedFalse(1L, 10)).thenReturn(Optional.empty());
        when(tripDeliveryDetailsService.retrieve(10)).thenReturn(Optional.of(buildDetails(BigDecimal.ZERO, new BigDecimal("1000.00"))));

        ResponseStatusException err = assertThrows(ResponseStatusException.class, () -> service.getOrGenerate(10));
        assertEquals(HttpStatus.BAD_REQUEST, err.getStatusCode());
        assertEquals(TripPdfService.FILL_RATES_MESSAGE, err.getReason());
    }

    @Test
    void rejectsNonAdminUser() {
        UserAccount booker = new UserAccount();
        booker.setTenantId(1L);
        booker.setUsername("booker");
        booker.setRole(AppRole.EMPLOYEE);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("booker", "pw", List.of()));
        when(userAccounts.findByUsername("booker")).thenReturn(Optional.of(booker));
        when(roleService.resolveRole(any(), any())).thenReturn(Optional.empty());

        ResponseStatusException err = assertThrows(ResponseStatusException.class, () -> service.getOrGenerate(10));
        assertEquals(HttpStatus.FORBIDDEN, err.getStatusCode());
    }

    @Test
    void generatesOnceThenServesStoredAndSupportsRegenerate() {
        when(tripPdfRepository.findByTenantIdAndTripIdAndIsDeletedFalse(1L, 11)).thenReturn(Optional.empty());
        when(tripDeliveryDetailsService.retrieve(11))
                .thenReturn(Optional.of(buildDetails(new BigDecimal("15000.00"), new BigDecimal("12000.00"))));
        when(tripPdfRepository.save(any(TripPdf.class))).thenAnswer(inv -> {
            TripPdf saved = inv.getArgument(0);
            if (saved.getId() == null) saved.setId(99);
            return saved;
        });

        LoadedTripPdf first = service.getOrGenerate(11);
        assertTrue(new String(first.bytes(), 0, 5, StandardCharsets.US_ASCII).startsWith("%PDF-"));
        assertEquals(0, first.regenerationCount());

        TripPdf stored = new TripPdf();
        stored.setId(99);
        stored.setTenantId(1L);
        stored.setTripId(11);
        stored.setRegenerationCount(0);
        // Capture path saved on first call
        verify(tripPdfRepository).save(argThat(saved -> {
            stored.setPdfPath(saved.getPdfPath());
            return true;
        }));

        when(tripPdfRepository.findByTenantIdAndTripIdAndIsDeletedFalse(1L, 11)).thenReturn(Optional.of(stored));
        LoadedTripPdf cached = service.getOrGenerate(11);
        assertArrayEquals(first.bytes(), cached.bytes());
        verify(tripDeliveryDetailsService, times(1)).retrieve(11);

        LoadedTripPdf regenerated = service.regenerate(11);
        assertEquals(1, regenerated.regenerationCount());
        verify(tripDeliveryDetailsService, times(2)).retrieve(11);
    }

    @Test
    void sortsDeliveriesByBillNumberNaturallyWithBlanksLast() {
        Order o1 = new Order();
        o1.setOrderTypeId(1);
        o1.setQty(10);
        o1.setWeight(new BigDecimal("20.00"));
        o1.setRate(new BigDecimal("100.00"));
        o1.setTotal(new BigDecimal("2000.00"));

        SellingParty p1 = new SellingParty();
        p1.setName("P1");
        VendorDeliveryRetrieveResponse v10 = VendorDeliveryRetrieveResponse.builder()
                .sellingParty(p1).billNumber("B-10").actualOrders(List.of(o1)).isActive(true).isDeleted(false).build();
        VendorDeliveryRetrieveResponse vBlank = VendorDeliveryRetrieveResponse.builder()
                .sellingParty(p1).billNumber("").actualOrders(List.of(o1)).isActive(true).isDeleted(false).build();
        VendorDeliveryRetrieveResponse v2 = VendorDeliveryRetrieveResponse.builder()
                .sellingParty(p1).billNumber("B-2").actualOrders(List.of(o1)).isActive(true).isDeleted(false).build();

        TripDeliveryDetailsResponse details = TripDeliveryDetailsResponse.builder()
                .trip(TripRetrieveResponse.builder().tripId(12).tripNumber("TR-0012").build())
                .supplierPickups(List.of())
                .deliveries(List.of(DeliveryRetrieveResponse.builder()
                        .vendorDeliveries(List.of(v10, vBlank, v2)).isActive(true).isDeleted(false).build()))
                .mortalities(List.of())
                .expenses(List.of())
                .payments(List.of())
                .build();

        TripPdfRenderer.TripPdfPayload payload = service.buildPayload(1L, details);
        assertEquals(List.of("B-2", "B-10", ""), payload.deliveries().stream().map(TripPdfRenderer.DeliveryLine::billNumber).toList());
    }

    private TripDeliveryDetailsResponse buildDetails(BigDecimal salesTotal, BigDecimal pickupTotal) {
        TripRetrieveResponse trip = TripRetrieveResponse.builder()
                .tripId(11)
                .tripNumber("TR-0011")
                .date(LocalDate.of(2026, 12, 25))
                .status("Completed")
                .tripType("STANDARD")
                .build();

        Order pickupOrder = new Order();
        pickupOrder.setOrderTypeId(1);
        pickupOrder.setQty(100);
        pickupOrder.setWeight(new BigDecimal("200.00"));
        pickupOrder.setRate(new BigDecimal("60.00"));
        pickupOrder.setTotal(pickupTotal);

        BuyingParty bp = new BuyingParty();
        bp.setName("Prime Farm");
        SupplierPickupRetrieveResponse sp = SupplierPickupRetrieveResponse.builder()
                .buyingParty(bp)
                .actualOrders(List.of(pickupOrder))
                .isActive(true)
                .isDeleted(false)
                .build();

        Order deliveryOrder = new Order();
        deliveryOrder.setOrderTypeId(1);
        deliveryOrder.setQty(98);
        deliveryOrder.setWeight(new BigDecimal("196.00"));
        deliveryOrder.setRate(new BigDecimal("76.53"));
        deliveryOrder.setTotal(salesTotal);

        SellingParty sell = new SellingParty();
        sell.setName("City Poultry");
        VendorDeliveryRetrieveResponse vd = VendorDeliveryRetrieveResponse.builder()
                .sellingParty(sell)
                .billNumber("B-11")
                .actualOrders(List.of(deliveryOrder))
                .isActive(true)
                .isDeleted(false)
                .build();

        DeliveryRetrieveResponse del = DeliveryRetrieveResponse.builder()
                .vendorDeliveries(List.of(vd))
                .isActive(true)
                .isDeleted(false)
                .build();

        return TripDeliveryDetailsResponse.builder()
                .trip(trip)
                .supplierPickups(List.of(sp))
                .deliveries(List.of(del))
                .mortalities(List.of())
                .expenses(List.of())
                .payments(List.of())
                .build();
    }
}
