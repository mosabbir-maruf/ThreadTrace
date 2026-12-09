CREATE TABLE app.import_jobs (
    id uuid PRIMARY KEY,
    brand_id uuid NOT NULL REFERENCES app.brands(id),
    source_type_code varchar(50) NOT NULL,
    original_filename text NOT NULL,
    original_document_key text NOT NULL,
    status varchar(20) NOT NULL,
    total_rows integer NOT NULL DEFAULT 0,
    accepted_rows integer NOT NULL DEFAULT 0,
    rejected_rows integer NOT NULL DEFAULT 0,
    submitted_by uuid NOT NULL,
    submitted_at timestamptz NOT NULL,
    completed_at timestamptz,
    summary jsonb NOT NULL DEFAULT '{}'
);

CREATE INDEX ix_import_jobs_brand_submitted
    ON app.import_jobs (brand_id, submitted_at DESC, id);

CREATE TABLE app.import_rejections (
    id uuid PRIMARY KEY,
    import_job_id uuid NOT NULL REFERENCES app.import_jobs(id),
    row_number integer NOT NULL,
    field_name text NOT NULL,
    error_code text NOT NULL,
    rejected_value text,
    message text NOT NULL,
    raw_row jsonb NOT NULL
);

CREATE INDEX ix_rejections_job_row
    ON app.import_rejections (import_job_id, row_number);

CREATE TABLE app.audit_records (
    id uuid PRIMARY KEY,
    actor_username text NOT NULL,
    action_code varchar(60) NOT NULL,
    target_type varchar(50) NOT NULL,
    target_id text NOT NULL,
    details jsonb NOT NULL DEFAULT '{}',
    occurred_at timestamptz NOT NULL
);

CREATE INDEX ix_audit_records_occurred
    ON app.audit_records (occurred_at DESC, id);
