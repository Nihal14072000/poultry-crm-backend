package com.example.demo.tally.service;

import com.example.demo.entity.*;
import com.example.demo.repository.*;
import com.example.demo.security.TenantContext;
import com.example.demo.service.PartyOrderRelationService;
import com.example.demo.service.RoleService;
import com.example.demo.service.TenantConfService;
import com.example.demo.tally.dto.TallySyncDtos.*;
import com.example.demo.tally.entity.TallySyncLog;
import com.example.demo.tally.repository.TallySyncLogRepository;
import com.example.demo.tally.xml.TallyXmlBuilder;
import com.example.demo.tally.xml.TallyXmlBuilder.ParsedTallyResponse;
import com.example.demo.tally.xml.TallyXmlBuilder.PartyMaster;
import com.example.demo.tally.xml.TallyXmlBuilder.StockItemMaster;
import com.example.demo.tally.xml.TallyXmlBuilder.VoucherData;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class TallySyncService {
    public static final String ENTITY_PURCHASE = "PURCHASE";
    public static final String ENTITY_SALE = "SALE";
    public static final String ENTITY_PAYMENT = "PAYMENT";
    public static final String ENTITY_EXPENSE = "EXPENSE";

    public static final String CONF_COMPANY_NAME = "tally_company_name";
    public static final String CONF_SALES_LEDGER = "tally_sales_ledger";
    public static final String CONF_PURCHASE_LEDGER = "tally_purchase_ledger";
    public static final String CONF_CASH_LEDGER = "tally_cash_ledger";
    public static final String CONF_BANK_LEDGER = "tally_bank_ledger";

    private static final String DEFAULT_SALES_LEDGER = "Poultry Sales";
    private static final String DEFAULT_PURCHASE_LEDGER = "Poultry Purchase";
    private static final String DEFAULT_CASH_LEDGER = "Cash";
    private static final String DEFAULT_BANK_LEDGER = "Bank / UPI";

    private final JdbcClient jdbc;
    private final TallySyncLogRepository syncLogRepository;
    private final BuyingPartyRepository buyingPartyRepository;
    private final SellingPartyRepository sellingPartyRepository;
    private final OrderTypeRepository orderTypeRepository;
    private final TenantRepository tenantRepository;
    private final TenantConfService tenantConfService;
    private final UserAccountRepository userAccounts;
    private final EmployeeRepository employees;
    private final RoleService roleService;
    private final TallyXmlBuilder xmlBuilder;

    public TallySyncService(
            JdbcClient jdbc,
            TallySyncLogRepository syncLogRepository,
            BuyingPartyRepository buyingPartyRepository,
            SellingPartyRepository sellingPartyRepository,
            OrderTypeRepository orderTypeRepository,
            TenantRepository tenantRepository,
            TenantConfService tenantConfService,
            UserAccountRepository userAccounts,
            EmployeeRepository employees,
            RoleService roleService,
            TallyXmlBuilder xmlBuilder
    ) {
        this.jdbc = jdbc;
        this.syncLogRepository = syncLogRepository;
        this.buyingPartyRepository = buyingPartyRepository;
        this.sellingPartyRepository = sellingPartyRepository;
        this.orderTypeRepository = orderTypeRepository;
        this.tenantRepository = tenantRepository;
        this.tenantConfService = tenantConfService;
        this.userAccounts = userAccounts;
        this.employees = employees;
        this.roleService = roleService;
        this.xmlBuilder = xmlBuilder;
    }

    @Transactional(readOnly = true)
    public TallySyncStatusResponse getStatus() {
        long tenantId = requireFeatureAndAdmin();
        TallyConfigDto config = loadConfig(tenantId);
        long purchases = countPending(tenantId, ENTITY_PURCHASE);
        long sales = countPending(tenantId, ENTITY_SALE);
        long payments = countPending(tenantId, ENTITY_PAYMENT);
        long expenses = countPending(tenantId, ENTITY_EXPENSE);
        long synced = syncLogRepository.countByTenantIdAndStatus(tenantId, "SYNCED");
        List<TallySyncLog> failedRows = syncLogRepository.findByTenantIdAndStatusOrderBySyncedAtDesc(tenantId, "FAILED");
        List<TallySyncErrorItem> recentErrors = failedRows.stream()
                .limit(15)
                .map(r -> new TallySyncErrorItem(
                        r.getEntityType(),
                        r.getEntityId(),
                        r.getRemoteId(),
                        r.getVoucherType(),
                        r.getErrorMessage(),
                        r.getSyncedAt()))
                .toList();
        long pending = purchases + sales + payments + expenses;
        return new TallySyncStatusResponse(config, purchases, sales, payments, expenses, synced, failedRows.size(), pending, recentErrors);
    }

    @Transactional
    public TallyConfigDto saveConfig(TallyConfigDto request) {
        long tenantId = requireFeatureAndAdmin();
        String company = nonBlankOrDefault(request.companyName(),
                tenantRepository.findById(tenantId).map(Tenant::getName).orElse("Poultry CRM"));
        tenantConfService.upsertConfig(tenantId, CONF_COMPANY_NAME, company);
        tenantConfService.upsertConfig(tenantId, CONF_SALES_LEDGER, nonBlankOrDefault(request.salesLedger(), DEFAULT_SALES_LEDGER));
        tenantConfService.upsertConfig(tenantId, CONF_PURCHASE_LEDGER, nonBlankOrDefault(request.purchaseLedger(), DEFAULT_PURCHASE_LEDGER));
        tenantConfService.upsertConfig(tenantId, CONF_CASH_LEDGER, nonBlankOrDefault(request.cashLedger(), DEFAULT_CASH_LEDGER));
        tenantConfService.upsertConfig(tenantId, CONF_BANK_LEDGER, nonBlankOrDefault(request.bankLedger(), DEFAULT_BANK_LEDGER));
        return loadConfig(tenantId);
    }

    @Transactional(readOnly = true)
    public String generateMastersXml() {
        long tenantId = requireFeatureAndAdmin();
        TallyConfigDto config = loadConfig(tenantId);

        List<StockItemMaster> stockItems = new ArrayList<>();
        Set<String> seenItems = new HashSet<>();
        for (OrderType ot : orderTypeRepository.findAll()) {
            if (!Boolean.FALSE.equals(ot.getIsActive()) && !Boolean.TRUE.equals(ot.getIsDeleted()) && ot.getName() != null) {
                String name = ot.getName().trim();
                if (!name.isEmpty() && seenItems.add(name.toLowerCase())) {
                    stockItems.add(new StockItemMaster(name, TallyXmlBuilder.isBroiler(name) ? "kgs" : "nos"));
                }
            }
        }
        for (String fallback : List.of("Broiler", "Culls", "Feed")) {
            if (seenItems.add(fallback.toLowerCase())) {
                stockItems.add(new StockItemMaster(fallback, TallyXmlBuilder.isBroiler(fallback) ? "kgs" : "nos"));
            }
        }

        List<String> expenseLedgers = jdbc.sql("""
                        select distinct coalesce(nullif(btrim(category), ''), 'General Expense') as cat
                        from demo.expenses
                        where tenant_id = :tenantId
                          and coalesce(isactive, true) is true
                          and coalesce(isdeleted, false) is false
                        """)
                .param("tenantId", tenantId)
                .query(String.class)
                .list();

        LedgerNameResolver names = buildPartyLedgerNames(tenantId);
        List<PartyMaster> parties = new ArrayList<>();
        for (BuyingParty bp : buyingPartyRepository.findAll()) {
            if (Objects.equals(bp.getTenantId(), tenantId) && !Boolean.TRUE.equals(bp.getIsDeleted())) {
                BigDecimal ob = bp.getOutstanding() == null ? BigDecimal.ZERO : BigDecimal.valueOf(bp.getOutstanding());
                parties.add(new PartyMaster(names.buyingLedger(bp.getId(), bp.getName()), "Sundry Creditors", ob, bp.getContact(), bp.getLocation()));
            }
        }
        for (SellingParty sp : sellingPartyRepository.findAll()) {
            if (Objects.equals(sp.getTenantId(), tenantId) && !Boolean.TRUE.equals(sp.getIsDeleted())) {
                // Sundry Debtors debit opening balance is negative in Tally XML
                BigDecimal ob = sp.getOutstanding() == null ? BigDecimal.ZERO : BigDecimal.valueOf(sp.getOutstanding()).negate();
                parties.add(new PartyMaster(names.sellingLedger(sp.getId(), sp.getName()), "Sundry Debtors", ob, sp.getContact(), sp.getLocation()));
            }
        }

        return xmlBuilder.buildMastersXml(config, stockItems, expenseLedgers, parties);
    }

    @Transactional(readOnly = true)
    public TallyVoucherBatchResponse getNextVoucherBatch(int batchSize) {
        long tenantId = requireFeatureAndAdmin();
        int safeSize = Math.min(Math.max(batchSize, 1), 500);
        TallyConfigDto config = loadConfig(tenantId);
        LedgerNameResolver names = buildPartyLedgerNames(tenantId);

        List<VoucherData> collected = new ArrayList<>();
        collectPurchases(tenantId, safeSize, names, collected);
        if (collected.size() < safeSize) {
            collectSales(tenantId, safeSize - collected.size(), names, collected);
        }
        if (collected.size() < safeSize) {
            collectPayments(tenantId, safeSize - collected.size(), config, names, collected);
        }
        if (collected.size() < safeSize) {
            collectExpenses(tenantId, safeSize - collected.size(), config, collected);
        }

        collected.sort(Comparator.comparing(VoucherData::date).thenComparing(VoucherData::entityType).thenComparing(VoucherData::entityId));

        if (collected.isEmpty()) {
            return new TallyVoucherBatchResponse("", 0, false, List.of());
        }

        String xml = xmlBuilder.buildVouchersXml(config, collected);
        List<TallyBatchEntityRef> refs = collected.stream()
                .map(v -> new TallyBatchEntityRef(v.entityType(), v.entityId(), v.remoteId(), v.voucherType()))
                .toList();
        long totalPending = countPending(tenantId, ENTITY_PURCHASE)
                + countPending(tenantId, ENTITY_SALE)
                + countPending(tenantId, ENTITY_PAYMENT)
                + countPending(tenantId, ENTITY_EXPENSE);
        boolean hasMore = totalPending > collected.size();
        return new TallyVoucherBatchResponse(xml, collected.size(), hasMore, refs);
    }

    @Transactional
    public TallyAckResultResponse acknowledgeBatch(TallyAckRequest request) {
        long tenantId = requireFeatureAndAdmin();
        if (request == null || request.entities() == null || request.entities().isEmpty()) {
            long rem = totalPendingCount(tenantId);
            return new TallyAckResultResponse(0, 0, 0, null, rem);
        }

        ParsedTallyResponse parsed;
        String status;
        String errorMsg = null;
        if (request.transportError() != null && !request.transportError().isBlank()) {
            parsed = new ParsedTallyResponse(0, 0, request.entities().size(), request.transportError().trim());
            status = "FAILED";
            errorMsg = truncate(request.transportError().trim(), 1000);
        } else {
            parsed = xmlBuilder.parseResponse(request.tallyResponseXml());
            if (parsed.errors() > 0) {
                status = "FAILED";
                errorMsg = truncate(parsed.lineError() != null ? parsed.lineError() : "Tally reported " + parsed.errors() + " error(s).", 1000);
            } else {
                status = "SYNCED";
            }
        }

        LocalDateTime now = LocalDateTime.now();
        for (TallyBatchEntityRef ref : request.entities()) {
            TallySyncLog log = syncLogRepository
                    .findByTenantIdAndEntityTypeAndEntityId(tenantId, ref.entityType(), ref.entityId())
                    .orElseGet(TallySyncLog::new);
            log.setTenantId(tenantId);
            log.setEntityType(ref.entityType());
            log.setEntityId(ref.entityId());
            log.setRemoteId(ref.remoteId());
            log.setVoucherType(ref.voucherType());
            log.setStatus(status);
            log.setErrorMessage(errorMsg);
            log.setSyncedAt(now);
            syncLogRepository.save(log);
        }

        return new TallyAckResultResponse(parsed.created(), parsed.altered(), parsed.errors(), errorMsg, totalPendingCount(tenantId));
    }

    @Transactional
    public void resetSyncLog() {
        long tenantId = requireFeatureAndAdmin();
        syncLogRepository.deleteByTenantId(tenantId);
    }

    public String buildSyncScript(String apiBaseUrl) {
        requireFeatureAndAdmin();
        String base = (apiBaseUrl == null || apiBaseUrl.isBlank()) ? "http://localhost:8080/api" : apiBaseUrl.replaceAll("/+$", "");
        return """
                param(
                    [string]$CrmApiBase = "%s",
                    [string]$TallyUrl = "http://127.0.0.1:9000",
                    [int]$BatchSize = 250
                )
                $ErrorActionPreference = "Stop"

                Write-Host "=== EasyLedger -> TallyPrime Sync ===" -ForegroundColor Cyan
                $username = Read-Host "CRM Username"
                $secPass = Read-Host "CRM Password" -AsSecureString
                $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secPass)
                $password = [Runtime.InteropServices.Marshal]::PtrToStringAuto($bstr)
                [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr)

                $pair = "${username}:${password}"
                $encoded = [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($pair))
                $headers = @{ Authorization = "Basic $encoded" }

                Write-Host "Checking TallyPrime at $TallyUrl ..."
                try {
                    Invoke-WebRequest -Uri $TallyUrl -Method Get -TimeoutSec 5 | Out-Null
                } catch {
                    Write-Host "WARNING: Could not ping TallyPrime at $TallyUrl. Ensure TallyPrime is open with Gateway HTTP server enabled on port 9000." -ForegroundColor Yellow
                }

                Write-Host "1/2 Syncing Masters (Units, Stock Items, Ledgers)..." -ForegroundColor Green
                $mastersXml = (Invoke-WebRequest -Uri "$CrmApiBase/tally/sync/masters" -Headers $headers -Method Get).Content
                $mastersResp = Invoke-WebRequest -Uri $TallyUrl -Method Post -ContentType "application/xml" -Body ([Text.Encoding]::UTF8.GetBytes($mastersXml))
                Write-Host "Tally Masters Response:"
                Write-Host $mastersResp.Content

                Write-Host "2/2 Syncing Vouchers..." -ForegroundColor Green
                $batchNo = 0
                while ($true) {
                    $batch = Invoke-RestMethod -Uri "$CrmApiBase/tally/sync/vouchers?batchSize=$BatchSize" -Headers $headers -Method Get
                    if (-not $batch.voucherCount -or $batch.voucherCount -eq 0) {
                        Write-Host "All vouchers synced!" -ForegroundColor Cyan
                        break
                    }
                    $batchNo++
                    Write-Host "Pushing batch #$batchNo ($($batch.voucherCount) vouchers)..."
                    $respXml = $null
                    $errMsg = $null
                    try {
                        $tallyResp = Invoke-WebRequest -Uri $TallyUrl -Method Post -ContentType "application/xml" -Body ([Text.Encoding]::UTF8.GetBytes($batch.xml))
                        $respXml = $tallyResp.Content
                    } catch {
                        $errMsg = $_.Exception.Message
                    }
                    $ackBody = @{
                        entities = $batch.entities
                        tallyResponseXml = $respXml
                        transportError = $errMsg
                    } | ConvertTo-Json -Depth 5
                    $ackRes = Invoke-RestMethod -Uri "$CrmApiBase/tally/sync/ack" -Headers $headers -Method Post -ContentType "application/json" -Body $ackBody
                    Write-Host "Ack -> Created: $($ackRes.created), Altered: $($ackRes.altered), Errors: $($ackRes.errors), Remaining: $($ackRes.remainingPending)"
                    if ($ackRes.errors -gt 0) {
                        Write-Host "Tally Error: $($ackRes.lineError)" -ForegroundColor Red
                        break
                    }
                    if (-not $batch.hasMore) {
                        Write-Host "All vouchers synced!" -ForegroundColor Cyan
                        break
                    }
                }
                Read-Host "Press Enter to close"
                """.formatted(base);
    }

    private void collectPurchases(long tenantId, int limit, LedgerNameResolver names, List<VoucherData> out) {
        String sql = """
                select
                    o.id as entity_id,
                    coalesce(t."date", cast(o.createdate as date)) as tx_date,
                    p.id as party_id,
                    p.name as party_name,
                    t.trip_number as trip_number,
                    coalesce(nullif(btrim(ot.name), ''), 'Broiler') as item_name,
                    o.qty as qty,
                    o.weight as weight,
                    o.rate as rate,
                    coalesce(o.total, coalesce(o.weight, 0) * coalesce(o.rate, 0)) as amount
                from (
                    select distinct por.party_id, por.order_id
                    from demo.party_order_relation por
                    where por.tenant_id = :tenantId
                      and por.party_type = :relType
                      and coalesce(por.is_active, true) is true
                      and coalesce(por.is_deleted, false) is false
                ) links
                join demo."order" o
                  on o.id = links.order_id
                 and o.tenant_id = :tenantId
                 and coalesce(o.isactive, true) is true
                 and coalesce(o.isdeleted, false) is false
                join demo.buying_party p
                  on p.id = links.party_id
                 and p.tenant_id = :tenantId
                 and coalesce(p.isdeleted, false) is false
                left join demo.order_type ot on ot.id = o.order_type_id
                left join demo.trip t on t.trip_id = o.trip_id and t.tenant_id = :tenantId
                left join demo.tally_sync_log l
                  on l.tenant_id = :tenantId and l.entity_type = 'PURCHASE' and l.entity_id = o.id
                where (t.trip_id is null or coalesce(t.status, '') <> 'Deleted')
                  and coalesce(o.total, coalesce(o.weight, 0) * coalesce(o.rate, 0)) > 0
                  and (l.id is null or l.status <> 'SYNCED')
                order by coalesce(t."date", cast(o.createdate as date)) asc nulls last, o.id asc
                limit :limit
                """;
        List<VoucherData> rows = jdbc.sql(sql)
                .param("tenantId", tenantId)
                .param("relType", PartyOrderRelationService.SUPPLIER_PICKUP_PARTY_TYPE)
                .param("limit", limit)
                .query((rs, n) -> {
                    int id = rs.getInt("entity_id");
                    Date d = rs.getDate("tx_date");
                    String item = rs.getString("item_name");
                    String tripNo = rs.getString("trip_number");
                    return new VoucherData(
                            ENTITY_PURCHASE,
                            id,
                            "CRM-PUR-" + id,
                            "Purchase",
                            d != null ? d.toLocalDate() : LocalDate.now(),
                            names.buyingLedger((Integer) rs.getObject("party_id"), rs.getString("party_name")),
                            tripNo != null ? tripNo + "-P" + id : "P-" + id,
                            tripNo,
                            tripNo != null ? "Supplier pickup (" + tripNo + ")" : "Supplier pickup",
                            null,
                            item,
                            (Integer) rs.getObject("qty"),
                            rs.getBigDecimal("weight"),
                            rs.getBigDecimal("rate"),
                            rs.getBigDecimal("amount"),
                            TallyXmlBuilder.isBroiler(item)
                    );
                })
                .list();
        out.addAll(rows);
    }

    private void collectSales(long tenantId, int limit, LedgerNameResolver names, List<VoucherData> out) {
        String sql = """
                select
                    o.id as entity_id,
                    coalesce(t."date", cast(o.createdate as date)) as tx_date,
                    p.id as party_id,
                    p.name as party_name,
                    t.trip_number as trip_number,
                    (select max(vd.bill_number)
                     from demo.vendor_delievery vd
                     where vd.tenant_id = :tenantId
                       and vd.actual_order_id = o.id
                       and coalesce(vd.isdeleted, false) is false) as bill_number,
                    coalesce(nullif(btrim(ot.name), ''), 'Broiler') as item_name,
                    o.qty as qty,
                    o.weight as weight,
                    o.rate as rate,
                    coalesce(o.total, coalesce(o.weight, 0) * coalesce(o.rate, 0)) as amount
                from (
                    select distinct por.party_id, por.order_id
                    from demo.party_order_relation por
                    where por.tenant_id = :tenantId
                      and por.party_type = :relType
                      and coalesce(por.is_active, true) is true
                      and coalesce(por.is_deleted, false) is false
                ) links
                join demo."order" o
                  on o.id = links.order_id
                 and o.tenant_id = :tenantId
                 and coalesce(o.isactive, true) is true
                 and coalesce(o.isdeleted, false) is false
                join demo.selling_party p
                  on p.id = links.party_id
                 and p.tenant_id = :tenantId
                 and coalesce(p.isdeleted, false) is false
                left join demo.order_type ot on ot.id = o.order_type_id
                left join demo.trip t on t.trip_id = o.trip_id and t.tenant_id = :tenantId
                left join demo.tally_sync_log l
                  on l.tenant_id = :tenantId and l.entity_type = 'SALE' and l.entity_id = o.id
                where (t.trip_id is null or coalesce(t.status, '') <> 'Deleted')
                  and coalesce(o.total, coalesce(o.weight, 0) * coalesce(o.rate, 0)) > 0
                  and (l.id is null or l.status <> 'SYNCED')
                order by coalesce(t."date", cast(o.createdate as date)) asc nulls last, o.id asc
                limit :limit
                """;
        List<VoucherData> rows = jdbc.sql(sql)
                .param("tenantId", tenantId)
                .param("relType", PartyOrderRelationService.VENDOR_DELIVERY_PARTY_TYPE)
                .param("limit", limit)
                .query((rs, n) -> {
                    int id = rs.getInt("entity_id");
                    Date d = rs.getDate("tx_date");
                    String item = rs.getString("item_name");
                    String bill = rs.getString("bill_number");
                    String tripNo = rs.getString("trip_number");
                    String vchNo = (bill != null && !bill.isBlank()) ? bill.trim() : ("S-" + id);
                    return new VoucherData(
                            ENTITY_SALE,
                            id,
                            "CRM-SAL-" + id,
                            "Sales",
                            d != null ? d.toLocalDate() : LocalDate.now(),
                            names.sellingLedger((Integer) rs.getObject("party_id"), rs.getString("party_name")),
                            vchNo,
                            tripNo,
                            tripNo != null ? "Vendor delivery (" + tripNo + ")" : "Vendor delivery",
                            null,
                            item,
                            (Integer) rs.getObject("qty"),
                            rs.getBigDecimal("weight"),
                            rs.getBigDecimal("rate"),
                            rs.getBigDecimal("amount"),
                            TallyXmlBuilder.isBroiler(item)
                    );
                })
                .list();
        out.addAll(rows);
    }

    private void collectPayments(long tenantId, int limit, TallyConfigDto config, LedgerNameResolver names, List<VoucherData> out) {
        String sql = """
                select
                    p.id as entity_id,
                    coalesce(p.payment_date, cast(p.create_date as date)) as tx_date,
                    p.payment_type as payment_type,
                    p.payment_method as payment_method,
                    p.amount as amount,
                    p.external_reference as ext_ref,
                    p.note as note,
                    bp.id as bp_id,
                    bp.name as bp_name,
                    sp.id as sp_id,
                    sp.name as sp_name
                from demo.payment p
                left join demo.buying_party bp on bp.id = p.buying_party_id and bp.tenant_id = :tenantId
                left join demo.selling_party sp on sp.id = p.selling_party_id and sp.tenant_id = :tenantId
                left join demo.tally_sync_log l
                  on l.tenant_id = :tenantId and l.entity_type = 'PAYMENT' and l.entity_id = p.id
                where p.tenant_id = :tenantId
                  and coalesce(p.isactive, true) is true
                  and coalesce(p.isdeleted, false) is false
                  and upper(coalesce(p.status, '')) = 'COMPLETED'
                  and coalesce(p.amount, 0) > 0
                  and (bp.id is not null or sp.id is not null)
                  and (l.id is null or l.status <> 'SYNCED')
                order by coalesce(p.payment_date, cast(p.create_date as date)) asc nulls last, p.id asc
                limit :limit
                """;
        List<VoucherData> rows = jdbc.sql(sql)
                .param("tenantId", tenantId)
                .param("limit", limit)
                .query((rs, n) -> {
                    int id = rs.getInt("entity_id");
                    Date d = rs.getDate("tx_date");
                    String type = rs.getString("payment_type");
                    boolean isReceipt = "BUYER_RECEIPT".equalsIgnoreCase(type) || rs.getObject("sp_id") != null;
                    String vchType = isReceipt ? "Receipt" : "Payment";
                    String partyLedger = isReceipt
                            ? names.sellingLedger((Integer) rs.getObject("sp_id"), rs.getString("sp_name"))
                            : names.buyingLedger((Integer) rs.getObject("bp_id"), rs.getString("bp_name"));
                    String method = rs.getString("payment_method");
                    String contra = "CASH".equalsIgnoreCase(method) ? config.cashLedger() : config.bankLedger();
                    String ref = rs.getString("ext_ref");
                    String note = rs.getString("note");
                    String narration = buildNarration(method, ref, note);
                    return new VoucherData(
                            ENTITY_PAYMENT,
                            id,
                            "CRM-PAY-" + id,
                            vchType,
                            d != null ? d.toLocalDate() : LocalDate.now(),
                            partyLedger,
                            "PAY-" + id,
                            ref,
                            narration,
                            contra,
                            null,
                            null,
                            null,
                            null,
                            rs.getBigDecimal("amount"),
                            false
                    );
                })
                .list();
        out.addAll(rows);
    }

    private void collectExpenses(long tenantId, int limit, TallyConfigDto config, List<VoucherData> out) {
        String sql = """
                select
                    e.id as entity_id,
                    coalesce(e.expense_date, cast(e.create_date as date)) as tx_date,
                    coalesce(nullif(btrim(e.category), ''), 'General Expense') as category,
                    e.note as note,
                    e.amount as amount,
                    t.trip_number as trip_number
                from demo.expenses e
                left join demo.trip t on t.trip_id = e.trip_id and t.tenant_id = :tenantId
                left join demo.tally_sync_log l
                  on l.tenant_id = :tenantId and l.entity_type = 'EXPENSE' and l.entity_id = e.id
                where e.tenant_id = :tenantId
                  and coalesce(e.isactive, true) is true
                  and coalesce(e.isdeleted, false) is false
                  and coalesce(e.amount, 0) > 0
                  and (t.trip_id is null or coalesce(t.status, '') <> 'Deleted')
                  and (l.id is null or l.status <> 'SYNCED')
                order by coalesce(e.expense_date, cast(e.create_date as date)) asc nulls last, e.id asc
                limit :limit
                """;
        List<VoucherData> rows = jdbc.sql(sql)
                .param("tenantId", tenantId)
                .param("limit", limit)
                .query((rs, n) -> {
                    int id = rs.getInt("entity_id");
                    Date d = rs.getDate("tx_date");
                    String cat = rs.getString("category");
                    String tripNo = rs.getString("trip_number");
                    String note = rs.getString("note");
                    String narration = (tripNo != null ? tripNo + " - " : "") + (note != null ? note : cat);
                    return new VoucherData(
                            ENTITY_EXPENSE,
                            id,
                            "CRM-EXP-" + id,
                            "Payment",
                            d != null ? d.toLocalDate() : LocalDate.now(),
                            cat,
                            "EXP-" + id,
                            tripNo,
                            narration,
                            config.cashLedger(),
                            null,
                            null,
                            null,
                            null,
                            rs.getBigDecimal("amount"),
                            false
                    );
                })
                .list();
        out.addAll(rows);
    }

    private long countPending(long tenantId, String entityType) {
        String sql = switch (entityType) {
            case ENTITY_PURCHASE -> """
                    select count(*)
                    from (select distinct por.party_id, por.order_id from demo.party_order_relation por
                          where por.tenant_id = :tenantId and por.party_type = 'SUPPLIER_PICKUP'
                            and coalesce(por.is_active, true) is true and coalesce(por.is_deleted, false) is false) links
                    join demo."order" o on o.id = links.order_id and o.tenant_id = :tenantId
                     and coalesce(o.isactive, true) is true and coalesce(o.isdeleted, false) is false
                    join demo.buying_party p on p.id = links.party_id and p.tenant_id = :tenantId and coalesce(p.isdeleted, false) is false
                    left join demo.trip t on t.trip_id = o.trip_id and t.tenant_id = :tenantId
                    left join demo.tally_sync_log l on l.tenant_id = :tenantId and l.entity_type = 'PURCHASE' and l.entity_id = o.id
                    where (t.trip_id is null or coalesce(t.status, '') <> 'Deleted')
                      and coalesce(o.total, coalesce(o.weight, 0) * coalesce(o.rate, 0)) > 0
                      and (l.id is null or l.status <> 'SYNCED')
                    """;
            case ENTITY_SALE -> """
                    select count(*)
                    from (select distinct por.party_id, por.order_id from demo.party_order_relation por
                          where por.tenant_id = :tenantId and por.party_type = 'VENDOR_DELIVERY'
                            and coalesce(por.is_active, true) is true and coalesce(por.is_deleted, false) is false) links
                    join demo."order" o on o.id = links.order_id and o.tenant_id = :tenantId
                     and coalesce(o.isactive, true) is true and coalesce(o.isdeleted, false) is false
                    join demo.selling_party p on p.id = links.party_id and p.tenant_id = :tenantId and coalesce(p.isdeleted, false) is false
                    left join demo.trip t on t.trip_id = o.trip_id and t.tenant_id = :tenantId
                    left join demo.tally_sync_log l on l.tenant_id = :tenantId and l.entity_type = 'SALE' and l.entity_id = o.id
                    where (t.trip_id is null or coalesce(t.status, '') <> 'Deleted')
                      and coalesce(o.total, coalesce(o.weight, 0) * coalesce(o.rate, 0)) > 0
                      and (l.id is null or l.status <> 'SYNCED')
                    """;
            case ENTITY_PAYMENT -> """
                    select count(*)
                    from demo.payment p
                    left join demo.tally_sync_log l on l.tenant_id = :tenantId and l.entity_type = 'PAYMENT' and l.entity_id = p.id
                    where p.tenant_id = :tenantId
                      and coalesce(p.isactive, true) is true and coalesce(p.isdeleted, false) is false
                      and upper(coalesce(p.status, '')) = 'COMPLETED'
                      and coalesce(p.amount, 0) > 0
                      and (p.buying_party_id is not null or p.selling_party_id is not null)
                      and (l.id is null or l.status <> 'SYNCED')
                    """;
            case ENTITY_EXPENSE -> """
                    select count(*)
                    from demo.expenses e
                    left join demo.trip t on t.trip_id = e.trip_id and t.tenant_id = :tenantId
                    left join demo.tally_sync_log l on l.tenant_id = :tenantId and l.entity_type = 'EXPENSE' and l.entity_id = e.id
                    where e.tenant_id = :tenantId
                      and coalesce(e.isactive, true) is true and coalesce(e.isdeleted, false) is false
                      and coalesce(e.amount, 0) > 0
                      and (t.trip_id is null or coalesce(t.status, '') <> 'Deleted')
                      and (l.id is null or l.status <> 'SYNCED')
                    """;
            default -> throw new IllegalArgumentException("Unknown entityType: " + entityType);
        };
        Long val = jdbc.sql(sql).param("tenantId", tenantId).query(Long.class).single();
        return val == null ? 0L : val;
    }

    private long totalPendingCount(long tenantId) {
        return countPending(tenantId, ENTITY_PURCHASE)
                + countPending(tenantId, ENTITY_SALE)
                + countPending(tenantId, ENTITY_PAYMENT)
                + countPending(tenantId, ENTITY_EXPENSE);
    }

    private LedgerNameResolver buildPartyLedgerNames(long tenantId) {
        Set<String> buyingLower = new HashSet<>();
        Set<String> sellingLower = new HashSet<>();
        for (BuyingParty bp : buyingPartyRepository.findAll()) {
            if (Objects.equals(bp.getTenantId(), tenantId) && !Boolean.TRUE.equals(bp.getIsDeleted()) && bp.getName() != null) {
                buyingLower.add(bp.getName().trim().toLowerCase());
            }
        }
        for (SellingParty sp : sellingPartyRepository.findAll()) {
            if (Objects.equals(sp.getTenantId(), tenantId) && !Boolean.TRUE.equals(sp.getIsDeleted()) && sp.getName() != null) {
                sellingLower.add(sp.getName().trim().toLowerCase());
            }
        }
        return new LedgerNameResolver(buyingLower, sellingLower);
    }

    private record LedgerNameResolver(Set<String> buyingLower, Set<String> sellingLower) {
        String buyingLedger(Integer id, String rawName) {
            String base = rawName == null || rawName.isBlank() ? "Supplier #" + id : rawName.trim();
            return sellingLower.contains(base.toLowerCase()) ? base + " (Supplier)" : base;
        }

        String sellingLedger(Integer id, String rawName) {
            String base = rawName == null || rawName.isBlank() ? "Customer #" + id : rawName.trim();
            return buyingLower.contains(base.toLowerCase()) ? base + " (Customer)" : base;
        }
    }

    private TallyConfigDto loadConfig(long tenantId) {
        String defaultCompany = tenantRepository.findById(tenantId).map(Tenant::getName).orElse("Poultry CRM");
        return new TallyConfigDto(
                tenantConfService.findStringConfig(tenantId, CONF_COMPANY_NAME).orElse(defaultCompany),
                tenantConfService.findStringConfig(tenantId, CONF_SALES_LEDGER).orElse(DEFAULT_SALES_LEDGER),
                tenantConfService.findStringConfig(tenantId, CONF_PURCHASE_LEDGER).orElse(DEFAULT_PURCHASE_LEDGER),
                tenantConfService.findStringConfig(tenantId, CONF_CASH_LEDGER).orElse(DEFAULT_CASH_LEDGER),
                tenantConfService.findStringConfig(tenantId, CONF_BANK_LEDGER).orElse(DEFAULT_BANK_LEDGER)
        );
    }

    private long requireFeatureAndAdmin() {
        long tenantId = TenantContext.requireTenantId();
        tenantConfService.requireFeatureEnabled(TenantConfService.TALLY_SYNC_ENABLED);
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required.");
        }
        UserAccount account = userAccounts.findByUsername(auth.getName()).orElse(null);
        if (account != null && Objects.equals(account.getTenantId() == null ? TenantContext.DEFAULT_TENANT_ID : account.getTenantId(), tenantId)) {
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
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only Organization Admins can access Tally sync.");
    }

    private static String nonBlankOrDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private static String buildNarration(String method, String ref, String note) {
        List<String> parts = new ArrayList<>();
        if (method != null && !method.isBlank()) parts.add(method.trim());
        if (ref != null && !ref.isBlank()) parts.add("Ref: " + ref.trim());
        if (note != null && !note.isBlank()) parts.add(note.trim());
        return String.join(" | ", parts);
    }

    private static String truncate(String s, int maxLen) {
        return s.length() <= maxLen ? s : s.substring(0, maxLen);
    }
}
