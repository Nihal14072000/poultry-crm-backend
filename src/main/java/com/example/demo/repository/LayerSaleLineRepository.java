package com.example.demo.repository;

import com.example.demo.entity.LayerSaleLine;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LayerSaleLineRepository extends JpaRepository<LayerSaleLine, Integer> {
    List<LayerSaleLine> findByTenantIdAndSaleIdInOrderByIdAsc(Long tenantId, List<Integer> saleIds);
    List<LayerSaleLine> findByTenantIdAndSaleIdOrderByIdAsc(Long tenantId, Integer saleId);
}
