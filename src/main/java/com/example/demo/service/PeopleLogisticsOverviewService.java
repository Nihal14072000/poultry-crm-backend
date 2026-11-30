package com.example.demo.service;

import com.example.demo.dto.PeopleLogisticsEmployeeResponse;
import com.example.demo.dto.PeopleLogisticsOverviewResponse;
import com.example.demo.dto.PeopleLogisticsPartyDueResponse;
import com.example.demo.dto.PeopleLogisticsTripResponse;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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

    public PeopleLogisticsOverviewService(
            EmployeeRepository employeeRepository,
            TripRepository tripRepository,
            VehicleRepository vehicleRepository,
            BuyingPartyRepository buyingPartyRepository,
            SellingPartyRepository sellingPartyRepository,
            OrderRepository orderRepository,
            PaymentRepository paymentRepository
    ) {
        this.employeeRepository = employeeRepository;
        this.tripRepository = tripRepository;
        this.vehicleRepository = vehicleRepository;
        this.buyingPartyRepository = buyingPartyRepository;
        this.sellingPartyRepository = sellingPartyRepository;
        this.orderRepository = orderRepository;
        this.paymentRepository = paymentRepository;
    }

    @Transactional(readOnly = true)
    public PeopleLogisticsOverviewResponse getOverview(
            boolean includeEmployees,
            boolean includeTrips,
            boolean includeSellingParties,
            boolean includeBuyingParties
    ) {
        long tenantId = TenantContext.requireTenantId();

        List<Employee> employeeRecords = includeEmployees || includeTrips
                ? employeeRepository.findActiveByTenantId(tenantId)
                : List.of();
        List<PeopleLogisticsEmployeeResponse> employees = includeEmployees
                ? employeeRecords.stream()
                    .map(employee -> new PeopleLogisticsEmployeeResponse(
                            employee.getId(), nullToEmpty(employee.getName()), nullToEmpty(employee.getStatus())))
                    .toList()
                : List.of();

        List<PeopleLogisticsTripResponse> tripResponses = includeTrips
                ? loadTrips(tenantId, employeeRecords)
                : List.of();

        List<PeopleLogisticsPartyDueResponse> sellingDues = includeSellingParties
                ? loadSellingPartyDues(tenantId)
                : List.of();

        List<PeopleLogisticsPartyDueResponse> buyingDues = includeBuyingParties
                ? loadBuyingPartyDues(tenantId)
                : List.of();

        return new PeopleLogisticsOverviewResponse(employees, tripResponses, sellingDues, buyingDues);
    }

    private List<PeopleLogisticsTripResponse> loadTrips(long tenantId, List<Employee> employees) {
        Map<Integer, Employee> employeesById = employees.stream()
                .collect(Collectors.toMap(Employee::getId, Function.identity(), (left, right) -> left));
        Map<Integer, Vehicle> vehiclesById = vehicleRepository.findActiveByTenantId(tenantId).stream()
                .collect(Collectors.toMap(Vehicle::getId, Function.identity(), (left, right) -> left));

        return tripRepository.findAllByTenantIdOrderByDateDesc(tenantId).stream()
                .map(trip -> toTripResponse(trip, employeesById, vehiclesById))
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

    private PeopleLogisticsTripResponse toTripResponse(
            Trip trip,
            Map<Integer, Employee> employeesById,
            Map<Integer, Vehicle> vehiclesById
    ) {
        Employee driver = employeesById.get(trip.getDriverId());
        Vehicle vehicle = vehiclesById.get(trip.getVehicleId());
        return new PeopleLogisticsTripResponse(
                trip.getTripId(),
                trip.getDate(),
                trip.getVehicleId(),
                vehicle == null ? "" : nullToEmpty(vehicle.getVehNumber()),
                trip.getDriverId(),
                driver == null ? "" : nullToEmpty(driver.getName()),
                nullToEmpty(trip.getRoute()),
                trip.getStatus() == null ? "Assigned" : trip.getStatus()
        );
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
}
