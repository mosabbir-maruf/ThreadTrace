#!/usr/bin/env bash
set -euo pipefail

BASE_URL="${BASE_URL:-http://app:8080}"
BRAND_ID="11111111-1111-1111-1111-111111111111"

APP_CID="$(docker compose ps -q app)"
if [[ -z "${APP_CID}" ]]; then
  echo "App container is not running. Start stack with: docker compose up -d --build" >&2
  exit 1
fi
COMPOSE_NET="$(docker inspect --format '{{range $k,$v := .NetworkSettings.Networks}}{{$k}}{{end}}' "${APP_CID}")"

echo "=== QA1 Dataset Counts ==="
docker compose exec -T postgres psql -U threadtrace -d threadtrace -c "
SELECT
  (SELECT count(*) FROM app.lots) AS lots,
  (SELECT count(*) FROM app.lot_events) AS events,
  (SELECT count(*) FROM app.lot_edges) AS edges,
  (SELECT count(*) FROM app.lot_event_chain) AS chain_entries;
"

BACKWARD_LOT_IDS="$(docker compose exec -T postgres psql -U threadtrace -d threadtrace -At -c "
SELECT string_agg(id::text, ',')
FROM (
  SELECT md5('scale-lot-' || g || '-7')::uuid AS id
  FROM generate_series(1, 20) AS g
) t;
")"

FORWARD_LOT_IDS="$(docker compose exec -T postgres psql -U threadtrace -d threadtrace -At -c "
SELECT string_agg(id::text, ',')
FROM (
  SELECT md5('scale-lot-' || g || '-0')::uuid AS id
  FROM generate_series(1, 20) AS g
) t;
")"

SAMPLE_BACKWARD_ID="$(echo "${BACKWARD_LOT_IDS}" | cut -d',' -f1)"
SAMPLE_FORWARD_ID="$(echo "${FORWARD_LOT_IDS}" | cut -d',' -f1)"

echo "=== Baseline Comparison: Forced Sequential Scan (enable_indexscan=off, enable_bitmapscan=off) ==="
docker compose exec -T postgres psql -U threadtrace -d threadtrace -c "
BEGIN;
SET LOCAL enable_indexscan = off;
SET LOCAL enable_bitmapscan = off;
EXPLAIN (ANALYZE, BUFFERS)
WITH RECURSIVE trace(current_lot, lot_path, edge_path, event_path, depth) AS (
    SELECT e.parent_lot_id, array['${SAMPLE_BACKWARD_ID}'::uuid, e.parent_lot_id], array[e.id], array[e.event_id], 1
    FROM app.lot_edges e WHERE e.brand_id='${BRAND_ID}' AND e.child_lot_id='${SAMPLE_BACKWARD_ID}'
    UNION ALL
    SELECT e.parent_lot_id, t.lot_path || e.parent_lot_id, t.edge_path || e.id,
           t.event_path || e.event_id, t.depth + 1
    FROM trace t JOIN app.lot_edges e ON e.brand_id='${BRAND_ID}' AND e.child_lot_id = t.current_lot
    WHERE t.depth < 6 AND NOT e.parent_lot_id = ANY(t.lot_path)
)
SELECT lot_path, edge_path, event_path, depth FROM trace ORDER BY depth, edge_path;
ROLLBACK;
"

echo "=== Tuned Production Plan: Indexed Recursive CTE (Backward 6 Levels) ==="
docker compose exec -T postgres psql -U threadtrace -d threadtrace -c "
EXPLAIN (ANALYZE, BUFFERS)
WITH RECURSIVE trace(current_lot, lot_path, edge_path, event_path, depth) AS (
    SELECT e.parent_lot_id, array['${SAMPLE_BACKWARD_ID}'::uuid, e.parent_lot_id], array[e.id], array[e.event_id], 1
    FROM app.lot_edges e WHERE e.brand_id='${BRAND_ID}' AND e.child_lot_id='${SAMPLE_BACKWARD_ID}'
    UNION ALL
    SELECT e.parent_lot_id, t.lot_path || e.parent_lot_id, t.edge_path || e.id,
           t.event_path || e.event_id, t.depth + 1
    FROM trace t JOIN app.lot_edges e ON e.brand_id='${BRAND_ID}' AND e.child_lot_id = t.current_lot
    WHERE t.depth < 6 AND NOT e.parent_lot_id = ANY(t.lot_path)
)
SELECT lot_path, edge_path, event_path, depth FROM trace ORDER BY depth, edge_path;
"

echo "=== Tuned Production Plan: Indexed Recursive CTE (Forward 6 Levels) ==="
docker compose exec -T postgres psql -U threadtrace -d threadtrace -c "
EXPLAIN (ANALYZE, BUFFERS)
WITH RECURSIVE trace(current_lot, lot_path, edge_path, event_path, depth) AS (
    SELECT e.child_lot_id, array['${SAMPLE_FORWARD_ID}'::uuid, e.child_lot_id], array[e.id], array[e.event_id], 1
    FROM app.lot_edges e WHERE e.brand_id='${BRAND_ID}' AND e.parent_lot_id='${SAMPLE_FORWARD_ID}'
    UNION ALL
    SELECT e.child_lot_id, t.lot_path || e.child_lot_id, t.edge_path || e.id,
           t.event_path || e.event_id, t.depth + 1
    FROM trace t JOIN app.lot_edges e ON e.brand_id='${BRAND_ID}' AND e.parent_lot_id = t.current_lot
    WHERE t.depth < 6 AND NOT e.child_lot_id = ANY(t.lot_path)
)
SELECT lot_path, edge_path, event_path, depth FROM trace ORDER BY depth, edge_path;
"

echo "=== k6 6-Level Backward & Forward Trace Benchmark (200 iterations across 200k-lot / 2M-event DB) ==="
docker run --rm --network "${COMPOSE_NET}" \
  -v "$(pwd)/k6:/k6:ro" \
  -e BASE_URL="${BASE_URL}" \
  -e BRAND_ID="${BRAND_ID}" \
  -e BACKWARD_LOT_IDS="${BACKWARD_LOT_IDS}" \
  -e FORWARD_LOT_IDS="${FORWARD_LOT_IDS}" \
  -e K6_VUS="${K6_VUS:-10}" \
  -e K6_ITERATIONS="${K6_ITERATIONS:-200}" \
  grafana/k6:0.55.0 run /k6/trace-six-levels.js
