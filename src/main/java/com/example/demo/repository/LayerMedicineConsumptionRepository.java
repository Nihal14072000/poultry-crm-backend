package com.example.demo.repository;

import com.example.demo.entity.LayerMedicineConsumption;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LayerMedicineConsumptionRepository extends JpaRepository<LayerMedicineConsumption, Integer> {
    List<LayerMedicineConsumption> findByTenantIdAndIsDeletedFalseOrderByLogDateDescIdDesc(Long tenantId);
    Optional<LayerMedicineConsumption> findByIdAndTenantIdAndIsDeletedFalse(Integer id, Long tenantId);
}
