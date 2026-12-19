package com.example.demo.service;

import com.example.demo.dto.AccountingDtos.*;
import com.example.demo.entity.*;
import com.example.demo.repository.*;
import com.example.demo.security.TenantContext;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class AccountingService {
    private static final Set<String> VOUCHER_TYPES = Set.of(
            "PAYMENT", "RECEIPT", "CONTRA", "JOURNAL", "SALES", "PURCHASE", "DEBIT_NOTE", "CREDIT_NOTE");
    private static final Map<String, String> VOUCHER_PREFIXES = Map.of(
            "PAYMENT", "PMT",
            "RECEIPT", "RCT",
            "CONTRA", "CNT",
            "JOURNAL", "JRN",
            "SALES", "SLS",
            "PURCHASE", "PUR",
            "DEBIT_NOTE", "DBN",
            "CREDIT_NOTE", "CRN"
    );

    private final AccGroupRepository groupRepo;
    private final AccLedgerRepository ledgerRepo;
    private final AccVoucherHeaderRepository voucherRepo;
    private final AccVoucherLineRepository lineRepo;
    private final SellingPartyRepository sellingPartyRepo;
    private final BuyingPartyRepository buyingPartyRepo;

    public AccountingService(
            AccGroupRepository groupRepo,
            AccLedgerRepository ledgerRepo,
            AccVoucherHeaderRepository voucherRepo,
            AccVoucherLineRepository lineRepo,
            SellingPartyRepository sellingPartyRepo,
            BuyingPartyRepository buyingPartyRepo
    ) {
        this.groupRepo = groupRepo;
        this.ledgerRepo = ledgerRepo;
        this.voucherRepo = voucherRepo;
        this.lineRepo = lineRepo;
        this.sellingPartyRepo = sellingPartyRepo;
        this.buyingPartyRepo = buyingPartyRepo;
    }

    // --- Seeding 14 Tally Groups, System Ledgers & Party Sync ---

    @Transactional
    public void ensureChartSeeded(long tenantId) {
        if (groupRepo.findByTenantIdAndIsDeletedFalseOrderByIdAsc(tenantId).isEmpty()) {
            AccGroup capital = createGroup(tenantId, "Capital Account", "LIABILITY", null);
            AccGroup currentAssets = createGroup(tenantId, "Current Assets", "ASSET", null);
            createGroup(tenantId, "Fixed Assets", "ASSET", null);
            AccGroup currentLiabilities = createGroup(tenantId, "Current Liabilities", "LIABILITY", null);
            createGroup(tenantId, "Loans and Liabilities", "LIABILITY", null);
            AccGroup sales = createGroup(tenantId, "Sales Accounts", "INCOME", null);
            AccGroup purchase = createGroup(tenantId, "Purchase Accounts", "EXPENSE", null);
            AccGroup directExp = createGroup(tenantId, "Direct Expenses", "EXPENSE", null);
            AccGroup indirectExp = createGroup(tenantId, "Indirect Expenses", "EXPENSE", null);
            createGroup(tenantId, "Income Accounts", "INCOME", null);
            createGroup(tenantId, "Sundry Debtors", "ASSET", currentAssets.getId());
            createGroup(tenantId, "Sundry Creditors", "LIABILITY", currentLiabilities.getId());
            AccGroup cashInHand = createGroup(tenantId, "Cash-in-Hand", "ASSET", currentAssets.getId());
            AccGroup bankAccounts = createGroup(tenantId, "Bank Accounts", "ASSET", currentAssets.getId());

            ensureSystemLedger(tenantId, "Cash", cashInHand.getId(), BigDecimal.ZERO, "DR");
            ensureSystemLedger(tenantId, "Primary Bank Account", bankAccounts.getId(), BigDecimal.ZERO, "DR");
            ensureSystemLedger(tenantId, "Owner Capital", capital.getId(), BigDecimal.ZERO, "CR");
            ensureSystemLedger(tenantId, "Egg Sales", sales.getId(), BigDecimal.ZERO, "CR");
            ensureSystemLedger(tenantId, "Bird Sales", sales.getId(), BigDecimal.ZERO, "CR");
            ensureSystemLedger(tenantId, "Other Farm Sales", sales.getId(), BigDecimal.ZERO, "CR");
            ensureSystemLedger(tenantId, "Bird Purchase", purchase.getId(), BigDecimal.ZERO, "DR");
            ensureSystemLedger(tenantId, "Feed Purchase", purchase.getId(), BigDecimal.ZERO, "DR");
            ensureSystemLedger(tenantId, "Medicine Purchase", purchase.getId(), BigDecimal.ZERO, "DR");
            ensureSystemLedger(tenantId, "Farm Material Purchase", purchase.getId(), BigDecimal.ZERO, "DR");
            ensureSystemLedger(tenantId, "Farm Direct Expenses", directExp.getId(), BigDecimal.ZERO, "DR");
            ensureSystemLedger(tenantId, "Administrative & Indirect Expenses", indirectExp.getId(), BigDecimal.ZERO, "DR");
            ensureSystemLedger(tenantId, "Input GST", currentAssets.getId(), BigDecimal.ZERO, "DR");
            ensureSystemLedger(tenantId, "Output GST", currentLiabilities.getId(), BigDecimal.ZERO, "CR");
        }
        syncPartyLedgers(tenantId);
    }

    @Transactional
    public Integer requirePartyLedgerId(long tenantId, String partyType, Integer partyId) {
        ensureChartSeeded(tenantId);
        return ledgerRepo.findByTenantIdAndPartyTypeAndPartyIdAndIsDeletedFalse(tenantId, partyType, partyId)
                .map(AccLedger::getId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Party accounting ledger not found"));
    }

    @Transactional
    public Integer resolveSystemLedgerId(long tenantId, String ledgerName) {
        ensureChartSeeded(tenantId);
        return ledgerRepo.findByTenantIdAndNameIgnoreCaseAndIsDeletedFalse(tenantId, ledgerName)
                .map(AccLedger::getId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ledger not found: " + ledgerName));
    }

    private void syncPartyLedgers(long tenantId) {
        AccGroup debtorsGroup = groupRepo.findByTenantIdAndNameIgnoreCaseAndIsDeletedFalse(tenantId, "Sundry Debtors").orElse(null);
        AccGroup creditorsGroup = groupRepo.findByTenantIdAndNameIgnoreCaseAndIsDeletedFalse(tenantId, "Sundry Creditors").orElse(null);

        if (debtorsGroup != null) {
            for (SellingParty sp : sellingPartyRepo.findActiveByTenantId(tenantId)) {
                Optional<AccLedger> existing = ledgerRepo.findByTenantIdAndPartyTypeAndPartyIdAndIsDeletedFalse(
                        tenantId, "SELLING", sp.getId());
                if (existing.isEmpty()) {
                    BigDecimal ob = sp.getOutstanding() == null ? BigDecimal.ZERO
                            : BigDecimal.valueOf(sp.getOutstanding()).setScale(2, RoundingMode.HALF_UP);
                    createPartyLedger(tenantId, sp.getName(), debtorsGroup.getId(), "SELLING", sp.getId(), ob.abs(), ob.signum() < 0 ? "CR" : "DR");
                }
            }
        }
        if (creditorsGroup != null) {
            for (BuyingParty bp : buyingPartyRepo.findActiveByTenantId(tenantId)) {
                Optional<AccLedger> existing = ledgerRepo.findByTenantIdAndPartyTypeAndPartyIdAndIsDeletedFalse(
                        tenantId, "BUYING", bp.getId());
                if (existing.isEmpty()) {
                    BigDecimal ob = bp.getOutstanding() == null ? BigDecimal.ZERO
                            : BigDecimal.valueOf(bp.getOutstanding()).setScale(2, RoundingMode.HALF_UP);
                    createPartyLedger(tenantId, bp.getName(), creditorsGroup.getId(), "BUYING", bp.getId(), ob.abs(), ob.signum() < 0 ? "DR" : "CR");
                }
            }
        }
    }

    // --- Overview & Chart of Accounts ---

    @Transactional
    public AccountingOverview getOverview() {
        long tenantId = TenantContext.requireTenantId();
        ensureChartSeeded(tenantId);
        List<AccGroup> groups = groupRepo.findByTenantIdAndIsDeletedFalseOrderByIdAsc(tenantId);
        Map<Integer, AccGroup> groupMap = mapGroups(groups);
        List<LedgerView> ledgers = buildLedgerViews(tenantId, groupMap);

        BigDecimal cashBalance = sumGroupSignedBalance(ledgers, "Cash-in-Hand");
        BigDecimal bankBalance = sumGroupSignedBalance(ledgers, "Bank Accounts");
        BigDecimal debtorsTotal = sumGroupSignedBalance(ledgers, "Sundry Debtors");
        BigDecimal creditorsTotal = sumGroupSignedBalance(ledgers, "Sundry Creditors").negate();
        long postedCount = voucherRepo.findByTenantIdOrderByVoucherDateDescIdDesc(tenantId).stream()
                .filter(v -> "POSTED".equalsIgnoreCase(v.getStatus()))
                .count();

        List<GroupView> groupViews = groups.stream()
                .map(g -> new GroupView(g.getId(), g.getName(), g.getNature(), g.getParentGroupId(), Boolean.TRUE.equals(g.getIsSystem())))
                .toList();

        return new AccountingOverview(cashBalance, bankBalance, debtorsTotal, creditorsTotal, postedCount, groupViews, ledgers);
    }

    @Transactional
    public LedgerView saveLedger(LedgerRequest req) {
        long tenantId = TenantContext.requireTenantId();
        ensureChartSeeded(tenantId);
        String name = requireText(req.name(), "Ledger name is required.");
        if (req.accountGroupId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Account group is required.");
        }
        AccGroup group = groupRepo.findByIdAndTenantIdAndIsDeletedFalse(req.accountGroupId(), tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account group not found"));

        LocalDateTime now = LocalDateTime.now();
        boolean isNew = req.id() == null;
        AccLedger ledger = isNew
                ? new AccLedger()
                : ledgerRepo.findByIdAndTenantIdAndIsDeletedFalse(req.id(), tenantId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ledger not found"));
        ledgerRepo.findByTenantIdAndNameIgnoreCaseAndIsDeletedFalse(tenantId, name)
                .filter(other -> !Objects.equals(other.getId(), ledger.getId()))
                .ifPresent(other -> {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "A ledger with this name already exists.");
                });

        String openType = "CR".equalsIgnoreCase(req.openingType()) ? "CR" : "DR";
        BigDecimal openAmt = req.openingBalance() == null ? BigDecimal.ZERO
                : req.openingBalance().abs().setScale(2, RoundingMode.HALF_UP);

        ledger.setTenantId(tenantId);
        ledger.setName(name);
        ledger.setAccountGroupId(group.getId());
        ledger.setBankName(trimOrNull(req.bankName()));
        ledger.setAccountNumber(trimOrNull(req.accountNumber()));
        ledger.setIfscCode(trimOrNull(req.ifscCode()));
        ledger.setOpeningBalance(openAmt);
        ledger.setOpeningType(openType);
        if (ledger.getIsSystem() == null) ledger.setIsSystem(false);
        ledger.setIsActive(req.isActive() == null || req.isActive());
        ledger.setIsDeleted(false);
        if (ledger.getCreatedAt() == null) ledger.setCreatedAt(now);
        ledger.setUpdatedAt(now);
        AccLedger saved = ledgerRepo.save(ledger);

        Map<Integer, AccGroup> groupMap = mapGroups(groupRepo.findByTenantIdAndIsDeletedFalseOrderByIdAsc(tenantId));
        return buildLedgerViews(tenantId, groupMap).stream()
                .filter(v -> Objects.equals(v.id(), saved.getId()))
                .findFirst()
                .orElseThrow();
    }

    // --- Vouchers (Double-Entry, All 8 Tally Types) ---

    @Transactional(readOnly = true)
    public List<VoucherView> listVouchers(String voucherType, LocalDate fromDate, LocalDate toDate) {
        long tenantId = TenantContext.requireTenantId();
        List<AccVoucherHeader> headers = voucherRepo.findByTenantIdOrderByVoucherDateDescIdDesc(tenantId).stream()
                .filter(v -> voucherType == null || voucherType.isBlank() || voucherType.equalsIgnoreCase(v.getVoucherType()))
                .filter(v -> fromDate == null || !v.getVoucherDate().isBefore(fromDate))
                .filter(v -> toDate == null || !v.getVoucherDate().isAfter(toDate))
                .toList();
        if (headers.isEmpty()) return List.of();
        Map<Integer, AccGroup> groupMap = mapGroups(groupRepo.findByTenantIdAndIsDeletedFalseOrderByIdAsc(tenantId));
        Map<Integer, AccLedger> ledgerMap = mapLedgers(tenantId);
        List<Integer> ids = headers.stream().map(AccVoucherHeader::getId).toList();
        Map<Integer, List<AccVoucherLine>> linesByVoucher = new HashMap<>();
        lineRepo.findByTenantIdAndVoucherIdInOrderByLineOrderAsc(tenantId, ids).forEach(line ->
                linesByVoucher.computeIfAbsent(line.getVoucherId(), k -> new ArrayList<>()).add(line));

        return headers.stream()
                .map(h -> toVoucherView(h, linesByVoucher.getOrDefault(h.getId(), List.of()), ledgerMap, groupMap))
                .toList();
    }

    @Transactional
    public VoucherView createManualVoucher(CreateVoucherRequest req) {
        long tenantId = TenantContext.requireTenantId();
        ensureChartSeeded(tenantId);
        return postVoucherInternal(
                tenantId,
                req.voucherType(),
                req.voucherDate(),
                req.referenceNo(),
                req.partyLedgerId(),
                req.narration(),
                req.lines(),
                "MANUAL",
                null,
                null
        );
    }

    /**
     * Idempotent auto-posting entry point for upstream modules (Purchases, Sales, Payments, Expenses).
     * Never creates duplicate entries if identical lines were already posted for (sourceType, sourceId);
     * if changed, posts a Reversal Voucher for the previous entry before posting the updated voucher.
     */
    @Transactional
    public VoucherView postOrReplaceSourceVoucher(
            String sourceType,
            Integer sourceId,
            String voucherType,
            LocalDate voucherDate,
            String referenceNo,
            Integer partyLedgerId,
            String narration,
            List<VoucherLineInput> lines
    ) {
        long tenantId = TenantContext.requireTenantId();
        ensureChartSeeded(tenantId);
        Optional<AccVoucherHeader> existingOpt = voucherRepo.findByTenantIdAndSourceTypeAndSourceIdAndStatus(
                tenantId, sourceType, sourceId, "POSTED");
        if (existingOpt.isPresent()) {
            AccVoucherHeader existing = existingOpt.get();
            List<AccVoucherLine> oldLines = lineRepo.findByTenantIdAndVoucherIdOrderByLineOrderAsc(tenantId, existing.getId());
            if (isSameEntry(existing, oldLines, voucherType, voucherDate, lines)) {
                Map<Integer, AccGroup> groupMap = mapGroups(groupRepo.findByTenantIdAndIsDeletedFalseOrderByIdAsc(tenantId));
                return toVoucherView(existing, oldLines, mapLedgers(tenantId), groupMap);
            }
            reverseVoucherInternal(tenantId, existing, LocalDate.now(), "Auto-reversed after update to " + sourceType + " #" + sourceId);
        }
        return postVoucherInternal(tenantId, voucherType, voucherDate, referenceNo, partyLedgerId, narration, lines, sourceType, sourceId, null);
    }

    @Transactional
    public VoucherView reverseVoucher(Integer voucherId, ReversalRequest req) {
        long tenantId = TenantContext.requireTenantId();
        AccVoucherHeader existing = voucherRepo.findByIdAndTenantId(voucherId, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Voucher not found"));
        LocalDate revDate = req != null && req.reversalDate() != null ? req.reversalDate() : LocalDate.now();
        String reason = req != null ? trimOrNull(req.reason()) : null;
        return reverseVoucherInternal(tenantId, existing, revDate, reason);
    }

    private VoucherView reverseVoucherInternal(long tenantId, AccVoucherHeader original, LocalDate revDate, String reason) {
        if ("REVERSED".equalsIgnoreCase(original.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Voucher " + original.getVoucherNo() + " is already reversed.");
        }
        List<AccVoucherLine> origLines = lineRepo.findByTenantIdAndVoucherIdOrderByLineOrderAsc(tenantId, original.getId());
        List<VoucherLineInput> mirrorLines = origLines.stream()
                .map(l -> new VoucherLineInput(
                        l.getLedgerId(),
                        l.getCreditAmount(),
                        l.getDebitAmount(),
                        "Reversal of " + original.getVoucherNo()))
                .toList();
        String revType = "JOURNAL";
        String revNarration = "REVERSAL of " + original.getVoucherNo() + (reason != null ? ": " + reason : "");
        VoucherView revView = postVoucherInternal(
                tenantId, revType, revDate, original.getVoucherNo(), original.getPartyLedgerId(),
                revNarration, mirrorLines, "REVERSAL", original.getId(), original.getId());

        original.setStatus("REVERSED");
        original.setReversedByVoucherId(revView.id());
        original.setUpdatedAt(LocalDateTime.now());
        voucherRepo.save(original);
        return revView;
    }

    private VoucherView postVoucherInternal(
            long tenantId,
            String rawType,
            LocalDate voucherDate,
            String referenceNo,
            Integer partyLedgerId,
            String narration,
            List<VoucherLineInput> inputs,
            String sourceType,
            Integer sourceId,
            Integer reversalOfVoucherId
    ) {
        String type = requireText(rawType, "Voucher type is required.").toUpperCase(Locale.ROOT);
        if (!VOUCHER_TYPES.contains(type)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported voucher type: " + type);
        }
        if (inputs == null || inputs.size() < 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A double-entry voucher requires at least 2 lines.");
        }

        Map<Integer, AccGroup> groupMap = mapGroups(groupRepo.findByTenantIdAndIsDeletedFalseOrderByIdAsc(tenantId));
        Map<Integer, AccLedger> ledgerMap = mapLedgers(tenantId);

        BigDecimal totalDr = BigDecimal.ZERO;
        BigDecimal totalCr = BigDecimal.ZERO;
        List<VoucherLineInput> normalized = new ArrayList<>();

        for (VoucherLineInput in : inputs) {
            if (in.ledgerId() == null || !ledgerMap.containsKey(in.ledgerId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Valid ledger is required on all lines.");
            }
            BigDecimal dr = in.debitAmount() == null ? BigDecimal.ZERO : in.debitAmount().setScale(2, RoundingMode.HALF_UP);
            BigDecimal cr = in.creditAmount() == null ? BigDecimal.ZERO : in.creditAmount().setScale(2, RoundingMode.HALF_UP);
            if (dr.signum() < 0 || cr.signum() < 0 || (dr.signum() > 0 && cr.signum() > 0) || (dr.signum() == 0 && cr.signum() == 0)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Each line must have either a positive debit or a positive credit amount.");
            }
            if ("CONTRA".equals(type) && sourceType != null && !"REVERSAL".equals(sourceType)) {
                AccGroup g = groupMap.get(ledgerMap.get(in.ledgerId()).getAccountGroupId());
                if (g == null || (!"Cash-in-Hand".equalsIgnoreCase(g.getName()) && !"Bank Accounts".equalsIgnoreCase(g.getName()))) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Contra vouchers can only use Cash-in-Hand or Bank Accounts ledgers.");
                }
            }
            totalDr = totalDr.add(dr);
            totalCr = totalCr.add(cr);
            normalized.add(new VoucherLineInput(in.ledgerId(), dr, cr, trimOrNull(in.lineNarration())));
        }

        if (totalDr.compareTo(BigDecimal.ZERO) <= 0 || totalDr.compareTo(totalCr) != 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Double-entry mismatch: Total Debit (" + totalDr + ") must equal Total Credit (" + totalCr + ").");
        }

        LocalDate date = voucherDate != null ? voucherDate : LocalDate.now();
        String fy = resolveFinancialYear(date);
        String prefix = VOUCHER_PREFIXES.getOrDefault(type, "VCH");
        long seq = voucherRepo.countByTenantIdAndVoucherTypeAndFinancialYear(tenantId, type, fy) + 1;
        String voucherNo = prefix + "-" + fy + "-" + String.format("%04d", seq);

        LocalDateTime now = LocalDateTime.now();
        AccVoucherHeader header = new AccVoucherHeader();
        header.setTenantId(tenantId);
        header.setVoucherNo(voucherNo);
        header.setVoucherType(type);
        header.setVoucherDate(date);
        header.setFinancialYear(fy);
        header.setReferenceNo(trimOrNull(referenceNo));
        header.setPartyLedgerId(partyLedgerId);
        header.setTotalAmount(totalDr);
        header.setNarration(trimOrNull(narration));
        header.setSourceType(sourceType);
        header.setSourceId(sourceId);
        header.setStatus("POSTED");
        header.setReversalOfVoucherId(reversalOfVoucherId);
        header.setCreatedAt(now);
        header.setUpdatedAt(now);
        AccVoucherHeader saved = voucherRepo.save(header);

        List<AccVoucherLine> savedLines = new ArrayList<>();
        int idx = 1;
        for (VoucherLineInput line : normalized) {
            AccVoucherLine vl = new AccVoucherLine();
            vl.setTenantId(tenantId);
            vl.setVoucherId(saved.getId());
            vl.setLineOrder(idx++);
            vl.setLedgerId(line.ledgerId());
            vl.setDebitAmount(line.debitAmount());
            vl.setCreditAmount(line.creditAmount());
            AccGroup grp = groupMap.get(ledgerMap.get(line.ledgerId()).getAccountGroupId());
            boolean isCash = grp != null && "Cash-in-Hand".equalsIgnoreCase(grp.getName());
            vl.setBankCleared(isCash);
            vl.setBankClearDate(isCash ? date : null);
            vl.setLineNarration(line.lineNarration());
            savedLines.add(lineRepo.save(vl));
        }

        return toVoucherView(saved, savedLines, ledgerMap, groupMap);
    }

    // --- Cash & Bank Management + Reconciliation ---

    @Transactional
    public CashBankOverview getCashBankOverview(Integer bankLedgerId) {
        long tenantId = TenantContext.requireTenantId();
        ensureChartSeeded(tenantId);
        Map<Integer, AccGroup> groupMap = mapGroups(groupRepo.findByTenantIdAndIsDeletedFalseOrderByIdAsc(tenantId));
        Map<Integer, AccLedger> ledgerMap = mapLedgers(tenantId);
        List<AccVoucherHeader> headers = voucherRepo.findByTenantIdOrderByVoucherDateDescIdDesc(tenantId);
        Map<Integer, AccVoucherHeader> headerMap = new HashMap<>();
        headers.forEach(h -> headerMap.put(h.getId(), h));

        List<AccVoucherLine> allLines = lineRepo.findByTenantIdOrderByVoucherIdAscLineOrderAsc(tenantId);
        Map<Integer, List<AccVoucherLine>> linesByLedger = new HashMap<>();
        for (AccVoucherLine l : allLines) {
            linesByLedger.computeIfAbsent(l.getLedgerId(), k -> new ArrayList<>()).add(l);
        }

        List<CashBankAccountSummary> accounts = new ArrayList<>();
        Set<Integer> cashBankLedgerIds = new HashSet<>();
        Set<Integer> bankOnlyIds = new HashSet<>();

        for (AccLedger l : ledgerMap.values()) {
            AccGroup g = groupMap.get(l.getAccountGroupId());
            if (g == null) continue;
            boolean isCash = "Cash-in-Hand".equalsIgnoreCase(g.getName());
            boolean isBank = "Bank Accounts".equalsIgnoreCase(g.getName());
            if (!isCash && !isBank) continue;
            cashBankLedgerIds.add(l.getId());
            if (isBank) bankOnlyIds.add(l.getId());

            BigDecimal openSigned = signedOpening(l);
            BigDecimal bookSigned = openSigned;
            BigDecimal recSigned = openSigned;
            int pendingCount = 0;
            for (AccVoucherLine vl : linesByLedger.getOrDefault(l.getId(), List.of())) {
                BigDecimal net = vl.getDebitAmount().subtract(vl.getCreditAmount());
                bookSigned = bookSigned.add(net);
                if (isCash || Boolean.TRUE.equals(vl.getBankCleared())) {
                    recSigned = recSigned.add(net);
                } else {
                    pendingCount++;
                }
            }
            accounts.add(new CashBankAccountSummary(
                    l.getId(), l.getName(), g.getName(), l.getBankName(), l.getAccountNumber(),
                    bookSigned.abs(), bookSigned.signum() < 0 ? "CR" : "DR",
                    recSigned.abs(), recSigned.signum() < 0 ? "CR" : "DR",
                    pendingCount
            ));
        }
        accounts.sort(Comparator.comparing(CashBankAccountSummary::groupName).thenComparing(CashBankAccountSummary::name));

        Set<Integer> entryLedgerFilter = bankLedgerId != null ? Set.of(bankLedgerId) : (bankOnlyIds.isEmpty() ? cashBankLedgerIds : bankOnlyIds);
        List<CashBankEntryView> entries = allLines.stream()
                .filter(vl -> entryLedgerFilter.contains(vl.getLedgerId()))
                .map(vl -> {
                    AccVoucherHeader vh = headerMap.get(vl.getVoucherId());
                    AccLedger lg = ledgerMap.get(vl.getLedgerId());
                    return new CashBankEntryView(
                            vl.getId(),
                            vl.getVoucherId(),
                            vh != null ? vh.getVoucherNo() : "#" + vl.getVoucherId(),
                            vh != null ? vh.getVoucherType() : "",
                            vh != null ? vh.getVoucherDate() : LocalDate.now(),
                            vl.getLedgerId(),
                            lg != null ? lg.getName() : "Account",
                            vl.getDebitAmount(),
                            vl.getCreditAmount(),
                            Boolean.TRUE.equals(vl.getBankCleared()),
                            vl.getBankClearDate(),
                            vl.getLineNarration() != null ? vl.getLineNarration() : (vh != null ? vh.getNarration() : null)
                    );
                })
                .sorted(Comparator.comparing(CashBankEntryView::voucherDate).reversed().thenComparing(CashBankEntryView::voucherId).reversed())
                .toList();

        return new CashBankOverview(accounts, entries);
    }

    @Transactional
    public void reconcileBankLine(ReconcileRequest req) {
        long tenantId = TenantContext.requireTenantId();
        if (req.voucherLineId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Voucher line is required.");
        }
        AccVoucherLine line = lineRepo.findByIdAndTenantId(req.voucherLineId(), tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Voucher line not found"));
        line.setBankCleared(req.cleared());
        line.setBankClearDate(req.cleared() ? (req.clearDate() != null ? req.clearDate() : LocalDate.now()) : null);
        lineRepo.save(line);
    }

    // --- Customer & Supplier Ledgers ---

    @Transactional
    public List<PartyLedgerSummaryRow> listPartyLedgerSummaries(String partyTypeFilter) {
        long tenantId = TenantContext.requireTenantId();
        ensureChartSeeded(tenantId);
        List<AccLedger> partyLedgers = ledgerRepo.findByTenantIdAndIsDeletedFalseOrderByNameAsc(tenantId).stream()
                .filter(l -> l.getPartyType() != null)
                .filter(l -> partyTypeFilter == null || partyTypeFilter.isBlank() || partyTypeFilter.equalsIgnoreCase(l.getPartyType()))
                .toList();
        if (partyLedgers.isEmpty()) return List.of();

        Map<Integer, AccVoucherHeader> headerMap = new HashMap<>();
        voucherRepo.findByTenantIdOrderByVoucherDateDescIdDesc(tenantId).forEach(h -> headerMap.put(h.getId(), h));
        Map<Integer, List<AccVoucherLine>> linesByLedger = new HashMap<>();
        lineRepo.findByTenantIdOrderByVoucherIdAscLineOrderAsc(tenantId).forEach(l ->
                linesByLedger.computeIfAbsent(l.getLedgerId(), k -> new ArrayList<>()).add(l));

        return partyLedgers.stream()
                .map(l -> buildPartySummaryRow(l, linesByLedger.getOrDefault(l.getId(), List.of()), headerMap, null, null))
                .toList();
    }

    @Transactional
    public PartyLedgerStatementView getPartyLedgerStatement(Integer ledgerId, LocalDate fromDate, LocalDate toDate) {
        long tenantId = TenantContext.requireTenantId();
        ensureChartSeeded(tenantId);
        AccLedger ledger = ledgerRepo.findByIdAndTenantIdAndIsDeletedFalse(ledgerId, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ledger not found"));

        Map<Integer, AccVoucherHeader> headerMap = new HashMap<>();
        voucherRepo.findByTenantIdOrderByVoucherDateDescIdDesc(tenantId).forEach(h -> headerMap.put(h.getId(), h));
        Map<Integer, AccLedger> ledgerMap = mapLedgers(tenantId);
        List<AccVoucherLine> allLedgerLines = lineRepo.findByTenantIdAndLedgerIdOrderByIdAsc(tenantId, ledgerId);
        Map<Integer, List<AccVoucherLine>> linesByVoucher = new HashMap<>();
        for (AccVoucherLine vl : lineRepo.findByTenantIdOrderByVoucherIdAscLineOrderAsc(tenantId)) {
            linesByVoucher.computeIfAbsent(vl.getVoucherId(), k -> new ArrayList<>()).add(vl);
        }

        PartyLedgerSummaryRow summary = buildPartySummaryRow(ledger, allLedgerLines, headerMap, fromDate, toDate);
        BigDecimal running = "CR".equals(summary.openingType())
                ? summary.openingBalance().negate()
                : summary.openingBalance();

        List<AccVoucherLine> periodLines = allLedgerLines.stream()
                .filter(vl -> {
                    AccVoucherHeader vh = headerMap.get(vl.getVoucherId());
                    if (vh == null) return false;
                    if (fromDate != null && vh.getVoucherDate().isBefore(fromDate)) return false;
                    return toDate == null || !vh.getVoucherDate().isAfter(toDate);
                })
                .sorted(Comparator
                        .comparing((AccVoucherLine vl) -> headerMap.get(vl.getVoucherId()).getVoucherDate())
                        .thenComparing(AccVoucherLine::getVoucherId))
                .toList();

        List<PartyLedgerEntryView> entries = new ArrayList<>();
        for (AccVoucherLine vl : periodLines) {
            AccVoucherHeader vh = headerMap.get(vl.getVoucherId());
            running = running.add(vl.getDebitAmount()).subtract(vl.getCreditAmount());
            String contraNames = linesByVoucher.getOrDefault(vh.getId(), List.of()).stream()
                    .filter(other -> !Objects.equals(other.getLedgerId(), ledgerId))
                    .map(other -> ledgerMap.get(other.getLedgerId()) != null ? ledgerMap.get(other.getLedgerId()).getName() : "Account")
                    .distinct()
                    .reduce((a, b) -> a + ", " + b)
                    .orElse(vh.getVoucherType());
            entries.add(new PartyLedgerEntryView(
                    vh.getVoucherDate(),
                    vh.getVoucherNo(),
                    vh.getVoucherType(),
                    contraNames,
                    vh.getNarration(),
                    vl.getDebitAmount(),
                    vl.getCreditAmount(),
                    running.abs(),
                    running.signum() < 0 ? "CR" : "DR"
            ));
        }

        return new PartyLedgerStatementView(summary, fromDate, toDate, entries);
    }

    // --- Helpers ---

    private PartyLedgerSummaryRow buildPartySummaryRow(
            AccLedger ledger,
            List<AccVoucherLine> lines,
            Map<Integer, AccVoucherHeader> headerMap,
            LocalDate fromDate,
            LocalDate toDate
    ) {
        BigDecimal openSigned = signedOpening(ledger);
        BigDecimal totalDr = BigDecimal.ZERO;
        BigDecimal totalCr = BigDecimal.ZERO;
        BigDecimal paymentsReceived = BigDecimal.ZERO;
        BigDecimal paymentsMade = BigDecimal.ZERO;

        for (AccVoucherLine vl : lines) {
            AccVoucherHeader vh = headerMap.get(vl.getVoucherId());
            if (vh == null) continue;
            if (fromDate != null && vh.getVoucherDate().isBefore(fromDate)) {
                openSigned = openSigned.add(vl.getDebitAmount()).subtract(vl.getCreditAmount());
                continue;
            }
            if (toDate != null && vh.getVoucherDate().isAfter(toDate)) {
                continue;
            }
            totalDr = totalDr.add(vl.getDebitAmount());
            totalCr = totalCr.add(vl.getCreditAmount());
            if ("RECEIPT".equalsIgnoreCase(vh.getVoucherType()) && vl.getCreditAmount().signum() > 0) {
                paymentsReceived = paymentsReceived.add(vl.getCreditAmount());
            }
            if ("PAYMENT".equalsIgnoreCase(vh.getVoucherType()) && vl.getDebitAmount().signum() > 0) {
                paymentsMade = paymentsMade.add(vl.getDebitAmount());
            }
        }

        BigDecimal closeSigned = openSigned.add(totalDr).subtract(totalCr);
        // For SELLING (debtor): positive (DR) = customer owes us. For BUYING (creditor): negative (CR) = we owe supplier.
        BigDecimal pending = "BUYING".equalsIgnoreCase(ledger.getPartyType())
                ? closeSigned.negate().max(BigDecimal.ZERO)
                : closeSigned.max(BigDecimal.ZERO);

        return new PartyLedgerSummaryRow(
                ledger.getId(),
                ledger.getPartyId(),
                ledger.getName(),
                ledger.getPartyType(),
                openSigned.abs(),
                openSigned.signum() < 0 ? "CR" : "DR",
                totalDr,
                totalCr,
                paymentsReceived,
                paymentsMade,
                closeSigned.abs(),
                closeSigned.signum() < 0 ? "CR" : "DR",
                pending
        );
    }

    private List<LedgerView> buildLedgerViews(long tenantId, Map<Integer, AccGroup> groupMap) {
        List<AccLedger> ledgers = ledgerRepo.findByTenantIdAndIsDeletedFalseOrderByNameAsc(tenantId);
        Map<Integer, BigDecimal> netMovements = new HashMap<>();
        for (AccVoucherLine vl : lineRepo.findByTenantIdOrderByVoucherIdAscLineOrderAsc(tenantId)) {
            netMovements.merge(vl.getLedgerId(), vl.getDebitAmount().subtract(vl.getCreditAmount()), BigDecimal::add);
        }
        return ledgers.stream().map(l -> {
            AccGroup g = groupMap.get(l.getAccountGroupId());
            BigDecimal closeSigned = signedOpening(l).add(netMovements.getOrDefault(l.getId(), BigDecimal.ZERO));
            return new LedgerView(
                    l.getId(),
                    l.getName(),
                    l.getAccountGroupId(),
                    g != null ? g.getName() : "",
                    g != null ? g.getNature() : "",
                    l.getPartyType(),
                    l.getPartyId(),
                    l.getBankName(),
                    l.getAccountNumber(),
                    l.getIfscCode(),
                    l.getOpeningBalance(),
                    l.getOpeningType(),
                    closeSigned.abs(),
                    closeSigned.signum() < 0 ? "CR" : "DR",
                    Boolean.TRUE.equals(l.getIsSystem()),
                    Boolean.TRUE.equals(l.getIsActive())
            );
        }).toList();
    }

    private VoucherView toVoucherView(
            AccVoucherHeader h,
            List<AccVoucherLine> lines,
            Map<Integer, AccLedger> ledgerMap,
            Map<Integer, AccGroup> groupMap
    ) {
        AccLedger party = h.getPartyLedgerId() != null ? ledgerMap.get(h.getPartyLedgerId()) : null;
        List<VoucherLineView> lineViews = lines.stream().map(vl -> {
            AccLedger l = ledgerMap.get(vl.getLedgerId());
            AccGroup g = l != null ? groupMap.get(l.getAccountGroupId()) : null;
            return new VoucherLineView(
                    vl.getId(),
                    vl.getLineOrder(),
                    vl.getLedgerId(),
                    l != null ? l.getName() : "Ledger #" + vl.getLedgerId(),
                    g != null ? g.getName() : "",
                    vl.getDebitAmount(),
                    vl.getCreditAmount(),
                    Boolean.TRUE.equals(vl.getBankCleared()),
                    vl.getBankClearDate(),
                    vl.getLineNarration()
            );
        }).toList();
        return new VoucherView(
                h.getId(),
                h.getVoucherNo(),
                h.getVoucherType(),
                h.getVoucherDate(),
                h.getFinancialYear(),
                h.getReferenceNo(),
                h.getPartyLedgerId(),
                party != null ? party.getName() : null,
                h.getTotalAmount(),
                h.getNarration(),
                h.getSourceType(),
                h.getSourceId(),
                h.getStatus(),
                h.getReversedByVoucherId(),
                h.getReversalOfVoucherId(),
                h.getCreatedBy(),
                lineViews
        );
    }

    private boolean isSameEntry(
            AccVoucherHeader existing,
            List<AccVoucherLine> oldLines,
            String voucherType,
            LocalDate voucherDate,
            List<VoucherLineInput> newLines
    ) {
        if (!existing.getVoucherType().equalsIgnoreCase(voucherType) || !Objects.equals(existing.getVoucherDate(), voucherDate)) {
            return false;
        }
        if (oldLines.size() != newLines.size()) return false;
        for (int i = 0; i < oldLines.size(); i++) {
            AccVoucherLine ol = oldLines.get(i);
            VoucherLineInput nl = newLines.get(i);
            BigDecimal ndr = nl.debitAmount() == null ? BigDecimal.ZERO : nl.debitAmount().setScale(2, RoundingMode.HALF_UP);
            BigDecimal ncr = nl.creditAmount() == null ? BigDecimal.ZERO : nl.creditAmount().setScale(2, RoundingMode.HALF_UP);
            if (!Objects.equals(ol.getLedgerId(), nl.ledgerId())
                    || ol.getDebitAmount().compareTo(ndr) != 0
                    || ol.getCreditAmount().compareTo(ncr) != 0) {
                return false;
            }
        }
        return true;
    }

    private BigDecimal sumGroupSignedBalance(List<LedgerView> ledgers, String groupName) {
        return ledgers.stream()
                .filter(l -> groupName.equalsIgnoreCase(l.groupName()))
                .map(l -> "CR".equals(l.closingType()) ? l.closingBalance().negate() : l.closingBalance())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal signedOpening(AccLedger l) {
        BigDecimal ob = l.getOpeningBalance() == null ? BigDecimal.ZERO : l.getOpeningBalance();
        return "CR".equalsIgnoreCase(l.getOpeningType()) ? ob.negate() : ob;
    }

    private AccGroup createGroup(long tenantId, String name, String nature, Integer parentId) {
        LocalDateTime now = LocalDateTime.now();
        AccGroup g = new AccGroup();
        g.setTenantId(tenantId);
        g.setName(name);
        g.setNature(nature);
        g.setParentGroupId(parentId);
        g.setIsSystem(true);
        g.setIsActive(true);
        g.setIsDeleted(false);
        g.setCreatedAt(now);
        g.setUpdatedAt(now);
        return groupRepo.save(g);
    }

    private void ensureSystemLedger(long tenantId, String name, Integer groupId, BigDecimal opening, String openingType) {
        if (ledgerRepo.findByTenantIdAndNameIgnoreCaseAndIsDeletedFalse(tenantId, name).isPresent()) return;
        LocalDateTime now = LocalDateTime.now();
        AccLedger l = new AccLedger();
        l.setTenantId(tenantId);
        l.setName(name);
        l.setAccountGroupId(groupId);
        l.setOpeningBalance(opening);
        l.setOpeningType(openingType);
        l.setIsSystem(true);
        l.setIsActive(true);
        l.setIsDeleted(false);
        l.setCreatedAt(now);
        l.setUpdatedAt(now);
        ledgerRepo.save(l);
    }

    private void createPartyLedger(
            long tenantId, String name, Integer groupId, String partyType, Integer partyId,
            BigDecimal opening, String openingType
    ) {
        LocalDateTime now = LocalDateTime.now();
        AccLedger l = new AccLedger();
        l.setTenantId(tenantId);
        l.setName(name + " (" + ("SELLING".equals(partyType) ? "Customer" : "Supplier") + ")");
        l.setAccountGroupId(groupId);
        l.setPartyType(partyType);
        l.setPartyId(partyId);
        l.setOpeningBalance(opening);
        l.setOpeningType(openingType);
        l.setIsSystem(true);
        l.setIsActive(true);
        l.setIsDeleted(false);
        l.setCreatedAt(now);
        l.setUpdatedAt(now);
        ledgerRepo.save(l);
    }

    private String resolveFinancialYear(LocalDate date) {
        int year = date.getMonthValue() >= 4 ? date.getYear() : date.getYear() - 1;
        return year + "-" + String.valueOf(year + 1).substring(2);
    }

    private Map<Integer, AccGroup> mapGroups(List<AccGroup> groups) {
        Map<Integer, AccGroup> map = new HashMap<>();
        groups.forEach(g -> map.put(g.getId(), g));
        return map;
    }

    private Map<Integer, AccLedger> mapLedgers(long tenantId) {
        Map<Integer, AccLedger> map = new HashMap<>();
        ledgerRepo.findByTenantIdAndIsDeletedFalseOrderByNameAsc(tenantId).forEach(l -> map.put(l.getId(), l));
        return map;
    }

    private String requireText(String val, String message) {
        if (val == null || val.trim().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
        return val.trim();
    }

    private String trimOrNull(String val) {
        if (val == null) return null;
        String t = val.trim();
        return t.isEmpty() ? null : t;
    }
}
