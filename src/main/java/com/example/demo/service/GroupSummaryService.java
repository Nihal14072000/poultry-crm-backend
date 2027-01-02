package com.example.demo.service;

import com.example.demo.entity.AppRole;
import com.example.demo.entity.Employee;
import com.example.demo.entity.Role;
import com.example.demo.entity.Tenant;
import com.example.demo.entity.UserAccount;
import com.example.demo.report.GroupSummaryExcelWriter;
import com.example.demo.repository.EmployeeRepository;
import com.example.demo.repository.TenantRepository;
import com.example.demo.repository.UserAccountRepository;
import com.example.demo.security.TenantContext;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.OutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Tally-style Group Summary service aggregating per-party Opening Balance,
 * period Transactions (Debit / Credit), Closing Balance, and Grand Total.
 */
@Service
public class GroupSummaryService {
    public static final String GROUP_DEBTORS = "DEBTORS";
    public static final String GROUP_CREDITORS = "CREDITORS";

    public record GroupSummaryRow(
            Integer partyId,
            String partyName,
            BigDecimal openingBalance,
            BigDecimal debit,
            BigDecimal credit,
            BigDecimal closingBalance,
            BigDecimal highLowBalance
    ) {}

    public record GroupSummaryTotals(
            BigDecimal openingBalance,
            BigDecimal debit,
            BigDecimal credit,
            BigDecimal closingBalance,
            BigDecimal highLowBalance
    ) {}

    public record GroupSummaryPageResponse(
            String group,
            String groupLabel,
            LocalDate fromDate,
            LocalDate toDate,
            List<GroupSummaryRow> items,
            int page,
            int size,
            long totalElements,
            int totalPages,
            GroupSummaryTotals grandTotal
    ) {}

    private record GroupSpec(
            String group,
            String groupLabel,
            String partyTable,
            String relType,
            String paymentPartyCol,
            boolean isDebtors
    ) {}

    private final JdbcClient jdbc;
    private final TenantConfService tenantConfService;
    private final TenantRepository tenantRepository;
    private final UserAccountRepository userAccounts;
    private final EmployeeRepository employees;
    private final RoleService roleService;
    private final GroupSummaryExcelWriter excelWriter;

    public GroupSummaryService(
            JdbcClient jdbc,
            TenantConfService tenantConfService,
            TenantRepository tenantRepository,
            UserAccountRepository userAccounts,
            EmployeeRepository employees,
            RoleService roleService,
            GroupSummaryExcelWriter excelWriter
    ) {
        this.jdbc = jdbc;
        this.tenantConfService = tenantConfService;
        this.tenantRepository = tenantRepository;
        this.userAccounts = userAccounts;
        this.employees = employees;
        this.roleService = roleService;
        this.excelWriter = excelWriter;
    }

    @Transactional(readOnly = true)
    public GroupSummaryPageResponse getGroupSummary(
            String group,
            LocalDate fromDate,
            LocalDate toDate,
            String search,
            int page,
            int size
    ) {
        long tenantId = requireFeatureAndAdmin();
        validateDates(fromDate, toDate);
        GroupSpec spec = resolveGroupSpec(group);
        String trimmedSearch = search == null ? "" : search.trim();
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        int offset = safePage * safeSize;

        String cteSql = buildPartyBalancesCte(spec);

        SummaryStats stats = jdbc.sql(cteSql + """
                        select
                            count(*) as total_count,
                            coalesce(sum(opening_balance), 0) as sum_opening,
                            coalesce(sum(debit), 0) as sum_debit,
                            coalesce(sum(credit), 0) as sum_credit,
                            coalesce(sum(closing_balance), 0) as sum_closing
                        from party_balances
                        """)
                .param("tenantId", tenantId)
                .param("relType", spec.relType())
                .param("fromDate", fromDate)
                .param("toDate", toDate)
                .param("search", trimmedSearch)
                .query((rs, rowNum) -> {
                        BigDecimal sumOpening = scale2(rs.getBigDecimal("sum_opening"));
                        BigDecimal sumDebit = scale2(rs.getBigDecimal("sum_debit"));
                        BigDecimal sumCredit = scale2(rs.getBigDecimal("sum_credit"));
                        BigDecimal sumClosing = scale2(rs.getBigDecimal("sum_closing"));
                        return new SummaryStats(
                                rs.getLong("total_count"),
                                new GroupSummaryTotals(
                                        sumOpening,
                                        sumDebit,
                                        sumCredit,
                                        sumClosing,
                                        sumClosing.subtract(sumOpening).setScale(2, RoundingMode.HALF_UP)
                                )
                        );
                })
                .single();

        List<GroupSummaryRow> items = jdbc.sql(cteSql + """
                        select party_id, party_name, opening_balance, debit, credit, closing_balance
                        from party_balances
                        order by lower(coalesce(party_name, '')) asc, party_id asc
                        limit :limit offset :offset
                        """)
                .param("tenantId", tenantId)
                .param("relType", spec.relType())
                .param("fromDate", fromDate)
                .param("toDate", toDate)
                .param("search", trimmedSearch)
                .param("limit", safeSize)
                .param("offset", offset)
                .query((rs, rowNum) -> mapRow(rs.getInt("party_id"), rs.getString("party_name"),
                        rs.getBigDecimal("opening_balance"), rs.getBigDecimal("debit"),
                        rs.getBigDecimal("credit"), rs.getBigDecimal("closing_balance")))
                .list();

        long totalElements = stats.totalCount();
        int totalPages = totalElements == 0 ? 0 : (int) ((totalElements + safeSize - 1) / safeSize);

        return new GroupSummaryPageResponse(
                spec.group(),
                spec.groupLabel(),
                fromDate,
                toDate,
                items,
                safePage,
                safeSize,
                totalElements,
                totalPages,
                stats.grandTotal()
        );
    }

    @Transactional(readOnly = true)
    public void streamGroupSummaryExcel(
            String group,
            LocalDate fromDate,
            LocalDate toDate,
            String search,
            OutputStream out
    ) {
        long tenantId = requireFeatureAndAdmin();
        validateDates(fromDate, toDate);
        GroupSpec spec = resolveGroupSpec(group);
        String trimmedSearch = search == null ? "" : search.trim();

        String defaultCompany = tenantRepository.findById(tenantId).map(Tenant::getName).orElse("Poultry CRM");
        String companyName = tenantConfService.findStringConfig(tenantId, "ledger_company_name").orElse(defaultCompany);

        String cteSql = buildPartyBalancesCte(spec);
        List<GroupSummaryRow> rows = jdbc.sql(cteSql + """
                        select party_id, party_name, opening_balance, debit, credit, closing_balance
                        from party_balances
                        order by lower(coalesce(party_name, '')) asc, party_id asc
                        """)
                .param("tenantId", tenantId)
                .param("relType", spec.relType())
                .param("fromDate", fromDate)
                .param("toDate", toDate)
                .param("search", trimmedSearch)
                .query((rs, rowNum) -> mapRow(rs.getInt("party_id"), rs.getString("party_name"),
                        rs.getBigDecimal("opening_balance"), rs.getBigDecimal("debit"),
                        rs.getBigDecimal("credit"), rs.getBigDecimal("closing_balance")))
                .list();

        BigDecimal sumOpening = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal sumDebit = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal sumCredit = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal sumClosing = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        try (GroupSummaryExcelWriter.ExcelStreamSession sheet = excelWriter.openStream(
                out, companyName, spec.groupLabel(), fromDate, toDate)) {
            for (GroupSummaryRow row : rows) {
                sheet.addRow(row);
                sumOpening = sumOpening.add(row.openingBalance());
                sumDebit = sumDebit.add(row.debit());
                sumCredit = sumCredit.add(row.credit());
                sumClosing = sumClosing.add(row.closingBalance());
            }
            sheet.finish(
                    rows.size(),
                    sumOpening,
                    sumDebit,
                    sumCredit,
                    sumClosing,
                    sumClosing.subtract(sumOpening).setScale(2, RoundingMode.HALF_UP)
            );
        }
    }

    private record SummaryStats(long totalCount, GroupSummaryTotals grandTotal) {}

    private static GroupSummaryRow mapRow(
            int partyId,
            String partyName,
            BigDecimal opening,
            BigDecimal debit,
            BigDecimal credit,
            BigDecimal closing
    ) {
        BigDecimal scaledOpening = scale2(opening);
        BigDecimal scaledClosing = scale2(closing);
        return new GroupSummaryRow(
                partyId,
                partyName,
                scaledOpening,
                scale2(debit),
                scale2(credit),
                scaledClosing,
                scaledClosing.subtract(scaledOpening).setScale(2, RoundingMode.HALF_UP)
        );
    }

    private static BigDecimal scale2(BigDecimal value) {
        return value == null
                ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                : value.setScale(2, RoundingMode.HALF_UP);
    }

    private static GroupSpec resolveGroupSpec(String raw) {
        String normalized = raw == null ? GROUP_DEBTORS : raw.trim().toUpperCase(Locale.ROOT);
        if (GROUP_CREDITORS.equals(normalized) || "BUYING".equals(normalized) || "SUNDRY_CREDITORS".equals(normalized)) {
            return new GroupSpec(
                    GROUP_CREDITORS,
                    "Sundry Creditors",
                    "demo.buying_party",
                    PartyOrderRelationService.SUPPLIER_PICKUP_PARTY_TYPE,
                    "buying_party_id",
                    false
            );
        }
        return new GroupSpec(
                GROUP_DEBTORS,
                "Sundry Debtors",
                "demo.selling_party",
                PartyOrderRelationService.VENDOR_DELIVERY_PARTY_TYPE,
                "selling_party_id",
                true
        );
    }

    private static String buildPartyBalancesCte(GroupSpec spec) {
        String baseNetExpr = "coalesce(pt.outstanding, 0) + coalesce(oa.orders_before, 0) - coalesce(pa.payments_before, 0)";
        String openingExpr = spec.isDebtors() ? baseNetExpr : "-(" + baseNetExpr + ")";
        String debitExpr = spec.isDebtors() ? "coalesce(oa.orders_period, 0)" : "coalesce(pa.payments_period, 0)";
        String creditExpr = spec.isDebtors() ? "coalesce(pa.payments_period, 0)" : "coalesce(oa.orders_period, 0)";

        return """
                with order_agg as (
                    select
                        links.party_id,
                        coalesce(sum(case when coalesce(t."date", cast(o.createdate as date)) < :fromDate
                                          then coalesce(o.total, coalesce(o.weight, 0) * coalesce(o.rate, 0)) else 0 end), 0) as orders_before,
                        coalesce(sum(case when coalesce(t."date", cast(o.createdate as date)) between :fromDate and :toDate
                                          then coalesce(o.total, coalesce(o.weight, 0) * coalesce(o.rate, 0)) else 0 end), 0) as orders_period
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
                    left join demo.trip t
                      on t.trip_id = o.trip_id
                     and t.tenant_id = :tenantId
                    where (t.trip_id is null or coalesce(t.status, '') <> 'Deleted')
                      and coalesce(t."date", cast(o.createdate as date)) <= :toDate
                    group by links.party_id
                ),
                payment_agg as (
                    select
                        p.%s as party_id,
                        coalesce(sum(case when coalesce(p.payment_date, cast(p.create_date as date)) < :fromDate
                                          then coalesce(p.amount, 0) else 0 end), 0) as payments_before,
                        coalesce(sum(case when coalesce(p.payment_date, cast(p.create_date as date)) between :fromDate and :toDate
                                          then coalesce(p.amount, 0) else 0 end), 0) as payments_period
                    from demo.payment p
                    where p.tenant_id = :tenantId
                      and p.%s is not null
                      and p.status = 'COMPLETED'
                      and coalesce(p.isactive, true) is true
                      and coalesce(p.isdeleted, false) is false
                      and coalesce(p.payment_date, cast(p.create_date as date)) <= :toDate
                    group by p.%s
                ),
                party_balances as (
                    select
                        pt.id as party_id,
                        pt.name as party_name,
                        (%s) as opening_balance,
                        (%s) as debit,
                        (%s) as credit,
                        (%s) + (%s) - (%s) as closing_balance
                    from %s pt
                    left join order_agg oa on oa.party_id = pt.id
                    left join payment_agg pa on pa.party_id = pt.id
                    where pt.tenant_id = :tenantId
                      and coalesce(pt.isactive, true) is true
                      and coalesce(pt.isdeleted, false) is false
                      and (:search = '' or lower(coalesce(pt.name, '')) like '%%' || lower(:search) || '%%')
                )
                """.formatted(
                spec.paymentPartyCol(),
                spec.paymentPartyCol(),
                spec.paymentPartyCol(),
                openingExpr,
                debitExpr,
                creditExpr,
                openingExpr,
                debitExpr,
                creditExpr,
                spec.partyTable()
        );
    }

    private static void validateDates(LocalDate fromDate, LocalDate toDate) {
        if (fromDate == null || toDate == null || fromDate.isAfter(toDate)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Valid fromDate and toDate are required.");
        }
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
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only Organization Admin can view Group Summary.");
    }
}
