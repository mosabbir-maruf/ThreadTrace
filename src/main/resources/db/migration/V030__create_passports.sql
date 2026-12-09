CREATE TABLE app.passports (
    id uuid PRIMARY KEY,
    brand_id uuid NOT NULL REFERENCES app.brands(id),
    passport_code varchar(80) UNIQUE NOT NULL,
    style_code varchar(100) NOT NULL,
    shipment_id uuid NOT NULL,
    current_version integer NOT NULL,
    status varchar(20) NOT NULL,
    created_at timestamptz NOT NULL
);

CREATE INDEX ix_passports_brand_shipment
    ON app.passports (brand_id, shipment_id);

CREATE TABLE app.passport_versions (
    passport_id uuid NOT NULL REFERENCES app.passports(id),
    version integer NOT NULL,
    generated_at timestamptz NOT NULL,
    generated_by uuid NOT NULL,
    source_revision bigint NOT NULL,
    public_snapshot jsonb NOT NULL,
    brand_snapshot jsonb NOT NULL,
    auditor_snapshot jsonb NOT NULL,
    upstream_root_hash bytea NOT NULL,
    snapshot_sha256 bytea NOT NULL,
    superseded_at timestamptz,
    PRIMARY KEY (passport_id, version)
);

CREATE INDEX ix_passport_versions_generated
    ON app.passport_versions (passport_id, version DESC);
