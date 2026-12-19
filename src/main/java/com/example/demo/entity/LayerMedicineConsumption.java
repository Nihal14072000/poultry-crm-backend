package com.example.demo.entity;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "layer_medicine_consumption", schema = "demo")
@Data
@NoArgsConstructor
public class LayerMedicineConsumption extends TenantEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "log_date", nullable = false)
    private LocalDate logDate;

    @Column(name = "shed_id", nullable = false)
    private Integer shedId;

    @Column(name = "batch_id")
    private Integer batchId;

    @Column(name = "item_id", nullable = false)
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
