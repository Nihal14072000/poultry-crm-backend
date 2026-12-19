package com.example.demo.repository;

import com.example.demo.entity.AccVoucherLine;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AccVoucherLineRepository extends JpaRepository<AccVoucherLine, Integer> {
    List<AccVoucherLine> findByTenantIdOrderByVoucherIdAscLineOrderAsc(Long tenantId);
    List<AccVoucherLine> findByTenantIdAndVoucherIdInOrderByLineOrderAsc(Long tenantId, List<Integer> voucherIds);
    List<AccVoucherLine> findByTenantIdAndVoucherIdOrderByLineOrderAsc(Long tenantId, Integer voucherId);
    List<AccVoucherLine> findByTenantIdAndLedgerIdOrderByIdAsc(Long tenantId, Integer ledgerId);
    Optional<AccVoucherLine> findByIdAndTenantId(Integer id, Long tenantId);
}
