CREATE TABLE app.lot_event_chain (
    lot_id uuid NOT NULL REFERENCES app.lots (id),
    sequence_no bigint NOT NULL,
    event_id uuid NOT NULL REFERENCES app.lot_events (id),
    previous_hash bytea,
    event_hash bytea NOT NULL,
    PRIMARY KEY (lot_id, sequence_no),
    UNIQUE (lot_id, event_id),
    CHECK (octet_length(event_hash) = 32),
    CHECK (previous_hash IS NULL OR octet_length(previous_hash) = 32)
);

CREATE INDEX ix_lot_event_chain_lot_desc
    ON app.lot_event_chain (lot_id, sequence_no DESC)
    INCLUDE (event_id, previous_hash, event_hash);
