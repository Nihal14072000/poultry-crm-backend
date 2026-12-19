package com.example.demo.repository;

import com.example.demo.entity.LayerEggGrading;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LayerEggGradingRepository extends JpaRepository<LayerEggGrading, Integer> {
    List<LayerEggGrading> findByTenantIdAndIsDeletedFalseOrderByGradingDateDescIdDesc(Long tenantId);
    Optional<LayerEggGrading> findByIdAndTenantIdAndIsDeletedFalse(Integer id, Long tenantId);
}
