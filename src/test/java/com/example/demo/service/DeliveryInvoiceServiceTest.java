package com.example.demo.service;

import com.example.demo.dto.DeliveryInvoiceDto;
import com.example.demo.entity.DeliveryInvoice;
import com.example.demo.entity.Order;
import com.example.demo.entity.OrderType;
import com.example.demo.entity.Route;
import com.example.demo.entity.SellingParty;
import com.example.demo.entity.Tenant;
import com.example.demo.entity.Trip;
import com.example.demo.entity.TripPartyRelation;
import com.example.demo.entity.VendorDelivery;
import com.example.demo.report.DeliveryInvoicePdfRenderer;
import com.example.demo.repository.DeliveryInvoiceRepository;
import com.example.demo.repository.EmployeeRepository;
import com.example.demo.repository.OrderRepository;
import com.example.demo.repository.OrderTypeRepository;
import com.example.demo.repository.PaymentRepository;
import com.example.demo.repository.RouteRepository;
import com.example.demo.repository.SellingPartyRepository;
import com.example.demo.repository.TenantRepository;
import com.example.demo.repository.TripPartyRelationRepository;
import com.example.demo.repository.TripRepository;
import com.example.demo.repository.VendorDeliveryRepository;
import com.example.demo.security.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DeliveryInvoiceServiceTest {
    private DeliveryInvoiceRepository invoiceRepository;
    private TripRepository tripRepository;
    private VendorDeliveryRepository vendorDeliveryRepository;
    private SellingPartyRepository sellingPartyRepository;
    private OrderTypeRepository orderTypeRepository;
    private PaymentRepository paymentRepository;
    private OrderRepository orderRepository;
    private TenantRepository tenantRepository;
    private TripPartyRelationRepository tripPartyRelationRepository;
    private PartyOrderRelationService partyOrderRelationService;
    private RouteRepository routeRepository;
    private DeliveryInvoicePdfRenderer pdfRenderer;
    private TenantConfService tenantConfService;
    private Trip trip;
    private VendorDelivery vd;
    private DeliveryInvoiceService service;

    @BeforeEach
    void setUp() {
        TenantContext.setTenantId(1L);
        invoiceRepository = mock(DeliveryInvoiceRepository.class);
        tripRepository = mock(TripRepository.class);
        vendorDeliveryRepository = mock(VendorDeliveryRepository.class);
        sellingPartyRepository = mock(SellingPartyRepository.class);
        orderTypeRepository = mock(OrderTypeRepository.class);
        paymentRepository = mock(PaymentRepository.class);
        orderRepository = mock(OrderRepository.class);
        tenantRepository = mock(TenantRepository.class);
        tripPartyRelationRepository = mock(TripPartyRelationRepository.class);
        partyOrderRelationService = mock(PartyOrderRelationService.class);
        routeRepository = mock(RouteRepository.class);
        pdfRenderer = mock(DeliveryInvoicePdfRenderer.class);
        tenantConfService = mock(TenantConfService.class);

        trip = new Trip();
        trip.setTripId(12);
        trip.setTenantId(1L);
        trip.setTripNumber("TR-0012");
        trip.setDate(LocalDate.of(2026, 12, 30));
        trip.setStatus("In transit");
        when(tripRepository.findById(12)).thenReturn(Optional.of(trip));

        vd = new VendorDelivery();
        vd.setId(55);
        vd.setTenantId(1L);
        vd.setSellingPartyId(145);
        vd.setIsDeleted(false);
        when(vendorDeliveryRepository.findById(55)).thenReturn(Optional.of(vd));

        SellingParty party = new SellingParty();
        party.setId(145);
        party.setName("Buyer 145");
        party.setOutstanding(0);
        when(sellingPartyRepository.findById(145)).thenReturn(Optional.of(party));

        OrderType broiler = new OrderType();
        broiler.setId(1);
        broiler.setName("Broiler");
        when(orderTypeRepository.findAll()).thenReturn(List.of(broiler));

        Tenant tenant = new Tenant();
        tenant.setName("EasyLedger Poultry");
        when(tenantRepository.findById(1L)).thenReturn(Optional.of(tenant));

        TripPartyRelation rel = new TripPartyRelation();
        rel.setPartyId(145);
        rel.setPartyType("S");
        when(tripPartyRelationRepository.findByTripId(eq(12), any(Sort.class))).thenReturn(List.of(rel));

        when(paymentRepository.findActiveByTripIdOrderByCreateDateDesc(12)).thenReturn(List.of());
        when(paymentRepository.sumCompletedPaymentsBySellingParty(1L)).thenReturn(List.of());
        when(orderRepository.sumActiveOrderTotalsByPartyType(1L, PartyOrderRelationService.VENDOR_DELIVERY_PARTY_TYPE))
                .thenReturn(List.of());
        when(invoiceRepository.findByTenantIdAndTripIdAndVendorDeliveryIdAndIsDeletedFalse(1L, 12, 55))
                .thenReturn(Optional.empty());
        when(invoiceRepository.save(any())).thenAnswer(invocation -> {
            DeliveryInvoice saved = invocation.getArgument(0);
            saved.setId(90);
            return saved;
        });
        when(pdfRenderer.render(any())).thenReturn(new byte[]{1, 2, 3});

        service = new DeliveryInvoiceService(
                invoiceRepository,
                tripRepository,
                vendorDeliveryRepository,
                sellingPartyRepository,
                mock(EmployeeRepository.class),
                orderRepository,
                orderTypeRepository,
                paymentRepository,
                tenantRepository,
                tripPartyRelationRepository,
                partyOrderRelationService,
                routeRepository,
                pdfRenderer,
                tenantConfService,
                ""
        );
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void rejectsInvoiceWhenActualDeliveryRateIsMissing() {
        Order order = new Order();
        order.setOrderTypeId(1);
        order.setQty(100);
        order.setWeight(new BigDecimal("200.00"));
        order.setRate(BigDecimal.ZERO);
        order.setTotal(BigDecimal.ZERO);
        when(partyOrderRelationService.findActiveOrders(12, 145, PartyOrderRelationService.VENDOR_DELIVERY_PARTY_TYPE))
                .thenReturn(List.of(order));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.generateOrRegenerate(12, 55));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        assertEquals("Fill up the rates to fetch PDF.", error.getReason());
    }

    @Test
    void generatesInvoiceWhenActualDeliveryRateIsPositiveWithoutPayments() {
        Order order = new Order();
        order.setOrderTypeId(1);
        order.setQty(100);
        order.setWeight(new BigDecimal("200.00"));
        order.setRate(new BigDecimal("110.00"));
        order.setTotal(new BigDecimal("22000.00"));
        when(partyOrderRelationService.findActiveOrders(12, 145, PartyOrderRelationService.VENDOR_DELIVERY_PARTY_TYPE))
                .thenReturn(List.of(order));

        DeliveryInvoiceDto dto = service.generateOrRegenerate(12, 55);

        assertEquals("NA", dto.getInvoiceNumber());
        assertNull(vd.getBillNumber());
        assertEquals(0, new BigDecimal("22000.00").compareTo(dto.getTotalBillAmount()));
        assertEquals(0, BigDecimal.ZERO.compareTo(dto.getAmountReceived()));
    }

    @Test
    void generatesRouteWiseBillNumberAndSavesSequenceAndDeliveryWhenMissing() {
        trip.setRouteId(7);
        trip.setRoute("Bagewadi");
        Route route = new Route();
        route.setId(7);
        route.setTenantId(1L);
        route.setName("Bagewadi");
        route.setBillPrefix("bg");
        route.setBillSequence(0L);
        when(routeRepository.findByIdAndTenantIdForUpdate(7, 1L)).thenReturn(Optional.of(route));

        Order order = positiveOrder();
        when(partyOrderRelationService.findActiveOrders(12, 145, PartyOrderRelationService.VENDOR_DELIVERY_PARTY_TYPE))
                .thenReturn(List.of(order));

        DeliveryInvoiceDto dto = service.generateOrRegenerate(12, 55);

        assertEquals("BG0001", dto.getInvoiceNumber());
        assertEquals(1L, route.getBillSequence());
        assertEquals("BG0001", vd.getBillNumber());
        verify(routeRepository).save(route);
        verify(vendorDeliveryRepository).save(vd);
    }

    @Test
    void reusesExistingDeliveryBillNumberWithoutIncrementingRouteSequence() {
        trip.setRouteId(7);
        Route route = new Route();
        route.setId(7);
        route.setTenantId(1L);
        route.setName("Bagewadi");
        route.setBillPrefix("BG");
        route.setBillSequence(10L);
        when(routeRepository.findByIdAndTenantIdForUpdate(7, 1L)).thenReturn(Optional.of(route));
        vd.setBillNumber("BG0042");

        Order order = positiveOrder();
        when(partyOrderRelationService.findActiveOrders(12, 145, PartyOrderRelationService.VENDOR_DELIVERY_PARTY_TYPE))
                .thenReturn(List.of(order));

        DeliveryInvoiceDto dto = service.generateOrRegenerate(12, 55);

        assertEquals("BG0042", dto.getInvoiceNumber());
        assertEquals(10L, route.getBillSequence());
        verify(routeRepository, never()).save(any());
        verify(vendorDeliveryRepository, never()).save(any());
    }

    @Test
    void usesNaWhenRoutePrefixIsBlankWithoutPersistingToDelivery() {
        trip.setRouteId(7);
        Route route = new Route();
        route.setId(7);
        route.setTenantId(1L);
        route.setName("Bagewadi");
        route.setBillPrefix("   ");
        route.setBillSequence(0L);
        when(routeRepository.findByIdAndTenantIdForUpdate(7, 1L)).thenReturn(Optional.of(route));

        Order order = positiveOrder();
        when(partyOrderRelationService.findActiveOrders(12, 145, PartyOrderRelationService.VENDOR_DELIVERY_PARTY_TYPE))
                .thenReturn(List.of(order));

        DeliveryInvoiceDto dto = service.generateOrRegenerate(12, 55);

        assertEquals("NA", dto.getInvoiceNumber());
        assertNull(vd.getBillNumber());
        verify(routeRepository, never()).save(any());
        verify(vendorDeliveryRepository, never()).save(any());
    }

    private Order positiveOrder() {
        Order order = new Order();
        order.setOrderTypeId(1);
        order.setQty(100);
        order.setWeight(new BigDecimal("200.00"));
        order.setRate(new BigDecimal("110.00"));
        order.setTotal(new BigDecimal("22000.00"));
        return order;
    }
}
