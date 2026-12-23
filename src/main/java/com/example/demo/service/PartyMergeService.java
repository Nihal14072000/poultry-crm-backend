package com.example.demo.service;

import com.example.demo.dto.PartyMergeDtos.CollidingTripSummary;
import com.example.demo.dto.PartyMergeDtos.PartyMergeExecuteResponse;
import com.example.demo.dto.PartyMergeDtos.PartyMergePreviewResponse;
import com.example.demo.dto.PartyMergeDtos.PartyMergeRequest;
import com.example.demo.entity.AppRole;
import com.example.demo.entity.BuyingParty;
import com.example.demo.entity.Employee;
import com.example.demo.entity.Role;
import com.example.demo.entity.SellingParty;
import com.example.demo.entity.UserAccount;
import com.example.demo.repository.BuyingPartyRepository;
import com.example.demo.repository.EmployeeRepository;
import com.example.demo.repository.SellingPartyRepository;
import com.example.demo.repository.UserAccountRepository;
import com.example.demo.security.TenantContext;
import jakarta.persistence.EntityManager;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Collection;
import java.util.List;
import java.util.Objects;

@Service
public class PartyMergeService {
    private static final String TYPE_BUYING = "BUYING";
    private static final String TYPE_SELLING = "SELLING";
    private static final String PLANNED_BUYING = "B";
    private static final String ACTUAL_BUYING = "SUPPLIER_PICKUP";
    private static final String PLANNED_SELLING = "S";
    private static final String ACTUAL_SELLING = "VENDOR_DELIVERY";

    private final JdbcClient jdbc;
    private final EntityManager entityManager;
    private final TenantConfService tenantConfService;
    private final UserAccountRepository userAccounts;
    private final EmployeeRepository employees;
    private final RoleService roleService;
    private final BuyingPartyRepository buyingPartyRepository;
    private final SellingPartyRepository sellingPartyRepository;

    public PartyMergeService(
            JdbcClient jdbc,
            EntityManager entityManager,
            TenantConfService tenantConfService,
            UserAccountRepository userAccounts,
            EmployeeRepository employees,
            RoleService roleService,
            BuyingPartyRepository buyingPartyRepository,
            SellingPartyRepository sellingPartyRepository
    ) {
        this.jdbc = jdbc;
        this.entityManager = entityManager;
        this.tenantConfService = tenantConfService;
        this.userAccounts = userAccounts;
        this.employees = employees;
        this.roleService = roleService;
        this.buyingPartyRepository = buyingPartyRepository;
        this.sellingPartyRepository = sellingPartyRepository;
    }

    @Transactional(readOnly = true)
    public PartyMergePreviewResponse previewBuyingMerge(PartyMergeRequest request) {
        return preview(TYPE_BUYING, request);
    }

    @Transactional(readOnly = true)
    public PartyMergePreviewResponse previewSellingMerge(PartyMergeRequest request) {
        return preview(TYPE_SELLING, request);
    }

    @Transactional
    public PartyMergeExecuteResponse mergeBuyingParties(PartyMergeRequest request) {
        return execute(TYPE_BUYING, request);
    }

    @Transactional
    public PartyMergeExecuteResponse mergeSellingParties(PartyMergeRequest request) {
        return execute(TYPE_SELLING, request);
    }

    private PartyMergePreviewResponse preview(String partyType, PartyMergeRequest request) {
        MergeContext ctx = validateAndLoadContext(partyType, request);
        List<CollidingTripSummary> collisions = findCollidingTrips(ctx);
        List<Integer> collidingIds = collisions.stream().map(CollidingTripSummary::tripId).toList();

        long collidingOrders = countSourceOrders(ctx, collidingIds, true);
        long collidingPayments = countSourcePayments(ctx, collidingIds, true);
        long plannedToMigrate = countSourceTripRelations(ctx, collidingIds);
        long ordersToMigrate = countSourceOrders(ctx, collidingIds, false);
        long actualsToMigrate = countSourceActualRecords(ctx, collidingIds);
        long paymentsToMigrate = countSourcePayments(ctx, collidingIds, false);
        long expensesToMigrate = TYPE_SELLING.equals(ctx.partyType)
                ? countSourceExpenses(ctx, collidingIds)
                : 0L;
        long settlementsToMigrate = tableExists("demo.finance_order_settlement")
                ? countSourceSettlements(ctx, collidingIds)
                : 0L;
        long invoicesToMigrate = TYPE_SELLING.equals(ctx.partyType) && tableExists("demo.delivery_invoice")
                ? countSourceInvoices(ctx, collidingIds)
                : 0L;
        long layerTransactionsToMigrate = countLayerTransactions(ctx);

        return new PartyMergePreviewResponse(
                ctx.partyType,
                ctx.source.id,
                ctx.source.name,
                ctx.source.contact,
                ctx.source.location,
                ctx.source.outstanding,
                ctx.target.id,
                ctx.target.name,
                ctx.target.contact,
                ctx.target.location,
                ctx.target.outstanding,
                plannedToMigrate,
                actualsToMigrate,
                ordersToMigrate,
                paymentsToMigrate,
                expensesToMigrate,
                settlementsToMigrate,
                invoicesToMigrate,
                layerTransactionsToMigrate,
                collisions.size(),
                collisions,
                collidingOrders,
                collidingPayments
        );
    }

    private PartyMergeExecuteResponse execute(String partyType, PartyMergeRequest request) {
        MergeContext ctx = validateAndLoadContext(partyType, request);
        if (entityManager != null) {
            entityManager.flush();
        }

        List<CollidingTripSummary> collisions = findCollidingTrips(ctx);
        List<Integer> collidingIds = collisions.stream().map(CollidingTripSummary::tripId).toList();
        int softDeletedCount = 0;

        if (!collidingIds.isEmpty()) {
            softDeletedCount += softDeleteCollidingTripData(ctx, collidingIds);
        }

        int migratedTripRelations = jdbc.sql("""
                update demo.trip_party_relation
                set party_id = :targetId,
                    updateddate = CURRENT_TIMESTAMP
                where tenant_id = :tenantId
                  and party_id = :sourceId
                  and party_type = :plannedType
                  and coalesce(is_deleted, false) is false
                """)
                .param("targetId", ctx.target.id)
                .param("tenantId", ctx.tenantId)
                .param("sourceId", ctx.source.id)
                .param("plannedType", ctx.plannedRelationType)
                .update();

        int migratedOrders = jdbc.sql("""
                update demo.party_order_relation
                set party_id = :targetId,
                    updateddate = CURRENT_TIMESTAMP
                where tenant_id = :tenantId
                  and party_id = :sourceId
                  and party_type in (:plannedType, :actualType)
                  and coalesce(is_deleted, false) is false
                """)
                .param("targetId", ctx.target.id)
                .param("tenantId", ctx.tenantId)
                .param("sourceId", ctx.source.id)
                .param("plannedType", ctx.plannedRelationType)
                .param("actualType", ctx.actualRelationType)
                .update();

        int migratedActualRecords = migrateNonCollidingActualRecords(ctx);
        int migratedPayments = migrateNonCollidingPayments(ctx);
        int migratedExpenses = TYPE_SELLING.equals(ctx.partyType) ? migrateNonCollidingExpenses(ctx) : 0;
        int migratedSettlements = tableExists("demo.finance_order_settlement")
                ? migrateNonCollidingSettlements(ctx)
                : 0;
        int migratedInvoices = TYPE_SELLING.equals(ctx.partyType) && tableExists("demo.delivery_invoice")
                ? migrateNonCollidingInvoices(ctx)
                : 0;
        migrateLegacyTripColumns(ctx);
        int migratedLayerTransactions = migrateLayerTransactions(ctx);
        mergeAccountingLedgers(ctx);

        String partyTable = TYPE_BUYING.equals(ctx.partyType) ? "demo.buying_party" : "demo.selling_party";
        jdbc.sql("update " + partyTable + """
                 set isactive = false,
                     isdeleted = true,
                     merged_into_party_id = :targetId,
                     updateddate = CURRENT_TIMESTAMP
                 where tenant_id = :tenantId
                   and id = :sourceId
                """)
                .param("targetId", ctx.target.id)
                .param("tenantId", ctx.tenantId)
                .param("sourceId", ctx.source.id)
                .update();

        if (entityManager != null) {
            entityManager.clear();
        }

        return new PartyMergeExecuteResponse(
                ctx.partyType,
                ctx.source.id,
                ctx.source.name,
                ctx.target.id,
                ctx.target.name,
                ctx.target.outstanding,
                collisions.size(),
                migratedTripRelations,
                migratedOrders,
                migratedActualRecords,
                migratedPayments,
                migratedExpenses,
                migratedSettlements,
                migratedInvoices,
                migratedLayerTransactions,
                softDeletedCount
        );
    }

    private int softDeleteCollidingTripData(MergeContext ctx, List<Integer> collidingIds) {
        int deleted = 0;

        List<Integer> orderIds = jdbc.sql("""
                select distinct por.order_id
                from demo.party_order_relation por
                join demo."order" o on o.id = por.order_id
                where por.tenant_id = :tenantId
                  and o.tenant_id = :tenantId
                  and por.party_id = :sourceId
                  and por.party_type in (:plannedType, :actualType)
                  and o.trip_id in (:tripIds)
                  and coalesce(por.is_deleted, false) is false
                """)
                .param("tenantId", ctx.tenantId)
                .param("sourceId", ctx.source.id)
                .param("plannedType", ctx.plannedRelationType)
                .param("actualType", ctx.actualRelationType)
                .param("tripIds", collidingIds)
                .query(Integer.class)
                .list();

        if (!orderIds.isEmpty()) {
            deleted += jdbc.sql("""
                    update demo.party_order_relation
                    set is_active = false,
                        is_deleted = true,
                        updateddate = CURRENT_TIMESTAMP
                    where tenant_id = :tenantId
                      and party_id = :sourceId
                      and party_type in (:plannedType, :actualType)
                      and order_id in (:orderIds)
                      and coalesce(is_deleted, false) is false
                    """)
                    .param("tenantId", ctx.tenantId)
                    .param("sourceId", ctx.source.id)
                    .param("plannedType", ctx.plannedRelationType)
                    .param("actualType", ctx.actualRelationType)
                    .param("orderIds", orderIds)
                    .update();

            deleted += jdbc.sql("""
                    update demo."order"
                    set isactive = false,
                        isdeleted = true,
                        updateddate = CURRENT_TIMESTAMP
                    where tenant_id = :tenantId
                      and id in (:orderIds)
                      and coalesce(isdeleted, false) is false
                    """)
                    .param("tenantId", ctx.tenantId)
                    .param("orderIds", orderIds)
                    .update();
        }

        if (TYPE_BUYING.equals(ctx.partyType)) {
            List<Integer> pickupIds = jdbc.sql("""
                    select distinct sp.id
                    from demo.supplier_pickup sp
                    join demo.delievery d on d.supplier_pickup_id = sp.id
                    where sp.tenant_id = :tenantId
                      and d.tenant_id = :tenantId
                      and sp.buying_party_id = :sourceId
                      and d.trip_id in (:tripIds)
                      and coalesce(sp.isdeleted, false) is false
                    """)
                    .param("tenantId", ctx.tenantId)
                    .param("sourceId", ctx.source.id)
                    .param("tripIds", collidingIds)
                    .query(Integer.class)
                    .list();
            if (!pickupIds.isEmpty()) {
                deleted += jdbc.sql("""
                        update demo.delievery
                        set isactive = false,
                            isdeleted = true,
                            updateddate = CURRENT_TIMESTAMP
                        where tenant_id = :tenantId
                          and trip_id in (:tripIds)
                          and supplier_pickup_id in (:pickupIds)
                          and coalesce(isdeleted, false) is false
                        """)
                        .param("tenantId", ctx.tenantId)
                        .param("tripIds", collidingIds)
                        .param("pickupIds", pickupIds)
                        .update();

                deleted += jdbc.sql("""
                        update demo.supplier_pickup
                        set isactive = false,
                            isdeleted = true,
                            updated_date = CURRENT_TIMESTAMP
                        where tenant_id = :tenantId
                          and id in (:pickupIds)
                          and coalesce(isdeleted, false) is false
                        """)
                        .param("tenantId", ctx.tenantId)
                        .param("pickupIds", pickupIds)
                        .update();
            }
        } else {
            List<Integer> vendorDeliveryIds = jdbc.sql("""
                    select distinct vd.id
                    from demo.vendor_delievery vd
                    where vd.tenant_id = :tenantId
                      and vd.selling_party_id = :sourceId
                      and coalesce(vd.isdeleted, false) is false
                      and (
                        exists (
                          select 1 from demo.delievery d
                          where d.tenant_id = :tenantId
                            and d.vendor_delievery_id = vd.id
                            and d.trip_id in (:tripIds)
                            and coalesce(d.isdeleted, false) is false
                        )
                        or exists (
                          select 1 from demo.delievery_party_relation dpr
                          join demo.delievery d on d.id = dpr.delivery_id
                          where dpr.tenant_id = :tenantId
                            and d.tenant_id = :tenantId
                            and dpr.party_id = vd.id
                            and dpr.party_type = :actualType
                            and d.trip_id in (:tripIds)
                            and coalesce(dpr.isdeleted, false) is false
                        )
                      )
                    """)
                    .param("tenantId", ctx.tenantId)
                    .param("sourceId", ctx.source.id)
                    .param("tripIds", collidingIds)
                    .param("actualType", ACTUAL_SELLING)
                    .query(Integer.class)
                    .list();
            if (!vendorDeliveryIds.isEmpty()) {
                deleted += jdbc.sql("""
                        update demo.delievery_party_relation
                        set isactive = false,
                            isdeleted = true,
                            updated_date = CURRENT_TIMESTAMP
                        where tenant_id = :tenantId
                          and party_type = :actualType
                          and party_id in (:vdIds)
                          and coalesce(isdeleted, false) is false
                        """)
                        .param("tenantId", ctx.tenantId)
                        .param("actualType", ACTUAL_SELLING)
                        .param("vdIds", vendorDeliveryIds)
                        .update();

                deleted += jdbc.sql("""
                        update demo.delievery
                        set isactive = false,
                            isdeleted = true,
                            updateddate = CURRENT_TIMESTAMP
                        where tenant_id = :tenantId
                          and trip_id in (:tripIds)
                          and vendor_delievery_id in (:vdIds)
                          and coalesce(isdeleted, false) is false
                        """)
                        .param("tenantId", ctx.tenantId)
                        .param("tripIds", collidingIds)
                        .param("vdIds", vendorDeliveryIds)
                        .update();

                deleted += jdbc.sql("""
                        update demo.vendor_delievery
                        set isactive = false,
                            isdeleted = true,
                            updated_date = CURRENT_TIMESTAMP
                        where tenant_id = :tenantId
                          and id in (:vdIds)
                          and coalesce(isdeleted, false) is false
                        """)
                        .param("tenantId", ctx.tenantId)
                        .param("vdIds", vendorDeliveryIds)
                        .update();
            }

            if (tableExists("demo.delivery_invoice")) {
                deleted += jdbc.sql("""
                        update demo.delivery_invoice
                        set isactive = false,
                            isdeleted = true,
                            updated_at = CURRENT_TIMESTAMP
                        where tenant_id = :tenantId
                          and selling_party_id = :sourceId
                          and trip_id in (:tripIds)
                          and coalesce(isdeleted, false) is false
                        """)
                        .param("tenantId", ctx.tenantId)
                        .param("sourceId", ctx.source.id)
                        .param("tripIds", collidingIds)
                        .update();
            }

            deleted += jdbc.sql("""
                    update demo.expenses
                    set isactive = false,
                        isdeleted = true,
                        updated_date = CURRENT_TIMESTAMP
                    where tenant_id = :tenantId
                      and selling_party_id = :sourceId
                      and trip_id in (:tripIds)
                      and coalesce(isdeleted, false) is false
                    """)
                    .param("tenantId", ctx.tenantId)
                    .param("sourceId", ctx.source.id)
                    .param("tripIds", collidingIds)
                    .update();
        }

        deleted += jdbc.sql("""
                update demo.trip_party_relation
                set is_active = false,
                    is_deleted = true,
                    updateddate = CURRENT_TIMESTAMP
                where tenant_id = :tenantId
                  and party_id = :sourceId
                  and party_type = :plannedType
                  and trip_id in (:tripIds)
                  and coalesce(is_deleted, false) is false
                """)
                .param("tenantId", ctx.tenantId)
                .param("sourceId", ctx.source.id)
                .param("plannedType", ctx.plannedRelationType)
                .param("tripIds", collidingIds)
                .update();

        deleted += jdbc.sql("update demo.payment set isactive = false, isdeleted = true, status = 'VOID', updated_date = CURRENT_TIMESTAMP " +
                        "where tenant_id = :tenantId and " + ctx.partyColumn + " = :sourceId " +
                        "and trip_id in (:tripIds) and coalesce(isdeleted, false) is false")
                .param("tenantId", ctx.tenantId)
                .param("sourceId", ctx.source.id)
                .param("tripIds", collidingIds)
                .update();

        if (tableExists("demo.finance_order_settlement")) {
            deleted += jdbc.sql("update demo.finance_order_settlement set status = 'VOID', updated_at = CURRENT_TIMESTAMP " +
                            "where tenant_id = :tenantId and " + ctx.partyColumn + " = :sourceId " +
                            "and trip_id in (:tripIds) and coalesce(status, '') <> 'VOID'")
                    .param("tenantId", ctx.tenantId)
                    .param("sourceId", ctx.source.id)
                    .param("tripIds", collidingIds)
                    .update();
        }

        jdbc.sql("update demo.trip set " + ctx.partyColumn + " = null, updateddate = CURRENT_TIMESTAMP " +
                        "where tenant_id = :tenantId and " + ctx.partyColumn + " = :sourceId and trip_id in (:tripIds)")
                .param("tenantId", ctx.tenantId)
                .param("sourceId", ctx.source.id)
                .param("tripIds", collidingIds)
                .update();

        return deleted;
    }

    private int migrateNonCollidingActualRecords(MergeContext ctx) {
        String table = TYPE_BUYING.equals(ctx.partyType) ? "demo.supplier_pickup" : "demo.vendor_delievery";
        return jdbc.sql("update " + table + " set " + ctx.partyColumn + " = :targetId, updated_date = CURRENT_TIMESTAMP " +
                        "where tenant_id = :tenantId and " + ctx.partyColumn + " = :sourceId and coalesce(isdeleted, false) is false")
                .param("targetId", ctx.target.id)
                .param("tenantId", ctx.tenantId)
                .param("sourceId", ctx.source.id)
                .update();
    }

    private int migrateNonCollidingPayments(MergeContext ctx) {
        return jdbc.sql("update demo.payment set " + ctx.partyColumn + " = :targetId, updated_date = CURRENT_TIMESTAMP " +
                        "where tenant_id = :tenantId and " + ctx.partyColumn + " = :sourceId and coalesce(isdeleted, false) is false")
                .param("targetId", ctx.target.id)
                .param("tenantId", ctx.tenantId)
                .param("sourceId", ctx.source.id)
                .update();
    }

    private int migrateNonCollidingExpenses(MergeContext ctx) {
        return jdbc.sql("""
                update demo.expenses
                set selling_party_id = :targetId,
                    updated_date = CURRENT_TIMESTAMP
                where tenant_id = :tenantId
                  and selling_party_id = :sourceId
                  and coalesce(isdeleted, false) is false
                """)
                .param("targetId", ctx.target.id)
                .param("tenantId", ctx.tenantId)
                .param("sourceId", ctx.source.id)
                .update();
    }

    private int migrateNonCollidingSettlements(MergeContext ctx) {
        return jdbc.sql("update demo.finance_order_settlement set " + ctx.partyColumn + " = :targetId, updated_at = CURRENT_TIMESTAMP " +
                        "where tenant_id = :tenantId and " + ctx.partyColumn + " = :sourceId and coalesce(status, '') <> 'VOID'")
                .param("targetId", ctx.target.id)
                .param("tenantId", ctx.tenantId)
                .param("sourceId", ctx.source.id)
                .update();
    }

    private int migrateNonCollidingInvoices(MergeContext ctx) {
        return jdbc.sql("""
                update demo.delivery_invoice
                set selling_party_id = :targetId,
                    data_hash = 'MERGED_STALE',
                    updated_at = CURRENT_TIMESTAMP
                where tenant_id = :tenantId
                  and selling_party_id = :sourceId
                  and coalesce(isdeleted, false) is false
                """)
                .param("targetId", ctx.target.id)
                .param("tenantId", ctx.tenantId)
                .param("sourceId", ctx.source.id)
                .update();
    }

    private void migrateLegacyTripColumns(MergeContext ctx) {
        jdbc.sql("update demo.trip set " + ctx.partyColumn + " = :targetId, updateddate = CURRENT_TIMESTAMP " +
                        "where tenant_id = :tenantId and " + ctx.partyColumn + " = :sourceId")
                .param("targetId", ctx.target.id)
                .param("tenantId", ctx.tenantId)
                .param("sourceId", ctx.source.id)
                .update();
    }

    private int migrateLayerTransactions(MergeContext ctx) {
        String table = TYPE_BUYING.equals(ctx.partyType) ? "demo.layer_purchase" : "demo.layer_sale";
        if (!tableExists(table)) {
            return 0;
        }
        return jdbc.sql("update " + table + " set " + ctx.partyColumn + " = :targetId, updated_at = CURRENT_TIMESTAMP " +
                        "where tenant_id = :tenantId and " + ctx.partyColumn + " = :sourceId and coalesce(isdeleted, false) is false")
                .param("targetId", ctx.target.id)
                .param("tenantId", ctx.tenantId)
                .param("sourceId", ctx.source.id)
                .update();
    }

    private void mergeAccountingLedgers(MergeContext ctx) {
        if (!tableExists("demo.acc_ledger")) {
            return;
        }
        List<Integer> sourceLedgerIds = jdbc.sql("""
                select id
                from demo.acc_ledger
                where tenant_id = :tenantId
                  and party_type = :partyType
                  and party_id = :sourceId
                  and coalesce(isdeleted, false) is false
                order by id
                """)
                .param("tenantId", ctx.tenantId)
                .param("partyType", ctx.partyType)
                .param("sourceId", ctx.source.id)
                .query(Integer.class)
                .list();
        if (sourceLedgerIds.isEmpty()) {
            return;
        }

        List<Integer> targetLedgerIds = jdbc.sql("""
                select id
                from demo.acc_ledger
                where tenant_id = :tenantId
                  and party_type = :partyType
                  and party_id = :targetId
                  and coalesce(isdeleted, false) is false
                order by id
                """)
                .param("tenantId", ctx.tenantId)
                .param("partyType", ctx.partyType)
                .param("targetId", ctx.target.id)
                .query(Integer.class)
                .list();

        if (!targetLedgerIds.isEmpty()) {
            Integer targetLedgerId = targetLedgerIds.get(0);
            if (tableExists("demo.acc_voucher_header")) {
                jdbc.sql("""
                        update demo.acc_voucher_header
                        set party_ledger_id = :targetLedgerId
                        where tenant_id = :tenantId
                          and party_ledger_id in (:sourceLedgerIds)
                        """)
                        .param("targetLedgerId", targetLedgerId)
                        .param("tenantId", ctx.tenantId)
                        .param("sourceLedgerIds", sourceLedgerIds)
                        .update();
            }
            if (tableExists("demo.acc_voucher_line")) {
                jdbc.sql("""
                        update demo.acc_voucher_line
                        set ledger_id = :targetLedgerId
                        where tenant_id = :tenantId
                          and ledger_id in (:sourceLedgerIds)
                        """)
                        .param("targetLedgerId", targetLedgerId)
                        .param("tenantId", ctx.tenantId)
                        .param("sourceLedgerIds", sourceLedgerIds)
                        .update();
            }
            jdbc.sql("""
                    update demo.acc_ledger
                    set isactive = false,
                        isdeleted = true,
                        updated_at = CURRENT_TIMESTAMP
                    where tenant_id = :tenantId
                      and id in (:sourceLedgerIds)
                    """)
                    .param("tenantId", ctx.tenantId)
                    .param("sourceLedgerIds", sourceLedgerIds)
                    .update();
        } else {
            String suffix = TYPE_SELLING.equals(ctx.partyType) ? " (Customer)" : " (Supplier)";
            jdbc.sql("""
                    update demo.acc_ledger
                    set party_id = :targetId,
                        name = :ledgerName,
                        updated_at = CURRENT_TIMESTAMP
                    where tenant_id = :tenantId
                      and id = :sourceLedgerId
                    """)
                    .param("targetId", ctx.target.id)
                    .param("ledgerName", ctx.target.name + suffix)
                    .param("tenantId", ctx.tenantId)
                    .param("sourceLedgerId", sourceLedgerIds.get(0))
                    .update();
        }
    }

    private List<CollidingTripSummary> findCollidingTrips(MergeContext ctx) {
        String actualLinkSql = TYPE_BUYING.equals(ctx.partyType)
                ? """
                  select d.trip_id
                  from demo.delievery d
                  join demo.supplier_pickup sp on sp.id = d.supplier_pickup_id
                  where d.tenant_id = :tenantId and sp.tenant_id = :tenantId
                    and sp.buying_party_id = :partyId
                    and d.trip_id is not null
                    and coalesce(d.isdeleted, false) is false
                    and coalesce(sp.isdeleted, false) is false
                  """
                : """
                  select d.trip_id
                  from demo.delievery d
                  join demo.vendor_delievery vd on vd.id = d.vendor_delievery_id
                  where d.tenant_id = :tenantId and vd.tenant_id = :tenantId
                    and vd.selling_party_id = :partyId
                    and d.trip_id is not null
                    and coalesce(d.isdeleted, false) is false
                    and coalesce(vd.isdeleted, false) is false
                  union
                  select d.trip_id
                  from demo.delievery_party_relation dpr
                  join demo.delievery d on d.id = dpr.delivery_id
                  join demo.vendor_delievery vd on vd.id = dpr.party_id
                  where dpr.tenant_id = :tenantId and d.tenant_id = :tenantId and vd.tenant_id = :tenantId
                    and dpr.party_type = :actualType
                    and vd.selling_party_id = :partyId
                    and d.trip_id is not null
                    and coalesce(dpr.isdeleted, false) is false
                    and coalesce(d.isdeleted, false) is false
                    and coalesce(vd.isdeleted, false) is false
                  """;

        String partyTripIdsSql = """
                select tpr.trip_id
                from demo.trip_party_relation tpr
                where tpr.tenant_id = :tenantId
                  and tpr.party_id = :partyId
                  and tpr.party_type = :plannedType
                  and coalesce(tpr.is_active, true) is true
                  and coalesce(tpr.is_deleted, false) is false
                union
                select o.trip_id
                from demo.party_order_relation por
                join demo."order" o on o.id = por.order_id
                where por.tenant_id = :tenantId
                  and o.tenant_id = :tenantId
                  and por.party_id = :partyId
                  and por.party_type in (:plannedType, :actualType)
                  and o.trip_id is not null
                  and coalesce(por.is_active, true) is true
                  and coalesce(por.is_deleted, false) is false
                  and coalesce(o.isactive, true) is true
                  and coalesce(o.isdeleted, false) is false
                union
                """ + actualLinkSql + """
                union
                select t.trip_id
                from demo.trip t
                where t.tenant_id = :tenantId
                  and t.""" + ctx.partyColumn + """
                  = :partyId
                  and coalesce(t.status, '') <> 'Deleted'
                """;

        List<Integer> sourceTripIds = jdbc.sql(partyTripIdsSql)
                .param("tenantId", ctx.tenantId)
                .param("partyId", ctx.source.id)
                .param("plannedType", ctx.plannedRelationType)
                .param("actualType", ctx.actualRelationType)
                .query(Integer.class)
                .list();
        if (sourceTripIds.isEmpty()) {
            return List.of();
        }

        List<Integer> targetTripIds = jdbc.sql(partyTripIdsSql)
                .param("tenantId", ctx.tenantId)
                .param("partyId", ctx.target.id)
                .param("plannedType", ctx.plannedRelationType)
                .param("actualType", ctx.actualRelationType)
                .query(Integer.class)
                .list();
        if (targetTripIds.isEmpty()) {
            return List.of();
        }

        List<Integer> collidingIds = sourceTripIds.stream()
                .filter(targetTripIds::contains)
                .distinct()
                .sorted()
                .toList();
        if (collidingIds.isEmpty()) {
            return List.of();
        }

        return jdbc.sql("""
                select t.trip_id,
                       coalesce(nullif(btrim(t.trip_number), ''), 'TR-' || lpad(t.trip_id::text, 4, '0')) as trip_number,
                       coalesce(t."date"::text, '') as trip_date
                from demo.trip t
                where t.tenant_id = :tenantId
                  and t.trip_id in (:tripIds)
                  and coalesce(t.status, '') <> 'Deleted'
                order by t.trip_id desc
                """)
                .param("tenantId", ctx.tenantId)
                .param("tripIds", collidingIds)
                .query((rs, rowNum) -> new CollidingTripSummary(
                        rs.getInt("trip_id"),
                        rs.getString("trip_number"),
                        rs.getString("trip_date")
                ))
                .list();
    }

    private long countSourceTripRelations(MergeContext ctx, List<Integer> collidingIds) {
        if (collidingIds.isEmpty()) {
            return queryLong("""
                    select count(*) from demo.trip_party_relation
                    where tenant_id = :tenantId and party_id = :sourceId and party_type = :plannedType
                      and coalesce(is_deleted, false) is false
                    """, ctx, collidingIds);
        }
        return queryLong("""
                select count(*) from demo.trip_party_relation
                where tenant_id = :tenantId and party_id = :sourceId and party_type = :plannedType
                  and trip_id not in (:tripIds)
                  and coalesce(is_deleted, false) is false
                """, ctx, collidingIds);
    }

    private long countSourceOrders(MergeContext ctx, List<Integer> collidingIds, boolean inCollidingTrips) {
        if (collidingIds.isEmpty()) {
            if (inCollidingTrips) return 0L;
            return queryLong("""
                    select count(*)
                    from demo.party_order_relation por
                    join demo."order" o on o.id = por.order_id
                    where por.tenant_id = :tenantId and o.tenant_id = :tenantId
                      and por.party_id = :sourceId and por.party_type in (:plannedType, :actualType)
                      and coalesce(por.is_deleted, false) is false
                    """, ctx, collidingIds);
        }
        String op = inCollidingTrips ? "in" : "not in";
        return queryLong("""
                select count(*)
                from demo.party_order_relation por
                join demo."order" o on o.id = por.order_id
                where por.tenant_id = :tenantId and o.tenant_id = :tenantId
                  and por.party_id = :sourceId and por.party_type in (:plannedType, :actualType)
                  and (o.trip_id is not null and o.trip_id """ + " " + op + """
                   (:tripIds))
                  and coalesce(por.is_deleted, false) is false
                """, ctx, collidingIds);
    }

    private long countSourceActualRecords(MergeContext ctx, List<Integer> collidingIds) {
        if (TYPE_BUYING.equals(ctx.partyType)) {
            if (collidingIds.isEmpty()) {
                return queryLong("""
                        select count(*) from demo.supplier_pickup sp
                        where sp.tenant_id = :tenantId and sp.buying_party_id = :sourceId
                          and coalesce(sp.isdeleted, false) is false
                        """, ctx, collidingIds);
            }
            return queryLong("""
                    select count(*) from demo.supplier_pickup sp
                    where sp.tenant_id = :tenantId and sp.buying_party_id = :sourceId
                      and coalesce(sp.isdeleted, false) is false
                      and not exists (
                        select 1 from demo.delievery d
                        where d.tenant_id = :tenantId and d.supplier_pickup_id = sp.id
                          and d.trip_id in (:tripIds) and coalesce(d.isdeleted, false) is false
                      )
                    """, ctx, collidingIds);
        }
        if (collidingIds.isEmpty()) {
            return queryLong("""
                    select count(*) from demo.vendor_delievery vd
                    where vd.tenant_id = :tenantId and vd.selling_party_id = :sourceId
                      and coalesce(vd.isdeleted, false) is false
                    """, ctx, collidingIds);
        }
        return queryLong("""
                select count(*) from demo.vendor_delievery vd
                where vd.tenant_id = :tenantId and vd.selling_party_id = :sourceId
                  and coalesce(vd.isdeleted, false) is false
                  and not exists (
                    select 1 from demo.delievery d
                    where d.tenant_id = :tenantId and d.vendor_delievery_id = vd.id
                      and d.trip_id in (:tripIds) and coalesce(d.isdeleted, false) is false
                  )
                """, ctx, collidingIds);
    }

    private long countSourcePayments(MergeContext ctx, List<Integer> collidingIds, boolean inCollidingTrips) {
        if (collidingIds.isEmpty()) {
            if (inCollidingTrips) return 0L;
            return queryLong("select count(*) from demo.payment where tenant_id = :tenantId and " + ctx.partyColumn + " = :sourceId and coalesce(isdeleted, false) is false", ctx, collidingIds);
        }
        if (inCollidingTrips) {
            return queryLong("select count(*) from demo.payment where tenant_id = :tenantId and " + ctx.partyColumn + " = :sourceId and trip_id in (:tripIds) and coalesce(isdeleted, false) is false", ctx, collidingIds);
        }
        return queryLong("select count(*) from demo.payment where tenant_id = :tenantId and " + ctx.partyColumn + " = :sourceId and (trip_id is null or trip_id not in (:tripIds)) and coalesce(isdeleted, false) is false", ctx, collidingIds);
    }

    private long countSourceExpenses(MergeContext ctx, List<Integer> collidingIds) {
        if (collidingIds.isEmpty()) {
            return queryLong("select count(*) from demo.expenses where tenant_id = :tenantId and selling_party_id = :sourceId and coalesce(isdeleted, false) is false", ctx, collidingIds);
        }
        return queryLong("select count(*) from demo.expenses where tenant_id = :tenantId and selling_party_id = :sourceId and (trip_id is null or trip_id not in (:tripIds)) and coalesce(isdeleted, false) is false", ctx, collidingIds);
    }

    private long countSourceSettlements(MergeContext ctx, List<Integer> collidingIds) {
        if (collidingIds.isEmpty()) {
            return queryLong("select count(*) from demo.finance_order_settlement where tenant_id = :tenantId and " + ctx.partyColumn + " = :sourceId and coalesce(status, '') <> 'VOID'", ctx, collidingIds);
        }
        return queryLong("select count(*) from demo.finance_order_settlement where tenant_id = :tenantId and " + ctx.partyColumn + " = :sourceId and trip_id not in (:tripIds) and coalesce(status, '') <> 'VOID'", ctx, collidingIds);
    }

    private long countSourceInvoices(MergeContext ctx, List<Integer> collidingIds) {
        if (collidingIds.isEmpty()) {
            return queryLong("select count(*) from demo.delivery_invoice where tenant_id = :tenantId and selling_party_id = :sourceId and coalesce(isdeleted, false) is false", ctx, collidingIds);
        }
        return queryLong("select count(*) from demo.delivery_invoice where tenant_id = :tenantId and selling_party_id = :sourceId and trip_id not in (:tripIds) and coalesce(isdeleted, false) is false", ctx, collidingIds);
    }

    private long countLayerTransactions(MergeContext ctx) {
        String table = TYPE_BUYING.equals(ctx.partyType) ? "demo.layer_purchase" : "demo.layer_sale";
        if (!tableExists(table)) {
            return 0L;
        }
        return jdbc.sql("select count(*) from " + table + " where tenant_id = :tenantId and " + ctx.partyColumn + " = :sourceId and coalesce(isdeleted, false) is false")
                .param("tenantId", ctx.tenantId)
                .param("sourceId", ctx.source.id)
                .query(Long.class)
                .single();
    }

    private long queryLong(String sql, MergeContext ctx, Collection<Integer> tripIds) {
        var spec = jdbc.sql(sql)
                .param("tenantId", ctx.tenantId)
                .param("sourceId", ctx.source.id);
        if (sql.contains(":plannedType")) {
            spec = spec.param("plannedType", ctx.plannedRelationType);
        }
        if (sql.contains(":actualType")) {
            spec = spec.param("actualType", ctx.actualRelationType);
        }
        if (!tripIds.isEmpty() && sql.contains(":tripIds")) {
            spec = spec.param("tripIds", tripIds);
        }
        return spec.query(Long.class).single();
    }

    private boolean tableExists(String schemaTable) {
        Boolean exists = jdbc.sql("select to_regclass(:name) is not null")
                .param("name", schemaTable)
                .query(Boolean.class)
                .optional()
                .orElse(false);
        return Boolean.TRUE.equals(exists);
    }

    private MergeContext validateAndLoadContext(String partyType, PartyMergeRequest request) {
        long tenantId = TenantContext.requireTenantId();
        tenantConfService.requireFeatureEnabled(TenantConfService.PARTY_MERGE_ENABLED);
        requireOrganizationAdmin(tenantId);

        if (request == null || request.sourcePartyId() == null || request.targetPartyId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Source and target party IDs are required.");
        }
        if (Objects.equals(request.sourcePartyId(), request.targetPartyId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Source and target party must be different.");
        }

        if (TYPE_BUYING.equals(partyType)) {
            BuyingParty source = buyingPartyRepository.findById(request.sourcePartyId())
                    .filter(p -> Objects.equals(p.getTenantId(), tenantId) && !Boolean.TRUE.equals(p.getIsDeleted()))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Source buying party not found."));
            BuyingParty target = buyingPartyRepository.findById(request.targetPartyId())
                    .filter(p -> Objects.equals(p.getTenantId(), tenantId) && !Boolean.TRUE.equals(p.getIsDeleted()))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Target buying party not found."));
            return new MergeContext(
                    tenantId,
                    TYPE_BUYING,
                    "buying_party_id",
                    PLANNED_BUYING,
                    ACTUAL_BUYING,
                    new PartySnapshot(source.getId(), safe(source.getName()), safe(source.getContact()), safe(source.getLocation()), source.getOutstanding() == null ? 0 : source.getOutstanding()),
                    new PartySnapshot(target.getId(), safe(target.getName()), safe(target.getContact()), safe(target.getLocation()), target.getOutstanding() == null ? 0 : target.getOutstanding())
            );
        }

        SellingParty source = sellingPartyRepository.findById(request.sourcePartyId())
                .filter(p -> Objects.equals(p.getTenantId(), tenantId) && !Boolean.TRUE.equals(p.getIsDeleted()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Source selling party not found."));
        SellingParty target = sellingPartyRepository.findById(request.targetPartyId())
                .filter(p -> Objects.equals(p.getTenantId(), tenantId) && !Boolean.TRUE.equals(p.getIsDeleted()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Target selling party not found."));
        return new MergeContext(
                tenantId,
                TYPE_SELLING,
                "selling_party_id",
                PLANNED_SELLING,
                ACTUAL_SELLING,
                new PartySnapshot(source.getId(), safe(source.getName()), safe(source.getContact()), safe(source.getLocation()), source.getOutstanding() == null ? 0 : source.getOutstanding()),
                new PartySnapshot(target.getId(), safe(target.getName()), safe(target.getContact()), safe(target.getLocation()), target.getOutstanding() == null ? 0 : target.getOutstanding())
        );
    }

    private void requireOrganizationAdmin(long tenantId) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required.");
        }
        boolean hasAdminAuthority = auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equalsIgnoreCase(a.getAuthority()));
        if (hasAdminAuthority) {
            return;
        }
        UserAccount account = userAccounts.findByUsername(auth.getName()).orElse(null);
        if (account != null && Objects.equals(account.getTenantId() == null ? TenantContext.DEFAULT_TENANT_ID : account.getTenantId(), tenantId)) {
            if (account.getRole() == AppRole.ADMIN) {
                return;
            }
            Employee employee = account.getEmployeeId() == null
                    ? null
                    : employees.findById(account.getEmployeeId()).orElse(null);
            String resolvedRole = roleService.resolveRole(account, employee).map(Role::getName).orElse("");
            if ("Organization Admin".equalsIgnoreCase(resolvedRole)) {
                return;
            }
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only Organization Admins can merge parties.");
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }

    private record PartySnapshot(
            Integer id,
            String name,
            String contact,
            String location,
            Integer outstanding
    ) {
    }

    private record MergeContext(
            long tenantId,
            String partyType,
            String partyColumn,
            String plannedRelationType,
            String actualRelationType,
            PartySnapshot source,
            PartySnapshot target
    ) {
    }
}
