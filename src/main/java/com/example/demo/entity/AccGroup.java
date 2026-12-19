package com.example.demo.entity;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "acc_group", schema = "demo")
@Data
@NoArgsConstructor
public class AccGroup extends TenantEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(nullable = false, length = 120)
    private String name;

    /** ASSET, LIABILITY, INCOME, EXPENSE */
    @Column(nullable = false, length = 20)
    private String nature;

    @Column(name = "parent_group_id")
    private Integer parentGroupId;

    @Column(name = "is_system", nullable = false)
    private Boolean isSystem = false;

    @Column(name = "isactive", nullable = false)
    private Boolean isActive = true;

    @Column(name = "isdeleted", nullable = false)
    private Boolean isDeleted = false;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
