package com.example.demo.repository;

import com.example.demo.entity.LayerEggGradingLine;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LayerEggGradingLineRepository extends JpaRepository<LayerEggGradingLine, Integer> {
    List<LayerEggGradingLine> findByTenantIdAndGradingIdOrderByIdAsc(Long tenantId, Integer gradingId);
    List<LayerEggGradingLine> findByTenantIdAndGradingIdInOrderByIdAsc(Long tenantId, List<Integer> gradingIds);
}
