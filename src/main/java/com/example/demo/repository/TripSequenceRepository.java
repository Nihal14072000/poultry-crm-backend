package com.example.demo.repository;

import com.example.demo.entity.TripSequence;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface TripSequenceRepository extends JpaRepository<TripSequence, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select ts from TripSequence ts where ts.tenantId = :tenantId")
    Optional<TripSequence> findByTenantIdForUpdate(@Param("tenantId") Long tenantId);
}
