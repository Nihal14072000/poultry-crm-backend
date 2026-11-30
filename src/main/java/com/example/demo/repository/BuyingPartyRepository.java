package com.example.demo.repository;

import com.example.demo.entity.BuyingParty;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface BuyingPartyRepository extends JpaRepository<BuyingParty, Integer> {
    Page<BuyingParty> findByTenantIdAndIsActiveTrueAndIsDeletedFalse(Long tenantId, Pageable pageable);

    @Query("select p from BuyingParty p where p.tenantId = :tenantId and p.isActive = true and p.isDeleted = false")
    List<BuyingParty> findActiveByTenantId(@Param("tenantId") Long tenantId);
}
