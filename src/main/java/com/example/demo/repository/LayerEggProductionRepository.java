package com.example.demo.repository;

import com.example.demo.entity.LayerEggProduction;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LayerEggProductionRepository extends JpaRepository<LayerEggProduction, Integer> {
    List<LayerEggProduction> findByTenantIdAndIsDeletedFalseOrderByProductionDateDescIdDesc(Long tenantId);
    Optional<LayerEggProduction> findByIdAndTenantIdAndIsDeletedFalse(Integer id, Long tenantId);
}
