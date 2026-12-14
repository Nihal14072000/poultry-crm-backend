package com.example.demo.repository;

import com.example.demo.entity.DeliveryInvoice;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DeliveryInvoiceRepository extends JpaRepository<DeliveryInvoice, Integer> {
    List<DeliveryInvoice> findByTenantIdAndTripIdAndIsDeletedFalse(Long tenantId, Integer tripId);

    Optional<DeliveryInvoice> findByTenantIdAndTripIdAndVendorDeliveryIdAndIsDeletedFalse(
            Long tenantId, Integer tripId, Integer vendorDeliveryId);

    Optional<DeliveryInvoice> findByIdAndTenantIdAndIsDeletedFalse(Integer id, Long tenantId);
}
