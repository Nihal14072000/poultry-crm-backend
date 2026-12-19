package com.example.demo.repository;

import com.example.demo.entity.LayerItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LayerItemRepository extends JpaRepository<LayerItem, Integer> {
    List<LayerItem> findByTenantIdAndIsDeletedFalseOrderByCategoryAscNameAsc(Long tenantId);
    List<LayerItem> findByTenantIdAndCategoryAndIsDeletedFalseOrderByNameAsc(Long tenantId, String category);
    Optional<LayerItem> findByIdAndTenantIdAndIsDeletedFalse(Integer id, Long tenantId);
}
