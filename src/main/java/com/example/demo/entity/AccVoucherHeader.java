package com.example.demo.entity;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "acc_voucher_header", schema = "demo")
@Data
@NoArgsConstructor
public class AccVoucherHeader extends TenantEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "voucher_no", nullable = false, length = 60)
    private String voucherNo;

    /** PAYMENT, RECEIPT, CONTRA, JOURNAL, SALES, PURCHASE, DEBIT_NOTE, CREDIT_NOTE */
    @Column(name = "voucher_type", nullable = false, length = 20)
    private String voucherType;

    @Column(name = "voucher_date", nullable = false)
    private LocalDate voucherDate;

    @Column(name = "financial_year", nullable = false, length = 15)
    private String financialYear;

    @Column(name = "reference_no", length = 100)
    private String referenceNo;

    @Column(name = "party_ledger_id")
    private Integer partyLedgerId;

    @Column(name = "total_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal totalAmount = BigDecimal.ZERO;

    @Column(length = 500)
    private String narration;

    @Column(name = "source_type", length = 50)
    private String sourceType;

    @Column(name = "source_id")
    private Integer sourceId;

    /** POSTED, REVERSED */
    @Column(nullable = false, length = 20)
    private String status = "POSTED";

    @Column(name = "reversed_by_voucher_id")
    private Integer reversedByVoucherId;

    @Column(name = "reversal_of_voucher_id")
    private Integer reversalOfVoucherId;

    @Column(name = "created_by", length = 100)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
