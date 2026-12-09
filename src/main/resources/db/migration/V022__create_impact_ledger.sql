CREATE TABLE app.process_impacts (
    id uuid PRIMARY KEY,
    event_id uuid NOT NULL REFERENCES app.lot_events(id),
    impact_type_code varchar(30) NOT NULL CHECK (impact_type_code IN ('WATER','ENERGY','CO2E')),
    amount numeric(24,9) NOT NULL CHECK (amount >= 0),
    unit_code varchar(20) NOT NULL,
    factor_id uuid REFERENCES app.config_emission_factors(id),
    calculation_inputs jsonb NOT NULL DEFAULT '{}'
);

CREATE TABLE app.lot_impact_ledger (
    lot_id uuid NOT NULL REFERENCES app.lots(id),
    impact_type_code varchar(30) NOT NULL,
    provenance_event_id uuid NOT NULL REFERENCES app.lot_events(id),
    amount numeric(24,9) NOT NULL CHECK (amount >= 0),
    unit_code varchar(20) NOT NULL,
    calculation_version bigint NOT NULL,
    PRIMARY KEY (lot_id, impact_type_code, provenance_event_id, calculation_version)
);

CREATE INDEX ix_lot_impact_ledger_lot_type
    ON app.lot_impact_ledger (lot_id, impact_type_code, calculation_version DESC)
    INCLUDE (amount, provenance_event_id);
