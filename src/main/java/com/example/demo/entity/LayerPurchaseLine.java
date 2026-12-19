package com.example.demo.entity;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Entity
@Table(name = "layer_purchase_line", schema = "demo")
@Data
@NoArgsConstructor
public class LayerPurchaseLine extends TenantEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "purchase_id", nullable = false)
    private Integer purchaseId;

    /** BIRD, FEED, MEDICINE, MATERIAL */
    @Column(name = "item_type", nullable = false, length = 30)
    private String itemType;

    @Column(name = "item_id")
    private Integer itemId;

    @Column(name = "batch_id")
    private Integer batchId;

    @Column(name = "shed_id")
    private Integer shedId;

    @Column(length = 200)
    private String description;

    @Column(nullable = false, precision = 14, scale = 3)
    private BigDecimal qty = BigDecimal.ZERO;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal rate = BigDecimal.ZERO;

    @Column(name = "gst_percent", nullable = false, precision = 6, scale = 2)
    private BigDecimal gstPercent = BigDecimal.ZERO;

    @Column(name = "line_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal lineAmount = BigDecimal.ZERO;

    @Column(name = "gst_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal gstAmount = BigDecimal.ZERO;

    @Column(name = "line_total", nullable = false, precision = 14, scale = 2)
    private BigDecimal lineTotal = BigDecimal.ZERO;
}
