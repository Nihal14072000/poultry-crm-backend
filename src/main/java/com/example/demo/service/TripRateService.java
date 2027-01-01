package com.example.demo.service;

import com.example.demo.dto.BuyingPartydto;
import com.example.demo.dto.DeliveryRetrieveResponse;
import com.example.demo.dto.SellingPartydto;
import com.example.demo.dto.SupplierPickupRetrieveResponse;
import com.example.demo.dto.TripDeliveryDetailsResponse;
import com.example.demo.dto.TripRetrieveResponse;
import com.example.demo.dto.VendorDeliveryRetrieveResponse;
import com.example.demo.entity.ActiveRecord;
import com.example.demo.entity.AppRole;
import com.example.demo.entity.Employee;
import com.example.demo.entity.Order;
import com.example.demo.entity.Role;
import com.example.demo.entity.UserAccount;
import com.example.demo.report.TradeRegisterPdfRenderer;
import com.example.demo.repository.EmployeeRepository;
import com.example.demo.repository.OrderRepository;
import com.example.demo.repository.OrderTypeRepository;
import com.example.demo.repository.UserAccountRepository;
import com.example.demo.security.TenantContext;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Reads and bulk-updates proposed and actual order rates per trip for Organization Admins.
 */
@Service
public class TripRateService {
    public static final String ROLE_SELLING = "SELLING";
    public static final String ROLE_BUYING = "BUYING";

    public record TripRateItemDto(
            String partyRole,
            Integer partyId,
            String partyName,
            Integer orderTypeId,
            String orderTypeName,
            BigDecimal rate,
            boolean hasActualOrder,
            boolean hasProposedOrder
    ) {}

    public record TripRatesResponse(
            Integer tripId,
            String tripNumber,
            LocalDate date,
            String route,
            String status,
            List<TripRateItemDto> items
    ) {}

    public record TripRateUpdateItem(
            String partyRole,
            Integer partyId,
            Integer orderTypeId,
            BigDecimal rate
    ) {}

    public record TripRateUpdateRequest(List<TripRateUpdateItem> items) {}

    private record PartyOrdersBucket(
            Integer partyId,
            String partyName,
            List<Order> proposedOrders,
            List<Order> actualOrders
    ) {}

    private record RateKey(String partyRole, Integer partyId, Integer orderTypeId) {}

    private final TripDeliveryDetailsService tripDeliveryDetailsService;
    private final OrderRepository orderRepository;
    private final OrderTypeRepository orderTypeRepository;
    private final TenantConfService tenantConfService;
    private final UserAccountRepository userAccounts;
    private final EmployeeRepository employees;
    private final RoleService roleService;

    public TripRateService(
            TripDeliveryDetailsService tripDeliveryDetailsService,
            OrderRepository orderRepository,
            OrderTypeRepository orderTypeRepository,
            TenantConfService tenantConfService,
            UserAccountRepository userAccounts,
            EmployeeRepository employees,
            RoleService roleService
    ) {
        this.tripDeliveryDetailsService = tripDeliveryDetailsService;
        this.orderRepository = orderRepository;
        this.orderTypeRepository = orderTypeRepository;
        this.tenantConfService = tenantConfService;
        this.userAccounts = userAccounts;
        this.employees = employees;
        this.roleService = roleService;
    }

    @Transactional(readOnly = true)
    public TripRatesResponse getRates(Integer tripId) {
        requireFeatureAndAdmin();
        TripDeliveryDetailsResponse details = loadTripDetails(tripId);
        Map<Integer, String> orderTypeNames = loadOrderTypeNames();
        return buildResponse(details, orderTypeNames);
    }

    @Transactional
    public TripRatesResponse updateRates(Integer tripId, TripRateUpdateRequest request) {
        long tenantId = requireFeatureAndAdmin();
        if (request == null || request.items() == null || request.items().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At least one rate update item is required.");
        }
        TripDeliveryDetailsResponse details = loadTripDetails(tripId);
        Map<Integer, String> orderTypeNames = loadOrderTypeNames();

        Map<RateKey, BigDecimal> requestedRates = new LinkedHashMap<>();
        for (TripRateUpdateItem item : request.items()) {
            if (item == null || item.partyId() == null || item.orderTypeId() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Party ID and order type ID are required.");
            }
            if (item.rate() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Rate is required.");
            }
            String role = normalizePartyRole(item.partyRole());
            BigDecimal normalizedRate = item.rate().setScale(2, RoundingMode.HALF_UP);
            requestedRates.put(new RateKey(role, item.partyId(), item.orderTypeId()), normalizedRate);
        }

        Map<RateKey, List<Integer>> orderIdsByKey = indexOrderIdsByKey(details);
        Map<Integer, BigDecimal> rateByOrderId = new LinkedHashMap<>();
        for (Map.Entry<RateKey, BigDecimal> entry : requestedRates.entrySet()) {
            List<Integer> orderIds = orderIdsByKey.getOrDefault(entry.getKey(), List.of());
            for (Integer orderId : orderIds) {
                rateByOrderId.put(orderId, entry.getValue());
            }
        }

        if (!rateByOrderId.isEmpty()) {
            List<Order> ordersToSave = new ArrayList<>();
            for (Order managed : orderRepository.findAllById(rateByOrderId.keySet())) {
                if (!Objects.equals(managed.getTenantId(), tenantId) || Boolean.TRUE.equals(managed.getIsDeleted())) {
                    continue;
                }
                BigDecimal newRate = rateByOrderId.get(managed.getId());
                if (newRate == null) continue;
                managed.setRate(newRate);
                managed.setTotal(computeOrderTotal(managed, newRate, orderTypeNames.get(managed.getOrderTypeId())));
                AuditSupport.markUpdated(managed, managed);
                ordersToSave.add(managed);
            }
            if (!ordersToSave.isEmpty()) {
                orderRepository.saveAll(ordersToSave);
            }
        }

        TripDeliveryDetailsResponse refreshed = loadTripDetails(tripId);
        return buildResponse(refreshed, orderTypeNames);
    }

    private TripDeliveryDetailsResponse loadTripDetails(Integer tripId) {
        if (tripId == null || tripId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Trip ID must be a positive integer.");
        }
        return tripDeliveryDetailsService.retrieve(tripId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found."));
    }

    private TripRatesResponse buildResponse(
            TripDeliveryDetailsResponse details,
            Map<Integer, String> orderTypeNames
    ) {
        TripRetrieveResponse trip = details.getTrip();
        List<TripRateItemDto> items = new ArrayList<>();
        collectPartyGroupRows(items, ROLE_SELLING, buildSellingBuckets(details), orderTypeNames);
        collectPartyGroupRows(items, ROLE_BUYING, buildBuyingBuckets(details), orderTypeNames);
        return new TripRatesResponse(
                trip.getTripId(),
                trip.getTripNumber(),
                trip.getDate(),
                trip.getRoute(),
                trip.getStatus(),
                items
        );
    }

    private Map<RateKey, List<Integer>> indexOrderIdsByKey(TripDeliveryDetailsResponse details) {
        Map<RateKey, List<Integer>> indexed = new HashMap<>();
        indexBucketOrders(indexed, ROLE_SELLING, buildSellingBuckets(details));
        indexBucketOrders(indexed, ROLE_BUYING, buildBuyingBuckets(details));
        return indexed;
    }

    private void indexBucketOrders(
            Map<RateKey, List<Integer>> indexed,
            String partyRole,
            List<PartyOrdersBucket> buckets
    ) {
        for (PartyOrdersBucket bucket : buckets) {
            for (Order order : bucket.proposedOrders()) {
                addIndexedOrder(indexed, partyRole, bucket.partyId(), order);
            }
            for (Order order : bucket.actualOrders()) {
                addIndexedOrder(indexed, partyRole, bucket.partyId(), order);
            }
        }
    }

    private void addIndexedOrder(
            Map<RateKey, List<Integer>> indexed,
            String partyRole,
            Integer partyId,
            Order order
    ) {
        if (order == null || order.getId() == null || order.getOrderTypeId() == null
                || !ActiveRecord.isActiveRecord(order)) {
            return;
        }
        RateKey key = new RateKey(partyRole, partyId, order.getOrderTypeId());
        indexed.computeIfAbsent(key, ignored -> new ArrayList<>()).add(order.getId());
    }

    private void collectPartyGroupRows(
            List<TripRateItemDto> target,
            String partyRole,
            List<PartyOrdersBucket> buckets,
            Map<Integer, String> orderTypeNames
    ) {
        for (PartyOrdersBucket bucket : buckets) {
            Set<Integer> orderTypeIds = new LinkedHashSet<>();
            for (Order order : bucket.proposedOrders()) {
                if (isUsableOrder(order)) orderTypeIds.add(order.getOrderTypeId());
            }
            for (Order order : bucket.actualOrders()) {
                if (isUsableOrder(order)) orderTypeIds.add(order.getOrderTypeId());
            }
            for (Integer orderTypeId : orderTypeIds) {
                List<Order> matchingProposed = bucket.proposedOrders().stream()
                        .filter(o -> isUsableOrder(o) && Objects.equals(o.getOrderTypeId(), orderTypeId))
                        .toList();
                List<Order> matchingActuals = bucket.actualOrders().stream()
                        .filter(o -> isUsableOrder(o) && Objects.equals(o.getOrderTypeId(), orderTypeId))
                        .toList();
                BigDecimal displayRate = matchingActuals.stream()
                        .map(Order::getRate)
                        .filter(Objects::nonNull)
                        .findFirst()
                        .or(() -> matchingProposed.stream()
                                .map(Order::getRate)
                                .filter(Objects::nonNull)
                                .findFirst())
                        .orElse(BigDecimal.ZERO);
                String orderTypeName = orderTypeNames.getOrDefault(orderTypeId, "Item #" + orderTypeId);
                target.add(new TripRateItemDto(
                        partyRole,
                        bucket.partyId(),
                        bucket.partyName(),
                        orderTypeId,
                        orderTypeName,
                        displayRate.setScale(2, RoundingMode.HALF_UP),
                        !matchingActuals.isEmpty(),
                        !matchingProposed.isEmpty()
                ));
            }
        }
    }

    private List<PartyOrdersBucket> buildSellingBuckets(TripDeliveryDetailsResponse details) {
        Map<Integer, PartyOrdersBucket> buckets = new LinkedHashMap<>();
        TripRetrieveResponse trip = details.getTrip();
        if (trip.getSellingParties() != null) {
            for (SellingPartydto party : trip.getSellingParties()) {
                if (party == null || party.getId() == null || Boolean.TRUE.equals(party.getIsDeleted())) continue;
                buckets.put(party.getId(), new PartyOrdersBucket(
                        party.getId(),
                        party.getName(),
                        new ArrayList<>(safeList(party.getOrder())),
                        new ArrayList<>()
                ));
            }
        }
        for (DeliveryRetrieveResponse delivery : safeList(details.getDeliveries())) {
            if (delivery == null || !isRecordActive(delivery.getIsActive(), delivery.getIsDeleted())) continue;
            for (VendorDeliveryRetrieveResponse vd : safeList(delivery.getVendorDeliveries())) {
                if (vd == null || !isRecordActive(vd.getIsActive(), vd.getIsDeleted()) || vd.getSellingParty() == null
                        || vd.getSellingParty().getId() == null) {
                    continue;
                }
                Integer partyId = vd.getSellingParty().getId();
                PartyOrdersBucket bucket = buckets.computeIfAbsent(partyId, id -> new PartyOrdersBucket(
                        id, vd.getSellingParty().getName(), new ArrayList<>(), new ArrayList<>()
                ));
                bucket.actualOrders().addAll(safeList(vd.getActualOrders()));
            }
        }
        return new ArrayList<>(buckets.values());
    }

    private List<PartyOrdersBucket> buildBuyingBuckets(TripDeliveryDetailsResponse details) {
        Map<Integer, PartyOrdersBucket> buckets = new LinkedHashMap<>();
        TripRetrieveResponse trip = details.getTrip();
        if (trip.getBuyingParties() != null) {
            for (BuyingPartydto party : trip.getBuyingParties()) {
                if (party == null || party.getId() == null || Boolean.TRUE.equals(party.getIsDeleted())) continue;
                buckets.put(party.getId(), new PartyOrdersBucket(
                        party.getId(),
                        party.getName(),
                        new ArrayList<>(safeList(party.getOrder())),
                        new ArrayList<>()
                ));
            }
        }
        for (SupplierPickupRetrieveResponse pickup : safeList(details.getSupplierPickups())) {
            if (pickup == null || !isRecordActive(pickup.getIsActive(), pickup.getIsDeleted()) || pickup.getBuyingParty() == null
                    || pickup.getBuyingParty().getId() == null) {
                continue;
            }
            Integer partyId = pickup.getBuyingParty().getId();
            PartyOrdersBucket bucket = buckets.computeIfAbsent(partyId, id -> new PartyOrdersBucket(
                    id, pickup.getBuyingParty().getName(), new ArrayList<>(), new ArrayList<>()
            ));
            bucket.actualOrders().addAll(safeList(pickup.getActualOrders()));
        }
        return new ArrayList<>(buckets.values());
    }

    private Map<Integer, String> loadOrderTypeNames() {
        Map<Integer, String> names = new HashMap<>();
        orderTypeRepository.findAll().forEach(ot -> names.put(ot.getId(), ot.getName()));
        return names;
    }

    private static boolean isRecordActive(Boolean isActive, Boolean isDeleted) {
        return !Boolean.FALSE.equals(isActive) && !Boolean.TRUE.equals(isDeleted);
    }

    private static boolean isUsableOrder(Order order) {
        return order != null && order.getOrderTypeId() != null && ActiveRecord.isActiveRecord(order);
    }

    private static String normalizePartyRole(String raw) {
        if (raw == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Party role is required.");
        }
        String trimmed = raw.trim().toUpperCase(Locale.ROOT);
        if (ROLE_SELLING.equals(trimmed) || ROLE_BUYING.equals(trimmed)) {
            return trimmed;
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid party role: " + raw);
    }

    private static BigDecimal computeOrderTotal(Order order, BigDecimal rate, String orderTypeName) {
        BigDecimal weight = order.getWeight() == null ? BigDecimal.ZERO : order.getWeight();
        if (weight.compareTo(BigDecimal.ZERO) > 0) {
            return weight.multiply(rate).setScale(2, RoundingMode.HALF_UP);
        }
        if (!TradeRegisterPdfRenderer.isBroiler(orderTypeName)
                && order.getQty() != null && order.getQty() > 0) {
            return BigDecimal.valueOf(order.getQty()).multiply(rate).setScale(2, RoundingMode.HALF_UP);
        }
        return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    }

    private static <T> List<T> safeList(List<T> list) {
        return list == null ? List.of() : list;
    }

    private long requireFeatureAndAdmin() {
        long tenantId = TenantContext.requireTenantId();
        tenantConfService.requireFeatureEnabled(TenantConfService.LOGISTICS_TRIPS_ENABLED);
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required.");
        }
        UserAccount account = userAccounts.findByUsername(auth.getName()).orElse(null);
        if (account != null && Objects.equals(
                account.getTenantId() == null ? TenantContext.DEFAULT_TENANT_ID : account.getTenantId(),
                tenantId)) {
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
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only Organization Admin can update trip rates.");
    }
}
