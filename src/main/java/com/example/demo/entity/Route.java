package com.example.demo.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "route", schema = "demo")
@Data
@EqualsAndHashCode(callSuper = false)
@NoArgsConstructor
public class Route extends TenantEntity implements ActiveRecord, TimestampedRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "name", length = 120, nullable = false)
    private String name;

    @Column(name = "bill_prefix", length = 20)
    private String billPrefix;

    @Column(name = "bill_sequence", nullable = false)
    private Long billSequence = 0L;

    @Column(name = "isactive")
    private Boolean isActive = true;

    @Column(name = "isdeleted")
    private Boolean isDeleted = false;

    @Column(name = "createdate")
    private LocalDateTime createDate;

    @Column(name = "updateddate")
    private LocalDateTime updatedDate;

    @Override
    public LocalDateTime getCreatedAtForSort() {
        return createDate;
    }
}
