package com.example.demo.repository;

import com.example.demo.entity.LayerPurchaseLine;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LayerPurchaseLineRepository extends JpaRepository<LayerPurchaseLine, Integer> {
    List<LayerPurchaseLine> findByTenantIdAndPurchaseIdInOrderByIdAsc(Long tenantId, List<Integer> purchaseIds);
    List<LayerPurchaseLine> findByTenantIdAndPurchaseIdOrderByIdAsc(Long tenantId, Integer purchaseId);
}
