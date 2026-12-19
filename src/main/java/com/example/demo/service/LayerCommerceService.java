package com.example.demo.service;

import com.example.demo.dto.AccountingDtos.ReversalRequest;
import com.example.demo.dto.AccountingDtos.VoucherLineInput;
import com.example.demo.dto.AccountingDtos.VoucherView;
import com.example.demo.dto.LayerCommerceDtos.*;
import com.example.demo.entity.*;
import com.example.demo.repository.*;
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
import java.time.LocalDateTime;
import java.util.*;

@Service
public class LayerCommerceService {
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final LayerPurchaseRepository purchaseRepo;
    private final LayerPurchaseLineRepository purchaseLineRepo;
    private final LayerSaleRepository saleRepo;
    private final LayerSaleLineRepository saleLineRepo;
    private final LayerExpenseRepository expenseRepo;
    private final LayerAuditLogRepository auditRepo;
    private final BuyingPartyRepository buyingPartyRepo;
    private final SellingPartyRepository sellingPartyRepo;
    private final LayerItemRepository itemRepo;
    private final LayerBirdBatchRepository batchRepo;
    private final LayerShedRepository shedRepo;
    private final LayerGodownRepository godownRepo;
    private final LayerEggGradeRepository gradeRepo;
    private final AccLedgerRepository ledgerRepo;
    private final LayerFarmService farmService;
    private final AccountingService accountingService;

    public LayerCommerceService(
            LayerPurchaseRepository purchaseRepo,
            LayerPurchaseLineRepository purchaseLineRepo,
            LayerSaleRepository saleRepo,
            LayerSaleLineRepository saleLineRepo,
            LayerExpenseRepository expenseRepo,
            LayerAuditLogRepository auditRepo,
            BuyingPartyRepository buyingPartyRepo,
            SellingPartyRepository sellingPartyRepo,
            LayerItemRepository itemRepo,
            LayerBirdBatchRepository batchRepo,
            LayerShedRepository shedRepo,
            LayerGodownRepository godownRepo,
            LayerEggGradeRepository gradeRepo,
            AccLedgerRepository ledgerRepo,
            LayerFarmService farmService,
            AccountingService accountingService
    ) {
        this.purchaseRepo = purchaseRepo;
        this.purchaseLineRepo = purchaseLineRepo;
        this.saleRepo = saleRepo;
        this.saleLineRepo = saleLineRepo;
        this.expenseRepo = expenseRepo;
        this.auditRepo = auditRepo;
        this.buyingPartyRepo = buyingPartyRepo;
        this.sellingPartyRepo = sellingPartyRepo;
        this.itemRepo = itemRepo;
        this.batchRepo = batchRepo;
        this.shedRepo = shedRepo;
        this.godownRepo = godownRepo;
        this.gradeRepo = gradeRepo;
        this.ledgerRepo = ledgerRepo;
        this.farmService = farmService;
        this.accountingService = accountingService;
    }

    // --- Purchase Management ---

    @Transactional(readOnly = true)
    public List<PurchaseView> listPurchases() {
        long tenantId = TenantContext.requireTenantId();
        List<LayerPurchase> list = purchaseRepo.findByTenantIdAndIsDeletedFalseOrderByPurchaseDateDescIdDesc(tenantId);
        if (list.isEmpty()) return List.of();
        Map<Integer, BuyingParty> suppliers = mapSuppliers(tenantId);
        Map<Integer, LayerItem> items = farmService.mapItems(tenantId);
        Map<Integer, LayerBirdBatch> batches = farmService.mapBatches(tenantId);
        Map<Integer, LayerShed> sheds = farmService.mapSheds(tenantId);
        List<Integer> ids = list.stream().map(LayerPurchase::getId).toList();
        Map<Integer, List<LayerPurchaseLine>> linesByPurchase = new HashMap<>();
        purchaseLineRepo.findByTenantIdAndPurchaseIdInOrderByIdAsc(tenantId, ids)
                .forEach(l -> linesByPurchase.computeIfAbsent(l.getPurchaseId(), k -> new ArrayList<>()).add(l));
        return list.stream().map(p -> toPurchaseView(p, linesByPurchase.getOrDefault(p.getId(), List.of()), suppliers, items, batches, sheds)).toList();
    }

    @Transactional
    public PurchaseView createPurchase(CreatePurchaseRequest req) {
        long tenantId = TenantContext.requireTenantId();
        accountingService.ensureChartSeeded(tenantId);
        String mode = normalizePaymentMode(req.paymentMode(), true);
        if ("CREDIT".equals(mode) && req.buyingPartyId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Supplier is required for credit purchases.");
        }
        BuyingParty supplier = req.buyingPartyId() != null
                ? buyingPartyRepo.findById(req.buyingPartyId())
                        .filter(bp -> Objects.equals(bp.getTenantId(), tenantId))
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Supplier not found"))
                : null;
        if (req.lines() == null || req.lines().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Add at least one purchase item.");
        }

        LocalDate date = req.purchaseDate() != null ? req.purchaseDate() : LocalDate.now();
        String invoiceNo = req.invoiceNo() != null && !req.invoiceNo().isBlank()
                ? req.invoiceNo().trim()
                : "PINV-" + date.toString().replace("-", "") + "-" + (purchaseRepo.findByTenantIdAndIsDeletedFalseOrderByPurchaseDateDescIdDesc(tenantId).size() + 1);
        Integer creditLedgerId = resolveCreditOrCashLedger(tenantId, mode, req.cashBankLedgerId(), "BUYING", supplier != null ? supplier.getId() : null);
        String paymentStatus = req.paymentStatus() != null && !req.paymentStatus().isBlank()
                ? req.paymentStatus().trim().toUpperCase(Locale.ROOT)
                : ("CREDIT".equals(mode) ? "UNPAID" : "PAID");

        LocalDateTime now = LocalDateTime.now();
        LayerPurchase header = new LayerPurchase();
        header.setTenantId(tenantId);
        header.setInvoiceNo(invoiceNo);
        header.setPurchaseDate(date);
        header.setBuyingPartyId(supplier != null ? supplier.getId() : null);
        header.setPaymentMode(mode);
        header.setCashBankLedgerId(!"CREDIT".equals(mode) ? creditLedgerId : null);
        header.setPaymentStatus(paymentStatus);
        header.setStatus("POSTED");
        header.setNotes(farmService.trimOrNull(req.notes()));
        header.setIsDeleted(false);
        header.setCreatedAt(now);
        header.setUpdatedAt(now);
        LayerPurchase savedHeader = purchaseRepo.save(header);

        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal totalGst = BigDecimal.ZERO;
        Map<Integer, BigDecimal> debitByLedger = new LinkedHashMap<>();
        List<LayerPurchaseLine> savedLines = new ArrayList<>();

        for (PurchaseLineInput in : req.lines()) {
            String type = requireText(in.itemType(), "Line item type is required.").toUpperCase(Locale.ROOT);
            BigDecimal qty = requirePositive(in.qty(), "Quantity must be greater than 0.");
            BigDecimal rate = in.rate() == null ? BigDecimal.ZERO : in.rate().max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
            BigDecimal gstPct = in.gstPercent() == null ? BigDecimal.ZERO : in.gstPercent().max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
            BigDecimal netAmt = qty.multiply(rate).setScale(2, RoundingMode.HALF_UP);
            BigDecimal gstAmt = netAmt.multiply(gstPct).divide(HUNDRED, 2, RoundingMode.HALF_UP);
            BigDecimal lineTotal = netAmt.add(gstAmt).setScale(2, RoundingMode.HALF_UP);
            if (lineTotal.compareTo(BigDecimal.ZERO) <= 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Line amount must be greater than 0.");
            }

            LayerPurchaseLine line = new LayerPurchaseLine();
            line.setTenantId(tenantId);
            line.setPurchaseId(savedHeader.getId());
            line.setItemType(type);
            line.setItemId(in.itemId());
            line.setBatchId(in.batchId());
            line.setShedId(in.shedId());
            line.setDescription(farmService.trimOrNull(in.description()));
            line.setQty(qty);
            line.setRate(rate);
            line.setGstPercent(gstPct);
            line.setLineAmount(netAmt);
            line.setGstAmount(gstAmt);
            line.setLineTotal(lineTotal);

            applyPurchaseInventory(tenantId, date, savedHeader.getId(), invoiceNo, line);
            savedLines.add(purchaseLineRepo.save(line));

            String purchaseLedgerName = switch (type) {
                case "BIRD" -> "Bird Purchase";
                case "FEED" -> "Feed Purchase";
                case "MEDICINE" -> "Medicine Purchase";
                case "MATERIAL" -> "Farm Material Purchase";
                default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported purchase type: " + type);
            };
            Integer purchaseLedgerId = accountingService.resolveSystemLedgerId(tenantId, purchaseLedgerName);
            debitByLedger.merge(purchaseLedgerId, netAmt, BigDecimal::add);
            subtotal = subtotal.add(netAmt);
            totalGst = totalGst.add(gstAmt);
        }

        BigDecimal totalAmount = subtotal.add(totalGst).setScale(2, RoundingMode.HALF_UP);
        savedHeader.setSubtotal(subtotal);
        savedHeader.setGstAmount(totalGst);
        savedHeader.setTotalAmount(totalAmount);

        List<VoucherLineInput> voucherLines = new ArrayList<>();
        debitByLedger.forEach((ledgerId, amt) -> voucherLines.add(new VoucherLineInput(ledgerId, amt, BigDecimal.ZERO, "Purchase " + invoiceNo)));
        if (totalGst.signum() > 0) {
            Integer gstLedger = accountingService.resolveSystemLedgerId(tenantId, "Input GST");
            voucherLines.add(new VoucherLineInput(gstLedger, totalGst, BigDecimal.ZERO, "Input GST on " + invoiceNo));
        }
        voucherLines.add(new VoucherLineInput(creditLedgerId, BigDecimal.ZERO, totalAmount, "Purchase " + invoiceNo));

        VoucherView voucher = accountingService.postOrReplaceSourceVoucher(
                "LAYER_PURCHASE",
                savedHeader.getId(),
                "PURCHASE",
                date,
                invoiceNo,
                "CREDIT".equals(mode) ? creditLedgerId : null,
                "Purchase " + invoiceNo + (supplier != null ? " from " + supplier.getName() : ""),
                voucherLines
        );
        savedHeader.setVoucherId(voucher.id());
        savedHeader = purchaseRepo.save(savedHeader);
        logAudit(tenantId, "CREATE", "PURCHASE", savedHeader.getId(),
                "Posted purchase " + invoiceNo + " total ₹" + totalAmount);

        return toPurchaseView(savedHeader, savedLines, mapSuppliers(tenantId), farmService.mapItems(tenantId), farmService.mapBatches(tenantId), farmService.mapSheds(tenantId));
    }

    @Transactional
    public PurchaseView cancelPurchase(Integer id) {
        long tenantId = TenantContext.requireTenantId();
        LayerPurchase header = purchaseRepo.findByIdAndTenantIdAndIsDeletedFalse(id, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Purchase not found"));
        if ("CANCELLED".equalsIgnoreCase(header.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Purchase is already cancelled.");
        }
        List<LayerPurchaseLine> lines = purchaseLineRepo.findByTenantIdAndPurchaseIdOrderByIdAsc(tenantId, header.getId());
        for (LayerPurchaseLine line : lines) {
            reversePurchaseInventory(tenantId, header.getPurchaseDate(), header.getId(), header.getInvoiceNo(), line);
        }
        if (header.getVoucherId() != null) {
            accountingService.reverseVoucher(header.getVoucherId(), new ReversalRequest(LocalDate.now(), "Purchase " + header.getInvoiceNo() + " cancelled"));
        }
        header.setStatus("CANCELLED");
        header.setUpdatedAt(LocalDateTime.now());
        LayerPurchase saved = purchaseRepo.save(header);
        logAudit(tenantId, "CANCEL", "PURCHASE", saved.getId(), "Cancelled purchase " + saved.getInvoiceNo());
        return toPurchaseView(saved, lines, mapSuppliers(tenantId), farmService.mapItems(tenantId), farmService.mapBatches(tenantId), farmService.mapSheds(tenantId));
    }

    // --- Sales Management ---

    @Transactional(readOnly = true)
    public List<SaleView> listSales() {
        long tenantId = TenantContext.requireTenantId();
        List<LayerSale> list = saleRepo.findByTenantIdAndIsDeletedFalseOrderBySaleDateDescIdDesc(tenantId);
        if (list.isEmpty()) return List.of();
        Map<Integer, SellingParty> customers = mapCustomers(tenantId);
        Map<Integer, LayerEggGrade> grades = mapGrades(tenantId);
        Map<Integer, LayerGodown> godowns = farmService.mapGodowns(tenantId);
        Map<Integer, LayerBirdBatch> batches = farmService.mapBatches(tenantId);
        Map<Integer, LayerShed> sheds = farmService.mapSheds(tenantId);
        List<Integer> ids = list.stream().map(LayerSale::getId).toList();
        Map<Integer, List<LayerSaleLine>> linesBySale = new HashMap<>();
        saleLineRepo.findByTenantIdAndSaleIdInOrderByIdAsc(tenantId, ids)
                .forEach(l -> linesBySale.computeIfAbsent(l.getSaleId(), k -> new ArrayList<>()).add(l));
        return list.stream().map(s -> toSaleView(s, linesBySale.getOrDefault(s.getId(), List.of()), customers, grades, godowns, batches, sheds)).toList();
    }

    @Transactional
    public SaleView createSale(CreateSaleRequest req) {
        long tenantId = TenantContext.requireTenantId();
        accountingService.ensureChartSeeded(tenantId);
        String mode = normalizePaymentMode(req.paymentMode(), true);
        if ("CREDIT".equals(mode) && req.sellingPartyId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Customer is required for credit sales.");
        }
        SellingParty customer = req.sellingPartyId() != null
                ? sellingPartyRepo.findById(req.sellingPartyId())
                        .filter(sp -> Objects.equals(sp.getTenantId(), tenantId))
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Customer not found"))
                : null;
        if (req.lines() == null || req.lines().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Add at least one sale line.");
        }

        LocalDate date = req.saleDate() != null ? req.saleDate() : LocalDate.now();
        String invoiceNo = req.invoiceNo() != null && !req.invoiceNo().isBlank()
                ? req.invoiceNo().trim()
                : "SINV-" + date.toString().replace("-", "") + "-" + (saleRepo.findByTenantIdAndIsDeletedFalseOrderBySaleDateDescIdDesc(tenantId).size() + 1);
        Integer debitLedgerId = resolveCreditOrCashLedger(tenantId, mode, req.cashBankLedgerId(), "SELLING", customer != null ? customer.getId() : null);
        String paymentStatus = req.paymentStatus() != null && !req.paymentStatus().isBlank()
                ? req.paymentStatus().trim().toUpperCase(Locale.ROOT)
                : ("CREDIT".equals(mode) ? "UNPAID" : "PAID");

        LocalDateTime now = LocalDateTime.now();
        LayerSale header = new LayerSale();
        header.setTenantId(tenantId);
        header.setInvoiceNo(invoiceNo);
        header.setSaleDate(date);
        header.setSellingPartyId(customer != null ? customer.getId() : null);
        header.setPaymentMode(mode);
        header.setCashBankLedgerId(!"CREDIT".equals(mode) ? debitLedgerId : null);
        header.setPaymentStatus(paymentStatus);
        header.setStatus("POSTED");
        header.setNotes(farmService.trimOrNull(req.notes()));
        header.setIsDeleted(false);
        header.setCreatedAt(now);
        header.setUpdatedAt(now);
        LayerSale savedHeader = saleRepo.save(header);

        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal totalGst = BigDecimal.ZERO;
        Map<Integer, BigDecimal> creditByLedger = new LinkedHashMap<>();
        List<LayerSaleLine> savedLines = new ArrayList<>();

        for (SaleLineInput in : req.lines()) {
            String type = requireText(in.saleType(), "Sale type is required.").toUpperCase(Locale.ROOT);
            BigDecimal qty = requirePositive(in.qty(), "Quantity must be greater than 0.");
            BigDecimal rate = in.rate() == null ? BigDecimal.ZERO : in.rate().max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
            BigDecimal gstPct = in.gstPercent() == null ? BigDecimal.ZERO : in.gstPercent().max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
            BigDecimal netAmt = qty.multiply(rate).setScale(2, RoundingMode.HALF_UP);
            BigDecimal gstAmt = netAmt.multiply(gstPct).divide(HUNDRED, 2, RoundingMode.HALF_UP);
            BigDecimal lineTotal = netAmt.add(gstAmt).setScale(2, RoundingMode.HALF_UP);
            if (lineTotal.compareTo(BigDecimal.ZERO) <= 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Line amount must be greater than 0.");
            }

            LayerSaleLine line = new LayerSaleLine();
            line.setTenantId(tenantId);
            line.setSaleId(savedHeader.getId());
            line.setSaleType(type);
            line.setEggGradeId(in.eggGradeId());
            line.setGodownId(in.godownId());
            line.setBatchId(in.batchId());
            line.setShedId(in.shedId());
            line.setDescription(farmService.trimOrNull(in.description()));
            line.setQty(qty);
            line.setRate(rate);
            line.setGstPercent(gstPct);
            line.setLineAmount(netAmt);
            line.setGstAmount(gstAmt);
            line.setLineTotal(lineTotal);

            applySaleInventory(tenantId, date, savedHeader.getId(), invoiceNo, line);
            savedLines.add(saleLineRepo.save(line));

            String salesLedgerName = switch (type) {
                case "EGG" -> "Egg Sales";
                case "BIRD" -> "Bird Sales";
                case "OTHER" -> "Other Farm Sales";
                default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported saleType: " + type);
            };
            Integer salesLedgerId = accountingService.resolveSystemLedgerId(tenantId, salesLedgerName);
            creditByLedger.merge(salesLedgerId, netAmt, BigDecimal::add);
            subtotal = subtotal.add(netAmt);
            totalGst = totalGst.add(gstAmt);
        }

        BigDecimal totalAmount = subtotal.add(totalGst).setScale(2, RoundingMode.HALF_UP);
        savedHeader.setSubtotal(subtotal);
        savedHeader.setGstAmount(totalGst);
        savedHeader.setTotalAmount(totalAmount);

        List<VoucherLineInput> voucherLines = new ArrayList<>();
        voucherLines.add(new VoucherLineInput(debitLedgerId, totalAmount, BigDecimal.ZERO, "Sale " + invoiceNo));
        creditByLedger.forEach((ledgerId, amt) -> voucherLines.add(new VoucherLineInput(ledgerId, BigDecimal.ZERO, amt, "Sale " + invoiceNo)));
        if (totalGst.signum() > 0) {
            Integer gstLedger = accountingService.resolveSystemLedgerId(tenantId, "Output GST");
            voucherLines.add(new VoucherLineInput(gstLedger, BigDecimal.ZERO, totalGst, "Output GST on " + invoiceNo));
        }

        VoucherView voucher = accountingService.postOrReplaceSourceVoucher(
                "LAYER_SALE",
                savedHeader.getId(),
                "SALES",
                date,
                invoiceNo,
                "CREDIT".equals(mode) ? debitLedgerId : null,
                "Sale " + invoiceNo + (customer != null ? " to " + customer.getName() : ""),
                voucherLines
        );
        savedHeader.setVoucherId(voucher.id());
        savedHeader = saleRepo.save(savedHeader);
        logAudit(tenantId, "CREATE", "SALE", savedHeader.getId(),
                "Posted sale " + invoiceNo + " total ₹" + totalAmount);

        return toSaleView(savedHeader, savedLines, mapCustomers(tenantId), mapGrades(tenantId), farmService.mapGodowns(tenantId), farmService.mapBatches(tenantId), farmService.mapSheds(tenantId));
    }

    @Transactional
    public SaleView cancelSale(Integer id) {
        long tenantId = TenantContext.requireTenantId();
        LayerSale header = saleRepo.findByIdAndTenantIdAndIsDeletedFalse(id, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Sale not found"));
        if ("CANCELLED".equalsIgnoreCase(header.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Sale is already cancelled.");
        }
        List<LayerSaleLine> lines = saleLineRepo.findByTenantIdAndSaleIdOrderByIdAsc(tenantId, header.getId());
        for (LayerSaleLine line : lines) {
            reverseSaleInventory(tenantId, header.getSaleDate(), header.getId(), header.getInvoiceNo(), line);
        }
        if (header.getVoucherId() != null) {
            accountingService.reverseVoucher(header.getVoucherId(), new ReversalRequest(LocalDate.now(), "Sale " + header.getInvoiceNo() + " cancelled"));
        }
        header.setStatus("CANCELLED");
        header.setUpdatedAt(LocalDateTime.now());
        LayerSale saved = saleRepo.save(header);
        logAudit(tenantId, "CANCEL", "SALE", saved.getId(), "Cancelled sale " + saved.getInvoiceNo());
        return toSaleView(saved, lines, mapCustomers(tenantId), mapGrades(tenantId), farmService.mapGodowns(tenantId), farmService.mapBatches(tenantId), farmService.mapSheds(tenantId));
    }

    // --- Farm Expenses with Auto-Ledger Posting ---

    @Transactional(readOnly = true)
    public List<ExpenseView> listExpenses() {
        long tenantId = TenantContext.requireTenantId();
        Map<Integer, AccLedger> ledgers = new HashMap<>();
        ledgerRepo.findByTenantIdAndIsDeletedFalseOrderByNameAsc(tenantId).forEach(l -> ledgers.put(l.getId(), l));
        return expenseRepo.findByTenantIdAndIsDeletedFalseOrderByExpenseDateDescIdDesc(tenantId).stream()
                .map(e -> toExpenseView(e, ledgers))
                .toList();
    }

    @Transactional
    public ExpenseView createExpense(CreateExpenseRequest req) {
        long tenantId = TenantContext.requireTenantId();
        accountingService.ensureChartSeeded(tenantId);
        String category = requireText(req.category(), "Expense category is required.");
        BigDecimal amount = requirePositive(req.amount(), "Expense amount must be greater than 0.").setScale(2, RoundingMode.HALF_UP);
        String mode = normalizePaymentMode(req.paymentMode(), false);
        LocalDate date = req.expenseDate() != null ? req.expenseDate() : LocalDate.now();

        Integer cashBankId = req.cashBankLedgerId() != null
                ? req.cashBankLedgerId()
                : accountingService.resolveSystemLedgerId(tenantId, "BANK".equals(mode) ? "Primary Bank Account" : "Cash");
        Integer expenseLedgerId = req.expenseLedgerId() != null
                ? req.expenseLedgerId()
                : accountingService.resolveSystemLedgerId(tenantId, "Farm Direct Expenses");

        LocalDateTime now = LocalDateTime.now();
        LayerExpense exp = new LayerExpense();
        exp.setTenantId(tenantId);
        exp.setExpenseDate(date);
        exp.setCategory(category);
        exp.setAmount(amount);
        exp.setPaymentMode(mode);
        exp.setCashBankLedgerId(cashBankId);
        exp.setExpenseLedgerId(expenseLedgerId);
        exp.setDescription(farmService.trimOrNull(req.description()));
        exp.setAttachmentRef(farmService.trimOrNull(req.attachmentRef()));
        exp.setStatus("POSTED");
        exp.setIsDeleted(false);
        exp.setCreatedAt(now);
        exp.setUpdatedAt(now);
        LayerExpense saved = expenseRepo.save(exp);

        String narration = category + (saved.getDescription() != null ? " — " + saved.getDescription() : "");
        VoucherView voucher = accountingService.postOrReplaceSourceVoucher(
                "LAYER_EXPENSE",
                saved.getId(),
                "PAYMENT",
                date,
                saved.getAttachmentRef(),
                null,
                narration,
                List.of(
                        new VoucherLineInput(expenseLedgerId, amount, BigDecimal.ZERO, narration),
                        new VoucherLineInput(cashBankId, BigDecimal.ZERO, amount, narration)
                )
        );
        saved.setVoucherId(voucher.id());
        saved = expenseRepo.save(saved);
        logAudit(tenantId, "CREATE", "EXPENSE", saved.getId(), "Recorded expense " + category + " ₹" + amount);

        Map<Integer, AccLedger> ledgers = new HashMap<>();
        ledgerRepo.findByTenantIdAndIsDeletedFalseOrderByNameAsc(tenantId).forEach(l -> ledgers.put(l.getId(), l));
        return toExpenseView(saved, ledgers);
    }

    @Transactional
    public ExpenseView cancelExpense(Integer id) {
        long tenantId = TenantContext.requireTenantId();
        LayerExpense exp = expenseRepo.findByIdAndTenantIdAndIsDeletedFalse(id, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Expense not found"));
        if ("CANCELLED".equalsIgnoreCase(exp.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Expense is already cancelled.");
        }
        if (exp.getVoucherId() != null) {
            accountingService.reverseVoucher(exp.getVoucherId(), new ReversalRequest(LocalDate.now(), "Expense cancelled: " + exp.getCategory()));
        }
        exp.setStatus("CANCELLED");
        exp.setUpdatedAt(LocalDateTime.now());
        LayerExpense saved = expenseRepo.save(exp);
        logAudit(tenantId, "CANCEL", "EXPENSE", saved.getId(), "Cancelled expense " + saved.getCategory() + " ₹" + saved.getAmount());

        Map<Integer, AccLedger> ledgers = new HashMap<>();
        ledgerRepo.findByTenantIdAndIsDeletedFalseOrderByNameAsc(tenantId).forEach(l -> ledgers.put(l.getId(), l));
        return toExpenseView(saved, ledgers);
    }

    // --- Audit Log ---

    @Transactional(readOnly = true)
    public List<AuditLogView> listAuditLogs() {
        return auditRepo.findByTenantIdOrderByCreatedAtDescIdDesc(TenantContext.requireTenantId()).stream()
                .map(a -> new AuditLogView(a.getId(), a.getAction(), a.getEntityType(), a.getEntityId(), a.getSummary(), a.getPerformedBy(), a.getCreatedAt()))
                .toList();
    }

    public void logAudit(long tenantId, String action, String entityType, Integer entityId, String summary) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String user = auth != null ? auth.getName() : "system";
        LayerAuditLog log = new LayerAuditLog();
        log.setTenantId(tenantId);
        log.setAction(action);
        log.setEntityType(entityType);
        log.setEntityId(entityId);
        log.setSummary(summary);
        log.setPerformedBy(user);
        log.setCreatedAt(LocalDateTime.now());
        auditRepo.save(log);
    }

    // --- Inventory Synchronization Helpers ---

    private void applyPurchaseInventory(long tenantId, LocalDate date, Integer purchaseId, String invNo, LayerPurchaseLine line) {
        if ("BIRD".equals(line.getItemType())) {
            int qty = line.getQty().intValue();
            if (line.getBatchId() == null || line.getShedId() == null || qty <= 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Batch, shed, and whole-number bird quantity are required for bird purchase.");
            }
            LayerBirdBatch batch = batchRepo.findByIdAndTenantIdAndIsDeletedFalse(line.getBatchId(), tenantId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Batch not found"));
            shedRepo.findByIdAndTenantIdAndIsDeletedFalse(line.getShedId(), tenantId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Shed not found"));
            farmService.adjustBirdShedStock(tenantId, batch.getId(), line.getShedId(), qty);
            batch.setInitialQty(batch.getInitialQty() + qty);
            batch.setCurrentQty(batch.getCurrentQty() + qty);
            batch.setUpdatedAt(LocalDateTime.now());
            batchRepo.save(batch);
            farmService.saveBirdMovement(tenantId, batch.getId(), "INWARD", null, line.getShedId(), qty, date, "Purchase " + invNo);
            farmService.recordStockMovement(tenantId, date, "BIRD", null, null, null, line.getShedId(), batch.getId(),
                    "PURCHASE_IN", BigDecimal.valueOf(qty), BigDecimal.ZERO, "LAYER_PURCHASE", purchaseId, "Purchase " + invNo);
            return;
        }
        if (line.getItemId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Item selection is required for " + line.getItemType() + " purchase.");
        }
        LayerItem item = itemRepo.findByIdAndTenantIdAndIsDeletedFalse(line.getItemId(), tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Item not found"));
        item.setCurrentStock(item.getCurrentStock().add(line.getQty()));
        item.setUpdatedAt(LocalDateTime.now());
        itemRepo.save(item);
        farmService.recordStockMovement(tenantId, date, item.getCategory(), item.getId(), null, null, null, null,
                "PURCHASE_IN", line.getQty(), BigDecimal.ZERO, "LAYER_PURCHASE", purchaseId, "Purchase " + invNo);
    }

    private void reversePurchaseInventory(long tenantId, LocalDate date, Integer purchaseId, String invNo, LayerPurchaseLine line) {
        if ("BIRD".equals(line.getItemType())) {
            int qty = line.getQty().intValue();
            LayerBirdBatch batch = batchRepo.findByIdAndTenantIdAndIsDeletedFalse(line.getBatchId(), tenantId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Batch not found"));
            farmService.adjustBirdShedStock(tenantId, batch.getId(), line.getShedId(), -qty);
            batch.setCurrentQty(Math.max(0, batch.getCurrentQty() - qty));
            batch.setUpdatedAt(LocalDateTime.now());
            batchRepo.save(batch);
            farmService.saveBirdMovement(tenantId, batch.getId(), "ADJUSTMENT", line.getShedId(), null, qty, date, "Cancelled purchase " + invNo);
            farmService.recordStockMovement(tenantId, date, "BIRD", null, null, null, line.getShedId(), batch.getId(),
                    "ADJUSTMENT", BigDecimal.ZERO, BigDecimal.valueOf(qty), "PURCHASE_CANCEL", purchaseId, "Cancelled " + invNo);
            return;
        }
        LayerItem item = itemRepo.findByIdAndTenantIdAndIsDeletedFalse(line.getItemId(), tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Item not found"));
        if (item.getCurrentStock().compareTo(line.getQty()) < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Cannot cancel purchase: insufficient remaining stock for " + item.getName());
        }
        item.setCurrentStock(item.getCurrentStock().subtract(line.getQty()));
        item.setUpdatedAt(LocalDateTime.now());
        itemRepo.save(item);
        farmService.recordStockMovement(tenantId, date, item.getCategory(), item.getId(), null, null, null, null,
                "ADJUSTMENT", BigDecimal.ZERO, line.getQty(), "PURCHASE_CANCEL", purchaseId, "Cancelled " + invNo);
    }

    private void applySaleInventory(long tenantId, LocalDate date, Integer saleId, String invNo, LayerSaleLine line) {
        switch (line.getSaleType()) {
            case "EGG" -> {
                int qty = line.getQty().intValue();
                if (line.getGodownId() == null || line.getEggGradeId() == null || qty <= 0) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Godown, egg grade, and positive egg qty are required.");
                }
                godownRepo.findByIdAndTenantIdAndIsDeletedFalse(line.getGodownId(), tenantId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Godown not found"));
                gradeRepo.findByIdAndTenantIdAndIsDeletedFalse(line.getEggGradeId(), tenantId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Egg grade not found"));
                farmService.adjustEggStock(tenantId, line.getGodownId(), line.getEggGradeId(), -qty);
                farmService.recordStockMovement(tenantId, date, "EGG", null, line.getEggGradeId(), line.getGodownId(), null, null,
                        "SALE_OUT", BigDecimal.ZERO, BigDecimal.valueOf(qty), "LAYER_SALE", saleId, "Sale " + invNo);
            }
            case "BIRD" -> {
                int qty = line.getQty().intValue();
                if (line.getBatchId() == null || line.getShedId() == null || qty <= 0) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Batch, shed, and positive bird qty are required.");
                }
                LayerBirdBatch batch = batchRepo.findByIdAndTenantIdAndIsDeletedFalse(line.getBatchId(), tenantId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Batch not found"));
                shedRepo.findByIdAndTenantIdAndIsDeletedFalse(line.getShedId(), tenantId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Shed not found"));
                farmService.adjustBirdShedStock(tenantId, batch.getId(), line.getShedId(), -qty);
                batch.setCurrentQty(Math.max(0, batch.getCurrentQty() - qty));
                batch.setUpdatedAt(LocalDateTime.now());
                batchRepo.save(batch);
                farmService.saveBirdMovement(tenantId, batch.getId(), "SALE", line.getShedId(), null, qty, date, "Sale " + invNo);
                farmService.recordStockMovement(tenantId, date, "BIRD", null, null, null, line.getShedId(), batch.getId(),
                        "SALE_OUT", BigDecimal.ZERO, BigDecimal.valueOf(qty), "LAYER_SALE", saleId, "Sale " + invNo);
            }
            case "OTHER" -> {
                // Configurable miscellaneous product / manure / empty gunny sale (no mandatory stock table)
            }
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported saleType: " + line.getSaleType());
        }
    }

    private void reverseSaleInventory(long tenantId, LocalDate date, Integer saleId, String invNo, LayerSaleLine line) {
        switch (line.getSaleType()) {
            case "EGG" -> {
                int qty = line.getQty().intValue();
                farmService.adjustEggStock(tenantId, line.getGodownId(), line.getEggGradeId(), qty);
                farmService.recordStockMovement(tenantId, date, "EGG", null, line.getEggGradeId(), line.getGodownId(), null, null,
                        "ADJUSTMENT", BigDecimal.valueOf(qty), BigDecimal.ZERO, "SALE_CANCEL", saleId, "Cancelled " + invNo);
            }
            case "BIRD" -> {
                int qty = line.getQty().intValue();
                LayerBirdBatch batch = batchRepo.findByIdAndTenantIdAndIsDeletedFalse(line.getBatchId(), tenantId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Batch not found"));
                farmService.adjustBirdShedStock(tenantId, batch.getId(), line.getShedId(), qty);
                batch.setCurrentQty(batch.getCurrentQty() + qty);
                batch.setUpdatedAt(LocalDateTime.now());
                batchRepo.save(batch);
                farmService.saveBirdMovement(tenantId, batch.getId(), "ADJUSTMENT", null, line.getShedId(), qty, date, "Cancelled sale " + invNo);
                farmService.recordStockMovement(tenantId, date, "BIRD", null, null, null, line.getShedId(), batch.getId(),
                        "ADJUSTMENT", BigDecimal.valueOf(qty), BigDecimal.ZERO, "SALE_CANCEL", saleId, "Cancelled " + invNo);
            }
            default -> {}
        }
    }

    // --- Mapping Helpers ---

    private Integer resolveCreditOrCashLedger(
            long tenantId, String mode, Integer explicitCashBankLedgerId, String partyType, Integer partyId
    ) {
        if ("CREDIT".equals(mode)) {
            return accountingService.requirePartyLedgerId(tenantId, partyType, partyId);
        }
        if (explicitCashBankLedgerId != null) {
            return ledgerRepo.findByIdAndTenantIdAndIsDeletedFalse(explicitCashBankLedgerId, tenantId)
                    .map(AccLedger::getId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Cash/Bank ledger not found"));
        }
        return accountingService.resolveSystemLedgerId(tenantId, "BANK".equals(mode) ? "Primary Bank Account" : "Cash");
    }

    private String normalizePaymentMode(String raw, boolean allowCredit) {
        String mode = raw == null || raw.isBlank() ? (allowCredit ? "CREDIT" : "CASH") : raw.trim().toUpperCase(Locale.ROOT);
        if ("CASH".equals(mode) || "BANK".equals(mode) || (allowCredit && "CREDIT".equals(mode))) {
            return mode;
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported payment mode: " + mode);
    }

    private BigDecimal requirePositive(BigDecimal val, String msg) {
        if (val == null || val.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, msg);
        }
        return val;
    }

    private String requireText(String val, String msg) {
        if (val == null || val.trim().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, msg);
        }
        return val.trim();
    }

    private PurchaseView toPurchaseView(
            LayerPurchase p, List<LayerPurchaseLine> lines,
            Map<Integer, BuyingParty> suppliers, Map<Integer, LayerItem> items,
            Map<Integer, LayerBirdBatch> batches, Map<Integer, LayerShed> sheds
    ) {
        BuyingParty sp = p.getBuyingPartyId() != null ? suppliers.get(p.getBuyingPartyId()) : null;
        List<PurchaseLineView> lineViews = lines.stream().map(l -> {
            String label;
            if ("BIRD".equals(l.getItemType())) {
                LayerBirdBatch b = l.getBatchId() != null ? batches.get(l.getBatchId()) : null;
                LayerShed sh = l.getShedId() != null ? sheds.get(l.getShedId()) : null;
                label = "Birds (" + (b != null ? b.getBatchCode() : "Batch") + (sh != null ? " / " + sh.getName() : "") + ")";
            } else {
                LayerItem it = l.getItemId() != null ? items.get(l.getItemId()) : null;
                label = it != null ? it.getName() + " (" + it.getUnit() + ")" : (l.getDescription() != null ? l.getDescription() : l.getItemType());
            }
            return new PurchaseLineView(
                    l.getId(), l.getItemType(), l.getItemId(), l.getBatchId(), l.getShedId(),
                    label, l.getQty(), l.getRate(), l.getGstPercent(), l.getLineAmount(), l.getGstAmount(), l.getLineTotal());
        }).toList();
        return new PurchaseView(
                p.getId(), p.getInvoiceNo(), p.getPurchaseDate(), p.getBuyingPartyId(),
                sp != null ? sp.getName() : (p.getPaymentMode() + " Purchase"),
                p.getPaymentMode(), p.getCashBankLedgerId(), p.getPaymentStatus(),
                p.getSubtotal(), p.getGstAmount(), p.getTotalAmount(),
                p.getVoucherId(), p.getStatus(), p.getNotes(), lineViews);
    }

    private SaleView toSaleView(
            LayerSale s, List<LayerSaleLine> lines,
            Map<Integer, SellingParty> customers, Map<Integer, LayerEggGrade> grades,
            Map<Integer, LayerGodown> godowns, Map<Integer, LayerBirdBatch> batches, Map<Integer, LayerShed> sheds
    ) {
        SellingParty cp = s.getSellingPartyId() != null ? customers.get(s.getSellingPartyId()) : null;
        List<SaleLineView> lineViews = lines.stream().map(l -> {
            String label;
            if ("EGG".equals(l.getSaleType())) {
                LayerEggGrade gr = l.getEggGradeId() != null ? grades.get(l.getEggGradeId()) : null;
                LayerGodown gd = l.getGodownId() != null ? godowns.get(l.getGodownId()) : null;
                label = "Eggs — " + (gr != null ? gr.getName() : "Grade") + (gd != null ? " (" + gd.getName() + ")" : "");
            } else if ("BIRD".equals(l.getSaleType())) {
                LayerBirdBatch b = l.getBatchId() != null ? batches.get(l.getBatchId()) : null;
                LayerShed sh = l.getShedId() != null ? sheds.get(l.getShedId()) : null;
                label = "Birds (" + (b != null ? b.getBatchCode() : "Batch") + (sh != null ? " / " + sh.getName() : "") + ")";
            } else {
                label = l.getDescription() != null ? l.getDescription() : "Other Sale";
            }
            return new SaleLineView(
                    l.getId(), l.getSaleType(), l.getEggGradeId(), l.getGodownId(), l.getBatchId(), l.getShedId(),
                    label, l.getQty(), l.getRate(), l.getGstPercent(), l.getLineAmount(), l.getGstAmount(), l.getLineTotal());
        }).toList();
        return new SaleView(
                s.getId(), s.getInvoiceNo(), s.getSaleDate(), s.getSellingPartyId(),
                cp != null ? cp.getName() : (s.getPaymentMode() + " Customer"),
                s.getPaymentMode(), s.getCashBankLedgerId(), s.getPaymentStatus(),
                s.getSubtotal(), s.getGstAmount(), s.getTotalAmount(),
                s.getVoucherId(), s.getStatus(), s.getNotes(), lineViews);
    }

    private ExpenseView toExpenseView(LayerExpense e, Map<Integer, AccLedger> ledgers) {
        AccLedger cb = ledgers.get(e.getCashBankLedgerId());
        AccLedger ex = ledgers.get(e.getExpenseLedgerId());
        return new ExpenseView(
                e.getId(), e.getExpenseDate(), e.getCategory(), e.getAmount(),
                e.getPaymentMode(), e.getCashBankLedgerId(), cb != null ? cb.getName() : "Cash/Bank",
                e.getExpenseLedgerId(), ex != null ? ex.getName() : "Expense",
                e.getDescription(), e.getAttachmentRef(), e.getVoucherId(), e.getStatus());
    }

    private Map<Integer, BuyingParty> mapSuppliers(long tenantId) {
        Map<Integer, BuyingParty> map = new HashMap<>();
        buyingPartyRepo.findActiveByTenantId(tenantId).forEach(p -> map.put(p.getId(), p));
        return map;
    }

    private Map<Integer, SellingParty> mapCustomers(long tenantId) {
        Map<Integer, SellingParty> map = new HashMap<>();
        sellingPartyRepo.findActiveByTenantId(tenantId).forEach(p -> map.put(p.getId(), p));
        return map;
    }

    private Map<Integer, LayerEggGrade> mapGrades(long tenantId) {
        Map<Integer, LayerEggGrade> map = new HashMap<>();
        gradeRepo.findByTenantIdAndIsDeletedFalseOrderBySortOrderAscIdAsc(tenantId).forEach(g -> map.put(g.getId(), g));
        return map;
    }
}
