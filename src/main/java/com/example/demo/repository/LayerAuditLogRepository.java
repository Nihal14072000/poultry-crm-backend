package com.example.demo.repository;

import com.example.demo.entity.LayerAuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LayerAuditLogRepository extends JpaRepository<LayerAuditLog, Integer> {
    List<LayerAuditLog> findByTenantIdOrderByCreatedAtDescIdDesc(Long tenantId);
}
