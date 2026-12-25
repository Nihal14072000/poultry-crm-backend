package com.example.demo.tally.entity;

import com.example.demo.entity.TenantEntity;
import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "tally_sync_log", schema = "demo")
@Data
@EqualsAndHashCode(callSuper = false)
@NoArgsConstructor
public class TallySyncLog extends TenantEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "entity_type", nullable = false, length = 30)
    private String entityType;

    @Column(name = "entity_id", nullable = false)
    private Integer entityId;

    @Column(name = "remote_id", nullable = false, length = 120)
    private String remoteId;

    @Column(name = "voucher_type", length = 40)
    private String voucherType;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "error_message", length = 1000)
    private String errorMessage;

    @Column(name = "synced_at", nullable = false)
    private LocalDateTime syncedAt;
}
