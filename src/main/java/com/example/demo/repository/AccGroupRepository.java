package com.example.demo.repository;

import com.example.demo.entity.AccGroup;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AccGroupRepository extends JpaRepository<AccGroup, Integer> {
    List<AccGroup> findByTenantIdAndIsDeletedFalseOrderByIdAsc(Long tenantId);
    Optional<AccGroup> findByIdAndTenantIdAndIsDeletedFalse(Integer id, Long tenantId);
    Optional<AccGroup> findByTenantIdAndNameIgnoreCaseAndIsDeletedFalse(Long tenantId, String name);
}
