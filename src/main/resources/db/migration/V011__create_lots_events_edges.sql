CREATE TABLE app.lots (
    id uuid PRIMARY KEY,
    brand_id uuid NOT NULL REFERENCES app.brands (id),
    lot_code varchar(100) NOT NULL,
    lot_kind_code varchar(50) NOT NULL,
    owner_party_id uuid NOT NULL REFERENCES app.parties (id),
    facility_id uuid REFERENCES app.facilities (id),
    lifecycle_state_code varchar(30) NOT NULL,
    quantity numeric(24,6) NOT NULL CHECK (quantity >= 0),
    unit_code varchar(20) NOT NULL,
    mass_kg numeric(24,6) CHECK (mass_kg IS NULL OR mass_kg >= 0),
    piece_count integer CHECK (piece_count IS NULL OR piece_count >= 0),
    unit_price numeric(18,4) CHECK (unit_price IS NULL OR unit_price >= 0),
    currency char(3),
    material_attributes jsonb NOT NULL DEFAULT '{}',
    created_at timestamptz NOT NULL,
    UNIQUE (brand_id, lot_code),
    CHECK ((unit_price IS NULL) = (currency IS NULL))
);

CREATE INDEX ix_lots_brand_state
    ON app.lots (brand_id, lifecycle_state_code, created_at DESC, id);
CREATE INDEX ix_lots_brand_owner
    ON app.lots (brand_id, owner_party_id, id);

CREATE TABLE app.shipments (
    id uuid PRIMARY KEY,
    brand_id uuid NOT NULL REFERENCES app.brands (id),
    shipment_code varchar(100) NOT NULL,
    buyer_reference text,
    destination_country char(2),
    shipped_at timestamptz,
    metadata jsonb NOT NULL DEFAULT '{}',
    UNIQUE (brand_id, shipment_code)
);

CREATE TABLE app.shipment_lots (
    shipment_id uuid NOT NULL REFERENCES app.shipments (id),
    lot_id uuid NOT NULL REFERENCES app.lots (id),
    quantity numeric(24,6) NOT NULL CHECK (quantity >= 0),
    unit_code varchar(20) NOT NULL,
    mass_kg numeric(24,6) CHECK (mass_kg IS NULL OR mass_kg >= 0),
    piece_count integer CHECK (piece_count IS NULL OR piece_count >= 0),
    PRIMARY KEY (shipment_id, lot_id)
);

CREATE TABLE app.lot_events (
    id uuid PRIMARY KEY,
    brand_id uuid NOT NULL REFERENCES app.brands (id),
    event_type_code varchar(50) NOT NULL,
    process_step_code varchar(50) REFERENCES app.config_process_steps (code),
    occurred_at timestamptz NOT NULL,
    recorded_at timestamptz NOT NULL,
    facility_id uuid REFERENCES app.facilities (id),
    production_line_id uuid REFERENCES app.production_lines (id),
    actor_id uuid NOT NULL,
    correction_of_event_id uuid REFERENCES app.lot_events (id),
    canonical_payload jsonb NOT NULL,
    event_status varchar(20) NOT NULL,
    CHECK (correction_of_event_id IS NULL OR correction_of_event_id <> id)
);

CREATE INDEX ix_lot_events_brand_occurred
    ON app.lot_events (brand_id, occurred_at DESC, id);

CREATE TABLE app.event_lot_links (
    event_id uuid NOT NULL REFERENCES app.lot_events (id),
    lot_id uuid NOT NULL REFERENCES app.lots (id),
    role varchar(10) NOT NULL CHECK (role IN ('INPUT', 'OUTPUT', 'SUBJECT')),
    quantity numeric(24,6) NOT NULL CHECK (quantity >= 0),
    unit_code varchar(20) NOT NULL,
    mass_kg numeric(24,6) CHECK (mass_kg IS NULL OR mass_kg >= 0),
    piece_count integer CHECK (piece_count IS NULL OR piece_count >= 0),
    allocation_weight numeric(18,12),
    PRIMARY KEY (event_id, lot_id, role)
);

CREATE INDEX ix_event_lot_links_lot_role_event
    ON app.event_lot_links (lot_id, role, event_id);

CREATE TABLE app.lot_edges (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    brand_id uuid NOT NULL REFERENCES app.brands (id),
    event_id uuid NOT NULL REFERENCES app.lot_events (id),
    parent_lot_id uuid NOT NULL REFERENCES app.lots (id),
    child_lot_id uuid NOT NULL REFERENCES app.lots (id),
    transferred_quantity numeric(24,6) NOT NULL CHECK (transferred_quantity > 0),
    unit_code varchar(20) NOT NULL,
    transferred_mass_kg numeric(24,6) CHECK (transferred_mass_kg IS NULL OR transferred_mass_kg >= 0),
    transferred_piece_count integer CHECK (transferred_piece_count IS NULL OR transferred_piece_count >= 0),
    allocation_ratio numeric(18,12) NOT NULL CHECK (allocation_ratio > 0),
    created_at timestamptz NOT NULL,
    UNIQUE (event_id, parent_lot_id, child_lot_id),
    CHECK (parent_lot_id <> child_lot_id)
);

CREATE INDEX ix_lot_edges_parent
    ON app.lot_edges (brand_id, parent_lot_id, child_lot_id, event_id);
CREATE INDEX ix_lot_edges_child
    ON app.lot_edges (brand_id, child_lot_id, parent_lot_id, event_id);
