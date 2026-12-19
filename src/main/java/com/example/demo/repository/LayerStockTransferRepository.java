package com.example.demo.repository;

import com.example.demo.entity.LayerStockTransfer;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LayerStockTransferRepository extends JpaRepository<LayerStockTransfer, Integer> {
    List<LayerStockTransfer> findByTenantIdAndIsDeletedFalseOrderByTransferDateDescIdDesc(Long tenantId);
    Optional<LayerStockTransfer> findByIdAndTenantIdAndIsDeletedFalse(Integer id, Long tenantId);
}
