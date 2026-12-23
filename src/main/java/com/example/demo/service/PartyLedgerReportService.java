package com.example.demo.service;

import com.example.demo.entity.BuyingParty;
import com.example.demo.entity.SellingParty;
import com.example.demo.entity.Tenant;
import com.example.demo.report.PartyLedgerPdfRenderer;
import com.example.demo.report.PartyLedgerPdfRenderer.LedgerReportPayload;
import com.example.demo.report.PartyLedgerPdfRenderer.LedgerRow;
import com.example.demo.repository.BuyingPartyRepository;
import com.example.demo.repository.SellingPartyRepository;
import com.example.demo.repository.TenantRepository;
import com.example.demo.security.TenantContext;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

@Service
public class PartyLedgerReportService {
    private final JdbcClient jdbc;
    private final TenantConfService tenantConfService;
    private final TenantRepository tenantRepository;
    private final BuyingPartyRepository buyingPartyRepository;
    private final SellingPartyRepository sellingPartyRepository;
    private final PartyLedgerPdfRenderer pdfRenderer;

    public PartyLedgerReportService(
            JdbcClient jdbc,
            TenantConfService tenantConfService,
            TenantRepository tenantRepository,
            BuyingPartyRepository buyingPartyRepository,
            SellingPartyRepository sellingPartyRepository,
            PartyLedgerPdfRenderer pdfRenderer
    ) {
        this.jdbc = jdbc;
        this.tenantConfService = tenantConfService;
        this.tenantRepository = tenantRepository;
        this.buyingPartyRepository = buyingPartyRepository;
        this.sellingPartyRepository = sellingPartyRepository;
        this.pdfRenderer = pdfRenderer;
    }

    @Transactional(readOnly = true)
    public byte[] generateBuyingPartyLedgerPdf(Integer partyId, LocalDate fromDate, LocalDate toDate) {
        LedgerReportPayload payload = buildBuyingPartyPayload(partyId, fromDate, toDate);
        return pdfRenderer.render(payload);
    }

    @Transactional(readOnly = true)
    public byte[] generateSellingPartyLedgerPdf(Integer partyId, LocalDate fromDate, LocalDate toDate) {
        LedgerReportPayload payload = buildSellingPartyPayload(partyId, fromDate, toDate);
        return pdfRenderer.render(payload);
    }

    LedgerReportPayload buildBuyingPartyPayload(Integer partyId, LocalDate fromDate, LocalDate toDate) {
        long tenantId = validateAccessAndDates(partyId, fromDate, toDate);
        BuyingParty party = buyingPartyRepository.findById(partyId)
                .filter(p -> Objects.equals(p.getTenantId(), tenantId) && !Boolean.TRUE.equals(p.getIsDeleted()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Buying party not found."));
        BigDecimal baseOutstanding = BigDecimal.valueOf(party.getOutstanding() == null ? 0 : party.getOutstanding());
        return buildPayload(
                tenantId,
                "BUYING",
                party.getId(),
                formatPartyDisplay(party.getName(), party.getLocation(), party.getContact()),
                baseOutstanding,
                fromDate,
                toDate
        );
    }

    LedgerReportPayload buildSellingPartyPayload(Integer partyId, LocalDate fromDate, LocalDate toDate) {
        long tenantId = validateAccessAndDates(partyId, fromDate, toDate);
        SellingParty party = sellingPartyRepository.findById(partyId)
                .filter(p -> Objects.equals(p.getTenantId(), tenantId) && !Boolean.TRUE.equals(p.getIsDeleted()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Selling party not found."));
        BigDecimal baseOutstanding = BigDecimal.valueOf(party.getOutstanding() == null ? 0 : party.getOutstanding());
        return buildPayload(
                tenantId,
                "SELLING",
                party.getId(),
                formatPartyDisplay(party.getName(), party.getLocation(), party.getContact()),
                baseOutstanding,
                fromDate,
                toDate
        );
    }

    private long validateAccessAndDates(Integer partyId, LocalDate fromDate, LocalDate toDate) {
        long tenantId = TenantContext.requireTenantId();
        tenantConfService.requireFeatureEnabled(TenantConfService.PARTY_LEDGER_PDF_ENABLED);
        if (partyId == null || partyId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Party ID must be positive.");
        }
        if (fromDate == null || toDate == null || fromDate.isAfter(toDate)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Valid fromDate and toDate are required.");
        }
        return tenantId;
    }

    private LedgerReportPayload buildPayload(
            long tenantId,
            String partyType,
            Integer partyId,
            String partyDisplay,
            BigDecimal baseOutstanding,
            LocalDate fromDate,
            LocalDate toDate
    ) {
        boolean isSelling = "SELLING".equals(partyType);
        String relType = isSelling ? PartyOrderRelationService.VENDOR_DELIVERY_PARTY_TYPE
                : PartyOrderRelationService.SUPPLIER_PICKUP_PARTY_TYPE;
        String paymentPartyCol = isSelling ? "selling_party_id" : "buying_party_id";

        BigDecimal ordersBefore = queryOrdersSumBefore(tenantId, partyId, relType, fromDate);
        BigDecimal paymentsBefore = queryPaymentsSumBefore(tenantId, partyId, paymentPartyCol, fromDate);
        BigDecimal previousBalance = baseOutstanding.add(ordersBefore).subtract(paymentsBefore).setScale(2, RoundingMode.HALF_UP);
        BigDecimal prevDebit = previousBalance.signum() > 0 ? previousBalance : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal prevCredit = previousBalance.signum() < 0 ? previousBalance.abs() : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        List<RawTx> rawTxs = new ArrayList<>();
        rawTxs.addAll(queryOrdersInRange(tenantId, partyId, relType, fromDate, toDate));
        rawTxs.addAll(queryPaymentsInRange(tenantId, partyId, paymentPartyCol, fromDate, toDate));
        rawTxs.sort(Comparator.comparing(RawTx::date)
                .thenComparingInt(RawTx::sortKind)
                .thenComparingInt(RawTx::id));

        BigDecimal running = previousBalance;
        int totalBirds = 0;
        BigDecimal totalQuantity = BigDecimal.ZERO.setScale(3, RoundingMode.HALF_UP);
        BigDecimal totalItemAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal periodDebit = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal periodCredit = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        List<LedgerRow> rows = new ArrayList<>(rawTxs.size());
        for (RawTx tx : rawTxs) {
            if (tx.sortKind() == 0) {
                int itemQty = tx.itemQty() == null ? 0 : tx.itemQty();
                boolean broiler = tx.itemType() != null && "broiler".equalsIgnoreCase(tx.itemType().trim());
                BigDecimal weight = broiler && tx.weight() != null
                        ? tx.weight().setScale(3, RoundingMode.HALF_UP) : null;
                BigDecimal amount = (tx.amount() == null ? BigDecimal.ZERO : tx.amount()).setScale(2, RoundingMode.HALF_UP);
                BigDecimal avgWt = broiler && itemQty > 0 && weight != null
                        ? weight.divide(BigDecimal.valueOf(itemQty), 3, RoundingMode.HALF_UP) : null;

                running = running.add(amount).setScale(2, RoundingMode.HALF_UP);
                if (broiler) {
                    totalBirds += itemQty;
                    if (weight != null) totalQuantity = totalQuantity.add(weight);
                }
                totalItemAmount = totalItemAmount.add(amount);
                periodDebit = periodDebit.add(amount);

                rows.add(new LedgerRow(
                        tx.date(),
                        tx.itemType(),
                        tx.itemQty(),
                        weight,
                        amount,
                        avgWt,
                        amount,
                        null,
                        running,
                        tx.vehicleNo(),
                        ""
                ));
            } else {
                BigDecimal credit = (tx.amount() == null ? BigDecimal.ZERO : tx.amount()).setScale(2, RoundingMode.HALF_UP);
                running = running.subtract(credit).setScale(2, RoundingMode.HALF_UP);
                periodCredit = periodCredit.add(credit);

                rows.add(new LedgerRow(
                        tx.date(),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        credit,
                        running,
                        tx.vehicleNo(),
                        tx.paymentReference()
                ));
            }
        }

        BigDecimal weightedAvgWeight = totalBirds > 0
                ? totalQuantity.divide(BigDecimal.valueOf(totalBirds), 3, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(3, RoundingMode.HALF_UP);
        BigDecimal closingDebit = prevDebit.add(periodDebit).setScale(2, RoundingMode.HALF_UP);
        BigDecimal closingCredit = prevCredit.add(periodCredit).setScale(2, RoundingMode.HALF_UP);
        BigDecimal outstanding = closingDebit.subtract(closingCredit).setScale(2, RoundingMode.HALF_UP);

        String defaultTenantName = tenantRepository.findById(tenantId).map(Tenant::getName).orElse("Poultry CRM");
        String companyName = tenantConfService.findStringConfig(tenantId, "ledger_company_name").orElse(defaultTenantName);
        String companyAddress = tenantConfService.findStringConfig(tenantId, "company_address").orElse("");
        String companyLogoPath = tenantConfService.findStringConfig(tenantId, "company_logo_path").orElse(null);

        return new LedgerReportPayload(
                companyName,
                companyAddress,
                companyLogoPath,
                isSelling ? "Customer Ledger Report" : "Supplier Ledger Report",
                isSelling ? "Customer" : "Supplier",
                isSelling ? "Sales" : "Purchase",
                partyDisplay,
                fromDate,
                toDate,
                prevDebit,
                prevCredit,
                previousBalance,
                rows,
                totalBirds,
                totalQuantity,
                totalItemAmount,
                weightedAvgWeight,
                periodDebit,
                periodCredit,
                closingDebit,
                closingCredit,
                outstanding
        );
    }

    private BigDecimal queryOrdersSumBefore(long tenantId, Integer partyId, String relType, LocalDate fromDate) {
        BigDecimal sum = jdbc.sql("""
                select coalesce(sum(coalesce(o.total, coalesce(o.weight, 0) * coalesce(o.rate, 0))), 0)
                from (
                    select distinct por.order_id
                    from demo.party_order_relation por
                    where por.tenant_id = :tenantId
                      and por.party_id = :partyId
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
                  and coalesce(t."date", cast(o.createdate as date)) < :fromDate
                """)
                .param("tenantId", tenantId)
                .param("partyId", partyId)
                .param("relType", relType)
                .param("fromDate", fromDate)
                .query(BigDecimal.class)
                .single();
        return sum == null ? BigDecimal.ZERO : sum;
    }

    private BigDecimal queryPaymentsSumBefore(long tenantId, Integer partyId, String partyCol, LocalDate fromDate) {
        BigDecimal sum = jdbc.sql("select coalesce(sum(coalesce(p.amount, 0)), 0) from demo.payment p " +
                        "where p.tenant_id = :tenantId and p." + partyCol + " = :partyId " +
                        "and p.status = 'COMPLETED' and coalesce(p.isactive, true) is true and coalesce(p.isdeleted, false) is false " +
                        "and coalesce(p.payment_date, cast(p.create_date as date)) < :fromDate")
                .param("tenantId", tenantId)
                .param("partyId", partyId)
                .param("fromDate", fromDate)
                .query(BigDecimal.class)
                .single();
        return sum == null ? BigDecimal.ZERO : sum;
    }

    private List<RawTx> queryOrdersInRange(
            long tenantId,
            Integer partyId,
            String relType,
            LocalDate fromDate,
            LocalDate toDate
    ) {
        return jdbc.sql("""
                select
                    coalesce(t."date", cast(o.createdate as date)) as tx_date,
                    o.id as tx_id,
                    ot.name as item_type,
                    o.qty as item_qty,
                    o.weight as weight,
                    coalesce(o.total, coalesce(o.weight, 0) * coalesce(o.rate, 0)) as amount,
                    coalesce(nullif(btrim(v.veh_number), ''), nullif(btrim(v.registration_no), ''), '') as vehicle_no
                from (
                    select distinct por.order_id
                    from demo.party_order_relation por
                    where por.tenant_id = :tenantId
                      and por.party_id = :partyId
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
                left join demo.vehicle v
                  on v.id = t.vehicle_id
                 and v.tenant_id = :tenantId
                left join demo.order_type ot
                  on ot.id = o.order_type_id
                 and ot.tenant_id = :tenantId
                where (t.trip_id is null or coalesce(t.status, '') <> 'Deleted')
                  and coalesce(t."date", cast(o.createdate as date)) between :fromDate and :toDate
                order by tx_date asc, o.id asc
                """)
                .param("tenantId", tenantId)
                .param("partyId", partyId)
                .param("relType", relType)
                .param("fromDate", fromDate)
                .param("toDate", toDate)
                .query((rs, rowNum) -> {
                    Date d = rs.getDate("tx_date");
                    return new RawTx(
                            d != null ? d.toLocalDate() : fromDate,
                            0,
                            rs.getInt("tx_id"),
                            rs.getString("item_type"),
                            (Integer) rs.getObject("item_qty"),
                            rs.getBigDecimal("weight"),
                            rs.getBigDecimal("amount"),
                            rs.getString("vehicle_no"),
                            ""
                    );
                })
                .list();
    }

    private List<RawTx> queryPaymentsInRange(
            long tenantId,
            Integer partyId,
            String partyCol,
            LocalDate fromDate,
            LocalDate toDate
    ) {
        String sql = "select coalesce(p.payment_date, cast(p.create_date as date)) as tx_date, " +
                "p.id as tx_id, p.amount as amount, " +
                "coalesce(nullif(btrim(v.veh_number), ''), nullif(btrim(v.registration_no), ''), '') as vehicle_no, " +
                "coalesce(nullif(btrim(p.external_reference), ''), nullif(btrim(p.bill_number), ''), nullif(btrim(p.payment_method), ''), '') as payment_reference " +
                "from demo.payment p " +
                "left join demo.trip t on t.trip_id = p.trip_id and t.tenant_id = :tenantId " +
                "left join demo.vehicle v on v.id = t.vehicle_id and v.tenant_id = :tenantId " +
                "where p.tenant_id = :tenantId and p." + partyCol + " = :partyId " +
                "and p.status = 'COMPLETED' and coalesce(p.isactive, true) is true and coalesce(p.isdeleted, false) is false " +
                "and coalesce(p.payment_date, cast(p.create_date as date)) between :fromDate and :toDate " +
                "order by tx_date asc, p.id asc";
        return jdbc.sql(sql)
                .param("tenantId", tenantId)
                .param("partyId", partyId)
                .param("fromDate", fromDate)
                .param("toDate", toDate)
                .query((rs, rowNum) -> {
                    Date d = rs.getDate("tx_date");
                    return new RawTx(
                            d != null ? d.toLocalDate() : fromDate,
                            1,
                            rs.getInt("tx_id"),
                            null,
                            null,
                            null,
                            rs.getBigDecimal("amount"),
                            rs.getString("vehicle_no"),
                            rs.getString("payment_reference")
                    );
                })
                .list();
    }

    private String formatPartyDisplay(String name, String location, String contact) {
        StringBuilder sb = new StringBuilder(name == null ? "" : name.trim());
        if (location != null && !location.isBlank()) {
            sb.append(" - ").append(location.trim());
        }
        if (contact != null && !contact.isBlank()) {
            sb.append(" - ").append(contact.trim());
        }
        return sb.toString();
    }

    private record RawTx(
            LocalDate date,
            int sortKind,
            int id,
            String itemType,
            Integer itemQty,
            BigDecimal weight,
            BigDecimal amount,
            String vehicleNo,
            String paymentReference
    ) {}
}
