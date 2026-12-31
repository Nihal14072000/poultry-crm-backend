package com.example.demo.repository;

import com.example.demo.entity.Route;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface RouteRepository extends JpaRepository<Route, Integer> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Route r where r.id = :id and r.tenantId = :tenantId")
    Optional<Route> findByIdAndTenantIdForUpdate(@Param("id") Integer id, @Param("tenantId") Long tenantId);

    Optional<Route> findFirstByTenantIdAndNameIgnoreCaseAndIsDeletedFalse(Long tenantId, String name);
}
