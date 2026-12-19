package com.example.demo.repository;

import com.example.demo.entity.LayerExpense;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface LayerExpenseRepository extends JpaRepository<LayerExpense, Integer> {
    List<LayerExpense> findByTenantIdAndIsDeletedFalseOrderByExpenseDateDescIdDesc(Long tenantId);
    Optional<LayerExpense> findByIdAndTenantIdAndIsDeletedFalse(Integer id, Long tenantId);
}
