package com.example.demo.repository;

import com.example.demo.entity.SellingParty;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface SellingPartyRepository extends JpaRepository<SellingParty, Integer> {
    Page<SellingParty> findByTenantIdAndIsActiveTrueAndIsDeletedFalse(Long tenantId, Pageable pageable);

    @Query("""
            select p from SellingParty p
            where p.tenantId = :tenantId
              and p.isActive = true
              and p.isDeleted = false
              and (
                lower(coalesce(p.name, '')) like lower(concat('%', :search, '%'))
                or lower(coalesce(p.contact, '')) like lower(concat('%', :search, '%'))
                or lower(coalesce(p.location, '')) like lower(concat('%', :search, '%'))
              )
            """)
    Page<SellingParty> searchActiveByTenantId(@Param("tenantId") Long tenantId, @Param("search") String search, Pageable pageable);

    @Query("select p from SellingParty p where p.tenantId = :tenantId and p.isActive = true and p.isDeleted = false")
    List<SellingParty> findActiveByTenantId(@Param("tenantId") Long tenantId);
}
