package com.example.demo.entity;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "layer_purchase", schema = "demo")
@Data
@NoArgsConstructor
public class LayerPurchase extends TenantEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "invoice_no", nullable = false, length = 80)
    private String invoiceNo;

    @Column(name = "purchase_date", nullable = false)
    private LocalDate purchaseDate;

    @Column(name = "buying_party_id")
    private Integer buyingPartyId;

    /** CASH, BANK, CREDIT */
    @Column(name = "payment_mode", nullable = false, length = 20)
    private String paymentMode = "CREDIT";

    @Column(name = "cash_bank_ledger_id")
    private Integer cashBankLedgerId;

    /** PAID, UNPAID, PARTIAL */
    @Column(name = "payment_status", nullable = false, length = 20)
    private String paymentStatus = "UNPAID";

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal subtotal = BigDecimal.ZERO;

    @Column(name = "gst_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal gstAmount = BigDecimal.ZERO;

    @Column(name = "total_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal totalAmount = BigDecimal.ZERO;

    @Column(name = "voucher_id")
    private Integer voucherId;

    /** POSTED, CANCELLED */
    @Column(nullable = false, length = 20)
    private String status = "POSTED";

    @Column(length = 500)
    private String notes;

    @Column(name = "isdeleted", nullable = false)
    private Boolean isDeleted = false;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
