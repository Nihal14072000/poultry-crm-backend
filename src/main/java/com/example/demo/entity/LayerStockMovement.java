package com.example.demo.entity;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "layer_stock_movement", schema = "demo")
@Data
@NoArgsConstructor
public class LayerStockMovement extends TenantEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "movement_date", nullable = false)
    private LocalDate movementDate;

    /** BIRD, FEED, MEDICINE, MATERIAL, EGG */
    @Column(name = "item_type", nullable = false, length = 30)
    private String itemType;

    @Column(name = "item_id")
    private Integer itemId;

    @Column(name = "egg_grade_id")
    private Integer eggGradeId;

    @Column(name = "godown_id")
    private Integer godownId;

    @Column(name = "shed_id")
    private Integer shedId;

    @Column(name = "batch_id")
    private Integer batchId;

    /** OPENING, PRODUCTION, PURCHASE_IN, CONSUMPTION, SALE_OUT, TRANSFER_IN, TRANSFER_OUT, MORTALITY, DAMAGE, ADJUSTMENT */
    @Column(name = "movement_type", nullable = false, length = 30)
    private String movementType;

    @Column(name = "qty_in", nullable = false, precision = 14, scale = 3)
    private BigDecimal qtyIn = BigDecimal.ZERO;

    @Column(name = "qty_out", nullable = false, precision = 14, scale = 3)
    private BigDecimal qtyOut = BigDecimal.ZERO;

    @Column(name = "source_type", length = 50)
    private String sourceType;

    @Column(name = "source_id")
    private Integer sourceId;

    @Column(length = 500)
    private String notes;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
