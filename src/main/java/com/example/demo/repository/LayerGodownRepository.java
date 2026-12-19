package com.example.demo.repository;

import com.example.demo.entity.LayerGodown;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LayerGodownRepository extends JpaRepository<LayerGodown, Integer> {
    List<LayerGodown> findByTenantIdAndIsDeletedFalseOrderByNameAsc(Long tenantId);
    Optional<LayerGodown> findByIdAndTenantIdAndIsDeletedFalse(Integer id, Long tenantId);
}
