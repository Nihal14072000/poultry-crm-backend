package com.example.demo.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;

@Component
public class TripNumberMigrationInitializer implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(TripNumberMigrationInitializer.class);

    private final JdbcTemplate jdbcTemplate;
    private final DataSource dataSource;

    public TripNumberMigrationInitializer(JdbcTemplate jdbcTemplate, DataSource dataSource) {
        this.jdbcTemplate = jdbcTemplate;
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

        jdbcTemplate.execute("ALTER TABLE demo.trip ADD COLUMN IF NOT EXISTS trip_number VARCHAR(50)");
        jdbcTemplate.execute("ALTER TABLE demo.trip ADD COLUMN IF NOT EXISTS trip_type VARCHAR(20) DEFAULT 'STANDARD'");
        jdbcTemplate.execute("ALTER TABLE demo.buying_party ADD COLUMN IF NOT EXISTS merged_into_party_id INT4");
        jdbcTemplate.execute("ALTER TABLE demo.selling_party ADD COLUMN IF NOT EXISTS merged_into_party_id INT4");
        jdbcTemplate.execute("ALTER TABLE demo.mortality ADD COLUMN IF NOT EXISTS image_path VARCHAR(512)");
        jdbcTemplate.execute("ALTER TABLE demo.mortality ADD COLUMN IF NOT EXISTS weight NUMERIC(12,2)");
        jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_payment_tenant_active_created ON demo.payment (tenant_id, isactive, isdeleted, create_date DESC, id DESC)");
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS demo.trip_pdf (
                    id SERIAL PRIMARY KEY,
                    tenant_id BIGINT NOT NULL,
                    trip_id INT4 NOT NULL,
                    pdf_path VARCHAR(500) NOT NULL,
                    regeneration_count INT4 NOT NULL DEFAULT 0,
                    isactive BOOLEAN NOT NULL DEFAULT TRUE,
                    isdeleted BOOLEAN NOT NULL DEFAULT FALSE,
                    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    created_by INT4,
                    updated_by INT4
                )
                """);
        jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_trip_pdf_tenant_trip ON demo.trip_pdf (tenant_id, trip_id) WHERE isdeleted = FALSE");
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS demo.tally_sync_log (
                    id SERIAL PRIMARY KEY,
                    tenant_id BIGINT NOT NULL,
                    entity_type VARCHAR(30) NOT NULL,
                    entity_id INT4 NOT NULL,
                    remote_id VARCHAR(120) NOT NULL,
                    voucher_type VARCHAR(40),
                    status VARCHAR(20) NOT NULL,
                    error_message VARCHAR(1000),
                    synced_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
                """);
        jdbcTemplate.execute("CREATE UNIQUE INDEX IF NOT EXISTS uidx_tally_sync_tenant_entity ON demo.tally_sync_log (tenant_id, entity_type, entity_id)");
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS demo.trip_sequence (
                    tenant_id BIGINT PRIMARY KEY,
                    start_value BIGINT NOT NULL DEFAULT 1,
                    current_value BIGINT NOT NULL DEFAULT 0
                )
                """);
        jdbcTemplate.execute("""
                WITH numbered AS (
                    SELECT trip_id,
                           tenant_id,
                           ROW_NUMBER() OVER (PARTITION BY tenant_id ORDER BY trip_id) AS seq_num
                    FROM demo.trip
                    WHERE trip_number IS NULL OR btrim(trip_number) = ''
                )
                UPDATE demo.trip t
                SET trip_number = 'TR-' || LPAD(numbered.seq_num::text, 4, '0')
                FROM numbered
                WHERE t.trip_id = numbered.trip_id
                """);
        jdbcTemplate.execute("""
                INSERT INTO demo.trip_sequence (tenant_id, start_value, current_value)
                SELECT t.tenant_id,
                       1,
                       COALESCE(MAX(CAST(SUBSTRING(t.trip_number FROM '([0-9]+)$') AS BIGINT)), 0)
                FROM demo.trip t
                WHERE t.trip_number ~ '[0-9]+$'
                GROUP BY t.tenant_id
                ON CONFLICT (tenant_id) DO UPDATE
                SET current_value = GREATEST(demo.trip_sequence.current_value, EXCLUDED.current_value)
                """);
        log.info("Verified demo.trip.trip_number and demo.trip_sequence.");
    }
}
