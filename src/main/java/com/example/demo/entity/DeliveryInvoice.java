package com.example.demo.entity;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "delivery_invoice", schema = "demo")
@Data
@NoArgsConstructor
public class DeliveryInvoice extends TenantEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "trip_id", nullable = false)
    private Integer tripId;

    @Column(name = "vendor_delivery_id", nullable = false)
    private Integer vendorDeliveryId;

    @Column(name = "selling_party_id", nullable = false)
    private Integer sellingPartyId;

    @Column(name = "invoice_number", nullable = false, length = 200)
    private String invoiceNumber;

    @Column(name = "data_hash", nullable = false, length = 64)
    private String dataHash;

    @Column(name = "pdf_path", nullable = false, length = 500)
    private String pdfPath;

    @Column(name = "total_bill_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal totalBillAmount = BigDecimal.ZERO;

    @Column(name = "outstanding_balance", nullable = false, precision = 14, scale = 2)
    private BigDecimal outstandingBalance = BigDecimal.ZERO;

    @Column(name = "amount_received", nullable = false, precision = 14, scale = 2)
    private BigDecimal amountReceived = BigDecimal.ZERO;

    @Column(name = "balance_due", nullable = false, precision = 14, scale = 2)
    private BigDecimal balanceDue = BigDecimal.ZERO;

    @Column(name = "regeneration_count", nullable = false)
    private Integer regenerationCount = 0;

    @Column(name = "isactive", nullable = false)
    private Boolean isActive = true;

    @Column(name = "isdeleted", nullable = false)
    private Boolean isDeleted = false;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Column(name = "created_by")
    private Integer createdBy;

    @Column(name = "updated_by")
    private Integer updatedBy;
}
