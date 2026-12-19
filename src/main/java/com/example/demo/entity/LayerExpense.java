package com.example.demo.entity;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "layer_expense", schema = "demo")
@Data
@NoArgsConstructor
public class LayerExpense extends TenantEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "expense_date", nullable = false)
    private LocalDate expenseDate;

    @Column(nullable = false, length = 80)
    private String category;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal amount = BigDecimal.ZERO;

    /** CASH, BANK */
    @Column(name = "payment_mode", nullable = false, length = 20)
    private String paymentMode = "CASH";

    @Column(name = "cash_bank_ledger_id", nullable = false)
    private Integer cashBankLedgerId;

    @Column(name = "expense_ledger_id", nullable = false)
    private Integer expenseLedgerId;

    @Column(length = 500)
    private String description;

    @Column(name = "attachment_ref", length = 250)
    private String attachmentRef;

    @Column(name = "voucher_id")
    private Integer voucherId;

    /** POSTED, CANCELLED */
    @Column(nullable = false, length = 20)
    private String status = "POSTED";

    @Column(name = "isdeleted", nullable = false)
    private Boolean isDeleted = false;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
