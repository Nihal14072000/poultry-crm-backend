package com.example.demo.tally.repository;

import com.example.demo.tally.entity.TallySyncLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TallySyncLogRepository extends JpaRepository<TallySyncLog, Integer> {
    Optional<TallySyncLog> findByTenantIdAndEntityTypeAndEntityId(Long tenantId, String entityType, Integer entityId);

    List<TallySyncLog> findByTenantIdAndStatusOrderBySyncedAtDesc(Long tenantId, String status);

    long countByTenantIdAndStatus(Long tenantId, String status);

    void deleteByTenantId(Long tenantId);
}
