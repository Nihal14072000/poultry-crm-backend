package com.example.demo.entity;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "layer_egg_stock", schema = "demo")
@Data
@NoArgsConstructor
public class LayerEggStock extends TenantEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "godown_id", nullable = false)
    private Integer godownId;

    @Column(name = "egg_grade_id", nullable = false)
    private Integer eggGradeId;

    @Column(nullable = false)
    private Integer qty = 0;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
