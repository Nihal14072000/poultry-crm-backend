package com.example.demo.service;

import com.example.demo.dto.PaymentRetrieveResponse;
import com.example.demo.dto.BuyingPartydto;
import com.example.demo.dto.PaymentSumResponse;
import com.example.demo.dto.SellingPartydto;
import com.example.demo.dto.TripRetrieveResponse;
import com.example.demo.entity.BuyingParty;
import com.example.demo.entity.ActiveRecord;
import com.example.demo.entity.CreatedRecord;
import com.example.demo.entity.Employee;
import com.example.demo.entity.FinancePaymentAllocation;
import com.example.demo.entity.Order;
import com.example.demo.entity.Payment;
import com.example.demo.entity.PartyOrderRelation;
import com.example.demo.entity.TripPartyRelation;
import com.example.demo.entity.SellingParty;
import com.example.demo.entity.Trip;
import com.example.demo.repository.BuyingPartyRepository;
import com.example.demo.repository.EmployeeRepository;
import com.example.demo.repository.FinancePaymentAllocationRepository;
import com.example.demo.repository.OrderRepository;
import com.example.demo.repository.PaymentRepository;
import com.example.demo.repository.PartyOrderRelationRepository;
import com.example.demo.repository.SellingPartyRepository;
import com.example.demo.repository.TripRepository;
import com.example.demo.repository.VehicleRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;

import java.util.List;
import java.util.Optional;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.math.BigDecimal;
import java.time.LocalDate;

@Slf4j
@Service
public class PaymentService extends CrudService<Payment> {
    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);
    private final PaymentRepository repository;
    private final PartyOrderRelationRepository partyOrderRelationRepository;
    private final BuyingPartyRepository buyingPartyRepository;
    private final OrderRepository orderRepository;
    private final TripRepository tripRepository;
    private final SellingPartyRepository sellingPartyRepository;
    private final FinancePaymentAllocationRepository allocationRepository;
    private final VehicleRepository vehicleRepository;
    private final EmployeeRepository employeeRepository;
    private final TripPartyRelationService tripPartyRelationService;
    private final PartyOrderRelationService partyOrderRelationService;
    private final JdbcClient jdbc;

    public PaymentService(
            PaymentRepository repository,
            PartyOrderRelationRepository partyOrderRelationRepository,
            BuyingPartyRepository buyingPartyRepository,
            OrderRepository orderRepository,
            TripRepository tripRepository,
            SellingPartyRepository sellingPartyRepository,
            FinancePaymentAllocationRepository allocationRepository,
            VehicleRepository vehicleRepository,
            EmployeeRepository employeeRepository,
            TripPartyRelationService tripPartyRelationService,
            PartyOrderRelationService partyOrderRelationService
    ) {
        this(repository, partyOrderRelationRepository, buyingPartyRepository, orderRepository,
                tripRepository, sellingPartyRepository, allocationRepository, vehicleRepository,
                employeeRepository, tripPartyRelationService, partyOrderRelationService, null);
    }

    @Autowired
    public PaymentService(
            PaymentRepository repository,
            PartyOrderRelationRepository partyOrderRelationRepository,
            BuyingPartyRepository buyingPartyRepository,
            OrderRepository orderRepository,
            TripRepository tripRepository,
            SellingPartyRepository sellingPartyRepository,
            FinancePaymentAllocationRepository allocationRepository,
            VehicleRepository vehicleRepository,
            EmployeeRepository employeeRepository,
            TripPartyRelationService tripPartyRelationService,
            PartyOrderRelationService partyOrderRelationService,
            JdbcClient jdbc
    ) {
        super(repository, Payment::setId);
        this.repository = repository;
        this.partyOrderRelationRepository = partyOrderRelationRepository;
        this.buyingPartyRepository = buyingPartyRepository;
        this.orderRepository = orderRepository;
        this.tripRepository = tripRepository;
        this.sellingPartyRepository = sellingPartyRepository;
        this.allocationRepository = allocationRepository;
        this.vehicleRepository = vehicleRepository;
        this.employeeRepository = employeeRepository;
        this.tripPartyRelationService = tripPartyRelationService;
        this.partyOrderRelationService = partyOrderRelationService;
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<PaymentRetrieveResponse> retrieveAll() {
        return findAll().stream()
                .map(this::toRetrieveResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public com.example.demo.dto.PagedResponse<PaymentRetrieveResponse> retrievePaged(
            int page, int size, Integer tripId, String status, String paymentType, Integer partyId, String query) {
        return retrievePaged(page, size, tripId, status, paymentType, partyId, null, query);
    }

    @Transactional(readOnly = true)
    public com.example.demo.dto.PagedResponse<PaymentRetrieveResponse> retrievePaged(
            int page, int size, Integer tripId, String status, String paymentType, Integer partyId, String partyTyp, String query) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        String q = (query == null || query.isBlank()) ? null : "%" + query.trim().toLowerCase() + "%";
        String normStatus = (status == null || status.isBlank()) ? null : status.trim();
        String normType = (paymentType == null || paymentType.isBlank()) ? null : paymentType.trim();
        String normPartyTyp = (partyTyp == null || partyTyp.isBlank()) ? null : partyTyp.trim().toUpperCase();
        if (normPartyTyp != null && !"B".equals(normPartyTyp) && !"S".equals(normPartyTyp)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported party type");
        }
        long tenantId = com.example.demo.security.TenantContext.requireTenantId();

        if (jdbc != null) {
            return retrievePagedViaJdbc(tenantId, safePage, safeSize, tripId, normStatus, normType, partyId, normPartyTyp, q);
        }

        var pageable = org.springframework.data.domain.PageRequest.of(
                safePage,
                safeSize,
                org.springframework.data.domain.Sort.by(
                        org.springframework.data.domain.Sort.Order.desc("createDate").nullsLast(),
                        org.springframework.data.domain.Sort.Order.desc("id")));
        var result = repository.findPage(
                tenantId,
                tripId,
                normStatus,
                normType,
                partyId,
                normPartyTyp,
                q,
                pageable);
        return com.example.demo.dto.PagedResponse.from(result.map(this::toRetrieveResponse));
    }

    private com.example.demo.dto.PagedResponse<PaymentRetrieveResponse> retrievePagedViaJdbc(
            long tenantId,
            int page,
            int size,
            Integer tripId,
            String status,
            String paymentType,
            Integer partyId,
            String partyTyp,
            String q
    ) {
        StringBuilder where = new StringBuilder("""
                from demo.payment p
                left join demo.buying_party bp
                  on bp.id = p.buying_party_id
                 and bp.tenant_id = :tenantId
                 and coalesce(bp.isactive, true) is true
                 and coalesce(bp.isdeleted, false) is false
                left join demo.selling_party sp
                  on sp.id = p.selling_party_id
                 and sp.tenant_id = :tenantId
                 and coalesce(sp.isactive, true) is true
                 and coalesce(sp.isdeleted, false) is false
                left join demo.trip t
                  on t.trip_id = p.trip_id
                 and t.tenant_id = :tenantId
                left join demo."order" o
                  on o.id = p.actual_order_id
                 and o.tenant_id = :tenantId
                 and coalesce(o.isactive, true) is true
                 and coalesce(o.isdeleted, false) is false
                where p.tenant_id = :tenantId
                  and coalesce(p.isactive, true) is true
                  and coalesce(p.isdeleted, false) is false
                """);

        if (tripId != null) {
            where.append(" and p.trip_id = :tripId ");
        }
        if (status != null) {
            where.append(" and p.status = :status ");
        }
        if (paymentType != null) {
            where.append(" and p.payment_type = :paymentType ");
        }
        if (partyId != null) {
            if ("B".equals(partyTyp)) {
                where.append(" and p.buying_party_id = :partyId ");
            } else if ("S".equals(partyTyp)) {
                where.append(" and p.selling_party_id = :partyId ");
            } else {
                where.append(" and (p.buying_party_id = :partyId or p.selling_party_id = :partyId) ");
            }
        }
        if (q != null) {
            where.append("""
                     and (lower(coalesce(p.external_reference, '')) like :q
                       or lower(coalesce(p.bill_number, '')) like :q
                       or lower(coalesce(p.note, '')) like :q
                       or lower(coalesce(p.payment_method, '')) like :q
                       or lower(coalesce(p.payment_type, '')) like :q
                       or lower(coalesce(p.status, '')) like :q
                       or lower(coalesce(bp.name, '')) like :q
                       or lower(coalesce(sp.name, '')) like :q
                       or lower(coalesce(t.trip_number, '')) like :q)
                    """);
        }

        Long totalObj = bindPageFilters(jdbc.sql("select count(*) " + where), tenantId, tripId, status, paymentType, partyId, q)
                .query(Long.class)
                .single();
        long totalElements = totalObj == null ? 0L : totalObj;
        if (totalElements == 0L) {
            return new com.example.demo.dto.PagedResponse<>(List.of(), page, size, 0L, 0);
        }

        String selectSql = """
                select
                    p.id as p_id,
                    p.buying_party_id as p_buying_party_id,
                    p.actual_order_id as p_actual_order_id,
                    p.trip_id as p_trip_id,
                    p.note as p_note,
                    p.isactive as p_isactive,
                    p.isdeleted as p_isdeleted,
                    p.create_date as p_create_date,
                    p.updated_date as p_updated_date,
                    p.created_by as p_created_by,
                    p.updated_by as p_updated_by,
                    p.payment_type as p_payment_type,
                    p.amount as p_amount,
                    p.payment_date as p_payment_date,
                    p.payment_method as p_payment_method,
                    p.external_reference as p_external_reference,
                    p.bill_number as p_bill_number,
                    p.selling_party_id as p_selling_party_id,
                    p.status as p_status,
                    bp.id as bp_id,
                    bp.name as bp_name,
                    bp.contact as bp_contact,
                    bp.location as bp_location,
                    bp.outstanding as bp_outstanding,
                    bp.isactive as bp_isactive,
                    bp.isdeleted as bp_isdeleted,
                    bp.createdate as bp_createdate,
                    bp.updateddate as bp_updateddate,
                    bp.created_by as bp_created_by,
                    bp.updated_by as bp_updated_by,
                    sp.id as sp_id,
                    sp.name as sp_name,
                    sp.contact as sp_contact,
                    sp.location as sp_location,
                    sp.outstanding as sp_outstanding,
                    sp.isactive as sp_isactive,
                    sp.isdeleted as sp_isdeleted,
                    sp.createdate as sp_createdate,
                    sp.updateddate as sp_updateddate,
                    sp.created_by as sp_created_by,
                    sp.updated_by as sp_updated_by,
                    t.trip_id as t_trip_id,
                    t.trip_number as t_trip_number,
                    t.route as t_route,
                    t."date" as t_date,
                    t.pickup_id as t_pickup_id,
                    t.drop_id as t_drop_id,
                    t.status as t_status,
                    t.createdate as t_createdate,
                    t.updateddate as t_updateddate,
                    t.created_by as t_created_by,
                    t.updated_by as t_updated_by,
                    o.id as o_id,
                    o.trip_id as o_trip_id,
                    o.order_type_id as o_order_type_id,
                    o.qty as o_qty,
                    o.weight as o_weight,
                    o.rate as o_rate,
                    o.total as o_total,
                    o.isactive as o_isactive,
                    o.isdeleted as o_isdeleted,
                    o.createdate as o_createdate,
                    o.updateddate as o_updateddate,
                    o.created_by as o_created_by,
                    o.updated_by as o_updated_by
                """ + where + """
                 order by p.create_date desc nulls last, p.id desc
                 limit :limit offset :offset
                """;

        List<PaymentRetrieveResponse> rows = bindPageFilters(jdbc.sql(selectSql), tenantId, tripId, status, paymentType, partyId, q)
                .param("limit", size)
                .param("offset", page * size)
                .query((rs, rowNum) -> mapPagedRow(rs))
                .list();

        List<Integer> paymentIds = rows.stream()
                .map(PaymentRetrieveResponse::getId)
                .filter(java.util.Objects::nonNull)
                .toList();
        Map<Integer, List<FinancePaymentAllocation>> allocationsByPayment = new HashMap<>();
        if (!paymentIds.isEmpty()) {
            for (FinancePaymentAllocation alloc : allocationRepository.findByPaymentIdIn(paymentIds)) {
                if (java.util.Objects.equals(alloc.getTenantId(), tenantId)) {
                    allocationsByPayment.computeIfAbsent(alloc.getPaymentId(), k -> new ArrayList<>()).add(alloc);
                }
            }
        }
        rows.forEach(row -> row.setAllocations(allocationsByPayment.getOrDefault(row.getId(), List.of())));

        int totalPages = (int) Math.ceil((double) totalElements / size);
        return new com.example.demo.dto.PagedResponse<>(rows, page, size, totalElements, totalPages);
    }

    private JdbcClient.StatementSpec bindPageFilters(
            JdbcClient.StatementSpec spec,
            long tenantId,
            Integer tripId,
            String status,
            String paymentType,
            Integer partyId,
            String q
    ) {
        spec = spec.param("tenantId", tenantId);
        if (tripId != null) spec = spec.param("tripId", tripId);
        if (status != null) spec = spec.param("status", status);
        if (paymentType != null) spec = spec.param("paymentType", paymentType);
        if (partyId != null) spec = spec.param("partyId", partyId);
        if (q != null) spec = spec.param("q", q);
        return spec;
    }

    private PaymentRetrieveResponse mapPagedRow(ResultSet rs) throws SQLException {
        Payment payment = new Payment();
        payment.setId((Integer) rs.getObject("p_id"));
        payment.setBuyingPartyId((Integer) rs.getObject("p_buying_party_id"));
        payment.setActualOrderId((Integer) rs.getObject("p_actual_order_id"));
        payment.setTripId((Integer) rs.getObject("p_trip_id"));
        payment.setNote(rs.getString("p_note"));
        payment.setIsActive((Boolean) rs.getObject("p_isactive"));
        payment.setIsDeleted((Boolean) rs.getObject("p_isdeleted"));
        payment.setCreateDate(toLocalDateTime(rs.getTimestamp("p_create_date")));
        payment.setUpdatedDate(toLocalDateTime(rs.getTimestamp("p_updated_date")));
        payment.setCreatedBy((Integer) rs.getObject("p_created_by"));
        payment.setUpdatedBy((Integer) rs.getObject("p_updated_by"));
        payment.setPaymentType(rs.getString("p_payment_type"));
        payment.setAmount(rs.getBigDecimal("p_amount"));
        Date payDate = rs.getDate("p_payment_date");
        payment.setPaymentDate(payDate == null ? null : payDate.toLocalDate());
        payment.setPaymentMethod(rs.getString("p_payment_method"));
        payment.setExternalReference(rs.getString("p_external_reference"));
        payment.setBillNumber(rs.getString("p_bill_number"));
        payment.setSellingPartyId((Integer) rs.getObject("p_selling_party_id"));
        payment.setStatus(rs.getString("p_status"));

        Integer bpId = (Integer) rs.getObject("bp_id");
        BuyingPartydto buyingParty = bpId == null ? null : BuyingPartydto.builder()
                .id(bpId)
                .name(rs.getString("bp_name"))
                .contact(rs.getString("bp_contact"))
                .location(rs.getString("bp_location"))
                .outstanding((Integer) rs.getObject("bp_outstanding"))
                .isActive((Boolean) rs.getObject("bp_isactive"))
                .isDeleted((Boolean) rs.getObject("bp_isdeleted"))
                .createDate(toLocalDateTime(rs.getTimestamp("bp_createdate")))
                .updatedDate(toLocalDateTime(rs.getTimestamp("bp_updateddate")))
                .createdBy((Integer) rs.getObject("bp_created_by"))
                .updatedBy((Integer) rs.getObject("bp_updated_by"))
                .build();

        Integer spId = (Integer) rs.getObject("sp_id");
        SellingPartydto sellingParty = spId == null ? null : SellingPartydto.builder()
                .id(spId)
                .name(rs.getString("sp_name"))
                .contact(rs.getString("sp_contact"))
                .location(rs.getString("sp_location"))
                .outstanding((Integer) rs.getObject("sp_outstanding"))
                .isActive((Boolean) rs.getObject("sp_isactive"))
                .isDeleted((Boolean) rs.getObject("sp_isdeleted"))
                .createDate(toLocalDateTime(rs.getTimestamp("sp_createdate")))
                .updatedDate(toLocalDateTime(rs.getTimestamp("sp_updateddate")))
                .createdBy((Integer) rs.getObject("sp_created_by"))
                .updatedBy((Integer) rs.getObject("sp_updated_by"))
                .build();

        Integer tripId = (Integer) rs.getObject("t_trip_id");
        Date tripDate = rs.getDate("t_date");
        TripRetrieveResponse trip = tripId == null ? null : TripRetrieveResponse.builder()
                .tripId(tripId)
                .tripNumber(rs.getString("t_trip_number"))
                .route(rs.getString("t_route"))
                .date(tripDate == null ? null : tripDate.toLocalDate())
                .pickupId((Integer) rs.getObject("t_pickup_id"))
                .dropId((Integer) rs.getObject("t_drop_id"))
                .status(rs.getString("t_status"))
                .createDate(toLocalDateTime(rs.getTimestamp("t_createdate")))
                .updatedDate(toLocalDateTime(rs.getTimestamp("t_updateddate")))
                .createdBy((Integer) rs.getObject("t_created_by"))
                .updatedBy((Integer) rs.getObject("t_updated_by"))
                .build();

        Integer orderId = (Integer) rs.getObject("o_id");
        Order actualOrder = null;
        if (orderId != null) {
            actualOrder = new Order();
            actualOrder.setId(orderId);
            actualOrder.setTripId((Integer) rs.getObject("o_trip_id"));
            actualOrder.setOrderTypeId((Integer) rs.getObject("o_order_type_id"));
            actualOrder.setQty((Integer) rs.getObject("o_qty"));
            actualOrder.setWeight(rs.getBigDecimal("o_weight"));
            actualOrder.setRate(rs.getBigDecimal("o_rate"));
            actualOrder.setTotal(rs.getBigDecimal("o_total"));
            actualOrder.setIsActive((Boolean) rs.getObject("o_isactive"));
            actualOrder.setIsDeleted((Boolean) rs.getObject("o_isdeleted"));
            actualOrder.setCreateDate(toLocalDateTime(rs.getTimestamp("o_createdate")));
            actualOrder.setUpdatedDate(toLocalDateTime(rs.getTimestamp("o_updateddate")));
            actualOrder.setCreatedBy((Integer) rs.getObject("o_created_by"));
            actualOrder.setUpdatedBy((Integer) rs.getObject("o_updated_by"));
        }

        return PaymentRetrieveResponse.from(payment, buyingParty, actualOrder, trip, sellingParty, List.of());
    }

    private LocalDateTime toLocalDateTime(Timestamp ts) {
        return ts == null ? null : ts.toLocalDateTime();
    }

    @Transactional(readOnly = true)
    public List<PaymentRetrieveResponse> retrieveByParty(Integer partyId, String partyTyp) {
        List<Payment> payments;
        if ("B".equals(partyTyp)) {
            payments = repository.findByBuyingPartyId(partyId);
        } else if ("S".equals(partyTyp)) {
            payments = repository.findBySellingPartyId(partyId);
        } else {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported party type");
        }

        long tenantId = com.example.demo.security.TenantContext.requireTenantId();
        payments = CreatedRecord.newestFirst(payments.stream()
                .filter(ActiveRecord::isActiveRecord)
                .filter(p -> java.util.Objects.equals(p.getTenantId(), tenantId))
                .toList());
        log.info("Retrieved {} active payments for partyId={}, partyTyp={}",
                payments.size(), partyId, partyTyp);
        return payments.stream().map(this::toRetrieveResponse).toList();
    }

    @Transactional(readOnly = true)
    public PaymentSumResponse sumCompletedPaymentsByParty(
            Integer partyId,
            String partyType,
            LocalDate startDate,
            LocalDate endDate
    ) {
        if (partyId == null || partyId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Party ID must be positive");
        }
        if (!"B".equals(partyType) && !"S".equals(partyType)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported party type");
        }
        if (startDate != null && endDate != null && startDate.isAfter(endDate)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid payment date range");
        }

        BigDecimal total = repository.sumCompletedPaymentsByParty(
                com.example.demo.security.TenantContext.requireTenantId(), partyId, partyType, startDate, endDate);
        return new PaymentSumResponse(
                partyId,
                partyType,
                startDate,
                endDate,
                total == null ? BigDecimal.ZERO : total
        );
    }

    @Transactional(readOnly = true)
    public List<PaymentRetrieveResponse> retrieveByTripId(Integer tripId) {
        long tenantId = com.example.demo.security.TenantContext.requireTenantId();
        List<Payment> payments = repository.findActiveByTripIdOrderByCreateDateDesc(tripId).stream()
                .filter(p -> java.util.Objects.equals(p.getTenantId(), tenantId))
                .toList();
        if (payments.isEmpty()) {
            log.info("Retrieved 0 active payments for tripId={}", tripId);
            return List.of();
        }

        // Load the trip graph once, rather than rebuilding it for every payment.
        Trip trip = tripRepository.findById(tripId).orElse(null);
        List<TripPartyRelation> tripRelations = trip == null
                ? List.of()
                : tripPartyRelationService.findActiveByTripId(tripId);

        Set<Integer> buyingPartyIds = payments.stream()
                .map(Payment::getBuyingPartyId)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toCollection(java.util.HashSet::new));
        Set<Integer> sellingPartyIds = payments.stream()
                .map(Payment::getSellingPartyId)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toCollection(java.util.HashSet::new));
        tripRelations.stream()
                .filter(relation -> "B".equals(relation.getPartyType()))
                .map(TripPartyRelation::getPartyId)
                .forEach(buyingPartyIds::add);
        tripRelations.stream()
                .filter(relation -> "S".equals(relation.getPartyType()))
                .map(TripPartyRelation::getPartyId)
                .forEach(sellingPartyIds::add);

        Map<Integer, BuyingParty> buyingParties = new HashMap<>();
        if (!buyingPartyIds.isEmpty()) {
            new ArrayList<>(buyingPartyRepository.findAllById(buyingPartyIds)).stream()
                    .filter(ActiveRecord::isActiveRecord)
                    .forEach(party -> buyingParties.put(party.getId(), party));
        }
        Map<Integer, SellingParty> sellingParties = new HashMap<>();
        if (!sellingPartyIds.isEmpty()) {
            new ArrayList<>(sellingPartyRepository.findAllById(sellingPartyIds)).stream()
                    .filter(ActiveRecord::isActiveRecord)
                    .forEach(party -> sellingParties.put(party.getId(), party));
        }

        List<PartyOrderRelation> buyingOrderRelations = buyingPartyIds.isEmpty()
                ? List.of()
                : partyOrderRelationRepository.findActiveByPartyIdsAndPartyType(
                        tenantId, buyingPartyIds, "B");
        List<PartyOrderRelation> sellingOrderRelations = sellingPartyIds.isEmpty()
                ? List.of()
                : partyOrderRelationRepository.findActiveByPartyIdsAndPartyType(
                        tenantId, sellingPartyIds, "S");

        Set<Integer> orderIds = payments.stream()
                .map(Payment::getActualOrderId)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toCollection(java.util.HashSet::new));
        buyingOrderRelations.stream().map(PartyOrderRelation::getOrderId).forEach(orderIds::add);
        sellingOrderRelations.stream().map(PartyOrderRelation::getOrderId).forEach(orderIds::add);

        Map<Integer, Order> ordersById = new HashMap<>();
        if (!orderIds.isEmpty()) {
            new ArrayList<>(orderRepository.findAllById(orderIds)).stream()
                    .filter(ActiveRecord::isActiveRecord)
                    .forEach(order -> ordersById.put(order.getId(), order));
        }
        Map<Integer, List<Order>> buyingOrdersByParty = groupActiveOrdersByParty(
                buyingOrderRelations, ordersById);
        Map<Integer, List<Order>> sellingOrdersByParty = groupActiveOrdersByParty(
                sellingOrderRelations, ordersById);

        TripRetrieveResponse tripResponse = trip == null ? null
                : toTripRetrieveResponse(trip, tripRelations, buyingParties, sellingParties,
                        buyingOrdersByParty, sellingOrdersByParty);

        Set<Integer> paymentIds = payments.stream().map(Payment::getId).collect(Collectors.toSet());
        Map<Integer, List<com.example.demo.entity.FinancePaymentAllocation>> allocationsByPayment =
                allocationRepository.findByPaymentIdIn(paymentIds).stream()
                        .filter(a -> java.util.Objects.equals(a.getTenantId(), tenantId))
                        .collect(Collectors.groupingBy(
                                com.example.demo.entity.FinancePaymentAllocation::getPaymentId));

        log.info("Retrieved {} active payments for tripId={}", payments.size(), tripId);
        return payments.stream().map(payment -> PaymentRetrieveResponse.from(
                payment,
                payment.getBuyingPartyId() == null ? null
                        : toBuyingPartyDto(buyingParties.get(payment.getBuyingPartyId()),
                                buyingOrdersByParty.getOrDefault(payment.getBuyingPartyId(), List.of())),
                payment.getActualOrderId() == null ? null : ordersById.get(payment.getActualOrderId()),
                tripResponse,
                payment.getSellingPartyId() == null ? null
                        : toSellingPartyDto(sellingParties.get(payment.getSellingPartyId()),
                                sellingOrdersByParty.getOrDefault(payment.getSellingPartyId(), List.of())),
                allocationsByPayment.getOrDefault(payment.getId(), List.of())
        )).toList();
    }

    @Transactional(readOnly = true)
    public List<Payment> findActiveEntitiesByTripId(Integer tripId) {
        long tenantId = com.example.demo.security.TenantContext.requireTenantId();
        return repository.findActiveByTripIdOrderByCreateDateDesc(tripId).stream()
                .filter(p -> java.util.Objects.equals(p.getTenantId(), tenantId))
                .toList();
    }

    private Map<Integer, List<Order>> groupActiveOrdersByParty(
            List<PartyOrderRelation> relations,
            Map<Integer, Order> ordersById
    ) {
        Map<Integer, Map<Integer, Order>> grouped = new HashMap<>();
        for (PartyOrderRelation relation : relations) {
            Order order = ordersById.get(relation.getOrderId());
            if (order != null) {
                grouped.computeIfAbsent(relation.getPartyId(), ignored -> new LinkedHashMap<>())
                        .putIfAbsent(order.getId(), order);
            }
        }
        Map<Integer, List<Order>> result = new HashMap<>();
        grouped.forEach((partyId, orders) -> result.put(
                partyId,
                CreatedRecord.newestFirst(new ArrayList<>(orders.values()))
        ));
        return result;
    }

    private TripRetrieveResponse toTripRetrieveResponse(
            Trip trip,
            List<TripPartyRelation> relations,
            Map<Integer, BuyingParty> buyingParties,
            Map<Integer, SellingParty> sellingParties,
            Map<Integer, List<Order>> buyingOrdersByParty,
            Map<Integer, List<Order>> sellingOrdersByParty
    ) {
        return TripRetrieveResponse.builder()
                .tripId(trip.getTripId())
                .tripNumber(trip.getTripNumber())
                .buyingParties(relations.stream()
                        .filter(relation -> "B".equals(relation.getPartyType()))
                        .map(relation -> {
                            BuyingParty party = buyingParties.get(relation.getPartyId());
                            if (party == null) {
                                throw new IllegalStateException("Buying party not found for trip-party relation "
                                        + relation.getRelationId());
                            }
                            return toBuyingPartyDto(party,
                                    buyingOrdersByParty.getOrDefault(party.getId(), List.of()));
                        })
                        .toList())
                .sellingParties(relations.stream()
                        .filter(relation -> "S".equals(relation.getPartyType()))
                        .map(relation -> {
                            SellingParty party = sellingParties.get(relation.getPartyId());
                            if (party == null) {
                                throw new IllegalStateException("Selling party not found for trip-party relation "
                                        + relation.getRelationId());
                            }
                            return toSellingPartyDto(party,
                                    sellingOrdersByParty.getOrDefault(party.getId(), List.of()));
                        })
                        .toList())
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

    private BuyingPartydto toBuyingPartyDto(BuyingParty party, List<Order> orders) {
        if (party == null) {
            return null;
        }
        return BuyingPartydto.builder()
                .id(party.getId())
                .name(party.getName())
                .contact(party.getContact())
                .location(party.getLocation())
                .outstanding(party.getOutstanding())
                .order(orders)
                .isActive(party.getIsActive())
                .isDeleted(party.getIsDeleted())
                .createDate(party.getCreateDate())
                .updatedDate(party.getUpdatedDate())
                .createdBy(party.getCreatedBy())
                .updatedBy(party.getUpdatedBy())
                .build();
    }

    private SellingPartydto toSellingPartyDto(SellingParty party, List<Order> orders) {
        if (party == null) {
            return null;
        }
        return SellingPartydto.builder()
                .id(party.getId())
                .name(party.getName())
                .contact(party.getContact())
                .location(party.getLocation())
                .outstanding(party.getOutstanding())
                .order(orders)
                .isActive(party.getIsActive())
                .isDeleted(party.getIsDeleted())
                .createDate(party.getCreateDate())
                .updatedDate(party.getUpdatedDate())
                .createdBy(party.getCreatedBy())
                .updatedBy(party.getUpdatedBy())
                .build();
    }

    @Transactional(readOnly = true)
    public Optional<PaymentRetrieveResponse> retrieve(Integer id) {
        return findById(id).map(this::toRetrieveResponse);
    }

    private PaymentRetrieveResponse toRetrieveResponse(Payment payment) {
        try{
            BuyingPartydto buyingParty = payment.getBuyingPartyId() == null
                    ? null
                    : buyingPartyRepository.findById(payment.getBuyingPartyId())
                    .filter(ActiveRecord::isActiveRecord)
                    .map(this::toBuyingPartyDto)
                    .orElse(null);
            Order actualOrder = payment.getActualOrderId() == null
                    ? null
                    : orderRepository.findById(payment.getActualOrderId())
                    .filter(ActiveRecord::isActiveRecord).orElse(null);
            TripRetrieveResponse trip = payment.getTripId() == null
                    ? null
                    : tripRepository.findById(payment.getTripId())
                    .map(this::toTripRetrieveResponse)
                    .orElse(null);
            SellingPartydto sellingParty = payment.getSellingPartyId() == null
                    ? null
                    : sellingPartyRepository.findById(payment.getSellingPartyId())
                    .filter(ActiveRecord::isActiveRecord)
                    .map(this::toSellingPartyDto)
                    .orElse(null);

            long tenantId = com.example.demo.security.TenantContext.requireTenantId();
            return PaymentRetrieveResponse.from(
                    payment,
                    buyingParty,
                    actualOrder,
                    trip,
                    sellingParty,
                    allocationRepository.findByPaymentId(payment.getId()).stream()
                            .filter(a -> java.util.Objects.equals(a.getTenantId(), tenantId))
                            .toList()
            );

        } catch (Exception e) {
            log.info("Error retrieving payment with ID {}: {}", payment.getId(), e.getMessage());
            return null;
        }



    }

    private TripRetrieveResponse toTripRetrieveResponse(Trip trip) {
        var relations = tripPartyRelationService.findActiveByTripId(trip.getTripId());
        return TripRetrieveResponse.builder()
                .tripId(trip.getTripId())
                .tripNumber(trip.getTripNumber())
                .buyingParties(relations.stream()
                        .filter(relation -> "B".equals(relation.getPartyType()))
                        .map(relation -> buyingPartyRepository.findById(relation.getPartyId())
                                .filter(ActiveRecord::isActiveRecord)
                                .map(this::toBuyingPartyDto)
                                .orElseThrow(() -> new IllegalStateException(
                                        "Buying party not found for trip-party relation "
                                                + relation.getRelationId())))
                        .toList())
                .sellingParties(relations.stream()
                        .filter(relation -> "S".equals(relation.getPartyType()))
                        .map(relation -> sellingPartyRepository.findById(relation.getPartyId())
                                .filter(ActiveRecord::isActiveRecord)
                                .map(this::toSellingPartyDto)
                                .orElseThrow(() -> new IllegalStateException(
                                        "Selling party not found for trip-party relation "
                                                + relation.getRelationId())))
                        .toList())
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

    private Employee findEmployee(Integer employeeId) {
        return employeeId == null ? null : employeeRepository.findById(employeeId).orElse(null);
    }

    private BuyingPartydto toBuyingPartyDto(BuyingParty party) {
        return BuyingPartydto.builder()
                .id(party.getId())
                .name(party.getName())
                .contact(party.getContact())
                .location(party.getLocation())
                .outstanding(party.getOutstanding())
                .order(partyOrderRelationService.findActiveOrders(party.getId(), "B"))
                .isActive(party.getIsActive())
                .isDeleted(party.getIsDeleted())
                .createDate(party.getCreateDate())
                .updatedDate(party.getUpdatedDate())
                .createdBy(party.getCreatedBy())
                .updatedBy(party.getUpdatedBy())
                .build();
    }

    private SellingPartydto toSellingPartyDto(SellingParty party) {
        return SellingPartydto.builder()
                .id(party.getId())
                .name(party.getName())
                .contact(party.getContact())
                .location(party.getLocation())
                .outstanding(party.getOutstanding())
                .order(partyOrderRelationService.findActiveOrders(party.getId(), "S"))
                .isActive(party.getIsActive())
                .isDeleted(party.getIsDeleted())
                .createDate(party.getCreateDate())
                .updatedDate(party.getUpdatedDate())
                .createdBy(party.getCreatedBy())
                .updatedBy(party.getUpdatedBy())
                .build();
    }

    @Override
    @Transactional
    public Payment create(Payment payment) {
        validate(payment);
        payment.setTenantId(com.example.demo.security.TenantContext.requireTenantId());
        AuditSupport.markCreated(payment);
        if (payment.getStatus() == null) payment.setStatus("PENDING");
        return repository.save(payment);
    }

    @Override
    @Transactional
    public java.util.Optional<Payment> update(Integer id, Payment payment) {
        long tenantId = com.example.demo.security.TenantContext.requireTenantId();
        Payment existing = repository.findById(id)
                .filter(p -> java.util.Objects.equals(p.getTenantId(), tenantId))
                .orElse(null);
        if (existing == null) return java.util.Optional.empty();
        validate(payment);
        payment.setId(id);
        payment.setTenantId(tenantId);
        // These fields are server-managed and must survive an ordinary payment update.
        payment.setIsActive(existing.getIsActive());
        payment.setIsDeleted(existing.getIsDeleted());
        AuditSupport.markUpdated(payment, existing);
        return java.util.Optional.of(repository.save(payment));
    }

    @Transactional
    public void deleteByTripId(Integer tripId) {
        long tenantId = com.example.demo.security.TenantContext.requireTenantId();
        allocationRepository.deleteByPaymentTripId(tenantId, tripId);
        repository.deleteByTripId(tripId);
    }

    private void validate(Payment payment) {
        boolean hasBuyingParty = payment.getBuyingPartyId() != null;
        boolean hasSellingParty = payment.getSellingPartyId() != null;
        if (hasBuyingParty && hasSellingParty)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Payment must reference only one party");
        // Buying parties are suppliers we pay; selling parties are vendors who pay us.
        if (hasBuyingParty) {
            payment.setPaymentType("SELLER_PAYOUT");
        } else if (hasSellingParty) {
            payment.setPaymentType("BUYER_RECEIPT");
        } else if (payment.getPaymentType() == null) {
            return; // Allows legacy payment records.
        }

        boolean buyer = "BUYER_RECEIPT".equals(payment.getPaymentType());
        boolean seller = "SELLER_PAYOUT".equals(payment.getPaymentType());
        if (!buyer && !seller) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported payment type");
        if (payment.getAmount() == null || payment.getAmount().signum() <= 0)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Payment amount must be positive");
        if (buyer && (payment.getSellingPartyId() == null || payment.getBuyingPartyId() != null)
                || seller && (payment.getBuyingPartyId() == null || payment.getSellingPartyId() != null))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Payment must reference only the party for its type");
        if (payment.getStatus() != null && !java.util.List.of("PENDING", "COMPLETED", "FAILED", "VOID").contains(payment.getStatus()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported payment status");
        if (payment.getPaymentMethod() != null && !java.util.List.of("BANK_TRANSFER", "CASH", "CHEQUE", "UPI", "CARD", "OTHER").contains(payment.getPaymentMethod()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported payment method");
    }
}
