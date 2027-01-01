package com.example.demo.service;

import com.example.demo.dto.BuyingPartydto;
import com.example.demo.dto.DeliveryRetrieveResponse;
import com.example.demo.dto.SellingPartydto;
import com.example.demo.dto.SupplierPickupRetrieveResponse;
import com.example.demo.dto.TripDeliveryDetailsResponse;
import com.example.demo.dto.TripRetrieveResponse;
import com.example.demo.dto.VendorDeliveryRetrieveResponse;
import com.example.demo.entity.AppRole;
import com.example.demo.entity.BuyingParty;
import com.example.demo.entity.Order;
import com.example.demo.entity.OrderType;
import com.example.demo.entity.SellingParty;
import com.example.demo.entity.UserAccount;
import com.example.demo.repository.EmployeeRepository;
import com.example.demo.repository.OrderRepository;
import com.example.demo.repository.OrderTypeRepository;
import com.example.demo.repository.UserAccountRepository;
import com.example.demo.security.TenantContext;
import com.example.demo.service.TripRateService.TripRateUpdateItem;
import com.example.demo.service.TripRateService.TripRateUpdateRequest;
import com.example.demo.service.TripRateService.TripRatesResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TripRateServiceTest {
    private TripDeliveryDetailsService tripDeliveryDetailsService;
    private OrderRepository orderRepository;
    private OrderTypeRepository orderTypeRepository;
    private TenantConfService tenantConfService;
    private UserAccountRepository userAccounts;
    private EmployeeRepository employees;
    private RoleService roleService;
    private TripRateService service;

    @BeforeEach
    void setUp() {
        TenantContext.setTenantId(1L);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("admin", "pw", List.of()));

        tripDeliveryDetailsService = mock(TripDeliveryDetailsService.class);
        orderRepository = mock(OrderRepository.class);
        orderTypeRepository = mock(OrderTypeRepository.class);
        tenantConfService = mock(TenantConfService.class);
        userAccounts = mock(UserAccountRepository.class);
        employees = mock(EmployeeRepository.class);
        roleService = mock(RoleService.class);

        UserAccount admin = new UserAccount();
        admin.setId(1);
        admin.setTenantId(1L);
        admin.setUsername("admin");
        admin.setRole(AppRole.ADMIN);
        when(userAccounts.findByUsername("admin")).thenReturn(Optional.of(admin));

        OrderType broiler = new OrderType();
        broiler.setId(1);
        broiler.setName("Broiler");
        OrderType culls = new OrderType();
        culls.setId(2);
        culls.setName("Culls");
        when(orderTypeRepository.findAll()).thenReturn(List.of(broiler, culls));

        service = new TripRateService(
                tripDeliveryDetailsService,
                orderRepository,
                orderTypeRepository,
                tenantConfService,
                userAccounts,
                employees,
                roleService
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    @Test
    void getRatesShowsActualRateWhenPresentElseProposedElseZero() {
        Order proposedSellBroiler = order(101, 1, "100.00", "110.00");
        Order actualSellBroiler = order(102, 1, "98.00", "124.50");
        Order proposedSellNoActual = order(103, 1, "50.00", "115.00");
        Order proposedBuyCulls = order(104, 2, "40.00", null);
        Order actualBuyBroiler = order(105, 1, "200.00", "92.00");

        SellingParty buyerA = new SellingParty();
        buyerA.setId(10);
        buyerA.setName("Buyer A");
        SellingParty buyerB = new SellingParty();
        buyerB.setId(11);
        buyerB.setName("Buyer B");
        BuyingParty farmX = new BuyingParty();
        farmX.setId(20);
        farmX.setName("Farm X");

        TripRetrieveResponse trip = TripRetrieveResponse.builder()
                .tripId(12)
                .tripNumber("TR-0012")
                .date(LocalDate.of(2026, 12, 31))
                .route("Bagewadi")
                .status("Completed")
                .sellingParties(List.of(
                        SellingPartydto.builder().id(10).name("Buyer A").order(List.of(proposedSellBroiler)).build(),
                        SellingPartydto.builder().id(11).name("Buyer B").order(List.of(proposedSellNoActual)).build()
                ))
                .buyingParties(List.of(
                        BuyingPartydto.builder().id(20).name("Farm X").order(List.of(proposedBuyCulls)).build()
                ))
                .build();

        DeliveryRetrieveResponse delivery = DeliveryRetrieveResponse.builder()
                .id(30)
                .isActive(true)
                .isDeleted(false)
                .vendorDeliveries(List.of(
                        VendorDeliveryRetrieveResponse.builder()
                                .id(31)
                                .sellingParty(buyerA)
                                .actualOrders(List.of(actualSellBroiler))
                                .isActive(true)
                                .isDeleted(false)
                                .build()
                ))
                .build();

        SupplierPickupRetrieveResponse pickup = SupplierPickupRetrieveResponse.builder()
                .id(40)
                .buyingParty(farmX)
                .actualOrders(List.of(actualBuyBroiler))
                .isActive(true)
                .isDeleted(false)
                .build();

        when(tripDeliveryDetailsService.retrieve(12)).thenReturn(Optional.of(
                TripDeliveryDetailsResponse.builder()
                        .trip(trip)
                        .deliveries(List.of(delivery))
                        .supplierPickups(List.of(pickup))
                        .build()
        ));

        TripRatesResponse res = service.getRates(12);

        assertEquals(4, res.items().size());
        assertEquals(new BigDecimal("124.50"), res.items().get(0).rate());
        assertEquals("Buyer A", res.items().get(0).partyName());
        assertEquals(new BigDecimal("115.00"), res.items().get(1).rate());
        assertEquals("Buyer B", res.items().get(1).partyName());
        assertEquals(new BigDecimal("0.00"), res.items().get(2).rate());
        assertEquals("Culls", res.items().get(2).orderTypeName());
        assertEquals(new BigDecimal("92.00"), res.items().get(3).rate());
        assertEquals("Broiler", res.items().get(3).orderTypeName());
    }

    @Test
    void updateRatesUpdatesBothProposedAndActualOrdersAndRecomputesTotal() {
        Order proposed = order(101, 1, "100.00", "110.00");
        Order actual = order(102, 1, "98.00", "0.00");
        SellingParty buyerA = new SellingParty();
        buyerA.setId(10);
        buyerA.setName("Buyer A");

        TripRetrieveResponse trip = TripRetrieveResponse.builder()
                .tripId(12)
                .tripNumber("TR-0012")
                .sellingParties(List.of(
                        SellingPartydto.builder().id(10).name("Buyer A").order(List.of(proposed)).build()
                ))
                .buyingParties(List.of())
                .build();

        DeliveryRetrieveResponse delivery = DeliveryRetrieveResponse.builder()
                .id(30)
                .isActive(true)
                .isDeleted(false)
                .vendorDeliveries(List.of(
                        VendorDeliveryRetrieveResponse.builder()
                                .id(31)
                                .sellingParty(buyerA)
                                .actualOrders(List.of(actual))
                                .isActive(true)
                                .isDeleted(false)
                                .build()
                ))
                .build();

        when(tripDeliveryDetailsService.retrieve(12)).thenReturn(Optional.of(
                TripDeliveryDetailsResponse.builder()
                        .trip(trip)
                        .deliveries(List.of(delivery))
                        .supplierPickups(List.of())
                        .build()
        ));
        when(orderRepository.findAllById(anyIterable())).thenReturn(List.of(proposed, actual));
        when(orderRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        TripRatesResponse updated = service.updateRates(12, new TripRateUpdateRequest(List.of(
                new TripRateUpdateItem("SELLING", 10, 1, new BigDecimal("130.50"))
        )));

        assertEquals(new BigDecimal("130.50"), proposed.getRate());
        assertEquals(new BigDecimal("13050.00"), proposed.getTotal());
        assertEquals(new BigDecimal("130.50"), actual.getRate());
        assertEquals(new BigDecimal("12789.00"), actual.getTotal());
        assertEquals(new BigDecimal("130.50"), updated.items().get(0).rate());
        verify(orderRepository).saveAll(List.of(proposed, actual));
    }

    @Test
    void allowsNegativeRateAndRecomputesTotal() {
        Order proposed = order(101, 1, "100.00", "110.00");
        SellingParty buyerA = new SellingParty();
        buyerA.setId(10);
        buyerA.setName("Buyer A");
        TripRetrieveResponse trip = TripRetrieveResponse.builder()
                .tripId(12)
                .tripNumber("TR-0012")
                .sellingParties(List.of(
                        SellingPartydto.builder().id(10).name("Buyer A").order(List.of(proposed)).build()
                ))
                .buyingParties(List.of())
                .build();
        when(tripDeliveryDetailsService.retrieve(12)).thenReturn(Optional.of(
                TripDeliveryDetailsResponse.builder()
                        .trip(trip)
                        .deliveries(List.of())
                        .supplierPickups(List.of())
                        .build()
        ));
        when(orderRepository.findAllById(anyIterable())).thenReturn(List.of(proposed));
        when(orderRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        service.updateRates(12, new TripRateUpdateRequest(List.of(
                new TripRateUpdateItem("SELLING", 10, 1, new BigDecimal("-25.00"))
        )));

        assertEquals(new BigDecimal("-25.00"), proposed.getRate());
        assertEquals(new BigDecimal("-2500.00"), proposed.getTotal());
    }

    @Test
    void rejectsNonAdminUser() {
        UserAccount driver = new UserAccount();
        driver.setId(2);
        driver.setTenantId(1L);
        driver.setUsername("driver1");
        driver.setRole(AppRole.EMPLOYEE);
        when(userAccounts.findByUsername("driver1")).thenReturn(Optional.of(driver));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("driver1", "pw", List.of()));

        ResponseStatusException error = assertThrows(ResponseStatusException.class, () -> service.getRates(12));
        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
    }

    private static Order order(int id, int orderTypeId, String weight, String rate) {
        Order o = new Order();
        o.setId(id);
        o.setTenantId(1L);
        o.setTripId(12);
        o.setOrderTypeId(orderTypeId);
        o.setQty(50);
        o.setWeight(new BigDecimal(weight));
        o.setRate(rate == null ? null : new BigDecimal(rate));
        o.setTotal(rate == null ? BigDecimal.ZERO : new BigDecimal(weight).multiply(new BigDecimal(rate)));
        o.setIsActive(true);
        o.setIsDeleted(false);
        return o;
    }
}
