package com.example.demo.entity;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "acc_voucher_line", schema = "demo")
@Data
@NoArgsConstructor
public class AccVoucherLine extends TenantEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "voucher_id", nullable = false)
    private Integer voucherId;

    @Column(name = "line_order", nullable = false)
    private Integer lineOrder = 1;

    @Column(name = "ledger_id", nullable = false)
    private Integer ledgerId;

    @Column(name = "debit_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal debitAmount = BigDecimal.ZERO;

    @Column(name = "credit_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal creditAmount = BigDecimal.ZERO;

    @Column(name = "bank_cleared", nullable = false)
    private Boolean bankCleared = false;

    @Column(name = "bank_clear_date")
    private LocalDate bankClearDate;

    @Column(name = "line_narration", length = 300)
    private String lineNarration;
}
