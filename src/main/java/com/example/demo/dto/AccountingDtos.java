package com.example.demo.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class AccountingDtos {
    private AccountingDtos() {}

    public record GroupView(Integer id, String name, String nature, Integer parentGroupId, boolean isSystem) {}

    public record LedgerRequest(
            Integer id,
            String name,
            Integer accountGroupId,
            String bankName,
            String accountNumber,
            String ifscCode,
            BigDecimal openingBalance,
            String openingType,
            Boolean isActive
    ) {}

    public record LedgerView(
            Integer id,
            String name,
            Integer accountGroupId,
            String groupName,
            String nature,
            String partyType,
            Integer partyId,
            String bankName,
            String accountNumber,
            String ifscCode,
            BigDecimal openingBalance,
            String openingType,
            BigDecimal closingBalance,
            String closingType,
            boolean isSystem,
            boolean isActive
    ) {}

    public record VoucherLineInput(Integer ledgerId, BigDecimal debitAmount, BigDecimal creditAmount, String lineNarration) {}

    public record CreateVoucherRequest(
            String voucherType,
            LocalDate voucherDate,
            String referenceNo,
            Integer partyLedgerId,
            String narration,
            List<VoucherLineInput> lines
    ) {}

    public record VoucherLineView(
            Integer id,
            Integer lineOrder,
            Integer ledgerId,
            String ledgerName,
            String groupName,
            BigDecimal debitAmount,
            BigDecimal creditAmount,
            boolean bankCleared,
            LocalDate bankClearDate,
            String lineNarration
    ) {}

    public record VoucherView(
            Integer id,
            String voucherNo,
            String voucherType,
            LocalDate voucherDate,
            String financialYear,
            String referenceNo,
            Integer partyLedgerId,
            String partyLedgerName,
            BigDecimal totalAmount,
            String narration,
            String sourceType,
            Integer sourceId,
            String status,
            Integer reversedByVoucherId,
            Integer reversalOfVoucherId,
            String createdBy,
            List<VoucherLineView> lines
    ) {}

    public record ReversalRequest(LocalDate reversalDate, String reason) {}

    public record ReconcileRequest(Integer voucherLineId, boolean cleared, LocalDate clearDate) {}

    public record CashBankEntryView(
            Integer voucherLineId,
            Integer voucherId,
            String voucherNo,
            String voucherType,
            LocalDate voucherDate,
            Integer bankLedgerId,
            String bankLedgerName,
            BigDecimal debitAmount,
            BigDecimal creditAmount,
            boolean bankCleared,
            LocalDate bankClearDate,
            String narration
    ) {}

    public record CashBankAccountSummary(
            Integer ledgerId,
            String name,
            String groupName,
            String bankName,
            String accountNumber,
            BigDecimal bookBalance,
            String bookBalanceType,
            BigDecimal reconciledBalance,
            String reconciledBalanceType,
            int pendingEntriesCount
    ) {}

    public record CashBankOverview(
            List<CashBankAccountSummary> accounts,
            List<CashBankEntryView> bankEntries
    ) {}

    public record PartyLedgerEntryView(
            LocalDate date,
            String voucherNo,
            String voucherType,
            String particulars,
            String narration,
            BigDecimal debitAmount,
            BigDecimal creditAmount,
            BigDecimal runningBalance,
            String runningType
    ) {}

    public record PartyLedgerSummaryRow(
            Integer ledgerId,
            Integer partyId,
            String partyName,
            String partyType,
            BigDecimal openingBalance,
            String openingType,
            BigDecimal totalDebit,
            BigDecimal totalCredit,
            BigDecimal paymentsReceived,
            BigDecimal paymentsMade,
            BigDecimal closingBalance,
            String closingType,
            BigDecimal pendingOutstanding
    ) {}

    public record PartyLedgerStatementView(
            PartyLedgerSummaryRow summary,
            LocalDate fromDate,
            LocalDate toDate,
            List<PartyLedgerEntryView> entries
    ) {}

    public record AccountingOverview(
            BigDecimal cashBalance,
            BigDecimal bankBalance,
            BigDecimal sundryDebtorsTotal,
            BigDecimal sundryCreditorsTotal,
            long postedVouchersCount,
            List<GroupView> groups,
            List<LedgerView> ledgers
    ) {}
}
