package com.example.demo.entity;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "layer_egg_grading", schema = "demo")
@Data
@NoArgsConstructor
public class LayerEggGrading extends TenantEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "grading_date", nullable = false)
    private LocalDate gradingDate;

    @Column(name = "godown_id", nullable = false)
    private Integer godownId;

    @Column(name = "source_grade_id", nullable = false)
    private Integer sourceGradeId;

    @Column(name = "total_graded_qty", nullable = false)
    private Integer totalGradedQty = 0;

    @Column(length = 500)
    private String notes;

    @Column(name = "isdeleted", nullable = false)
    private Boolean isDeleted = false;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
