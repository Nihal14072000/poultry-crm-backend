package com.example.demo.service;

import com.example.demo.repository.TenantRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;

@Component
public class RoleDefaultsInitializer implements ApplicationRunner {
    private final TenantRepository tenantRepository;
    private final RoleService roleService;
    private final DataSource dataSource;

    public RoleDefaultsInitializer(
            TenantRepository tenantRepository,
            RoleService roleService,
            DataSource dataSource
    ) {
        this.tenantRepository = tenantRepository;
        this.roleService = roleService;
        this.dataSource = dataSource;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            String product = connection.getMetaData().getDatabaseProductName();
            if (product == null || !product.toLowerCase().contains("postgresql")) {
                return;
            }
        }
        tenantRepository.findAll().forEach(tenant -> roleService.seedDefaultsForTenant(tenant.getId()));
    }
}
