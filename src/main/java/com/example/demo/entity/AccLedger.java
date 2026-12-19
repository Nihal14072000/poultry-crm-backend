package com.example.demo.entity;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "acc_ledger", schema = "demo")
@Data
@NoArgsConstructor
public class AccLedger extends TenantEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(name = "account_group_id", nullable = false)
    private Integer accountGroupId;

    /** SELLING, BUYING, or null */
    @Column(name = "party_type", length = 20)
    private String partyType;

    @Column(name = "party_id")
    private Integer partyId;

    @Column(name = "bank_name", length = 120)
    private String bankName;

    @Column(name = "account_number", length = 80)
    private String accountNumber;

    @Column(name = "ifsc_code", length = 30)
    private String ifscCode;

    @Column(name = "opening_balance", nullable = false, precision = 14, scale = 2)
    private BigDecimal openingBalance = BigDecimal.ZERO;

    /** DR or CR */
    @Column(name = "opening_type", nullable = false, length = 2)
    private String openingType = "DR";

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
