package com.example.demo.entity;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "layer_egg_production", schema = "demo")
@Data
@NoArgsConstructor
public class LayerEggProduction extends TenantEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "production_date", nullable = false)
    private LocalDate productionDate;

    @Column(name = "shed_id", nullable = false)
    private Integer shedId;

    @Column(name = "batch_id")
    private Integer batchId;

    @Column(name = "godown_id", nullable = false)
    private Integer godownId;

    @Column(name = "total_eggs", nullable = false)
    private Integer totalEggs = 0;

    @Column(length = 500)
    private String notes;

    @Column(name = "isdeleted", nullable = false)
    private Boolean isDeleted = false;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
