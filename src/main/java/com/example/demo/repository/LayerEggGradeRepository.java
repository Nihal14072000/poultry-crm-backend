package com.example.demo.repository;

import com.example.demo.entity.LayerEggGrade;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LayerEggGradeRepository extends JpaRepository<LayerEggGrade, Integer> {
    List<LayerEggGrade> findByTenantIdAndIsDeletedFalseOrderBySortOrderAscIdAsc(Long tenantId);
    Optional<LayerEggGrade> findByIdAndTenantIdAndIsDeletedFalse(Integer id, Long tenantId);
    Optional<LayerEggGrade> findByTenantIdAndNameIgnoreCaseAndIsDeletedFalse(Long tenantId, String name);
}
