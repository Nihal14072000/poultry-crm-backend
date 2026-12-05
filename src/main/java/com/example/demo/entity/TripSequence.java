package com.example.demo.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "trip_sequence", schema = "demo")
@Data
@NoArgsConstructor
public class TripSequence {
    @Id
    @Column(name = "tenant_id")
    private Long tenantId;

    @Column(name = "start_value", nullable = false)
    private Long startValue = 1L;

    @Column(name = "current_value", nullable = false)
    private Long currentValue = 0L;
}
