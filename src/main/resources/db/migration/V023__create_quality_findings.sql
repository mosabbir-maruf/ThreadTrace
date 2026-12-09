CREATE TABLE app.quality_findings (
    id uuid PRIMARY KEY,
    brand_id uuid NOT NULL REFERENCES app.brands(id),
    lot_id uuid REFERENCES app.lots(id),
    event_id uuid REFERENCES app.lot_events(id),
    finding_type_code varchar(50) NOT NULL CHECK (finding_type_code IN
        ('OVERCLAIMED_CONTENT','EXPIRED_CERTIFICATE','EXCESS_PROCESS_LOSS','ORPHAN_LOT')),
    severity varchar(20) NOT NULL,
    status varchar(20) NOT NULL DEFAULT 'OPEN',
    details jsonb NOT NULL DEFAULT '{}',
    detected_at timestamptz NOT NULL,
    resolved_at timestamptz,
    resolved_by_event_id uuid REFERENCES app.lot_events(id)
);

CREATE INDEX ix_quality_findings_open
    ON app.quality_findings (brand_id, finding_type_code, severity, detected_at DESC)
    WHERE status='OPEN';

CREATE TABLE app.expiry_alerts (
    id uuid PRIMARY KEY,
    certificate_id uuid NOT NULL REFERENCES app.certificates(id),
    alert_type varchar(30) NOT NULL CHECK (alert_type IN ('EXPIRING_30_DAYS','EXPIRED')),
    detected_at timestamptz NOT NULL,
    UNIQUE (certificate_id, alert_type)
);
