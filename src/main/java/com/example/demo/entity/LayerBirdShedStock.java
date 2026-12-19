package com.example.demo.entity;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "layer_bird_shed_stock", schema = "demo")
@Data
@NoArgsConstructor
public class LayerBirdShedStock extends TenantEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "batch_id", nullable = false)
    private Integer batchId;

    @Column(name = "shed_id", nullable = false)
    private Integer shedId;

    @Column(name = "live_qty", nullable = false)
    private Integer liveQty = 0;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
