CREATE TABLE app.certificates (
    id uuid PRIMARY KEY,
    brand_id uuid NOT NULL REFERENCES app.brands(id),
    certificate_type_code varchar(50) NOT NULL REFERENCES app.config_certificate_types(code),
    issuer text NOT NULL,
    certificate_number text NOT NULL,
    valid_from date NOT NULL,
    valid_to date NOT NULL,
    document_key text NOT NULL,
    document_sha256 char(64) NOT NULL,
    status varchar(20) NOT NULL,
    metadata jsonb NOT NULL DEFAULT '{}',
    created_at timestamptz NOT NULL,
    UNIQUE (brand_id, certificate_type_code, issuer, certificate_number),
    CHECK (valid_to >= valid_from)
);

CREATE INDEX ix_certificates_expiry_active
    ON app.certificates (valid_to, id) WHERE status='ACTIVE';

CREATE TABLE app.certificate_scopes (
    id uuid PRIMARY KEY,
    certificate_id uuid NOT NULL REFERENCES app.certificates(id),
    party_id uuid REFERENCES app.parties(id),
    lot_id uuid REFERENCES app.lots(id),
    scope_attributes jsonb NOT NULL DEFAULT '{}',
    CHECK ((party_id IS NOT NULL) <> (lot_id IS NOT NULL))
);

CREATE UNIQUE INDEX uq_cert_scope_party
    ON app.certificate_scopes (certificate_id, party_id) WHERE party_id IS NOT NULL;
CREATE UNIQUE INDEX uq_cert_scope_lot
    ON app.certificate_scopes (certificate_id, lot_id) WHERE lot_id IS NOT NULL;
CREATE INDEX ix_certificate_scopes_lot
    ON app.certificate_scopes (lot_id, certificate_id) WHERE lot_id IS NOT NULL;

CREATE TABLE app.lot_claim_ledger (
    lot_id uuid NOT NULL REFERENCES app.lots(id),
    claim_type_code varchar(50) NOT NULL REFERENCES app.config_claim_types(code),
    provenance_lot_id uuid NOT NULL REFERENCES app.lots(id),
    certificate_id uuid NOT NULL REFERENCES app.certificates(id),
    quantity numeric(24,9) NOT NULL CHECK (quantity >= 0),
    unit_code varchar(20) NOT NULL,
    valid_until date NOT NULL,
    calculation_version bigint NOT NULL,
    eligible boolean NOT NULL DEFAULT true,
    PRIMARY KEY (lot_id, claim_type_code, provenance_lot_id, certificate_id, calculation_version)
);

CREATE INDEX ix_lot_claim_ledger_lot_claim
    ON app.lot_claim_ledger (lot_id, claim_type_code, calculation_version DESC)
    INCLUDE (quantity, provenance_lot_id, certificate_id, valid_until, eligible);
