package com.example.demo.repository;

import com.example.demo.entity.TenantConf;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TenantConfRepository extends JpaRepository<TenantConf, Integer> {
    List<TenantConf> findByTenantIdAndIsActiveTrue(Long tenantId);

    Optional<TenantConf> findByTenantIdAndConfigKey(Long tenantId, String configKey);
}
