-- Delivery-party invoice metadata.
-- PDF files are stored in the existing Oracle Cloud Object Storage bucket.
-- The database stores only the object key and immutable invoice snapshot.
-- Configure the bucket/namespace through the application's existing OCI
-- Object Storage configuration; do not store PDF bytes in PostgreSQL.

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
    storage_object_key VARCHAR(1024) NOT NULL,
    content_type VARCHAR(100) NOT NULL DEFAULT 'application/pdf',
    file_size_bytes BIGINT,
    generated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    generated_by INTEGER,
    CONSTRAINT uq_delivery_party_invoice_number
        UNIQUE (tenant_id, invoice_number),
    CONSTRAINT uq_delivery_party_invoice_version
        UNIQUE (tenant_id, delivery_id, vendor_delivery_id, invoice_version),
    CONSTRAINT uq_delivery_party_invoice_snapshot
        UNIQUE (tenant_id, delivery_id, vendor_delivery_id, content_hash),
    CONSTRAINT uq_delivery_party_invoice_object_key
        UNIQUE (storage_object_key),
    CONSTRAINT ck_delivery_party_invoice_version
        CHECK (invoice_version > 0),
    CONSTRAINT ck_delivery_party_invoice_file_size
        CHECK (file_size_bytes IS NULL OR file_size_bytes >= 0)
);

CREATE INDEX IF NOT EXISTS idx_delivery_party_invoice_lookup
    ON demo.delivery_party_invoice
       (tenant_id, delivery_id, vendor_delivery_id, generated_at DESC);
