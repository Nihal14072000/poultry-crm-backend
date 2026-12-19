package com.example.demo.service;

import com.example.demo.dto.AccountingDtos.*;
import com.example.demo.dto.LayerCommerceDtos.*;
import com.example.demo.dto.LayerFarmDtos.*;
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
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class LayerDashboardReportService {
    private final LayerFarmService farmService;
    private final LayerInventoryService inventoryService;
    private final AccountingService accountingService;
    private final LayerCommerceService commerceService;
    private final LayerBirdBatchRepository batchRepo;
    private final LayerEggProductionRepository eggProdRepo;
    private final LayerFeedConsumptionRepository feedRepo;
    private final LayerMedicineConsumptionRepository medRepo;
    private final LayerBirdMovementRepository birdMoveRepo;
    private final LayerStockMovementRepository stockMoveRepo;
    private final LayerPurchaseRepository purchaseRepo;
    private final LayerPurchaseLineRepository purchaseLineRepo;
    private final LayerSaleRepository saleRepo;
    private final LayerSaleLineRepository saleLineRepo;
    private final LayerExpenseRepository expenseRepo;
    private final LayerItemRepository itemRepo;
    private final LayerEggStockRepository eggStockRepo;

    public LayerDashboardReportService(
            LayerFarmService farmService,
            LayerInventoryService inventoryService,
            AccountingService accountingService,
            LayerCommerceService commerceService,
            LayerBirdBatchRepository batchRepo,
            LayerEggProductionRepository eggProdRepo,
            LayerFeedConsumptionRepository feedRepo,
            LayerMedicineConsumptionRepository medRepo,
            LayerBirdMovementRepository birdMoveRepo,
            LayerStockMovementRepository stockMoveRepo,
            LayerPurchaseRepository purchaseRepo,
            LayerPurchaseLineRepository purchaseLineRepo,
            LayerSaleRepository saleRepo,
            LayerSaleLineRepository saleLineRepo,
            LayerExpenseRepository expenseRepo,
            LayerItemRepository itemRepo,
            LayerEggStockRepository eggStockRepo
    ) {
        this.farmService = farmService;
        this.inventoryService = inventoryService;
        this.accountingService = accountingService;
        this.commerceService = commerceService;
        this.batchRepo = batchRepo;
        this.eggProdRepo = eggProdRepo;
        this.feedRepo = feedRepo;
        this.medRepo = medRepo;
        this.birdMoveRepo = birdMoveRepo;
        this.stockMoveRepo = stockMoveRepo;
        this.purchaseRepo = purchaseRepo;
        this.purchaseLineRepo = purchaseLineRepo;
        this.saleRepo = saleRepo;
        this.saleLineRepo = saleLineRepo;
        this.expenseRepo = expenseRepo;
        this.itemRepo = itemRepo;
        this.eggStockRepo = eggStockRepo;
    }

    @Transactional
    public ExecutiveDashboardView getExecutiveDashboard(LocalDate fromDate, LocalDate toDate) {
        long tenantId = TenantContext.requireTenantId();
        LocalDate end = toDate != null ? toDate : LocalDate.now();
        LocalDate start = fromDate != null ? fromDate : end;

        AccountingOverview acc = accountingService.getOverview();
        InventoryOverviewView inv = inventoryService.getInventoryOverview();

        int currentBirds = batchRepo.findByTenantIdAndIsDeletedFalseOrderByPlacementDateDescIdDesc(tenantId).stream()
                .mapToInt(b -> b.getCurrentQty() == null ? 0 : b.getCurrentQty()).sum();
        int mortality = birdMoveRepo.findByTenantIdAndIsDeletedFalseOrderByMovementDateDescIdDesc(tenantId).stream()
                .filter(m -> "MORTALITY".equalsIgnoreCase(m.getMovementType()) && inRange(m.getMovementDate(), start, end))
                .mapToInt(LayerBirdMovement::getQty).sum();
        int eggsProduced = eggProdRepo.findByTenantIdAndIsDeletedFalseOrderByProductionDateDescIdDesc(tenantId).stream()
                .filter(p -> inRange(p.getProductionDate(), start, end))
                .mapToInt(LayerEggProduction::getTotalEggs).sum();
        BigDecimal feedConsumed = feedRepo.findByTenantIdAndIsDeletedFalseOrderByLogDateDescIdDesc(tenantId).stream()
                .filter(c -> inRange(c.getLogDate(), start, end))
                .map(LayerFeedConsumption::getQty).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal medConsumed = medRepo.findByTenantIdAndIsDeletedFalseOrderByLogDateDescIdDesc(tenantId).stream()
                .filter(c -> inRange(c.getLogDate(), start, end))
                .map(LayerMedicineConsumption::getQty).reduce(BigDecimal.ZERO, BigDecimal::add);

        List<LayerPurchase> postedPurchases = purchaseRepo.findByTenantIdAndIsDeletedFalseOrderByPurchaseDateDescIdDesc(tenantId).stream()
                .filter(p -> "POSTED".equalsIgnoreCase(p.getStatus())).toList();
        BigDecimal purchaseVal = postedPurchases.stream()
                .filter(p -> inRange(p.getPurchaseDate(), start, end))
                .map(LayerPurchase::getTotalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);

        List<LayerSale> postedSales = saleRepo.findByTenantIdAndIsDeletedFalseOrderBySaleDateDescIdDesc(tenantId).stream()
                .filter(s -> "POSTED".equalsIgnoreCase(s.getStatus())).toList();
        List<LayerSale> periodSales = postedSales.stream().filter(s -> inRange(s.getSaleDate(), start, end)).toList();
        BigDecimal salesVal = periodSales.stream().map(LayerSale::getTotalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);

        int eggSaleQty = 0;
        BigDecimal eggSaleVal = BigDecimal.ZERO;
        if (!periodSales.isEmpty()) {
            List<Integer> saleIds = periodSales.stream().map(LayerSale::getId).toList();
            for (LayerSaleLine sl : saleLineRepo.findByTenantIdAndSaleIdInOrderByIdAsc(tenantId, saleIds)) {
                if ("EGG".equalsIgnoreCase(sl.getSaleType())) {
                    eggSaleQty += sl.getQty().intValue();
                    eggSaleVal = eggSaleVal.add(sl.getLineTotal());
                }
            }
        }

        List<LayerExpense> postedExpenses = expenseRepo.findByTenantIdAndIsDeletedFalseOrderByExpenseDateDescIdDesc(tenantId).stream()
                .filter(e -> "POSTED".equalsIgnoreCase(e.getStatus())).toList();
        BigDecimal expensesVal = postedExpenses.stream()
                .filter(e -> inRange(e.getExpenseDate(), start, end))
                .map(LayerExpense::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);

        List<AlertView> alerts = buildAlerts(tenantId, currentBirds, mortality, inv, postedPurchases, postedSales, postedExpenses, acc);

        return new ExecutiveDashboardView(
                start, end, currentBirds, currentBirds, mortality, eggsProduced, inv.totalEggs(),
                feedConsumed, medConsumed, eggSaleQty, eggSaleVal, purchaseVal, salesVal,
                acc.cashBalance(), acc.bankBalance(), acc.sundryDebtorsTotal(), acc.sundryCreditorsTotal(),
                expensesVal, alerts);
    }

    private List<AlertView> buildAlerts(
            long tenantId, int currentBirds, int mortality, InventoryOverviewView inv,
            List<LayerPurchase> purchases, List<LayerSale> sales, List<LayerExpense> expenses, AccountingOverview acc
    ) {
        List<AlertView> alerts = new ArrayList<>();
        for (ItemInventoryRow low : inv.lowStockItems()) {
            alerts.add(new AlertView("HIGH", "LOW_" + low.category(),
                    "Low " + low.category().toLowerCase(Locale.ROOT) + " stock: " + low.name(),
                    "Remaining " + fmtQty(low.closingStock()) + " " + low.unit() + " (alert <= " + fmtQty(low.minStockAlert()) + ")"));
        }
        if (currentBirds > 0 && mortality > 0 && (mortality * 100.0 / currentBirds >= 1.0 || mortality >= 50)) {
            alerts.add(new AlertView("HIGH", "UNUSUAL_MORTALITY",
                    "High bird mortality alert",
                    mortality + " birds recorded dead in selected period (" + String.format("%.2f%%", mortality * 100.0 / currentBirds) + " of flock)"));
        }
        if (acc.sundryDebtorsTotal().compareTo(BigDecimal.ZERO) > 0) {
            alerts.add(new AlertView("MEDIUM", "CUSTOMER_OUTSTANDING",
                    "Pending customer receivables",
                    "Total Sundry Debtors due: ₹" + fmtMoney(acc.sundryDebtorsTotal())));
        }
        if (acc.sundryCreditorsTotal().compareTo(BigDecimal.ZERO) > 0) {
            alerts.add(new AlertView("MEDIUM", "SUPPLIER_OUTSTANDING",
                    "Pending supplier payables",
                    "Total Sundry Creditors payable: ₹" + fmtMoney(acc.sundryCreditorsTotal())));
        }
        long unposted = purchases.stream().filter(p -> p.getVoucherId() == null).count()
                + sales.stream().filter(s -> s.getVoucherId() == null).count()
                + expenses.stream().filter(e -> e.getVoucherId() == null).count();
        if (unposted > 0) {
            alerts.add(new AlertView("HIGH", "UNPOSTED_ACCOUNTING",
                    "Unposted accounting entries",
                    unposted + " transaction(s) have not been posted to accounting vouchers."));
        }
        // Check egg stock consistency vs stock movement ledger
        int ledgerEggSum = stockMoveRepo.findByTenantIdOrderByMovementDateDescIdDesc(tenantId).stream()
                .filter(m -> "EGG".equalsIgnoreCase(m.getItemType()))
                .mapToInt(m -> (m.getQtyIn() == null ? 0 : m.getQtyIn().intValue()) - (m.getQtyOut() == null ? 0 : m.getQtyOut().intValue()))
                .sum();
        int liveEggSum = eggStockRepo.findByTenantIdOrderByGodownIdAscEggGradeIdAsc(tenantId).stream()
                .mapToInt(e -> e.getQty() == null ? 0 : e.getQty()).sum();
        if (ledgerEggSum != liveEggSum) {
            alerts.add(new AlertView("HIGH", "STOCK_MISMATCH",
                    "Egg stock mismatch detected",
                    "Godown egg stock (" + liveEggSum + ") differs from movement ledger (" + ledgerEggSum + ")."));
        }
        return alerts;
    }

    @Transactional
    public ReportTable generateReport(
            String reportKey,
            LocalDate fromDate,
            LocalDate toDate,
            Integer ledgerId,
            Integer godownId,
            Integer gradeId
    ) {
        long tenantId = TenantContext.requireTenantId();
        LocalDate end = toDate != null ? toDate : LocalDate.now();
        LocalDate start = fromDate != null ? fromDate : end.withDayOfMonth(1);
        String subtitle = "Period: " + start + " to " + end;

        return switch (reportKey) {
            case "daily-mortality" -> reportDailyMortality(tenantId, start, end, subtitle);
            case "shed-wise-birds" -> reportShedWiseBirds(subtitle);
            case "bird-purchase-sales" -> reportBirdPurchaseSales(tenantId, start, end, subtitle);
            case "daily-egg-production" -> reportDailyEggProduction(start, end, subtitle);
            case "egg-grading" -> reportEggGrading(start, end, subtitle);
            case "feed-consumption" -> reportConsumption("FEED", "Feed Consumption Report", start, end, subtitle);
            case "medicine-consumption" -> reportConsumption("MEDICINE", "Medicine Consumption Report", start, end, subtitle);
            case "egg-stock-register" -> reportEggStockRegister(start, end, godownId, gradeId, subtitle);
            case "feed-stock-register" -> reportItemRegister("FEED", "Feed Stock Register", start, end, subtitle);
            case "medicine-stock-register" -> reportItemRegister("MEDICINE", "Medicine Stock Register", start, end, subtitle);
            case "bird-stock-register" -> reportBirdStockRegister(tenantId, start, end, subtitle);
            case "stock-movement" -> reportStockMovement(start, end, subtitle);
            case "stock-valuation" -> reportStockValuation(tenantId);
            case "cash-book" -> reportCashOrBankBook("Cash-in-Hand", "Cash Book", start, end, subtitle);
            case "bank-book" -> reportCashOrBankBook("Bank Accounts", "Bank Book", start, end, subtitle);
            case "day-book" -> reportDayBook(start, end, subtitle);
            case "ledger-report" -> reportLedger(ledgerId, start, end, subtitle);
            case "trial-balance" -> reportTrialBalance(end);
            case "profit-and-loss" -> reportProfitAndLoss(start, end, subtitle);
            case "balance-sheet" -> reportBalanceSheet(end);
            case "sales-register" -> reportSalesRegister(start, end, subtitle);
            case "purchase-register" -> reportPurchaseRegister(start, end, subtitle);
            case "expense-report" -> reportExpenses(start, end, subtitle);
            case "sundry-debtors" -> reportPartyGroup("SELLING", "Sundry Debtors Report");
            case "sundry-creditors" -> reportPartyGroup("BUYING", "Sundry Creditors Report");
            case "outstanding-payments" -> reportPartyGroup("", "Outstanding Payments Report");
            case "ageing-report" -> reportAgeing(tenantId, end);
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown report key: " + reportKey);
        };
    }

    // --- Farm Reports ---

    private ReportTable reportDailyMortality(long tenantId, LocalDate start, LocalDate end, String sub) {
        List<BirdMovementView> rows = farmService.listBirdMovements(null).stream()
                .filter(m -> "MORTALITY".equalsIgnoreCase(m.movementType()) && inRange(m.movementDate(), start, end))
                .toList();
        int total = rows.stream().mapToInt(BirdMovementView::qty).sum();
        return new ReportTable("daily-mortality", "Daily Mortality Report", sub,
                List.of("Date", "Batch", "Shed", "Mortality Qty", "Notes"),
                rows.stream().map(m -> List.of(str(m.movementDate()), str(m.batchCode()), str(m.fromShedName()), str(m.qty()), str(m.notes()))).toList(),
                List.of("Total", "", "", str(total), ""));
    }

    private ReportTable reportShedWiseBirds(String sub) {
        List<BirdAllocationView> list = farmService.listBirdAllocations();
        int total = list.stream().mapToInt(BirdAllocationView::liveQty).sum();
        return new ReportTable("shed-wise-birds", "Shed-wise Bird Report", sub,
                List.of("Shed Code", "Shed Name", "Batch Code", "Breed", "Live Birds"),
                list.stream().map(a -> List.of(str(a.shedCode()), str(a.shedName()), str(a.batchCode()), str(a.breed()), str(a.liveQty()))).toList(),
                List.of("Total Live Birds", "", "", "", str(total)));
    }

    private ReportTable reportBirdPurchaseSales(long tenantId, LocalDate start, LocalDate end, String sub) {
        List<List<String>> rows = new ArrayList<>();
        BigDecimal totalAmt = BigDecimal.ZERO;
        for (PurchaseView p : commerceService.listPurchases()) {
            if (!"POSTED".equals(p.status()) || !inRange(p.purchaseDate(), start, end)) continue;
            for (PurchaseLineView l : p.lines()) {
                if ("BIRD".equals(l.itemType())) {
                    rows.add(List.of(str(p.purchaseDate()), "PURCHASE", p.invoiceNo(), p.supplierName(), l.itemLabel(), fmtQty(l.qty()), fmtMoney(l.lineTotal())));
                    totalAmt = totalAmt.add(l.lineTotal());
                }
            }
        }
        for (SaleView s : commerceService.listSales()) {
            if (!"POSTED".equals(s.status()) || !inRange(s.saleDate(), start, end)) continue;
            for (SaleLineView l : s.lines()) {
                if ("BIRD".equals(l.saleType())) {
                    rows.add(List.of(str(s.saleDate()), "SALE", s.invoiceNo(), s.customerName(), l.itemLabel(), fmtQty(l.qty()), fmtMoney(l.lineTotal())));
                    totalAmt = totalAmt.add(l.lineTotal());
                }
            }
        }
        return new ReportTable("bird-purchase-sales", "Bird Purchase & Sales Report", sub,
                List.of("Date", "Type", "Invoice", "Party", "Details", "Qty", "Amount (₹)"),
                rows, List.of("Total", "", "", "", "", "", fmtMoney(totalAmt)));
    }

    private ReportTable reportDailyEggProduction(LocalDate start, LocalDate end, String sub) {
        List<EggProductionView> list = farmService.listEggProductions().stream()
                .filter(p -> inRange(p.productionDate(), start, end)).toList();
        int total = list.stream().mapToInt(EggProductionView::totalEggs).sum();
        return new ReportTable("daily-egg-production", "Daily Egg Production Report", sub,
                List.of("Date", "Shed", "Batch", "Godown", "Total Eggs", "Notes"),
                list.stream().map(p -> List.of(str(p.productionDate()), p.shedName(), str(p.batchCode()), p.godownName(), str(p.totalEggs()), str(p.notes()))).toList(),
                List.of("Total Produced", "", "", "", str(total), ""));
    }

    private ReportTable reportEggGrading(LocalDate start, LocalDate end, String sub) {
        List<EggGradingView> list = inventoryService.listEggGradings().stream()
                .filter(g -> inRange(g.gradingDate(), start, end)).toList();
        int total = list.stream().mapToInt(EggGradingView::totalGradedQty).sum();
        List<List<String>> rows = list.stream().map(g -> {
            String breakdown = g.lines().stream().map(l -> l.eggGradeName() + ": " + l.qty()).reduce((a, b) -> a + ", " + b).orElse("—");
            return List.of(str(g.gradingDate()), g.godownName(), g.sourceGradeName(), str(g.totalGradedQty()), breakdown);
        }).toList();
        return new ReportTable("egg-grading", "Egg Grading Report", sub,
                List.of("Date", "Godown", "Source Pool", "Total Graded", "Grade Split"), rows,
                List.of("Total Graded", "", "", str(total), ""));
    }

    private ReportTable reportConsumption(String category, String title, LocalDate start, LocalDate end, String sub) {
        List<ConsumptionView> list = ("FEED".equals(category) ? farmService.listFeedConsumptions() : farmService.listMedicineConsumptions())
                .stream().filter(c -> inRange(c.logDate(), start, end)).toList();
        BigDecimal total = list.stream().map(ConsumptionView::qty).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new ReportTable(category.toLowerCase(Locale.ROOT) + "-consumption", title, sub,
                List.of("Date", "Shed", "Batch", "Item", "Unit", "Qty", "Notes"),
                list.stream().map(c -> List.of(str(c.logDate()), c.shedName(), str(c.batchCode()), c.itemName(), c.unit(), fmtQty(c.qty()), str(c.notes()))).toList(),
                List.of("Total", "", "", "", "", fmtQty(total), ""));
    }

    // --- Inventory Reports ---

    private ReportTable reportEggStockRegister(LocalDate start, LocalDate end, Integer godownId, Integer gradeId, String sub) {
        List<EggStockRegisterRow> list = inventoryService.getEggStockRegister(start, end, godownId, gradeId);
        int op = list.stream().mapToInt(EggStockRegisterRow::openingStock).sum();
        int pr = list.stream().mapToInt(EggStockRegisterRow::production).sum();
        int si = list.stream().mapToInt(EggStockRegisterRow::stockIn).sum();
        int sa = list.stream().mapToInt(EggStockRegisterRow::sales).sum();
        int dm = list.stream().mapToInt(EggStockRegisterRow::damage).sum();
        int so = list.stream().mapToInt(EggStockRegisterRow::stockOut).sum();
        int cl = list.stream().mapToInt(EggStockRegisterRow::closingStock).sum();
        return new ReportTable("egg-stock-register", "Egg Stock Register", sub,
                List.of("Godown", "Grade", "Opening", "Production", "Stock In", "Sales", "Damage", "Stock Out", "Closing"),
                list.stream().map(r -> List.of(r.godownName(), r.eggGradeName(), str(r.openingStock()), str(r.production()),
                        str(r.stockIn()), str(r.sales()), str(r.damage()), str(r.stockOut()), str(r.closingStock()))).toList(),
                List.of("Total", "", str(op), str(pr), str(si), str(sa), str(dm), str(so), str(cl)));
    }

    private ReportTable reportItemRegister(String cat, String title, LocalDate start, LocalDate end, String sub) {
        List<ItemInventoryRow> list = inventoryService.getInventoryOverview().itemInventory().stream()
                .filter(i -> cat.equalsIgnoreCase(i.category())).toList();
        return new ReportTable(cat.toLowerCase(Locale.ROOT) + "-stock-register", title, sub,
                List.of("Item", "Unit", "Opening", "Purchase In", "Consumed", "Adj Net", "Closing Stock", "Alert Level"),
                list.stream().map(i -> List.of(i.name(), i.unit(), fmtQty(i.openingStock()), fmtQty(i.purchaseIn()),
                        fmtQty(i.consumed()), fmtQty(i.adjustmentNet()), fmtQty(i.closingStock()), fmtQty(i.minStockAlert()))).toList(),
                List.of());
    }

    private ReportTable reportBirdStockRegister(long tenantId, LocalDate start, LocalDate end, String sub) {
        List<LayerBirdBatch> batches = farmService.listBatches();
        int init = batches.stream().mapToInt(LayerBirdBatch::getInitialQty).sum();
        int cur = batches.stream().mapToInt(LayerBirdBatch::getCurrentQty).sum();
        return new ReportTable("bird-stock-register", "Bird Stock Register", sub,
                List.of("Batch Code", "Breed", "Placement Date", "Initial Qty", "Current Live Qty", "Status"),
                batches.stream().map(b -> List.of(b.getBatchCode(), str(b.getBreed()), str(b.getPlacementDate()),
                        str(b.getInitialQty()), str(b.getCurrentQty()), b.getStatus())).toList(),
                List.of("Total", "", "", str(init), str(cur), ""));
    }

    private ReportTable reportStockMovement(LocalDate start, LocalDate end, String sub) {
        List<StockMovementView> list = inventoryService.listStockMovements(start, end, null);
        return new ReportTable("stock-movement", "Stock Movement Report", sub,
                List.of("Date", "Category", "Item / Grade", "Location", "Type", "Qty In", "Qty Out", "Notes"),
                list.stream().map(m -> List.of(str(m.movementDate()), m.itemType(), m.itemLabel(), m.locationLabel(),
                        m.movementType(), fmtQty(m.qtyIn()), fmtQty(m.qtyOut()), str(m.notes()))).toList(),
                List.of());
    }

    private ReportTable reportStockValuation(long tenantId) {
        Map<Integer, BigDecimal> lastPurchaseRate = new HashMap<>();
        List<LayerPurchase> purchases = purchaseRepo.findByTenantIdAndIsDeletedFalseOrderByPurchaseDateDescIdDesc(tenantId);
        if (!purchases.isEmpty()) {
            List<Integer> ids = purchases.stream().map(LayerPurchase::getId).toList();
            for (LayerPurchaseLine l : purchaseLineRepo.findByTenantIdAndPurchaseIdInOrderByIdAsc(tenantId, ids)) {
                if (l.getItemId() != null) lastPurchaseRate.putIfAbsent(l.getItemId(), l.getRate());
            }
        }
        List<List<String>> rows = new ArrayList<>();
        BigDecimal totalVal = BigDecimal.ZERO;
        for (LayerItem it : itemRepo.findByTenantIdAndIsDeletedFalseOrderByCategoryAscNameAsc(tenantId)) {
            BigDecimal rate = lastPurchaseRate.getOrDefault(it.getId(), BigDecimal.ZERO);
            BigDecimal val = it.getCurrentStock().multiply(rate).setScale(2, RoundingMode.HALF_UP);
            totalVal = totalVal.add(val);
            rows.add(List.of(it.getCategory(), it.getName(), it.getUnit(), fmtQty(it.getCurrentStock()), fmtMoney(rate), fmtMoney(val)));
        }
        return new ReportTable("stock-valuation", "Stock Valuation Report", "Valued at latest purchase rate",
                List.of("Category", "Item", "Unit", "Closing Qty", "Latest Rate (₹)", "Stock Value (₹)"),
                rows, List.of("Total Valuation", "", "", "", "", fmtMoney(totalVal)));
    }

    // --- Financial Reports ---

    private ReportTable reportCashOrBankBook(String groupName, String title, LocalDate start, LocalDate end, String sub) {
        AccountingOverview ov = accountingService.getOverview();
        Set<Integer> ids = ov.ledgers().stream().filter(l -> groupName.equalsIgnoreCase(l.groupName())).map(LedgerView::id).collect(java.util.stream.Collectors.toSet());
        List<VoucherView> vouchers = accountingService.listVouchers(null, start, end);
        List<List<String>> rows = new ArrayList<>();
        BigDecimal totalDr = BigDecimal.ZERO;
        BigDecimal totalCr = BigDecimal.ZERO;
        for (VoucherView v : vouchers) {
            for (VoucherLineView l : v.lines()) {
                if (ids.contains(l.ledgerId())) {
                    rows.add(List.of(str(v.voucherDate()), v.voucherNo(), v.voucherType(), l.ledgerName(), str(v.narration()), fmtMoney(l.debitAmount()), fmtMoney(l.creditAmount())));
                    totalDr = totalDr.add(l.debitAmount());
                    totalCr = totalCr.add(l.creditAmount());
                }
            }
        }
        return new ReportTable("cash-bank-book", title, sub,
                List.of("Date", "Voucher No.", "Type", "Account", "Narration", "Debit (₹)", "Credit (₹)"),
                rows, List.of("Total", "", "", "", "", fmtMoney(totalDr), fmtMoney(totalCr)));
    }

    private ReportTable reportDayBook(LocalDate start, LocalDate end, String sub) {
        List<VoucherView> vouchers = accountingService.listVouchers(null, start, end);
        BigDecimal total = vouchers.stream().map(VoucherView::totalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new ReportTable("day-book", "Day Book", sub,
                List.of("Date", "Voucher No.", "Type", "Ref No.", "Narration", "Amount (₹)", "Status"),
                vouchers.stream().map(v -> List.of(str(v.voucherDate()), v.voucherNo(), v.voucherType(), str(v.referenceNo()),
                        str(v.narration()), fmtMoney(v.totalAmount()), v.status())).toList(),
                List.of("Total", "", "", "", "", fmtMoney(total), ""));
    }

    private ReportTable reportLedger(Integer ledgerId, LocalDate start, LocalDate end, String sub) {
        AccountingOverview ov = accountingService.getOverview();
        Integer targetId = ledgerId != null ? ledgerId : (ov.ledgers().isEmpty() ? null : ov.ledgers().get(0).id());
        if (targetId == null) {
            return new ReportTable("ledger-report", "Ledger Report", sub, List.of("Date"), List.of(), List.of());
        }
        PartyLedgerStatementView st = accountingService.getPartyLedgerStatement(targetId, start, end);
        return new ReportTable("ledger-report", "Ledger Report: " + st.summary().partyName(), sub,
                List.of("Date", "Voucher No.", "Type", "Particulars", "Debit (₹)", "Credit (₹)", "Balance"),
                st.entries().stream().map(e -> List.of(str(e.date()), e.voucherNo(), e.voucherType(), e.particulars(),
                        fmtMoney(e.debitAmount()), fmtMoney(e.creditAmount()), fmtMoney(e.runningBalance()) + " " + e.runningType())).toList(),
                List.of("Closing", "", "", "", fmtMoney(st.summary().totalDebit()), fmtMoney(st.summary().totalCredit()),
                        fmtMoney(st.summary().closingBalance()) + " " + st.summary().closingType()));
    }

    private ReportTable reportTrialBalance(LocalDate asOf) {
        AccountingOverview ov = accountingService.getOverview();
        List<List<String>> rows = new ArrayList<>();
        BigDecimal totalDr = BigDecimal.ZERO;
        BigDecimal totalCr = BigDecimal.ZERO;
        for (LedgerView l : ov.ledgers()) {
            if (l.closingBalance().compareTo(BigDecimal.ZERO) == 0) continue;
            boolean isDr = "DR".equals(l.closingType());
            if (isDr) totalDr = totalDr.add(l.closingBalance());
            else totalCr = totalCr.add(l.closingBalance());
            rows.add(List.of(l.name(), l.groupName(), l.nature(), isDr ? fmtMoney(l.closingBalance()) : "0.00", isDr ? "0.00" : fmtMoney(l.closingBalance())));
        }
        return new ReportTable("trial-balance", "Trial Balance", "As of " + asOf,
                List.of("Ledger", "Group", "Nature", "Debit (₹)", "Credit (₹)"),
                rows, List.of("Grand Total", "", "", fmtMoney(totalDr), fmtMoney(totalCr)));
    }

    private ReportTable reportProfitAndLoss(LocalDate start, LocalDate end, String sub) {
        AccountingOverview ov = accountingService.getOverview();
        List<List<String>> rows = new ArrayList<>();
        BigDecimal incomeTotal = BigDecimal.ZERO;
        BigDecimal expenseTotal = BigDecimal.ZERO;
        for (LedgerView l : ov.ledgers()) {
            if (l.closingBalance().compareTo(BigDecimal.ZERO) == 0) continue;
            BigDecimal signed = "CR".equals(l.closingType()) ? l.closingBalance() : l.closingBalance().negate();
            if ("INCOME".equals(l.nature())) {
                incomeTotal = incomeTotal.add(signed);
                rows.add(List.of("Income", l.groupName(), l.name(), fmtMoney(signed)));
            } else if ("EXPENSE".equals(l.nature())) {
                BigDecimal exp = signed.negate();
                expenseTotal = expenseTotal.add(exp);
                rows.add(List.of("Expense", l.groupName(), l.name(), fmtMoney(exp)));
            }
        }
        BigDecimal netProfit = incomeTotal.subtract(expenseTotal);
        return new ReportTable("profit-and-loss", "Profit & Loss Statement", sub,
                List.of("Section", "Group", "Ledger", "Amount (₹)"),
                rows, List.of(netProfit.signum() >= 0 ? "Net Profit" : "Net Loss", "", "Income ₹" + fmtMoney(incomeTotal) + " - Expense ₹" + fmtMoney(expenseTotal), fmtMoney(netProfit)));
    }

    private ReportTable reportBalanceSheet(LocalDate asOf) {
        AccountingOverview ov = accountingService.getOverview();
        List<List<String>> rows = new ArrayList<>();
        BigDecimal assets = BigDecimal.ZERO;
        BigDecimal liabilities = BigDecimal.ZERO;
        BigDecimal netProfit = BigDecimal.ZERO;
        for (LedgerView l : ov.ledgers()) {
            BigDecimal drSigned = "CR".equals(l.closingType()) ? l.closingBalance().negate() : l.closingBalance();
            if ("INCOME".equals(l.nature()) || "EXPENSE".equals(l.nature())) {
                netProfit = netProfit.add(drSigned.negate());
                continue;
            }
            if (l.closingBalance().compareTo(BigDecimal.ZERO) == 0) continue;
            if ("ASSET".equals(l.nature())) {
                assets = assets.add(drSigned);
                rows.add(List.of("Asset", l.groupName(), l.name(), fmtMoney(drSigned)));
            } else {
                BigDecimal liab = drSigned.negate();
                liabilities = liabilities.add(liab);
                rows.add(List.of("Liability / Capital", l.groupName(), l.name(), fmtMoney(liab)));
            }
        }
        rows.add(List.of("Capital / Surplus", "Retained Earnings", "Current Net Profit / (Loss)", fmtMoney(netProfit)));
        liabilities = liabilities.add(netProfit);
        return new ReportTable("balance-sheet", "Balance Sheet", "As of " + asOf,
                List.of("Side", "Group", "Account", "Amount (₹)"),
                rows, List.of("Totals", "", "Assets: ₹" + fmtMoney(assets), "Liabilities+Cap: ₹" + fmtMoney(liabilities)));
    }

    private ReportTable reportSalesRegister(LocalDate start, LocalDate end, String sub) {
        List<SaleView> list = commerceService.listSales().stream()
                .filter(s -> inRange(s.saleDate(), start, end)).toList();
        BigDecimal total = list.stream().filter(s -> "POSTED".equals(s.status())).map(SaleView::totalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new ReportTable("sales-register", "Sales Register", sub,
                List.of("Date", "Invoice No.", "Customer", "Mode", "Status", "Subtotal", "GST", "Total (₹)"),
                list.stream().map(s -> List.of(str(s.saleDate()), s.invoiceNo(), s.customerName(), s.paymentMode(), s.status(),
                        fmtMoney(s.subtotal()), fmtMoney(s.gstAmount()), fmtMoney(s.totalAmount()))).toList(),
                List.of("Posted Total", "", "", "", "", "", "", fmtMoney(total)));
    }

    private ReportTable reportPurchaseRegister(LocalDate start, LocalDate end, String sub) {
        List<PurchaseView> list = commerceService.listPurchases().stream()
                .filter(p -> inRange(p.purchaseDate(), start, end)).toList();
        BigDecimal total = list.stream().filter(p -> "POSTED".equals(p.status())).map(PurchaseView::totalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new ReportTable("purchase-register", "Purchase Register", sub,
                List.of("Date", "Invoice No.", "Supplier", "Mode", "Status", "Subtotal", "GST", "Total (₹)"),
                list.stream().map(p -> List.of(str(p.purchaseDate()), p.invoiceNo(), p.supplierName(), p.paymentMode(), p.status(),
                        fmtMoney(p.subtotal()), fmtMoney(p.gstAmount()), fmtMoney(p.totalAmount()))).toList(),
                List.of("Posted Total", "", "", "", "", "", "", fmtMoney(total)));
    }

    private ReportTable reportExpenses(LocalDate start, LocalDate end, String sub) {
        List<ExpenseView> list = commerceService.listExpenses().stream()
                .filter(e -> inRange(e.expenseDate(), start, end)).toList();
        BigDecimal total = list.stream().filter(e -> "POSTED".equals(e.status())).map(ExpenseView::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new ReportTable("expense-report", "Expense Report", sub,
                List.of("Date", "Category", "Expense Ledger", "Paid From", "Mode", "Description", "Status", "Amount (₹)"),
                list.stream().map(e -> List.of(str(e.expenseDate()), e.category(), e.expenseLedgerName(), e.cashBankLedgerName(),
                        e.paymentMode(), str(e.description()), e.status(), fmtMoney(e.amount()))).toList(),
                List.of("Posted Total", "", "", "", "", "", "", fmtMoney(total)));
    }

    private ReportTable reportPartyGroup(String partyType, String title) {
        List<PartyLedgerSummaryRow> rows = accountingService.listPartyLedgerSummaries(partyType);
        BigDecimal total = rows.stream().map(PartyLedgerSummaryRow::pendingOutstanding).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new ReportTable(partyType.isEmpty() ? "outstanding-payments" : partyType.toLowerCase(Locale.ROOT), title, "Current live balances",
                List.of("Party", "Type", "Opening", "Debit", "Credit", "Closing", "Pending Due (₹)"),
                rows.stream().map(r -> List.of(r.partyName(), "SELLING".equals(r.partyType()) ? "Debtor" : "Creditor",
                        fmtMoney(r.openingBalance()) + " " + r.openingType(), fmtMoney(r.totalDebit()), fmtMoney(r.totalCredit()),
                        fmtMoney(r.closingBalance()) + " " + r.closingType(), fmtMoney(r.pendingOutstanding()))).toList(),
                List.of("Total Pending", "", "", "", "", "", fmtMoney(total)));
    }

    private ReportTable reportAgeing(long tenantId, LocalDate asOf) {
        List<PartyLedgerSummaryRow> parties = accountingService.listPartyLedgerSummaries("");
        List<LayerSale> sales = saleRepo.findByTenantIdAndIsDeletedFalseOrderBySaleDateDescIdDesc(tenantId);
        List<LayerPurchase> purchases = purchaseRepo.findByTenantIdAndIsDeletedFalseOrderByPurchaseDateDescIdDesc(tenantId);
        List<List<String>> rows = new ArrayList<>();
        for (PartyLedgerSummaryRow p : parties) {
            if (p.pendingOutstanding().compareTo(BigDecimal.ZERO) <= 0) continue;
            LocalDate oldestDate = asOf;
            if ("SELLING".equals(p.partyType())) {
                oldestDate = sales.stream()
                        .filter(s -> "POSTED".equals(s.getStatus()) && Objects.equals(s.getSellingPartyId(), p.partyId()) && !"PAID".equals(s.getPaymentStatus()))
                        .map(LayerSale::getSaleDate).min(LocalDate::compareTo).orElse(asOf);
            } else {
                oldestDate = purchases.stream()
                        .filter(pr -> "POSTED".equals(pr.getStatus()) && Objects.equals(pr.getBuyingPartyId(), p.partyId()) && !"PAID".equals(pr.getPaymentStatus()))
                        .map(LayerPurchase::getPurchaseDate).min(LocalDate::compareTo).orElse(asOf);
            }
            long days = Math.max(0, ChronoUnit.DAYS.between(oldestDate, asOf));
            String bucket = days <= 30 ? "0-30 days" : (days <= 60 ? "31-60 days" : (days <= 90 ? "61-90 days" : "90+ days"));
            rows.add(List.of(p.partyName(), "SELLING".equals(p.partyType()) ? "Receivable" : "Payable",
                    str(oldestDate), days + " d", bucket, fmtMoney(p.pendingOutstanding())));
        }
        return new ReportTable("ageing-report", "Receivables & Payables Ageing", "As of " + asOf,
                List.of("Party", "Type", "Oldest Invoice Date", "Age", "Bucket", "Pending Amount (₹)"),
                rows, List.of());
    }

    // --- Formatting Helpers ---

    private boolean inRange(LocalDate d, LocalDate start, LocalDate end) {
        return d != null && !d.isBefore(start) && !d.isAfter(end);
    }

    private String str(Object o) {
        return o == null ? "—" : String.valueOf(o);
    }

    private String fmtMoney(BigDecimal b) {
        return (b == null ? BigDecimal.ZERO : b).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private String fmtQty(BigDecimal b) {
        if (b == null) return "0";
        return b.stripTrailingZeros().scale() < 0 ? b.setScale(0, RoundingMode.HALF_UP).toPlainString() : b.stripTrailingZeros().toPlainString();
    }
}
