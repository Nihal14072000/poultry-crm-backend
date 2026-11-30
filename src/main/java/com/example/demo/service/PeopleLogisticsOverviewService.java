package com.example.demo.service;

import com.example.demo.dto.PeopleLogisticsEmployeeResponse;
import com.example.demo.dto.PeopleLogisticsOverviewResponse;
import com.example.demo.dto.PeopleLogisticsPartyDueResponse;
import com.example.demo.dto.PeopleLogisticsTripResponse;
import com.example.demo.dto.RecentTripsPageResponse;
import com.example.demo.entity.Employee;
import com.example.demo.entity.Trip;
import com.example.demo.entity.Vehicle;
import com.example.demo.repository.BuyingPartyRepository;
import com.example.demo.repository.EmployeeRepository;
import com.example.demo.repository.OrderRepository;
import com.example.demo.repository.PaymentRepository;
import com.example.demo.repository.SellingPartyRepository;
import com.example.demo.repository.TripRepository;
import com.example.demo.repository.VehicleRepository;
import com.example.demo.security.TenantContext;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class PeopleLogisticsOverviewService {
    private static final String BUYING_PARTY_ORDER_TYPE = "SUPPLIER_PICKUP";
    private static final String SELLING_PARTY_ORDER_TYPE = "VENDOR_DELIVERY";
    private static final BigDecimal ZERO = BigDecimal.ZERO;

    private final EmployeeRepository employeeRepository;
    private final TripRepository tripRepository;
    private final VehicleRepository vehicleRepository;
    private final BuyingPartyRepository buyingPartyRepository;
    private final SellingPartyRepository sellingPartyRepository;
    private final OrderRepository orderRepository;
    private final PaymentRepository paymentRepository;
    private final Executor overviewExecutor;
    private final TransactionTemplate readOnlyTransaction;

    public PeopleLogisticsOverviewService(
            EmployeeRepository employeeRepository,
            TripRepository tripRepository,
            VehicleRepository vehicleRepository,
            BuyingPartyRepository buyingPartyRepository,
            SellingPartyRepository sellingPartyRepository,
            OrderRepository orderRepository,
            PaymentRepository paymentRepository,
            @Qualifier("peopleLogisticsOverviewExecutor") Executor overviewExecutor,
            PlatformTransactionManager transactionManager
    ) {
        this.employeeRepository = employeeRepository;
        this.tripRepository = tripRepository;
        this.vehicleRepository = vehicleRepository;
        this.buyingPartyRepository = buyingPartyRepository;
        this.sellingPartyRepository = sellingPartyRepository;
        this.orderRepository = orderRepository;
        this.paymentRepository = paymentRepository;
        this.overviewExecutor = overviewExecutor;

        this.readOnlyTransaction = new TransactionTemplate(transactionManager);
        this.readOnlyTransaction.setReadOnly(true);
        this.readOnlyTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public PeopleLogisticsOverviewResponse getOverview(
            boolean includeEmployees,
            boolean includeTrips,
            boolean includeSellingParties,
            boolean includeBuyingParties
    ) {
        long tenantId = TenantContext.requireTenantId();
        boolean needsEmployeeData = includeEmployees || includeTrips;

        CompletableFuture<EmployeeData> employeeFuture = needsEmployeeData
                ? asyncRead(() -> loadEmployeeData(tenantId, includeEmployees))
                : CompletableFuture.completedFuture(new EmployeeData(List.of(), Map.of()));

        CompletableFuture<List<TripSnapshot>> tripFuture = includeTrips
                ? asyncRead(() -> loadTrips(tenantId))
                : CompletableFuture.completedFuture(List.of());

        CompletableFuture<List<PeopleLogisticsPartyDueResponse>> sellingFuture = includeSellingParties
                ? asyncRead(() -> loadSellingPartyDues(tenantId))
                : CompletableFuture.completedFuture(List.of());

        CompletableFuture<List<PeopleLogisticsPartyDueResponse>> buyingFuture = includeBuyingParties
                ? asyncRead(() -> loadBuyingPartyDues(tenantId))
                : CompletableFuture.completedFuture(List.of());

        try {
            CompletableFuture.allOf(employeeFuture, tripFuture, sellingFuture, buyingFuture).join();

            EmployeeData employeeData = employeeFuture.join();
            List<PeopleLogisticsTripResponse> tripResponses = tripFuture.join().stream()
                    .map(trip -> new PeopleLogisticsTripResponse(
                            trip.id(),
                            trip.date(),
                            trip.vehicleId(),
                            trip.vehicleName(),
                            trip.driverId(),
                            employeeData.employeeNames().getOrDefault(trip.driverId(), ""),
                            trip.route(),
                            trip.status()
                    ))
                    .toList();

            return new PeopleLogisticsOverviewResponse(
                    employeeData.employees(),
                    tripResponses,
                    sellingFuture.join(),
                    buyingFuture.join()
            );
        } catch (CompletionException exception) {
            employeeFuture.cancel(true);
            tripFuture.cancel(true);
            sellingFuture.cancel(true);
            buyingFuture.cancel(true);
            throw exception;
        }
    }

    private <T> CompletableFuture<T> asyncRead(java.util.function.Supplier<T> query) {
        return CompletableFuture.supplyAsync(
                () -> readOnlyTransaction.execute(status -> query.get()),
                overviewExecutor
        );
    }

    private EmployeeData loadEmployeeData(long tenantId, boolean includeEmployees) {
        List<Employee> records = employeeRepository.findActiveByTenantId(tenantId);
        Map<Integer, String> names = records.stream()
                .collect(Collectors.toMap(
                        Employee::getId,
                        employee -> nullToEmpty(employee.getName()),
                        (left, right) -> left
                ));
        List<PeopleLogisticsEmployeeResponse> employees = includeEmployees
                ? records.stream()
                    .map(employee -> new PeopleLogisticsEmployeeResponse(
                            employee.getId(),
                            nullToEmpty(employee.getName()),
                            nullToEmpty(employee.getStatus())))
                    .toList()
                : List.of();
        return new EmployeeData(employees, names);
    }

    public RecentTripsPageResponse getRecentTrips(int page, int size) {
        if (page < 0) {
            throw new IllegalArgumentException("Page index must not be negative");
        }
        if (size < 1 || size > 50) {
            throw new IllegalArgumentException("Page size must be between 1 and 50");
        }

        long tenantId = TenantContext.requireTenantId();
        return readOnlyTransaction.execute(status -> {
            Page<Trip> tripPage = tripRepository.findRecentTripsByTenantId(
                    tenantId, PageRequest.of(page, size));
            Map<Integer, Vehicle> vehiclesById = vehicleRepository.findActiveByTenantId(tenantId).stream()
                    .collect(Collectors.toMap(Vehicle::getId, Function.identity(), (left, right) -> left));
            Map<Integer, String> employeeNames = employeeRepository.findActiveByTenantId(tenantId).stream()
                    .collect(Collectors.toMap(
                            Employee::getId,
                            employee -> nullToEmpty(employee.getName()),
                            (left, right) -> left
                    ));

            List<PeopleLogisticsTripResponse> trips = tripPage.getContent().stream()
                    .map(trip -> {
                        Vehicle vehicle = vehiclesById.get(trip.getVehicleId());
                        return new PeopleLogisticsTripResponse(
                                trip.getTripId(),
                                trip.getDate(),
                                trip.getVehicleId(),
                                vehicle == null ? "" : nullToEmpty(vehicle.getVehNumber()),
                                trip.getDriverId(),
                                employeeNames.getOrDefault(trip.getDriverId(), ""),
                                nullToEmpty(trip.getRoute()),
                                trip.getStatus() == null ? "Assigned" : trip.getStatus()
                        );
                    })
                    .toList();

            return new RecentTripsPageResponse(
                    trips,
                    tripPage.getNumber(),
                    tripPage.getSize(),
                    tripPage.getTotalElements(),
                    tripPage.getTotalPages(),
                    tripRepository.countActiveTripsByTenantId(tenantId)
            );
        });
    }

    private List<TripSnapshot> loadTrips(long tenantId) {
        Map<Integer, Vehicle> vehiclesById = vehicleRepository.findActiveByTenantId(tenantId).stream()
                .collect(Collectors.toMap(Vehicle::getId, Function.identity(), (left, right) -> left));

        return tripRepository.findAllByTenantIdOrderByDateDesc(tenantId).stream()
                .map(trip -> {
                    Vehicle vehicle = vehiclesById.get(trip.getVehicleId());
                    return new TripSnapshot(
                            trip.getTripId(),
                            trip.getDate(),
                            trip.getVehicleId(),
                            vehicle == null ? "" : nullToEmpty(vehicle.getVehNumber()),
                            trip.getDriverId(),
                            nullToEmpty(trip.getRoute()),
                            trip.getStatus() == null ? "Assigned" : trip.getStatus()
                    );
                })
                .toList();
    }

    private List<PeopleLogisticsPartyDueResponse> loadBuyingPartyDues(long tenantId) {
        Map<Integer, BigDecimal> orderTotals = groupedTotals(
                orderRepository.sumActiveOrderTotalsByPartyType(tenantId, BUYING_PARTY_ORDER_TYPE));
        Map<Integer, BigDecimal> paymentTotals = groupedTotals(
                paymentRepository.sumCompletedPaymentsByBuyingParty(tenantId));

        return buyingPartyRepository.findActiveByTenantId(tenantId).stream()
                .map(party -> toPartyDueResponse(
                        party.getId(), party.getName(), party.getContact(), party.getLocation(),
                        party.getOutstanding(), orderTotals, paymentTotals))
                .filter(party -> party.due().signum() > 0)
                .sorted((left, right) -> right.due().compareTo(left.due()))
                .toList();
    }

    private List<PeopleLogisticsPartyDueResponse> loadSellingPartyDues(long tenantId) {
        Map<Integer, BigDecimal> orderTotals = groupedTotals(
                orderRepository.sumActiveOrderTotalsByPartyType(tenantId, SELLING_PARTY_ORDER_TYPE));
        Map<Integer, BigDecimal> paymentTotals = groupedTotals(
                paymentRepository.sumCompletedPaymentsBySellingParty(tenantId));

        return sellingPartyRepository.findActiveByTenantId(tenantId).stream()
                .map(party -> toPartyDueResponse(
                        party.getId(), party.getName(), party.getContact(), party.getLocation(),
                        party.getOutstanding(), orderTotals, paymentTotals))
                .filter(party -> party.due().signum() > 0)
                .sorted((left, right) -> right.due().compareTo(left.due()))
                .toList();
    }

    private PeopleLogisticsPartyDueResponse toPartyDueResponse(
            Integer id,
            String name,
            String contact,
            String location,
            Integer outstanding,
            Map<Integer, BigDecimal> orderTotals,
            Map<Integer, BigDecimal> paymentTotals
    ) {
        BigDecimal orderTotal = orderTotals.getOrDefault(id, ZERO).setScale(0, RoundingMode.HALF_UP);
        BigDecimal paymentTotal = paymentTotals.getOrDefault(id, ZERO);
        BigDecimal due = BigDecimal.valueOf(outstanding == null ? 0 : outstanding)
                .add(orderTotal)
                .subtract(paymentTotal);
        return new PeopleLogisticsPartyDueResponse(
                id, nullToEmpty(name), nullToEmpty(contact), nullToEmpty(location), due);
    }

    private Map<Integer, BigDecimal> groupedTotals(List<Object[]> rows) {
        Map<Integer, BigDecimal> totals = new HashMap<>();
        for (Object[] row : rows) {
            if (row.length >= 2 && row[0] instanceof Number id) {
                BigDecimal total = row[1] instanceof BigDecimal value ? value
                        : row[1] instanceof Number number ? BigDecimal.valueOf(number.doubleValue()) : ZERO;
                totals.put(id.intValue(), total);
            }
        }
        return totals;
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private record EmployeeData(
            List<PeopleLogisticsEmployeeResponse> employees,
            Map<Integer, String> employeeNames
    ) {
    }

    private record TripSnapshot(
            Integer id,
            java.time.LocalDate date,
            Integer vehicleId,
            String vehicleName,
            Integer driverId,
            String route,
            String status
    ) {
    }
}
