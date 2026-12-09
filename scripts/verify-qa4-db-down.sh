#!/usr/bin/env bash
set -euo pipefail

BASE_URL="${BASE_URL:-http://localhost:8080}"
PASSPORT_CODE="${PASSPORT_CODE:-PP-DEMO-001}"

echo "=== QA4.1: Public HTML + CSS payload size (< 40 KB) and zero external URLs ==="
HTML_FILE="$(mktemp)"
CSS_FILE="$(mktemp)"
curl -sS "${BASE_URL}/p/${PASSPORT_CODE}" > "${HTML_FILE}"
curl -sS "${BASE_URL}/css/public-passport.css" > "${CSS_FILE}"
HTML_BYTES="$(wc -c < "${HTML_FILE}" | tr -d ' ')"
CSS_BYTES="$(wc -c < "${CSS_FILE}" | tr -d ' ')"
TOTAL_BYTES="$((HTML_BYTES + CSS_BYTES))"
echo "HTML=${HTML_BYTES} bytes, CSS=${CSS_BYTES} bytes, TOTAL=${TOTAL_BYTES} bytes (limit 40960)"
if [[ "${TOTAL_BYTES}" -ge 40960 ]]; then
  echo "FAIL: Public passport page weight ${TOTAL_BYTES} >= 40960 bytes" >&2
  rm -f "${HTML_FILE}" "${CSS_FILE}"
  exit 1
fi
if grep -Eq 'https?://' "${HTML_FILE}"; then
  echo "FAIL: External http(s):// link found in public passport HTML" >&2
  rm -f "${HTML_FILE}" "${CSS_FILE}"
  exit 1
fi
rm -f "${HTML_FILE}" "${CSS_FILE}"

echo "=== QA4.2: Warm Redis/L1 cache and capture ETag ==="
ETAG="$(curl -sSI "${BASE_URL}/p/${PASSPORT_CODE}.json" | tr -d '\r' | awk -F': ' 'tolower($1)=="etag"{print $2}')"
[[ -n "${ETAG}" ]] || { echo "Missing ETag header"; exit 1; }
echo "Captured ETag: ${ETAG}"

echo "=== QA4.3: Stop PostgreSQL container and verify public passport availability ==="
APP_CID="$(docker compose ps -q app)"
COMPOSE_NET="$(docker inspect --format '{{range $k,$v := .NetworkSettings.Networks}}{{$k}}{{end}}' "${APP_CID}")"
docker compose stop postgres
trap 'docker compose start postgres >/dev/null 2>&1 || true' EXIT

for path in "/p/${PASSPORT_CODE}" "/p/${PASSPORT_CODE}.json" "/p/${PASSPORT_CODE}/qr.svg" "/p/${PASSPORT_CODE}/integrity"; do
  STATUS="$(curl -s -o /dev/null -w '%{http_code}' "${BASE_URL}${path}")"
  [[ "${STATUS}" == "200" ]] || { echo "FAIL: Expected 200 on ${path} with Postgres stopped, got ${STATUS}"; exit 1; }
  echo "PASS (Postgres stopped): ${path} -> HTTP ${STATUS}"
done

NOT_MOD_STATUS="$(curl -s -o /dev/null -w '%{http_code}' -H "If-None-Match: ${ETAG}" "${BASE_URL}/p/${PASSPORT_CODE}.json")"
[[ "${NOT_MOD_STATUS}" == "304" ]] || { echo "FAIL: Expected 304 on If-None-Match, got ${NOT_MOD_STATUS}"; exit 1; }
echo "PASS (Postgres stopped): If-None-Match -> HTTP 304"

MISS_STATUS="$(curl -s -o /dev/null -w '%{http_code}' "${BASE_URL}/p/CACHE-MISS-WHILE-DB-DOWN.json")"
[[ "${MISS_STATUS}" == "503" ]] || { echo "FAIL: Expected 503 on DB-down cache miss, got ${MISS_STATUS}"; exit 1; }
echo "PASS (Postgres stopped): Cache miss -> HTTP 503"

echo "=== QA4.4: k6 public passport latency benchmark while PostgreSQL is stopped ==="
docker run --rm --network "${COMPOSE_NET}" \
  -v "$(pwd)/k6:/k6:ro" \
  -e BASE_URL="http://app:8080" \
  -e PASSPORT_CODE="${PASSPORT_CODE}" \
  grafana/k6:0.55.0 run /k6/public-passport.js

echo "=== QA4.5: Restarting PostgreSQL container ==="
docker compose start postgres
for _ in $(seq 1 30); do
  if docker compose exec -T postgres pg_isready -U threadtrace -d threadtrace >/dev/null 2>&1 \
     && curl -sf "${BASE_URL}/actuator/health/readiness" >/dev/null 2>&1; then
    echo "PostgreSQL and app readiness healthy again."
    exit 0
  fi
  sleep 1
done
echo "PostgreSQL or app readiness did not become healthy in time" >&2
exit 1
