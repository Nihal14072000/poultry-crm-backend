package com.example.demo.repository;

import com.example.demo.entity.TripPdf;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface TripPdfRepository extends JpaRepository<TripPdf, Integer> {
    Optional<TripPdf> findByTenantIdAndTripIdAndIsDeletedFalse(Long tenantId, Integer tripId);
}
