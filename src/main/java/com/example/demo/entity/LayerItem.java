package com.example.demo.entity;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "layer_item", schema = "demo")
@Data
@NoArgsConstructor
public class LayerItem extends TenantEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(length = 50)
    private String sku;

    @Column(nullable = false, length = 150)
    private String name;

    /** FEED, MEDICINE, or MATERIAL */
    @Column(nullable = false, length = 30)
    private String category;

    @Column(nullable = false, length = 30)
    private String unit;

    @Column(name = "opening_stock", nullable = false, precision = 14, scale = 3)
    private BigDecimal openingStock = BigDecimal.ZERO;

    @Column(name = "current_stock", nullable = false, precision = 14, scale = 3)
    private BigDecimal currentStock = BigDecimal.ZERO;

    @Column(name = "min_stock_alert", nullable = false, precision = 14, scale = 3)
    private BigDecimal minStockAlert = BigDecimal.ZERO;

    @Column(name = "isactive", nullable = false)
    private Boolean isActive = true;

    @Column(name = "isdeleted", nullable = false)
    private Boolean isDeleted = false;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
