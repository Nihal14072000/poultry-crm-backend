package com.example.demo.repository;

import com.example.demo.entity.LayerPurchase;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LayerPurchaseRepository extends JpaRepository<LayerPurchase, Integer> {
    List<LayerPurchase> findByTenantIdAndIsDeletedFalseOrderByPurchaseDateDescIdDesc(Long tenantId);
    Optional<LayerPurchase> findByIdAndTenantIdAndIsDeletedFalse(Integer id, Long tenantId);
}
