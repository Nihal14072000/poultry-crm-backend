package com.example.demo.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public final class LayerCommerceDtos {
    private LayerCommerceDtos() {}

    // --- Purchases ---

    public record PurchaseLineInput(
            String itemType,
            Integer itemId,
            Integer batchId,
            Integer shedId,
            String description,
            BigDecimal qty,
            BigDecimal rate,
            BigDecimal gstPercent
    ) {}

    public record CreatePurchaseRequest(
            String invoiceNo,
            LocalDate purchaseDate,
            Integer buyingPartyId,
            String paymentMode,
            Integer cashBankLedgerId,
            String paymentStatus,
            String notes,
            List<PurchaseLineInput> lines
    ) {}

    public record PurchaseLineView(
            Integer id,
            String itemType,
            Integer itemId,
            Integer batchId,
            Integer shedId,
            String itemLabel,
            BigDecimal qty,
            BigDecimal rate,
            BigDecimal gstPercent,
            BigDecimal lineAmount,
            BigDecimal gstAmount,
            BigDecimal lineTotal
    ) {}

    public record PurchaseView(
            Integer id,
            String invoiceNo,
            LocalDate purchaseDate,
            Integer buyingPartyId,
            String supplierName,
            String paymentMode,
            Integer cashBankLedgerId,
            String paymentStatus,
            BigDecimal subtotal,
            BigDecimal gstAmount,
            BigDecimal totalAmount,
            Integer voucherId,
            String status,
            String notes,
            List<PurchaseLineView> lines
    ) {}

    // --- Sales ---

    public record SaleLineInput(
            String saleType,
            Integer eggGradeId,
            Integer godownId,
            Integer batchId,
            Integer shedId,
            String description,
            BigDecimal qty,
            BigDecimal rate,
            BigDecimal gstPercent
    ) {}

    public record CreateSaleRequest(
            String invoiceNo,
            LocalDate saleDate,
            Integer sellingPartyId,
            String paymentMode,
            Integer cashBankLedgerId,
            String paymentStatus,
            String notes,
            List<SaleLineInput> lines
    ) {}

    public record SaleLineView(
            Integer id,
            String saleType,
            Integer eggGradeId,
            Integer godownId,
            Integer batchId,
            Integer shedId,
            String itemLabel,
            BigDecimal qty,
            BigDecimal rate,
            BigDecimal gstPercent,
            BigDecimal lineAmount,
            BigDecimal gstAmount,
            BigDecimal lineTotal
    ) {}

    public record SaleView(
            Integer id,
            String invoiceNo,
            LocalDate saleDate,
            Integer sellingPartyId,
            String customerName,
            String paymentMode,
            Integer cashBankLedgerId,
            String paymentStatus,
            BigDecimal subtotal,
            BigDecimal gstAmount,
            BigDecimal totalAmount,
            Integer voucherId,
            String status,
            String notes,
            List<SaleLineView> lines
    ) {}

    // --- Expenses ---

    public record CreateExpenseRequest(
            LocalDate expenseDate,
            String category,
            BigDecimal amount,
            String paymentMode,
            Integer cashBankLedgerId,
            Integer expenseLedgerId,
            String description,
            String attachmentRef
    ) {}

    public record ExpenseView(
            Integer id,
            LocalDate expenseDate,
            String category,
            BigDecimal amount,
            String paymentMode,
            Integer cashBankLedgerId,
            String cashBankLedgerName,
            Integer expenseLedgerId,
            String expenseLedgerName,
            String description,
            String attachmentRef,
            Integer voucherId,
            String status
    ) {}

    // --- Dashboard, Alerts, Reports & Audit ---

    public record AlertView(
            String severity,
            String category,
            String title,
            String detail
    ) {}

    public record ExecutiveDashboardView(
            LocalDate fromDate,
            LocalDate toDate,
            int totalBirdsAvailable,
            int currentBirdStock,
            int periodMortality,
            int periodEggsProduced,
            int totalEggsAvailableInStock,
            BigDecimal periodFeedConsumed,
            BigDecimal periodMedicineConsumed,
            int periodEggSalesQty,
            BigDecimal periodEggSalesValue,
            BigDecimal periodPurchaseValue,
            BigDecimal periodSalesValue,
            BigDecimal cashBalance,
            BigDecimal bankBalance,
            BigDecimal customerOutstanding,
            BigDecimal supplierOutstanding,
            BigDecimal periodFarmExpenses,
            List<AlertView> alerts
    ) {}

    public record AuditLogView(
            Integer id,
            String action,
            String entityType,
            Integer entityId,
            String summary,
            String performedBy,
            LocalDateTime createdAt
    ) {}

    public record ReportTable(
            String reportKey,
            String title,
            String subtitle,
            List<String> columns,
            List<List<String>> rows,
            List<String> totalsRow
    ) {}
}
