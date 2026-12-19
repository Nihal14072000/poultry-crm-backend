package com.example.demo.repository;

import com.example.demo.entity.LayerBirdShedStock;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LayerBirdShedStockRepository extends JpaRepository<LayerBirdShedStock, Integer> {
    List<LayerBirdShedStock> findByTenantIdOrderByBatchIdAscShedIdAsc(Long tenantId);
    Optional<LayerBirdShedStock> findByTenantIdAndBatchIdAndShedId(Long tenantId, Integer batchId, Integer shedId);
}
