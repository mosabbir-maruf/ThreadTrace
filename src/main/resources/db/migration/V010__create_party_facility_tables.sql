CREATE TABLE app.config_party_types (
    code varchar(50) PRIMARY KEY,
    display_name text NOT NULL,
    active boolean NOT NULL DEFAULT true
);

INSERT INTO app.config_party_types (code, display_name) VALUES
    ('SPINNING_MILL', 'Spinning mill'),
    ('FABRIC_MILL', 'Fabric mill'),
    ('DYE_HOUSE', 'Dye house'),
    ('WASH_PLANT', 'Wash plant'),
    ('TRIMS_SUPPLIER', 'Trims supplier'),
    ('FACTORY', 'Factory'),
    ('BRAND', 'Brand');

CREATE TABLE app.config_process_steps (
    code varchar(50) PRIMARY KEY,
    display_name text NOT NULL,
    sequence_hint integer NOT NULL,
    input_unit_codes text[] NOT NULL DEFAULT '{}',
    output_unit_codes text[] NOT NULL DEFAULT '{}',
    conversion_rules jsonb NOT NULL DEFAULT '{}',
    active boolean NOT NULL DEFAULT true
);

INSERT INTO app.config_process_steps
    (code, display_name, sequence_hint, input_unit_codes, output_unit_codes) VALUES
    ('RECEIVE', 'Receive', 10, ARRAY['kg', 'pieces', 'cartons'], ARRAY['kg', 'pieces', 'cartons']),
    ('CUT', 'Cut', 20, ARRAY['kg'], ARRAY['pieces']),
    ('SEW', 'Sew', 30, ARRAY['pieces'], ARRAY['pieces']),
    ('WASH_DYE', 'Wash / dye', 40, ARRAY['kg', 'pieces'], ARRAY['kg', 'pieces']),
    ('FINISH', 'Finish', 50, ARRAY['pieces'], ARRAY['pieces']),
    ('PACK', 'Pack', 60, ARRAY['pieces'], ARRAY['cartons']),
    ('SHIP', 'Ship', 70, ARRAY['cartons', 'pieces'], ARRAY['cartons', 'pieces']);

CREATE TABLE app.parties (
    id uuid PRIMARY KEY,
    party_type_code varchar(50) NOT NULL REFERENCES app.config_party_types (code),
    legal_name text NOT NULL,
    public_display_name text NOT NULL,
    country_code char(2) NOT NULL,
    external_identifier text,
    created_at timestamptz NOT NULL
);

CREATE TABLE app.brand_party_access (
    brand_id uuid NOT NULL REFERENCES app.brands (id),
    party_id uuid NOT NULL REFERENCES app.parties (id),
    relationship_code varchar(50) NOT NULL,
    PRIMARY KEY (brand_id, party_id)
);

CREATE TABLE app.facilities (
    id uuid PRIMARY KEY,
    party_id uuid NOT NULL REFERENCES app.parties (id),
    name text NOT NULL,
    country_code char(2) NOT NULL,
    region text,
    city text,
    exact_address text,
    worker_count integer CHECK (worker_count IS NULL OR worker_count >= 0),
    created_at timestamptz NOT NULL
);

CREATE INDEX ix_facilities_party ON app.facilities (party_id, id);

CREATE TABLE app.production_lines (
    id uuid PRIMARY KEY,
    facility_id uuid NOT NULL REFERENCES app.facilities (id),
    identifier text NOT NULL,
    name text,
    active boolean NOT NULL DEFAULT true,
    UNIQUE (facility_id, identifier)
);

CREATE INDEX ix_production_lines_facility ON app.production_lines (facility_id, id);

CREATE TABLE app.user_roles (
    user_id uuid NOT NULL REFERENCES app.app_users (id),
    role_code varchar(40) NOT NULL,
    PRIMARY KEY (user_id, role_code)
);
