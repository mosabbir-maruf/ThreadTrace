CREATE TABLE app.config_certificate_types (
    code varchar(50) PRIMARY KEY,
    display_name text NOT NULL,
    supported_claim_codes text[] NOT NULL DEFAULT '{}',
    validation_schema jsonb NOT NULL DEFAULT '{}',
    active boolean NOT NULL DEFAULT true
);

INSERT INTO app.config_certificate_types (code, display_name, supported_claim_codes) VALUES
    ('GRS', 'Global Recycled Standard', ARRAY['RECYCLED_CONTENT']),
    ('GOTS', 'Global Organic Textile Standard', ARRAY['ORGANIC_CONTENT']),
    ('OEKO_TEX', 'OEKO-TEX Standard 100', '{}'),
    ('TEST_REPORT', 'Laboratory test report', '{}');

CREATE TABLE app.config_claim_types (
    code varchar(50) PRIMARY KEY,
    display_name text NOT NULL,
    unit_code varchar(20) NOT NULL DEFAULT 'kg',
    public_label text NOT NULL,
    active boolean NOT NULL DEFAULT true
);

INSERT INTO app.config_claim_types (code, display_name, public_label) VALUES
    ('RECYCLED_CONTENT', 'Recycled content', 'Verified recycled content'),
    ('ORGANIC_CONTENT', 'Organic content', 'Verified organic content');

CREATE TABLE app.config_emission_factors (
    id uuid PRIMARY KEY,
    process_step_code varchar(50) NOT NULL REFERENCES app.config_process_steps(code),
    factor_code varchar(80) NOT NULL,
    impact_type_code varchar(30) NOT NULL CHECK (impact_type_code IN ('WATER','ENERGY','CO2E')),
    value numeric(24,9) NOT NULL CHECK (value >= 0),
    numerator_unit varchar(20) NOT NULL,
    denominator_unit varchar(20) NOT NULL,
    valid_from date NOT NULL,
    valid_to date,
    region_code varchar(20),
    metadata jsonb NOT NULL DEFAULT '{}',
    UNIQUE NULLS NOT DISTINCT (factor_code, valid_from, region_code)
);

INSERT INTO app.config_emission_factors
    (id, process_step_code, factor_code, impact_type_code, value, numerator_unit,
     denominator_unit, valid_from, region_code) VALUES
    ('10000000-0000-0000-0000-000000000001','CUT','CUT_WATER','WATER',0.5,'L','kg','2025-01-01',NULL),
    ('10000000-0000-0000-0000-000000000002','CUT','CUT_ENERGY','ENERGY',0.2,'MJ','kg','2025-01-01',NULL),
    ('10000000-0000-0000-0000-000000000003','CUT','CUT_CO2E','CO2E',0.08,'kgCO2e','kg','2025-01-01',NULL),
    ('10000000-0000-0000-0000-000000000004','SEW','SEW_ENERGY','ENERGY',0.3,'MJ','pieces','2025-01-01',NULL),
    ('10000000-0000-0000-0000-000000000005','WASH_DYE','DYE_WATER','WATER',35,'L','kg','2025-01-01',NULL),
    ('10000000-0000-0000-0000-000000000006','WASH_DYE','DYE_CO2E','CO2E',1.2,'kgCO2e','kg','2025-01-01',NULL);

CREATE TABLE app.config_process_rules (
    id uuid PRIMARY KEY,
    process_step_code varchar(50) NOT NULL REFERENCES app.config_process_steps(code),
    rule_code varchar(80) NOT NULL,
    allowed_loss_ratio numeric(8,6) NOT NULL CHECK (allowed_loss_ratio BETWEEN 0 AND 1),
    enforcement_mode varchar(10) NOT NULL CHECK (enforcement_mode IN ('BLOCK','FLAG')),
    allocation_method varchar(20) NOT NULL CHECK (allocation_method IN ('MASS','PIECE_COUNT')),
    valid_from timestamptz NOT NULL,
    valid_to timestamptz,
    UNIQUE (process_step_code, rule_code, valid_from)
);

INSERT INTO app.config_process_rules
    (id, process_step_code, rule_code, allowed_loss_ratio, enforcement_mode,
     allocation_method, valid_from) VALUES
    ('20000000-0000-0000-0000-000000000001','CUT','DEFAULT',0.120000,'BLOCK','MASS','2025-01-01T00:00:00Z'),
    ('20000000-0000-0000-0000-000000000002','SEW','DEFAULT',0.100000,'FLAG','PIECE_COUNT','2025-01-01T00:00:00Z'),
    ('20000000-0000-0000-0000-000000000003','WASH_DYE','DEFAULT',0.150000,'FLAG','MASS','2025-01-01T00:00:00Z'),
    ('20000000-0000-0000-0000-000000000004','FINISH','DEFAULT',0.050000,'FLAG','MASS','2025-01-01T00:00:00Z'),
    ('20000000-0000-0000-0000-000000000005','PACK','DEFAULT',0.000000,'FLAG','PIECE_COUNT','2025-01-01T00:00:00Z'),
    ('20000000-0000-0000-0000-000000000006','SHIP','DEFAULT',0.000000,'FLAG','PIECE_COUNT','2025-01-01T00:00:00Z');
