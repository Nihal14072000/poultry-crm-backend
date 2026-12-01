package com.example.demo.service;

import com.example.demo.entity.BuyingParty;
import com.example.demo.entity.Employee;
import com.example.demo.entity.SellingParty;
import com.example.demo.entity.Trip;
import com.example.demo.repository.BuyingPartyRepository;
import com.example.demo.repository.EmployeeRepository;
import com.example.demo.repository.OrderRepository;
import com.example.demo.repository.PaymentRepository;
import com.example.demo.repository.SellingPartyRepository;
import com.example.demo.repository.TripRepository;
import com.example.demo.repository.VehicleRepository;
import com.example.demo.security.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PeopleLogisticsOverviewServiceTest {
    private static final int RECENT_TRIP_LIMIT = 5;

    @Mock private EmployeeRepository employeeRepository;
    @Mock private TripRepository tripRepository;
    @Mock private VehicleRepository vehicleRepository;
    @Mock private BuyingPartyRepository buyingPartyRepository;
    @Mock private SellingPartyRepository sellingPartyRepository;
    @Mock private OrderRepository orderRepository;
    @Mock private PaymentRepository paymentRepository;
    @Mock private PlatformTransactionManager transactionManager;

    private PeopleLogisticsOverviewService service;

    @BeforeEach
    void setUp() {
        TenantContext.setTenantId(1L);
        when(transactionManager.getTransaction(any(TransactionDefinition.class)))
                .thenReturn(mock(TransactionStatus.class));
        service = new PeopleLogisticsOverviewService(
                employeeRepository, tripRepository, vehicleRepository,
                buyingPartyRepository, sellingPartyRepository, orderRepository, paymentRepository,
                Runnable::run, transactionManager);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void aggregatesPartyDuesInBulkAndReturnsOverviewRecords() {
        Employee employee = new Employee();
        employee.setId(7);
        employee.setName("Ravi");
        employee.setStatus("ACTIVE");
        when(employeeRepository.findActiveByTenantId(1L)).thenReturn(List.of(employee));

        BuyingParty buyingParty = new BuyingParty();
        buyingParty.setId(10);
        buyingParty.setName("Supplier");
        buyingParty.setOutstanding(100);
        when(buyingPartyRepository.findActiveByTenantId(1L)).thenReturn(List.of(buyingParty));

        SellingParty sellingParty = new SellingParty();
        sellingParty.setId(20);
        sellingParty.setName("Vendor");
        sellingParty.setOutstanding(50);
        when(sellingPartyRepository.findActiveByTenantId(1L)).thenReturn(List.of(sellingParty));

        when(orderRepository.sumActiveOrderTotalsByPartyType(1L, "SUPPLIER_PICKUP"))
                .thenReturn(Collections.singletonList(new Object[]{10, new BigDecimal("250.60")}));
        when(orderRepository.sumActiveOrderTotalsByPartyType(1L, "VENDOR_DELIVERY"))
                .thenReturn(Collections.singletonList(new Object[]{20, new BigDecimal("500.00")}));
        when(paymentRepository.sumCompletedPaymentsByBuyingParty(1L))
                .thenReturn(Collections.singletonList(new Object[]{10, new BigDecimal("50.00")}));
        when(paymentRepository.sumCompletedPaymentsBySellingParty(1L))
                .thenReturn(Collections.singletonList(new Object[]{20, new BigDecimal("100.00")}));

        var response = service.getOverview(true, false, true, true);

        assertEquals(1, response.employees().size());
        assertEquals("Ravi", response.employees().getFirst().name());
        assertEquals(new BigDecimal("450.00"), response.sellingPartiesWithDues().getFirst().due());
        assertEquals(new BigDecimal("301.00"), response.buyingPartiesToClear().getFirst().due());

        verify(orderRepository).sumActiveOrderTotalsByPartyType(1L, "SUPPLIER_PICKUP");
        verify(orderRepository).sumActiveOrderTotalsByPartyType(1L, "VENDOR_DELIVERY");
        verify(paymentRepository).sumCompletedPaymentsByBuyingParty(1L);
        verify(paymentRepository).sumCompletedPaymentsBySellingParty(1L);
    }

    @Test
    void loadsOnlyFiveRecentTripsForOverview() {
        when(employeeRepository.findActiveByTenantId(1L)).thenReturn(List.of());
        when(vehicleRepository.findActiveByTenantId(1L)).thenReturn(List.of());
        List<Trip> recentTrips = java.util.stream.IntStream.range(0, RECENT_TRIP_LIMIT)
                .mapToObj(index -> {
                    Trip trip = new Trip();
                    trip.setTripId(index + 1);
                    return trip;
                })
                .toList();
        when(tripRepository.findAllByTenantIdOrderByDateDesc(
                org.mockito.ArgumentMatchers.eq(1L), any(Pageable.class)))
                .thenReturn(recentTrips);

        var response = service.getOverview(false, true, false, false);

        assertEquals(RECENT_TRIP_LIMIT, response.trips().size());
        verify(tripRepository).findAllByTenantIdOrderByDateDesc(
                org.mockito.ArgumentMatchers.eq(1L),
                argThat(pageable -> pageable.getPageNumber() == 0
                        && pageable.getPageSize() == RECENT_TRIP_LIMIT));
    }
}
