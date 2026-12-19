package com.example.demo.repository;

import com.example.demo.entity.LayerBirdBatch;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LayerBirdBatchRepository extends JpaRepository<LayerBirdBatch, Integer> {
    List<LayerBirdBatch> findByTenantIdAndIsDeletedFalseOrderByPlacementDateDescIdDesc(Long tenantId);
    Optional<LayerBirdBatch> findByIdAndTenantIdAndIsDeletedFalse(Integer id, Long tenantId);
}
