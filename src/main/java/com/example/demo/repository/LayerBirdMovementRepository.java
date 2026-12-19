package com.example.demo.repository;

import com.example.demo.entity.LayerBirdMovement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LayerBirdMovementRepository extends JpaRepository<LayerBirdMovement, Integer> {
    List<LayerBirdMovement> findByTenantIdAndIsDeletedFalseOrderByMovementDateDescIdDesc(Long tenantId);
    List<LayerBirdMovement> findByTenantIdAndBatchIdAndIsDeletedFalseOrderByMovementDateDescIdDesc(Long tenantId, Integer batchId);
    Optional<LayerBirdMovement> findByIdAndTenantIdAndIsDeletedFalse(Integer id, Long tenantId);
}
