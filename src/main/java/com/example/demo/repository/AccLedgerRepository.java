package com.example.demo.repository;

import com.example.demo.entity.AccLedger;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AccLedgerRepository extends JpaRepository<AccLedger, Integer> {
    List<AccLedger> findByTenantIdAndIsDeletedFalseOrderByNameAsc(Long tenantId);
    Optional<AccLedger> findByIdAndTenantIdAndIsDeletedFalse(Integer id, Long tenantId);
    Optional<AccLedger> findByTenantIdAndNameIgnoreCaseAndIsDeletedFalse(Long tenantId, String name);
    Optional<AccLedger> findByTenantIdAndPartyTypeAndPartyIdAndIsDeletedFalse(Long tenantId, String partyType, Integer partyId);
}
