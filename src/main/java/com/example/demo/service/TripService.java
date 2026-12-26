package com.example.demo.service;

import com.example.demo.entity.Trip;
import com.example.demo.entity.TripSequence;
import com.example.demo.entity.BuyingParty;
import com.example.demo.entity.Employee;
import com.example.demo.entity.Order;
import com.example.demo.entity.SellingParty;
import com.example.demo.entity.TripPartyRelation;
import com.example.demo.entity.Payment;
import com.example.demo.entity.Expenses;
import com.example.demo.dto.BuyingPartydto;
import com.example.demo.dto.SellingPartydto;
import com.example.demo.dto.TripRetrieveResponse;
import com.example.demo.dto.TripVehicleDriversResponse;
import com.example.demo.repository.TripRepository;
import com.example.demo.repository.TripSequenceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class TripService extends CrudService<Trip> {
    private static final String BUYING_PARTY_TYPE = "B";
    private static final String SELLING_PARTY_TYPE = "S";
    private static final String TRIP_TYPE_STANDARD = "STANDARD";
    private static final String TRIP_TYPE_OPEN = "OPEN";

    private final TripRepository tripRepository;
    private final TripSequenceRepository tripSequenceRepository;
    private final VehicleService vehicleService;
    private final DriverService driverService;
    private final SupervisorService supervisorService;
    private final EmployeeService employeeService;
    private final BuyingPartyService buyingPartyService;
    private final SellingPartyService sellingPartyService;
    private final TripPartyRelationService tripPartyRelationService;
    private final PartyOrderRelationService partyOrderRelationService;
    private final PaymentService paymentService;
    private final ExpensesService expensesService;
    private final TenantConfService tenantConfService;
    private final OpenTripSyncService openTripSyncService;
    private final com.example.demo.repository.RouteRepository routeRepository;

    public TripService(
            TripRepository repository,
            TripSequenceRepository tripSequenceRepository,
            VehicleService vehicleService,
            DriverService driverService,
            SupervisorService supervisorService,
            EmployeeService employeeService,
            BuyingPartyService buyingPartyService,
            SellingPartyService sellingPartyService,
            TripPartyRelationService tripPartyRelationService,
            PartyOrderRelationService partyOrderRelationService,
            PaymentService paymentService,
            ExpensesService expensesService,
            TenantConfService tenantConfService,
            OpenTripSyncService openTripSyncService
    ) {
        this(repository, tripSequenceRepository, vehicleService, driverService, supervisorService,
                employeeService, buyingPartyService, sellingPartyService, tripPartyRelationService,
                partyOrderRelationService, paymentService, expensesService, tenantConfService,
                openTripSyncService, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public TripService(
            TripRepository repository,
            TripSequenceRepository tripSequenceRepository,
            VehicleService vehicleService,
            DriverService driverService,
            SupervisorService supervisorService,
            EmployeeService employeeService,
            BuyingPartyService buyingPartyService,
            SellingPartyService sellingPartyService,
            TripPartyRelationService tripPartyRelationService,
            PartyOrderRelationService partyOrderRelationService,
            PaymentService paymentService,
            ExpensesService expensesService,
            TenantConfService tenantConfService,
            OpenTripSyncService openTripSyncService,
            com.example.demo.repository.RouteRepository routeRepository
    ) {
        super(repository, Trip::setTripId);
        this.tripRepository = repository;
        this.tripSequenceRepository = tripSequenceRepository;
        this.vehicleService = vehicleService;
        this.driverService = driverService;
        this.supervisorService = supervisorService;
        this.employeeService = employeeService;
        this.buyingPartyService = buyingPartyService;
        this.sellingPartyService = sellingPartyService;
        this.tripPartyRelationService = tripPartyRelationService;
        this.partyOrderRelationService = partyOrderRelationService;
        this.paymentService = paymentService;
        this.expensesService = expensesService;
        this.tenantConfService = tenantConfService;
        this.openTripSyncService = openTripSyncService;
        this.routeRepository = routeRepository;
    }

    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<Trip> findPage(
            int page, int size, Integer driverId, Integer supervisorId) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        var pageable = org.springframework.data.domain.PageRequest.of(
                safePage,
                safeSize,
                org.springframework.data.domain.Sort.by(
                        org.springframework.data.domain.Sort.Order.desc("createDate").nullsLast(),
                        org.springframework.data.domain.Sort.Order.desc("tripId")));
        return tripRepository.findPage(
                com.example.demo.security.TenantContext.requireTenantId(),
                driverId,
                supervisorId,
                pageable);
    }

    @Transactional(readOnly = true)
    public Optional<TripRetrieveResponse> retrieve(Integer tripId) {
        return findById(tripId)
                .map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public Optional<List<Employee>> findDriversAssignedToVehicleForTrip(Integer tripId) {
        return findById(tripId)
                .map(trip -> trip.getVehicleId() == null
                        ? List.of()
                        : driverService.findAssignedToVehicle(trip.getVehicleId()));
    }

    @Transactional(readOnly = true)
    public List<TripVehicleDriversResponse> findVehicleDriversForAllTrips() {
        return findAll().stream()
                .map(trip -> TripVehicleDriversResponse.builder()
                        .tripId(trip.getTripId())
                        .vehicle(vehicleService.findById(trip.getVehicleId()).orElse(null))
                        .driver(driverService.findById(trip.getDriverId()).orElse(null))
                        .build())
                .toList();
    }

    @Transactional
    public TripRetrieveResponse createTrip(TripRetrieveResponse request) {
        long tenantId = com.example.demo.security.TenantContext.requireTenantId();
        String tripType = normalizeTripType(request.getTripType());
        if (TRIP_TYPE_OPEN.equals(tripType)) {
            tenantConfService.requireFeatureEnabled(TenantConfService.OPEN_TRIPS_ENABLED);
        }
        Trip trip = toTrip(request);
        resolveRoute(trip, request, tenantId);
        trip.setTripType(tripType);
        if (TRIP_TYPE_OPEN.equals(tripType)) {
            trip.setStatus("Completed");
        }
        trip.setTenantId(tenantId);
        if (trip.getTripNumber() == null || trip.getTripNumber().isBlank()) {
            trip.setTripNumber(nextTripNumber(tenantId));
        }
        AuditSupport.markCreated(trip);
        trip = tripRepository.save(trip);
        saveParties(trip.getTripId(), request, false);
        if (TRIP_TYPE_OPEN.equals(tripType)) {
            openTripSyncService.syncFromPlannedTrip(trip.getTripId(), request, tenantId);
        }
        saveFinanceDetails(trip.getTripId(), request);
        return toResponse(trip);
    }

    @Override
    @Transactional
    public Trip create(Trip entity) {
        long tenantId = com.example.demo.security.TenantContext.requireTenantId();
        if (entity.getTripNumber() == null || entity.getTripNumber().isBlank()) {
            entity.setTripNumber(nextTripNumber(tenantId));
        }
        return super.create(entity);
    }

    private String nextTripNumber(long tenantId) {
        TripSequence sequence = tripSequenceRepository.findByTenantIdForUpdate(tenantId)
                .orElseGet(() -> {
                    TripSequence created = new TripSequence();
                    created.setTenantId(tenantId);
                    created.setStartValue(1L);
                    created.setCurrentValue((long) tripRepository.findMaxTripNumberSequence(tenantId));
                    return created;
                });
        long start = sequence.getStartValue() == null ? 1L : sequence.getStartValue();
        long current = sequence.getCurrentValue() == null ? 0L : sequence.getCurrentValue();
        long nextValue = Math.max(start, current + 1L);
        sequence.setCurrentValue(nextValue);
        tripSequenceRepository.save(sequence);
        return String.format("TR-%04d", nextValue);
    }

    @Transactional
    public Optional<TripRetrieveResponse> updateTrip(Integer tripId, TripRetrieveResponse request) {
        long tenantId = com.example.demo.security.TenantContext.requireTenantId();
        Trip existingTrip = tripRepository.findById(tripId)
                .filter(t -> java.util.Objects.equals(t.getTenantId(), tenantId))
                .orElse(null);
        if (existingTrip == null) {
            return Optional.empty();
        }

        String requestedType = request.getTripType() == null || request.getTripType().isBlank()
                ? normalizeTripType(existingTrip.getTripType())
                : normalizeTripType(request.getTripType());
        boolean isOpenTrip = TRIP_TYPE_OPEN.equals(requestedType);
        boolean isPartyEdit = request.getBuyingParties() != null || request.getSellingParties() != null;
        if (isOpenTrip) {
            tenantConfService.requireFeatureEnabled(TenantConfService.OPEN_TRIPS_ENABLED);
        }

        Trip changes = toTrip(request);
        resolveRoute(changes, request, tenantId);
        // Apply the request to the managed entity so legacy columns and audit
        // metadata not represented by this API are not nulled during an update.
        existingTrip.setTripType(requestedType);
        existingTrip.setVehicleId(changes.getVehicleId());
        existingTrip.setDriverId(changes.getDriverId());
        existingTrip.setSupervisorId(changes.getSupervisorId());
        existingTrip.setLabourId(changes.getLabourId());
        existingTrip.setRouteId(changes.getRouteId());
        existingTrip.setRoute(changes.getRoute());
        existingTrip.setDate(changes.getDate());
        existingTrip.setPickupId(changes.getPickupId());
        existingTrip.setDropId(changes.getDropId());
        existingTrip.setStatus(isOpenTrip && isPartyEdit ? "Completed" : changes.getStatus());
        if (changes.getTripNumber() != null && !changes.getTripNumber().isBlank()) {
            existingTrip.setTripNumber(changes.getTripNumber().trim());
        } else if (existingTrip.getTripNumber() == null || existingTrip.getTripNumber().isBlank()) {
            existingTrip.setTripNumber(nextTripNumber(tenantId));
        }
        AuditSupport.markUpdated(existingTrip, existingTrip);
        Trip savedTrip = tripRepository.save(existingTrip);
        saveParties(tripId, request, true);
        if (isOpenTrip && isPartyEdit) {
            openTripSyncService.syncFromPlannedTrip(tripId, request, tenantId);
        }
        return Optional.of(toResponse(savedTrip));
    }

    @Override
    @Transactional
    public boolean delete(Integer id) {
        long tenantId = com.example.demo.security.TenantContext.requireTenantId();
        if (tripRepository.findById(id).filter(t -> java.util.Objects.equals(t.getTenantId(), tenantId)).isEmpty()) {
            return false;
        }
        partyOrderRelationService.deleteOrdersByTripId(id);
        paymentService.deleteByTripId(id);
        expensesService.deleteByTripId(id);
        tripRepository.deleteById(id);
        return true;
    }

    private Trip toTrip(TripRetrieveResponse request) {
        Trip trip = new Trip();
        trip.setTripNumber(request.getTripNumber());
        if (request.getVehicle() != null) {
            trip.setVehicleId(request.getVehicle().getId());
        }
        if (request.getDriver() != null) {
            trip.setDriverId(request.getDriver().getId());
        }
        if (request.getSupervisor() != null) {
            trip.setSupervisorId(request.getSupervisor().getId());
        }
        if (request.getLabour() != null) {
            trip.setLabourId(request.getLabour().getId());
        }
        trip.setRouteId(request.getRouteId());
        trip.setRoute(request.getRoute());
        trip.setDate(request.getDate());
        trip.setPickupId(request.getPickupId());
        trip.setDropId(request.getDropId());
        trip.setStatus(request.getStatus());
        trip.setTripType(normalizeTripType(request.getTripType()));
        return trip;
    }

    private String normalizeTripType(String value) {
        return value != null && TRIP_TYPE_OPEN.equalsIgnoreCase(value.trim())
                ? TRIP_TYPE_OPEN
                : TRIP_TYPE_STANDARD;
    }

    private void saveParties(Integer tripId, TripRetrieveResponse request, boolean replaceExistingOrders) {
        List<Integer> buyingPartyIds = request.getBuyingParties() == null ? null
                : request.getBuyingParties().stream()
                        .map(partyRequest -> {
                            BuyingParty party = saveBuyingParty(partyRequest);
                            partyRequest.setId(party.getId());
                            savePartyOrders(
                                    tripId, party.getId(), partyRequest.getOrder(),
                                    BUYING_PARTY_TYPE, replaceExistingOrders);
                            return party.getId();
                        })
                        .toList();
        List<Integer> sellingPartyIds = request.getSellingParties() == null ? null
                : request.getSellingParties().stream()
                        .map(partyRequest -> {
                            SellingParty party = saveSellingParty(partyRequest);
                            partyRequest.setId(party.getId());
                            savePartyOrders(
                                    tripId, party.getId(), partyRequest.getOrder(),
                                    SELLING_PARTY_TYPE, replaceExistingOrders);
                            return party.getId();
                        })
                        .toList();
        tripPartyRelationService.replaceParties(tripId, buyingPartyIds, sellingPartyIds);
    }

    private void savePartyOrders(
            Integer tripId,
            Integer partyId,
            List<Order> orders,
            String partyType,
            boolean replaceExistingOrders
    ) {
        if (replaceExistingOrders) {
            partyOrderRelationService.replaceOrders(partyId, orders, partyType, tripId);
        } else {
            partyOrderRelationService.addOrders(partyId, orders, partyType, tripId);
        }
    }

    private void saveFinanceDetails(Integer tripId, TripRetrieveResponse request) {
        for (Payment requested : request.getPayments() == null ? List.<Payment>of() : request.getPayments()) {
            Payment payment = new Payment();
            payment.setBuyingPartyId(requested.getBuyingPartyId());
            payment.setActualOrderId(requested.getActualOrderId());
            payment.setTripId(tripId);
            payment.setNote(requested.getNote());
            payment.setPaymentType(requested.getPaymentType());
            payment.setAmount(requested.getAmount());
            payment.setPaymentDate(requested.getPaymentDate());
            payment.setPaymentMethod(requested.getPaymentMethod());
            payment.setExternalReference(requested.getExternalReference());
            payment.setSellingPartyId(requested.getSellingPartyId());
            payment.setStatus(requested.getStatus());
            paymentService.create(payment);
        }
        for (Expenses requested : request.getExpenses() == null ? List.<Expenses>of() : request.getExpenses()) {
            if (requested.getAmount() == null || requested.getAmount().signum() <= 0 || requested.getExpenseDate() == null) {
                throw new IllegalArgumentException("Each expense needs a positive amount and date");
            }
            Expenses expense = new Expenses();
            expense.setTripId(tripId);
            expense.setAmount(requested.getAmount());
            expense.setExpenseDate(requested.getExpenseDate());
            expense.setCategory(requested.getCategory());
            expense.setSellingPartyId(requested.getSellingPartyId());
            expense.setActualOrderId(requested.getActualOrderId());
            expense.setNote(requested.getNote());
            expensesService.create(expense);
        }
    }

    private BuyingParty saveBuyingParty(BuyingPartydto request) {
        if (request.getId() == null) {
            BuyingParty party = new BuyingParty();
            party.setName(request.getName());
            party.setContact(request.getContact());
            party.setLocation(request.getLocation());
            party.setOutstanding(request.getOutstanding());
            return buyingPartyService.create(party);
        }

        BuyingParty party = buyingPartyService.findById(request.getId())
                .orElseThrow(() -> new IllegalArgumentException(
                        "Buying party not found: " + request.getId()));
        if (request.getName() != null) party.setName(request.getName());
        if (request.getContact() != null) party.setContact(request.getContact());
        if (request.getLocation() != null) party.setLocation(request.getLocation());
        if (request.getOutstanding() != null) party.setOutstanding(request.getOutstanding());
        return buyingPartyService.update(request.getId(), party)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Buying party not found: " + request.getId()));
    }

    private SellingParty saveSellingParty(SellingPartydto request) {
        if (request.getId() == null) {
            SellingParty party = new SellingParty();
            party.setName(request.getName());
            party.setContact(request.getContact());
            party.setLocation(request.getLocation());
            party.setOutstanding(request.getOutstanding());
            return sellingPartyService.create(party);
        }

        SellingParty party = sellingPartyService.findById(request.getId())
                .orElseThrow(() -> new IllegalArgumentException(
                        "Selling party not found: " + request.getId()));
        if (request.getName() != null) party.setName(request.getName());
        if (request.getContact() != null) party.setContact(request.getContact());
        if (request.getLocation() != null) party.setLocation(request.getLocation());
        if (request.getOutstanding() != null) party.setOutstanding(request.getOutstanding());
        return sellingPartyService.update(request.getId(), party)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Selling party not found: " + request.getId()));
    }

    private TripRetrieveResponse toResponse(Trip trip) {
        List<TripPartyRelation> relations =
                tripPartyRelationService.findActiveByTripId(trip.getTripId());
        return TripRetrieveResponse.builder()
                .tripId(trip.getTripId())
                .tripNumber(trip.getTripNumber())
                .tripType(normalizeTripType(trip.getTripType()))
                .vehicle(trip.getVehicleId() == null ? null : vehicleService.findById(trip.getVehicleId()).orElse(null))
                .driver(trip.getDriverId() == null ? null : driverService.findById(trip.getDriverId()).orElse(null))
                .supervisor(trip.getSupervisorId() == null ? null : supervisorService.findById(trip.getSupervisorId()).orElse(null))
                .labour(trip.getLabourId() == null ? null : employeeService.findById(trip.getLabourId()).orElse(null))
                .buyingParties(relations.stream()
                        .filter(relation -> BUYING_PARTY_TYPE.equals(relation.getPartyType()))
                        .map(relation -> toBuyingPartyDto(trip.getTripId(), relation))
                        .toList())
                .sellingParties(relations.stream()
                        .filter(relation -> SELLING_PARTY_TYPE.equals(relation.getPartyType()))
                        .map(relation -> toSellingPartyDto(trip.getTripId(), relation))
                        .toList())
                .routeId(trip.getRouteId())
                .route(trip.getRoute())
                .date(trip.getDate())
                .pickupId(trip.getPickupId())
                .dropId(trip.getDropId())
                .status(trip.getStatus())
                .createDate(trip.getCreateDate())
                .updatedDate(trip.getUpdatedDate())
                .createdBy(trip.getCreatedBy())
                .updatedBy(trip.getUpdatedBy())
                .build();
    }

    private BuyingPartydto toBuyingPartyDto(Integer tripId, TripPartyRelation relation) {
        BuyingParty party = buyingPartyService.findById(relation.getPartyId()).get();
        return BuyingPartydto.builder()
                .id(party.getId())
                .name(party.getName())
                .contact(party.getContact())
                .location(party.getLocation())
                .outstanding(party.getOutstanding())
                .order(partyOrderRelationService.findActiveOrders(
                        tripId, party.getId(), BUYING_PARTY_TYPE))
                .isActive(party.getIsActive())
                .isDeleted(party.getIsDeleted())
                .createDate(party.getCreateDate())
                .updatedDate(party.getUpdatedDate())
                .createdBy(party.getCreatedBy())
                .updatedBy(party.getUpdatedBy())
                .build();
    }

    private SellingPartydto toSellingPartyDto(Integer tripId, TripPartyRelation relation) {
        SellingParty party = sellingPartyService.findById(relation.getPartyId())
                .orElseThrow(() -> new IllegalStateException(
                        "Selling party not found for trip-party relation " + relation.getRelationId()));
        return SellingPartydto.builder()
                .id(party.getId())
                .name(party.getName())
                .contact(party.getContact())
                .location(party.getLocation())
                .outstanding(party.getOutstanding())
                .order(partyOrderRelationService.findActiveOrders(
                        tripId, party.getId(), SELLING_PARTY_TYPE))
                .isActive(party.getIsActive())
                .isDeleted(party.getIsDeleted())
                .createDate(party.getCreateDate())
                .updatedDate(party.getUpdatedDate())
                .createdBy(party.getCreatedBy())
                .updatedBy(party.getUpdatedBy())
                .build();
    }

    private void resolveRoute(Trip trip, TripRetrieveResponse request, long tenantId) {
        Integer routeId = request.getRouteId();
        if (routeId == null) {
            trip.setRouteId(null);
            trip.setRoute(request.getRoute() == null ? null : request.getRoute().trim());
            return;
        }
        if (routeRepository == null) {
            trip.setRouteId(routeId);
            trip.setRoute(request.getRoute());
            return;
        }
        com.example.demo.entity.Route found = routeRepository.findById(routeId)
                .filter(r -> java.util.Objects.equals(r.getTenantId(), tenantId)
                        && !Boolean.TRUE.equals(r.getIsDeleted()))
                .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.BAD_REQUEST, "Selected route was not found."));
        trip.setRouteId(found.getId());
        trip.setRoute(found.getName());
    }
}
