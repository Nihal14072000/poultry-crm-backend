package com.example.demo.entity;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "layer_egg_grading_line", schema = "demo")
@Data
@NoArgsConstructor
public class LayerEggGradingLine extends TenantEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "grading_id", nullable = false)
    private Integer gradingId;

    @Column(name = "egg_grade_id", nullable = false)
    private Integer eggGradeId;

    @Column(nullable = false)
    private Integer qty = 0;
}
