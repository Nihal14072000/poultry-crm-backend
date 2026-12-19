package com.example.demo.repository;

import com.example.demo.entity.LayerEggStock;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LayerEggStockRepository extends JpaRepository<LayerEggStock, Integer> {
    List<LayerEggStock> findByTenantIdOrderByGodownIdAscEggGradeIdAsc(Long tenantId);
    Optional<LayerEggStock> findByTenantIdAndGodownIdAndEggGradeId(Long tenantId, Integer godownId, Integer eggGradeId);
}
