package com.example.demo.repository;

import com.example.demo.entity.Vehicle;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface VehicleRepository extends JpaRepository<Vehicle, Integer> {
    @Query("select v from Vehicle v where v.tenantId = :tenantId and v.isActive = true and v.isDeleted = false")
    List<Vehicle> findActiveByTenantId(@Param("tenantId") Long tenantId);
}
