package com.example.demo.entity;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "layer_bird_batch", schema = "demo")
@Data
@NoArgsConstructor
public class LayerBirdBatch extends TenantEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "batch_code", nullable = false, length = 60)
    private String batchCode;

    @Column(length = 100)
    private String breed;

    @Column(name = "placement_date", nullable = false)
    private LocalDate placementDate;

    @Column(name = "initial_qty", nullable = false)
    private Integer initialQty = 0;

    @Column(name = "current_qty", nullable = false)
    private Integer currentQty = 0;

    @Column(nullable = false, length = 30)
    private String status = "ACTIVE";

    @Column(length = 500)
    private String notes;

    @Column(name = "isactive", nullable = false)
    private Boolean isActive = true;

    @Column(name = "isdeleted", nullable = false)
    private Boolean isDeleted = false;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
