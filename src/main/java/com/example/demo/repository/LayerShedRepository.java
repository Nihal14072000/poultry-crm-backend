package com.example.demo.repository;

import com.example.demo.entity.LayerShed;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LayerShedRepository extends JpaRepository<LayerShed, Integer> {
    List<LayerShed> findByTenantIdAndIsDeletedFalseOrderByNameAsc(Long tenantId);
    Optional<LayerShed> findByIdAndTenantIdAndIsDeletedFalse(Integer id, Long tenantId);
}
