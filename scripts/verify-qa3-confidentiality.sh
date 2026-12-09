#!/usr/bin/env bash
set -euo pipefail

BASE_URL="${BASE_URL:-http://localhost:8080}"
PASSPORT_CODE="${PASSPORT_CODE:-PP-DEMO-001}"

echo "=== QA3.1: Scanning all public endpoints for zero confidential sentinels ==="
SENTINELS=(
  "Rua Industrial 48"
  "Zona Industrial de Tamel"
  "Parque Fabril do Cavado"
  "18.50"
  "24.90"
  "6.20"
  "312"
  "428"
  "165"
  "SUP-PT-101"
  "SUP-PT-204"
)

for endpoint in \
  "/p/${PASSPORT_CODE}" \
  "/p/${PASSPORT_CODE}.json" \
  "/p/${PASSPORT_CODE}/qr.svg" \
  "/p/${PASSPORT_CODE}/integrity" \
  "/p/NON-EXISTENT-999"
do
  BODY="$(curl -sS -D - "${BASE_URL}${endpoint}")"
  for sentinel in "${SENTINELS[@]}"; do
    if echo "${BODY}" | grep -Fq "${sentinel}"; then
      echo "FAIL: Sentinel '${sentinel}' leaked on ${endpoint}" >&2
      exit 1
    fi
  done
  echo "PASS: Clean public surface ${endpoint}"
done

echo "=== QA3.2: Auditor endpoint includes confidential supplier fields ==="
AUDITOR_BODY="$(curl -sS -u "auditor:threadtrace-demo" "${BASE_URL}/api/v1/passports/${PASSPORT_CODE}")"
echo "${AUDITOR_BODY}" | grep -Fq "Rua Industrial 48" || { echo "Expected confidential address in auditor DTO"; exit 1; }
echo "${AUDITOR_BODY}" | grep -Fq "24.9" || { echo "Expected confidential unit price in auditor DTO"; exit 1; }
echo "PASS: Auditor API exposes full confidential supply-chain snapshot"

echo "=== QA3.3: k6 cross-brand denial verification ==="
APP_CID="$(docker compose ps -q app)"
COMPOSE_NET="$(docker inspect --format '{{range $k,$v := .NetworkSettings.Networks}}{{$k}}{{end}}' "${APP_CID}")"
docker run --rm --network "${COMPOSE_NET}" \
  -v "$(pwd)/k6:/k6:ro" \
  -e BASE_URL="http://app:8080" \
  -e PASSPORT_CODE="${PASSPORT_CODE}" \
  grafana/k6:0.55.0 run /k6/cross-brand-denial.js
