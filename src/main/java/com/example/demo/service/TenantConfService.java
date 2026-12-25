package com.example.demo.service;

import com.example.demo.entity.TenantConf;
import com.example.demo.repository.TenantConfRepository;
import com.example.demo.security.TenantContext;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class TenantConfService {
    public static final String DELIVERY_INVOICE_ENABLED = "delivery_invoice_enabled";
    public static final String GROUPED_TRIP_PAYMENTS_ENABLED = "grouped_trip_payments_enabled";
    public static final String LOGISTICS_TRIPS_ENABLED = "logistics_trips_enabled";
    public static final String LAYER_FARM_ERP_ENABLED = "layer_farm_erp_enabled";
    public static final String OPEN_TRIPS_ENABLED = "open_trips_enabled";
    public static final String PARTY_MERGE_ENABLED = "party_merge_enabled";
    public static final String PARTY_LEDGER_PDF_ENABLED = "party_ledger_pdf_enabled";
    public static final String TRIP_PDF_ENABLED = "trip_pdf_enabled";
    public static final String TALLY_SYNC_ENABLED = "tally_sync_enabled";

    private final TenantConfRepository repository;

    public TenantConfService(TenantConfRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public boolean isFeatureEnabled(Long tenantId, String configKey) {
        if (tenantId == null || configKey == null || configKey.isBlank()) {
            return false;
        }
        return repository.findByTenantIdAndConfigKey(tenantId, configKey)
                .filter(c -> Boolean.TRUE.equals(c.getIsActive()))
                .map(c -> "true".equalsIgnoreCase(String.valueOf(c.getConfigValue()).trim()))
                .orElse(defaultForKey(configKey));
    }

    private boolean defaultForKey(String configKey) {
        return LOGISTICS_TRIPS_ENABLED.equals(configKey);
    }

    @Transactional(readOnly = true)
    public void requireFeatureEnabled(String configKey) {
        long tenantId = TenantContext.requireTenantId();
        if (!isFeatureEnabled(tenantId, configKey)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "This feature is not enabled for your organization.");
        }
    }

    @Transactional(readOnly = true)
    public Map<String, Boolean> getFeatureFlagsForCurrentTenant() {
        return getFeatureFlagsForTenant(TenantContext.requireTenantId());
    }

    @Transactional(readOnly = true)
    public Map<String, Boolean> getFeatureFlagsForTenant(Long tenantId) {
        List<TenantConf> rows = repository.findByTenantIdAndIsActiveTrue(tenantId);
        Map<String, Boolean> flags = new LinkedHashMap<>();
        flags.put(DELIVERY_INVOICE_ENABLED, false);
        flags.put(GROUPED_TRIP_PAYMENTS_ENABLED, false);
        flags.put(LOGISTICS_TRIPS_ENABLED, true);
        flags.put(LAYER_FARM_ERP_ENABLED, false);
        flags.put(OPEN_TRIPS_ENABLED, false);
        flags.put(PARTY_MERGE_ENABLED, false);
        flags.put(PARTY_LEDGER_PDF_ENABLED, false);
        flags.put(TRIP_PDF_ENABLED, false);
        flags.put(TALLY_SYNC_ENABLED, false);
        for (TenantConf row : rows) {
            flags.put(row.getConfigKey(), "true".equalsIgnoreCase(String.valueOf(row.getConfigValue()).trim()));
        }
        return flags;
    }

    @Transactional(readOnly = true)
    public Optional<String> findStringConfig(Long tenantId, String configKey) {
        if (tenantId == null || configKey == null || configKey.isBlank()) {
            return Optional.empty();
        }
        return repository.findByTenantIdAndConfigKey(tenantId, configKey)
                .filter(c -> Boolean.TRUE.equals(c.getIsActive()))
                .map(TenantConf::getConfigValue)
                .map(String::trim)
                .filter(v -> !v.isEmpty());
    }

    @Transactional
    public TenantConf upsertConfig(Long tenantId, String configKey, String configValue) {
        LocalDateTime now = LocalDateTime.now();
        TenantConf conf = repository.findByTenantIdAndConfigKey(tenantId, configKey)
                .orElseGet(TenantConf::new);
        conf.setTenantId(tenantId);
        conf.setConfigKey(configKey.trim());
        conf.setConfigValue(configValue == null ? "false" : configValue.trim());
        conf.setIsActive(true);
        if (conf.getCreatedAt() == null) conf.setCreatedAt(now);
        conf.setUpdatedAt(now);
        return repository.save(conf);
    }
}
