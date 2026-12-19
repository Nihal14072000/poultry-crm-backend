package com.example.demo.repository;

import com.example.demo.entity.AccVoucherHeader;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AccVoucherHeaderRepository extends JpaRepository<AccVoucherHeader, Integer> {
    List<AccVoucherHeader> findByTenantIdOrderByVoucherDateDescIdDesc(Long tenantId);
    Optional<AccVoucherHeader> findByIdAndTenantId(Integer id, Long tenantId);
    Optional<AccVoucherHeader> findByTenantIdAndSourceTypeAndSourceIdAndStatus(
            Long tenantId, String sourceType, Integer sourceId, String status);
    long countByTenantIdAndVoucherTypeAndFinancialYear(Long tenantId, String voucherType, String financialYear);
}
