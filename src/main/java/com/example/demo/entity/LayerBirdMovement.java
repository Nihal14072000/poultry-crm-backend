package com.example.demo.entity;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "layer_bird_movement", schema = "demo")
@Data
@NoArgsConstructor
public class LayerBirdMovement extends TenantEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "batch_id", nullable = false)
    private Integer batchId;

    /** INWARD, MORTALITY, TRANSFER, SALE, ADJUSTMENT */
    @Column(name = "movement_type", nullable = false, length = 30)
    private String movementType;

    @Column(name = "from_shed_id")
    private Integer fromShedId;

    @Column(name = "to_shed_id")
    private Integer toShedId;

    @Column(nullable = false)
    private Integer qty = 0;

    @Column(name = "movement_date", nullable = false)
    private LocalDate movementDate;

    @Column(length = 500)
    private String notes;

    @Column(name = "isdeleted", nullable = false)
    private Boolean isDeleted = false;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
