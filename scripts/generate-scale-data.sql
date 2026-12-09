-- Idempotent 200,000-lot / 2,000,000-event scale dataset for QA1 benchmarking.
-- Generates 25,000 6-level diamond garment DAGs (8 lots/DAG = 200,000 lots,
-- 200,000 edges, 2,000,000 immutable events & hash-chain entries).

BEGIN;

INSERT INTO app.brands (id, code, legal_name, status, created_at)
VALUES ('11111111-1111-1111-1111-111111111111', 'BRAND_A', 'Nordic Loom Apparel Ltd.', 'ACTIVE', now())
ON CONFLICT (id) DO NOTHING;

INSERT INTO app.parties (id, party_type_code, legal_name, public_display_name, country_code, external_identifier, created_at)
VALUES ('31111111-1111-1111-1111-111111111111', 'FABRIC_MILL', 'Fiacao Atlantica S.A.', 'Fiacao Atlantica', 'PT', 'SUP-PT-101', now())
ON CONFLICT (id) DO NOTHING;

INSERT INTO app.brand_party_access (brand_id, party_id, relationship_code)
VALUES ('11111111-1111-1111-1111-111111111111', '31111111-1111-1111-1111-111111111111', 'SUPPLY_CHAIN')
ON CONFLICT DO NOTHING;

INSERT INTO app.facilities (id, party_id, name, country_code, exact_address, worker_count, created_at)
VALUES ('41111111-1111-1111-1111-111111111111', '31111111-1111-1111-1111-111111111111', 'Matosinhos Mill', 'PT', 'Rua Industrial 48, Matosinhos', 312, now())
ON CONFLICT (id) DO NOTHING;

DO $$
DECLARE
    v_brand uuid := '11111111-1111-1111-1111-111111111111';
    v_party uuid := '31111111-1111-1111-1111-111111111111';
    v_facility uuid := '41111111-1111-1111-1111-111111111111';
    v_actor uuid := '61111111-1111-1111-1111-111111111111';
    v_existing bigint;
BEGIN
    SELECT count(*) INTO v_existing
    FROM app.lots
    WHERE brand_id = v_brand AND lot_code LIKE 'SCALE-%';

    IF v_existing >= 200000 THEN
        RAISE NOTICE 'Scale dataset already present (% lots); skipping insert.', v_existing;
        RETURN;
    END IF;

    -- 1. Insert 200,000 lots: 25,000 DAGs x 8 lots (levels 0..7)
    INSERT INTO app.lots (
        id, brand_id, lot_code, lot_kind_code, owner_party_id, facility_id,
        lifecycle_state_code, quantity, unit_code, mass_kg, piece_count,
        unit_price, currency, material_attributes, created_at
    )
    SELECT
        md5('scale-lot-' || g || '-' || lvl)::uuid,
        v_brand,
        'SCALE-G' || lpad(g::text, 5, '0') || '-L' || lvl,
        CASE lvl
            WHEN 0 THEN 'FABRIC'
            WHEN 1 THEN 'CUT_BUNDLE'
            WHEN 2 THEN 'CUT_BUNDLE'
            WHEN 6 THEN 'CARTON'
            WHEN 7 THEN 'GARMENT'
            ELSE 'GARMENT_WIP'
        END,
        v_party,
        v_facility,
        CASE lvl
            WHEN 6 THEN 'PACKED'
            WHEN 7 THEN 'SHIPPED'
            ELSE 'ACTIVE'
        END,
        CASE lvl WHEN 0 THEN 100 ELSE 50 END,
        CASE lvl WHEN 0 THEN 'kg' WHEN 6 THEN 'cartons' WHEN 7 THEN 'cartons' ELSE 'pieces' END,
        CASE lvl WHEN 0 THEN 100 WHEN 1 THEN 48 WHEN 2 THEN 48 ELSE 94 END,
        CASE lvl WHEN 0 THEN NULL ELSE 50 END,
        CASE lvl WHEN 7 THEN 24.50 ELSE NULL END,
        CASE lvl WHEN 7 THEN 'EUR' ELSE NULL END,
        '{"fibreComposition":{"Cotton":100}}'::jsonb,
        now() - ((25000 - g) * interval '1 second')
    FROM generate_series(1, 25000) AS g
    CROSS JOIN generate_series(0, 7) AS lvl
    ON CONFLICT (id) DO NOTHING;

    -- 2. Insert 2,000,000 immutable events: 25,000 DAGs x 80 events (10 events per lot)
    INSERT INTO app.lot_events (
        id, brand_id, event_type_code, process_step_code, occurred_at, recorded_at,
        facility_id, production_line_id, actor_id, correction_of_event_id,
        canonical_payload, event_status
    )
    SELECT
        md5('scale-evt-' || g || '-' || seq)::uuid,
        v_brand,
        CASE seq
            WHEN 1 THEN 'RECEIVE'
            WHEN 2 THEN 'CUT'
            WHEN 3 THEN 'SEW'
            WHEN 4 THEN 'WASH_DYE'
            WHEN 5 THEN 'FINISH'
            WHEN 6 THEN 'PACK'
            WHEN 7 THEN 'SHIP'
            ELSE 'FINISH'
        END,
        CASE seq
            WHEN 1 THEN 'RECEIVE'
            WHEN 2 THEN 'CUT'
            WHEN 3 THEN 'SEW'
            WHEN 4 THEN 'WASH_DYE'
            WHEN 5 THEN 'FINISH'
            WHEN 6 THEN 'PACK'
            WHEN 7 THEN 'SHIP'
            ELSE 'FINISH'
        END,
        now() - ((80 - seq) * interval '1 minute'),
        now(),
        v_facility,
        NULL,
        v_actor,
        NULL,
        jsonb_build_object('dag', g, 'seq', seq),
        'RECORDED'
    FROM generate_series(1, 25000) AS g
    CROSS JOIN generate_series(1, 80) AS seq
    ON CONFLICT (id) DO NOTHING;

    -- 3. Insert 200,000 directed edges forming 25,000 6-level diamond DAGs
    -- Edges per DAG: (0->1), (0->2), (1->3), (2->3), (3->4), (4->5), (5->6), (6->7)
    INSERT INTO app.lot_edges (
        brand_id, event_id, parent_lot_id, child_lot_id,
        transferred_quantity, unit_code, transferred_mass_kg,
        transferred_piece_count, allocation_ratio, created_at
    )
    SELECT
        v_brand,
        md5('scale-evt-' || g || '-' || e.evt_seq)::uuid,
        md5('scale-lot-' || g || '-' || e.p_lvl)::uuid,
        md5('scale-lot-' || g || '-' || e.c_lvl)::uuid,
        e.qty,
        e.unit_code,
        e.mass_kg,
        50,
        e.ratio,
        now()
    FROM generate_series(1, 25000) AS g
    CROSS JOIN (
        VALUES
            (2, 0, 1, 48::numeric, 'kg', 48::numeric, 0.50::numeric),
            (2, 0, 2, 48::numeric, 'kg', 48::numeric, 0.50::numeric),
            (3, 1, 3, 50::numeric, 'pieces', 48::numeric, 0.50::numeric),
            (3, 2, 3, 50::numeric, 'pieces', 48::numeric, 0.50::numeric),
            (4, 3, 4, 50::numeric, 'pieces', 94::numeric, 1.00::numeric),
            (5, 4, 5, 50::numeric, 'pieces', 94::numeric, 1.00::numeric),
            (6, 5, 6, 50::numeric, 'cartons', 94::numeric, 1.00::numeric),
            (7, 6, 7, 50::numeric, 'cartons', 94::numeric, 1.00::numeric)
    ) AS e(evt_seq, p_lvl, c_lvl, qty, unit_code, mass_kg, ratio)
    ON CONFLICT (event_id, parent_lot_id, child_lot_id) DO NOTHING;

    -- 4. Link all 2,000,000 events into app.lot_event_chain (10 chain entries per lot)
    INSERT INTO app.lot_event_chain (lot_id, sequence_no, event_id, previous_hash, event_hash)
    SELECT
        md5('scale-lot-' || g || '-' || ((seq - 1) / 10))::uuid,
        ((seq - 1) % 10) + 1,
        md5('scale-evt-' || g || '-' || seq)::uuid,
        CASE WHEN ((seq - 1) % 10) = 0 THEN NULL ELSE sha256(('prev-' || g || '-' || seq)::bytea) END,
        sha256(('hash-' || g || '-' || seq)::bytea)
    FROM generate_series(1, 25000) AS g
    CROSS JOIN generate_series(1, 80) AS seq
    ON CONFLICT (lot_id, sequence_no) DO NOTHING;
END $$;

COMMIT;

ANALYZE app.lots;
ANALYZE app.lot_events;
ANALYZE app.lot_edges;
ANALYZE app.lot_event_chain;
