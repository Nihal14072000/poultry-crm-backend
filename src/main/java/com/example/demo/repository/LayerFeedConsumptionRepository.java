package com.example.demo.repository;

import com.example.demo.entity.LayerFeedConsumption;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LayerFeedConsumptionRepository extends JpaRepository<LayerFeedConsumption, Integer> {
    List<LayerFeedConsumption> findByTenantIdAndIsDeletedFalseOrderByLogDateDescIdDesc(Long tenantId);
    Optional<LayerFeedConsumption> findByIdAndTenantIdAndIsDeletedFalse(Integer id, Long tenantId);
}
