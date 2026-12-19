package com.example.demo.entity;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "layer_audit_log", schema = "demo")
@Data
@NoArgsConstructor
public class LayerAuditLog extends TenantEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(nullable = false, length = 40)
    private String action;

    @Column(name = "entity_type", nullable = false, length = 60)
    private String entityType;

    @Column(name = "entity_id")
    private Integer entityId;

    @Column(nullable = false, length = 500)
    private String summary;

    @Column(name = "performed_by", length = 120)
    private String performedBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
