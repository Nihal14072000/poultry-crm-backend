package com.example.demo.entity;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "layer_stock_transfer", schema = "demo")
@Data
@NoArgsConstructor
public class LayerStockTransfer extends TenantEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "transfer_date", nullable = false)
    private LocalDate transferDate;

    /** EGG, FEED, MEDICINE, MATERIAL */
    @Column(name = "item_type", nullable = false, length = 30)
    private String itemType = "EGG";

    @Column(name = "from_godown_id", nullable = false)
    private Integer fromGodownId;

    @Column(name = "to_godown_id", nullable = false)
    private Integer toGodownId;

    @Column(name = "egg_grade_id")
    private Integer eggGradeId;

    @Column(name = "item_id")
    private Integer itemId;

    @Column(nullable = false, precision = 14, scale = 3)
    private BigDecimal qty = BigDecimal.ZERO;

    @Column(length = 500)
    private String notes;

    @Column(name = "isdeleted", nullable = false)
    private Boolean isDeleted = false;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
