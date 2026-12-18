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

    @Query("""
            select p from BuyingParty p
            where p.tenantId = :tenantId
              and p.isActive = true
              and p.isDeleted = false
              and (
                lower(coalesce(p.name, '')) like lower(concat('%', :search, '%'))
                or lower(coalesce(p.contact, '')) like lower(concat('%', :search, '%'))
                or lower(coalesce(p.location, '')) like lower(concat('%', :search, '%'))
              )
            """)
    Page<BuyingParty> searchActiveByTenantId(@Param("tenantId") Long tenantId, @Param("search") String search, Pageable pageable);

    @Query("select p from BuyingParty p where p.tenantId = :tenantId and p.isActive = true and p.isDeleted = false")
    List<BuyingParty> findActiveByTenantId(@Param("tenantId") Long tenantId);
}
