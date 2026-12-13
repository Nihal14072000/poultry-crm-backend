-- Delivery-party invoice persistence.
-- Run once against the EasyLedger PostgreSQL database.
-- Each invoice is tied to one delivery and one selling party. Regenerations
-- with changed data create a new invoice number/version; identical snapshots
-- are rejected by the unique snapshot constraint.

CREATE TABLE IF NOT EXISTS demo.delivery_party_invoice (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    delivery_id INTEGER NOT NULL REFERENCES demo.delievery(id),
    vendor_delivery_id INTEGER NOT NULL REFERENCES demo.vendor_delievery(id),
    party_id INTEGER NOT NULL REFERENCES demo.selling_party(id),
    invoice_number VARCHAR(60) NOT NULL,
    invoice_version INTEGER NOT NULL DEFAULT 1,
    content_hash CHAR(64) NOT NULL,
    invoice_snapshot JSONB NOT NULL,
    pdf_data BYTEA NOT NULL,
    generated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    generated_by INTEGER,
    CONSTRAINT uq_delivery_party_invoice_number
        UNIQUE (tenant_id, invoice_number),
    CONSTRAINT uq_delivery_party_invoice_version
        UNIQUE (tenant_id, delivery_id, vendor_delivery_id, invoice_version),
    CONSTRAINT uq_delivery_party_invoice_snapshot
        UNIQUE (tenant_id, delivery_id, vendor_delivery_id, content_hash),
    CONSTRAINT ck_delivery_party_invoice_version
        CHECK (invoice_version > 0)
);

CREATE INDEX IF NOT EXISTS idx_delivery_party_invoice_lookup
    ON demo.delivery_party_invoice
       (tenant_id, delivery_id, vendor_delivery_id, generated_at DESC);
