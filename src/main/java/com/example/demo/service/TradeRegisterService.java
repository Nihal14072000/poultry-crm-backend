package com.example.demo.service;

import com.example.demo.entity.Tenant;
import com.example.demo.report.BaseMultiItemExcelWriter.StreamSession;
import com.example.demo.report.BaseMultiItemExcelWriter.TradeItemLine;
import com.example.demo.report.MultiItemPurchaseExcelWriter;
import com.example.demo.report.MultiItemSalesExcelWriter;
import com.example.demo.report.TradeRegisterExcelWriter;
import com.example.demo.report.TradeRegisterExcelWriter.ExcelStreamSession;
import com.example.demo.report.TradeRegisterPdfRenderer;
import com.example.demo.report.TradeRegisterPdfRenderer.PdfStreamSession;
import com.example.demo.report.TradeRegisterPdfRenderer.RegisterHeader;
import com.example.demo.repository.TenantRepository;
import com.example.demo.security.TenantContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.OutputStream;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

@Service
public class TradeRegisterService {
    private static final int PDF_FETCH_SIZE = 1000;
    private static final Semaphore PDF_EXPORT_PERMITS = new Semaphore(2);

    private final JdbcClient jdbc;
    private final JdbcTemplate jdbcTemplate;
    private final TenantConfService tenantConfService;
    private final TenantRepository tenantRepository;
    private final TradeRegisterPdfRenderer pdfRenderer;
    private final TradeRegisterExcelWriter excelWriter;
    private final MultiItemSalesExcelWriter multiItemSalesExcelWriter;
    private final MultiItemPurchaseExcelWriter multiItemPurchaseExcelWriter;

    public TradeRegisterService(JdbcClient jdbc, TenantConfService tenantConfService) {
        this(jdbc, null, tenantConfService, null, null, null, null, null);
    }

    public TradeRegisterService(
            JdbcClient jdbc,
            JdbcTemplate jdbcTemplate,
            TenantConfService tenantConfService,
            TenantRepository tenantRepository,
            TradeRegisterPdfRenderer pdfRenderer
    ) {
        this(jdbc, jdbcTemplate, tenantConfService, tenantRepository, pdfRenderer, null, null, null);
    }

    public TradeRegisterService(
            JdbcClient jdbc,
            JdbcTemplate jdbcTemplate,
            TenantConfService tenantConfService,
            TenantRepository tenantRepository,
            TradeRegisterPdfRenderer pdfRenderer,
            TradeRegisterExcelWriter excelWriter
    ) {
        this(jdbc, jdbcTemplate, tenantConfService, tenantRepository, pdfRenderer, excelWriter, null, null);
    }

    public TradeRegisterService(
            JdbcClient jdbc,
            JdbcTemplate jdbcTemplate,
            TenantConfService tenantConfService,
            TenantRepository tenantRepository,
            TradeRegisterPdfRenderer pdfRenderer,
            TradeRegisterExcelWriter excelWriter,
            MultiItemSalesExcelWriter multiItemSalesExcelWriter
    ) {
        this(jdbc, jdbcTemplate, tenantConfService, tenantRepository, pdfRenderer, excelWriter,
                multiItemSalesExcelWriter, null);
    }

    @Autowired
    public TradeRegisterService(
            JdbcClient jdbc,
            JdbcTemplate jdbcTemplate,
            TenantConfService tenantConfService,
            TenantRepository tenantRepository,
            TradeRegisterPdfRenderer pdfRenderer,
            TradeRegisterExcelWriter excelWriter,
            MultiItemSalesExcelWriter multiItemSalesExcelWriter,
            MultiItemPurchaseExcelWriter multiItemPurchaseExcelWriter
    ) {
        this.jdbc = jdbc;
        this.jdbcTemplate = jdbcTemplate;
        this.tenantConfService = tenantConfService;
        this.tenantRepository = tenantRepository;
        this.pdfRenderer = pdfRenderer;
        this.excelWriter = excelWriter;
        this.multiItemSalesExcelWriter = multiItemSalesExcelWriter;
        this.multiItemPurchaseExcelWriter = multiItemPurchaseExcelWriter;
    }

    public record TradeRegisterRow(
            LocalDate date,
            Integer partyId,
            String partyName,
            String orderType,
            Integer qty,
            BigDecimal weight,
            BigDecimal rate,
            BigDecimal amount
    ) {}

    public record TradeRegisterPageResponse(
            List<TradeRegisterRow> items,
            int page,
            int size,
            long totalElements,
            int totalPages,
            BigDecimal totalAmount
    ) {}

    @Transactional(readOnly = true)
    public TradeRegisterPageResponse salesRegister(int page, int size) {
        return salesRegister(page, size, null, null);
    }

    @Transactional(readOnly = true)
    public TradeRegisterPageResponse salesRegister(int page, int size, LocalDate fromDate, LocalDate toDate) {
        return fetchRegister(PartyOrderRelationService.VENDOR_DELIVERY_PARTY_TYPE, "demo.selling_party", page, size, fromDate, toDate);
    }

    @Transactional(readOnly = true)
    public TradeRegisterPageResponse purchaseRegister(int page, int size) {
        return purchaseRegister(page, size, null, null);
    }

    @Transactional(readOnly = true)
    public TradeRegisterPageResponse purchaseRegister(int page, int size, LocalDate fromDate, LocalDate toDate) {
        return fetchRegister(PartyOrderRelationService.SUPPLIER_PICKUP_PARTY_TYPE, "demo.buying_party", page, size, fromDate, toDate);
    }

    @Transactional(readOnly = true)
    public void streamSalesRegisterPdf(LocalDate fromDate, LocalDate toDate, OutputStream out) {
        streamRegisterPdf(
                PartyOrderRelationService.VENDOR_DELIVERY_PARTY_TYPE,
                "demo.selling_party",
                "Sales Register",
                fromDate,
                toDate,
                out
        );
    }

    @Transactional(readOnly = true)
    public void streamPurchaseRegisterPdf(LocalDate fromDate, LocalDate toDate, OutputStream out) {
        streamRegisterPdf(
                PartyOrderRelationService.SUPPLIER_PICKUP_PARTY_TYPE,
                "demo.buying_party",
                "Purchase Register",
                fromDate,
                toDate,
                out
        );
    }

    @Transactional(readOnly = true)
    public void streamSalesRegisterExcel(LocalDate fromDate, LocalDate toDate, OutputStream out) {
        streamRegisterExcel(
                PartyOrderRelationService.VENDOR_DELIVERY_PARTY_TYPE,
                "demo.selling_party",
                "Sales Register",
                fromDate,
                toDate,
                out
        );
    }

    @Transactional(readOnly = true)
    public void streamPurchaseRegisterExcel(LocalDate fromDate, LocalDate toDate, OutputStream out) {
        streamRegisterExcel(
                PartyOrderRelationService.SUPPLIER_PICKUP_PARTY_TYPE,
                "demo.buying_party",
                "Purchase Register",
                fromDate,
                toDate,
                out
        );
    }

    @Transactional(readOnly = true)
    public void streamMultiItemSalesExcel(LocalDate fromDate, LocalDate toDate, OutputStream out) {
        if (multiItemSalesExcelWriter == null) {
            throw new IllegalStateException("Multi-item sales Excel dependencies are not configured.");
        }
        String billNumberExpr = """
                coalesce((
                    select max(nullif(btrim(vd.bill_number), ''))
                    from demo.vendor_delievery vd
                    where vd.tenant_id = ?
                      and vd.actual_order_id = o.id
                      and coalesce(vd.isdeleted, false) is false
                ), '')""";
        streamMultiItemExcel(
                PartyOrderRelationService.VENDOR_DELIVERY_PARTY_TYPE,
                "demo.selling_party",
                billNumberExpr,
                true,
                fromDate,
                toDate,
                () -> multiItemSalesExcelWriter.openStream(out)
        );
    }

    @Transactional(readOnly = true)
    public void streamMultiItemPurchaseExcel(LocalDate fromDate, LocalDate toDate, OutputStream out) {
        if (multiItemPurchaseExcelWriter == null) {
            throw new IllegalStateException("Multi-item purchase Excel dependencies are not configured.");
        }
        streamMultiItemExcel(
                PartyOrderRelationService.SUPPLIER_PICKUP_PARTY_TYPE,
                "demo.buying_party",
                "''",
                false,
                fromDate,
                toDate,
                () -> multiItemPurchaseExcelWriter.openStream(out)
        );
    }

    private void streamMultiItemExcel(
            String relType,
            String partyTable,
            String srNoExpr,
            boolean srNoUsesTenantParam,
            LocalDate fromDate,
            LocalDate toDate,
            java.util.function.Supplier<StreamSession> sessionSupplier
    ) {
        long tenantId = TenantContext.requireTenantId();
        tenantConfService.requireFeatureEnabled(TenantConfService.LOGISTICS_TRIPS_ENABLED);
        if (fromDate == null || toDate == null || fromDate.isAfter(toDate)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Valid fromDate and toDate are required.");
        }
        if (jdbcTemplate == null) {
            throw new IllegalStateException("Multi-item Excel dependencies are not configured.");
        }

        String sql = """
                select
                    coalesce(t."date", cast(o.createdate as date)) as tx_date,
                    coalesce(t.trip_id, 0) as trip_id,
                    t.trip_number as trip_number,
                    p.id as party_id,
                    p.name as party_name,
                    """ + srNoExpr + """
                 as sr_no,
                    coalesce(nullif(btrim(ot.name), ''), 'Broiler') as order_type,
                    o.qty as qty,
                    o.weight as weight,
                    o.rate as rate,
                    coalesce(o.total, coalesce(o.weight, 0) * coalesce(o.rate, 0)) as amount
                from (
                    select distinct por.party_id, por.order_id
                    from demo.party_order_relation por
                    where por.tenant_id = ?
                      and por.party_type = ?
                      and coalesce(por.is_active, true) is true
                      and coalesce(por.is_deleted, false) is false
                ) links
                join demo."order" o
                  on o.id = links.order_id
                 and o.tenant_id = ?
                 and coalesce(o.isactive, true) is true
                 and coalesce(o.isdeleted, false) is false
                join """ + " " + partyTable + " " + """
                p
                  on p.id = links.party_id
                 and p.tenant_id = ?
                 and coalesce(p.isdeleted, false) is false
                left join demo.order_type ot
                  on ot.id = o.order_type_id
                left join demo.trip t
                  on t.trip_id = o.trip_id
                 and t.tenant_id = ?
                where (t.trip_id is null or coalesce(t.status, '') <> 'Deleted')
                  and coalesce(t."date", cast(o.createdate as date)) >= ?
                  and coalesce(t."date", cast(o.createdate as date)) <= ?
                order by
                    coalesce(t."date", cast(o.createdate as date)) asc nulls last,
                    coalesce(t.trip_id, 0) asc,
                    p.id asc,
                    sr_no asc,
                    o.id asc
                """;

        try (StreamSession session = sessionSupplier.get()) {
            final VoucherGroupKey[] currentKey = {null};
            final List<TradeItemLine> currentGroup = new ArrayList<>();

            jdbcTemplate.query(con -> {
                PreparedStatement ps = con.prepareStatement(sql);
                ps.setFetchSize(PDF_FETCH_SIZE);
                int idx = 1;
                if (srNoUsesTenantParam) {
                    ps.setLong(idx++, tenantId);
                }
                ps.setLong(idx++, tenantId);
                ps.setString(idx++, relType);
                ps.setLong(idx++, tenantId);
                ps.setLong(idx++, tenantId);
                ps.setLong(idx++, tenantId);
                ps.setDate(idx++, Date.valueOf(fromDate));
                ps.setDate(idx, Date.valueOf(toDate));
                return ps;
            }, rs -> {
                Date d = rs.getDate("tx_date");
                LocalDate invDate = d != null ? d.toLocalDate() : null;
                int tripId = rs.getInt("trip_id");
                int partyId = rs.getInt("party_id");
                String srNo = rs.getString("sr_no");
                String orderType = rs.getString("order_type");
                VoucherGroupKey key = new VoucherGroupKey(invDate, tripId, partyId, srNo == null ? "" : srNo);
                if (currentKey[0] != null && !Objects.equals(currentKey[0], key)) {
                    session.writeVoucherGroup(currentGroup);
                    currentGroup.clear();
                }
                currentKey[0] = key;
                currentGroup.add(new TradeItemLine(
                        srNo,
                        invDate,
                        rs.getString("party_name"),
                        orderType,
                        (Integer) rs.getObject("qty"),
                        rs.getBigDecimal("weight"),
                        rs.getBigDecimal("rate"),
                        rs.getBigDecimal("amount"),
                        rs.getString("trip_number"),
                        TradeRegisterPdfRenderer.isBroiler(orderType)
                ));
            });

            if (!currentGroup.isEmpty()) {
                session.writeVoucherGroup(currentGroup);
            }
            session.finish();
        }
    }

    private record VoucherGroupKey(LocalDate invDate, int tripId, int partyId, String srNo) {}

    private TradeRegisterPageResponse fetchRegister(
            String relType,
            String partyTable,
            int page,
            int size,
            LocalDate fromDate,
            LocalDate toDate
    ) {
        long tenantId = TenantContext.requireTenantId();
        tenantConfService.requireFeatureEnabled(TenantConfService.LOGISTICS_TRIPS_ENABLED);
        validateOptionalDateRange(fromDate, toDate);

        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        int offset = safePage * safeSize;

        boolean hasDateFilter = fromDate != null && toDate != null;
        String dateFilterSql = hasDateFilter
                ? """
                   and coalesce(t."date", cast(o.createdate as date)) >= :fromDate
                   and coalesce(t."date", cast(o.createdate as date)) <= :toDate
                  """
                : "";

        String fromAndWhere = """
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
                join """ + " " + partyTable + " " + """
                p
                  on p.id = links.party_id
                 and p.tenant_id = :tenantId
                 and coalesce(p.isdeleted, false) is false
                left join demo.order_type ot
                  on ot.id = o.order_type_id
                left join demo.trip t
                  on t.trip_id = o.trip_id
                 and t.tenant_id = :tenantId
                where (t.trip_id is null or coalesce(t.status, '') <> 'Deleted')
                """ + dateFilterSql;

        var countSpec = jdbc.sql("""
                        select
                            count(*) as total_count,
                            coalesce(sum(coalesce(o.total, coalesce(o.weight, 0) * coalesce(o.rate, 0))), 0) as total_amount
                        """ + fromAndWhere)
                .param("tenantId", tenantId)
                .param("relType", relType);
        if (hasDateFilter) {
            countSpec = countSpec.param("fromDate", fromDate).param("toDate", toDate);
        }
        var totals = countSpec
                .query((rs, rowNum) -> new Totals(
                        rs.getLong("total_count"),
                        rs.getBigDecimal("total_amount")))
                .single();
        long totalElements = totals.totalCount();
        BigDecimal totalAmount = totals.totalAmount() == null ? BigDecimal.ZERO : totals.totalAmount();

        List<TradeRegisterRow> items;
        if (totalElements == 0L) {
            items = List.of();
        } else {
            var listSpec = jdbc.sql("""
                            select
                                coalesce(t."date", cast(o.createdate as date)) as tx_date,
                                p.id as party_id,
                                p.name as party_name,
                                coalesce(ot.name, '') as order_type,
                                o.qty as qty,
                                o.weight as weight,
                                o.rate as rate,
                                coalesce(o.total, coalesce(o.weight, 0) * coalesce(o.rate, 0)) as amount
                            """ + fromAndWhere + """
                            order by o.createdate desc nulls last, o.id desc
                            limit :limit offset :offset
                            """)
                    .param("tenantId", tenantId)
                    .param("relType", relType)
                    .param("limit", safeSize)
                    .param("offset", offset);
            if (hasDateFilter) {
                listSpec = listSpec.param("fromDate", fromDate).param("toDate", toDate);
            }
            items = listSpec.query((rs, rowNum) -> mapRow(rs)).list();
        }

        int totalPages = totalElements == 0L ? 0 : (int) Math.ceil((double) totalElements / safeSize);
        return new TradeRegisterPageResponse(items, safePage, safeSize, totalElements, totalPages, totalAmount);
    }

    private void streamRegisterPdf(
            String relType,
            String partyTable,
            String reportTitle,
            LocalDate fromDate,
            LocalDate toDate,
            OutputStream out
    ) {
        long tenantId = TenantContext.requireTenantId();
        tenantConfService.requireFeatureEnabled(TenantConfService.LOGISTICS_TRIPS_ENABLED);
        if (fromDate == null || toDate == null || fromDate.isAfter(toDate)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Valid fromDate and toDate are required.");
        }
        if (jdbcTemplate == null || pdfRenderer == null) {
            throw new IllegalStateException("PDF streaming dependencies are not configured.");
        }

        boolean acquired;
        try {
            acquired = PDF_EXPORT_PERMITS.tryAcquire(10, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "PDF export interrupted.");
        }
        if (!acquired) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "PDF export is busy. Please try again shortly.");
        }

        try {
            String defaultTenantName = tenantRepository != null
                    ? tenantRepository.findById(tenantId).map(Tenant::getName).orElse("Poultry CRM")
                    : "Poultry CRM";
            String companyName = tenantConfService.findStringConfig(tenantId, "ledger_company_name").orElse(defaultTenantName);
            String companyAddress = tenantConfService.findStringConfig(tenantId, "company_address").orElse("");
            String companyLogoPath = tenantConfService.findStringConfig(tenantId, "company_logo_path").orElse(null);

            RegisterHeader header = new RegisterHeader(
                    companyName,
                    companyAddress,
                    companyLogoPath,
                    reportTitle,
                    fromDate,
                    toDate
            );

            String sql = """
                    select
                        coalesce(t."date", cast(o.createdate as date)) as tx_date,
                        p.id as party_id,
                        p.name as party_name,
                        coalesce(ot.name, '') as order_type,
                        o.qty as qty,
                        o.weight as weight,
                        o.rate as rate,
                        coalesce(o.total, coalesce(o.weight, 0) * coalesce(o.rate, 0)) as amount
                    from (
                        select distinct por.party_id, por.order_id
                        from demo.party_order_relation por
                        where por.tenant_id = ?
                          and por.party_type = ?
                          and coalesce(por.is_active, true) is true
                          and coalesce(por.is_deleted, false) is false
                    ) links
                    join demo."order" o
                      on o.id = links.order_id
                     and o.tenant_id = ?
                     and coalesce(o.isactive, true) is true
                     and coalesce(o.isdeleted, false) is false
                    join """ + " " + partyTable + " " + """
                    p
                      on p.id = links.party_id
                     and p.tenant_id = ?
                     and coalesce(p.isdeleted, false) is false
                    left join demo.order_type ot
                      on ot.id = o.order_type_id
                    left join demo.trip t
                      on t.trip_id = o.trip_id
                     and t.tenant_id = ?
                    where (t.trip_id is null or coalesce(t.status, '') <> 'Deleted')
                      and coalesce(t."date", cast(o.createdate as date)) >= ?
                      and coalesce(t."date", cast(o.createdate as date)) <= ?
                    order by coalesce(t."date", cast(o.createdate as date)) asc nulls last, o.createdate asc nulls last, o.id asc
                    """;

            try (PdfStreamSession session = pdfRenderer.openStream(out, header)) {
                final long[] totalCount = {0L};
                final long[] totalQty = {0L};
                final BigDecimal[] totalBroilerWeight = {BigDecimal.ZERO};
                final BigDecimal[] totalAmount = {BigDecimal.ZERO};

                jdbcTemplate.query(con -> {
                    PreparedStatement ps = con.prepareStatement(sql);
                    ps.setFetchSize(PDF_FETCH_SIZE);
                    ps.setLong(1, tenantId);
                    ps.setString(2, relType);
                    ps.setLong(3, tenantId);
                    ps.setLong(4, tenantId);
                    ps.setLong(5, tenantId);
                    ps.setDate(6, Date.valueOf(fromDate));
                    ps.setDate(7, Date.valueOf(toDate));
                    return ps;
                }, rs -> {
                    TradeRegisterRow row = mapRow(rs);
                    session.addRow(row);
                    totalCount[0]++;
                    if (row.qty() != null) {
                        totalQty[0] += row.qty();
                    }
                    if (TradeRegisterPdfRenderer.isBroiler(row.orderType()) && row.weight() != null) {
                        totalBroilerWeight[0] = totalBroilerWeight[0].add(row.weight());
                    }
                    if (row.amount() != null) {
                        totalAmount[0] = totalAmount[0].add(row.amount());
                    }
                });

                session.finish(totalCount[0], totalQty[0], totalBroilerWeight[0], totalAmount[0]);
            }
        } finally {
            PDF_EXPORT_PERMITS.release();
        }
    }

    private void streamRegisterExcel(
            String relType,
            String partyTable,
            String reportTitle,
            LocalDate fromDate,
            LocalDate toDate,
            OutputStream out
    ) {
        long tenantId = TenantContext.requireTenantId();
        tenantConfService.requireFeatureEnabled(TenantConfService.LOGISTICS_TRIPS_ENABLED);
        if (fromDate == null || toDate == null || fromDate.isAfter(toDate)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Valid fromDate and toDate are required.");
        }
        if (jdbcTemplate == null || excelWriter == null) {
            throw new IllegalStateException("Excel streaming dependencies are not configured.");
        }
        try (ExcelStreamSession session = excelWriter.openStream(out, reportTitle, fromDate, toDate)) {
            StreamTotals totals = streamRowsChronologically(tenantId, relType, partyTable, fromDate, toDate, session::addRow);
            session.finish(totals.count(), totals.qty(), totals.broilerWeight(), totals.amount());
        }
    }

    private StreamTotals streamRowsChronologically(
            long tenantId,
            String relType,
            String partyTable,
            LocalDate fromDate,
            LocalDate toDate,
            java.util.function.Consumer<TradeRegisterRow> rowConsumer
    ) {
        String sql = """
                select
                    coalesce(t."date", cast(o.createdate as date)) as tx_date,
                    p.id as party_id,
                    p.name as party_name,
                    coalesce(ot.name, '') as order_type,
                    o.qty as qty,
                    o.weight as weight,
                    o.rate as rate,
                    coalesce(o.total, coalesce(o.weight, 0) * coalesce(o.rate, 0)) as amount
                from (
                    select distinct por.party_id, por.order_id
                    from demo.party_order_relation por
                    where por.tenant_id = ?
                      and por.party_type = ?
                      and coalesce(por.is_active, true) is true
                      and coalesce(por.is_deleted, false) is false
                ) links
                join demo."order" o
                  on o.id = links.order_id
                 and o.tenant_id = ?
                 and coalesce(o.isactive, true) is true
                 and coalesce(o.isdeleted, false) is false
                join """ + " " + partyTable + " " + """
                p
                  on p.id = links.party_id
                 and p.tenant_id = ?
                 and coalesce(p.isdeleted, false) is false
                left join demo.order_type ot
                  on ot.id = o.order_type_id
                left join demo.trip t
                  on t.trip_id = o.trip_id
                 and t.tenant_id = ?
                where (t.trip_id is null or coalesce(t.status, '') <> 'Deleted')
                  and coalesce(t."date", cast(o.createdate as date)) >= ?
                  and coalesce(t."date", cast(o.createdate as date)) <= ?
                order by coalesce(t."date", cast(o.createdate as date)) asc nulls last, o.createdate asc nulls last, o.id asc
                """;

        final long[] totalCount = {0L};
        final long[] totalQty = {0L};
        final BigDecimal[] totalBroilerWeight = {BigDecimal.ZERO};
        final BigDecimal[] totalAmount = {BigDecimal.ZERO};

        jdbcTemplate.query(con -> {
            PreparedStatement ps = con.prepareStatement(sql);
            ps.setFetchSize(PDF_FETCH_SIZE);
            ps.setLong(1, tenantId);
            ps.setString(2, relType);
            ps.setLong(3, tenantId);
            ps.setLong(4, tenantId);
            ps.setLong(5, tenantId);
            ps.setDate(6, Date.valueOf(fromDate));
            ps.setDate(7, Date.valueOf(toDate));
            return ps;
        }, rs -> {
            TradeRegisterRow row = mapRow(rs);
            rowConsumer.accept(row);
            totalCount[0]++;
            if (row.qty() != null) {
                totalQty[0] += row.qty();
            }
            if (TradeRegisterPdfRenderer.isBroiler(row.orderType()) && row.weight() != null) {
                totalBroilerWeight[0] = totalBroilerWeight[0].add(row.weight());
            }
            if (row.amount() != null) {
                totalAmount[0] = totalAmount[0].add(row.amount());
            }
        });
        return new StreamTotals(totalCount[0], totalQty[0], totalBroilerWeight[0], totalAmount[0]);
    }

    private record StreamTotals(long count, long qty, BigDecimal broilerWeight, BigDecimal amount) {}

    private static TradeRegisterRow mapRow(ResultSet rs) throws SQLException {
        Date d = rs.getDate("tx_date");
        return new TradeRegisterRow(
                d != null ? d.toLocalDate() : null,
                (Integer) rs.getObject("party_id"),
                rs.getString("party_name"),
                rs.getString("order_type"),
                (Integer) rs.getObject("qty"),
                rs.getBigDecimal("weight"),
                rs.getBigDecimal("rate"),
                rs.getBigDecimal("amount")
        );
    }

    private static void validateOptionalDateRange(LocalDate fromDate, LocalDate toDate) {
        if ((fromDate == null) != (toDate == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Both fromDate and toDate must be provided together.");
        }
        if (fromDate != null && fromDate.isAfter(toDate)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "fromDate cannot be after toDate.");
        }
    }

    private record Totals(long totalCount, BigDecimal totalAmount) {}
}
