CREATE TABLE app.passport_public_projection (
    passport_code varchar(80) NOT NULL,
    version integer NOT NULL,
    public_snapshot jsonb NOT NULL,
    earliest_claim_expiry timestamptz,
    etag varchar(100) NOT NULL,
    generated_at timestamptz NOT NULL,
    PRIMARY KEY (passport_code, version)
);

CREATE INDEX ix_passport_public_projection_latest
    ON app.passport_public_projection (passport_code, version DESC);
