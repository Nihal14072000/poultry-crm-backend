package com.example.demo.repository;

import com.example.demo.entity.LayerSale;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LayerSaleRepository extends JpaRepository<LayerSale, Integer> {
    List<LayerSale> findByTenantIdAndIsDeletedFalseOrderBySaleDateDescIdDesc(Long tenantId);
    Optional<LayerSale> findByIdAndTenantIdAndIsDeletedFalse(Integer id, Long tenantId);
}
