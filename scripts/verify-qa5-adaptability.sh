#!/usr/bin/env bash
set -euo pipefail

BASE_URL="${BASE_URL:-http://localhost:8080}"
BRAND_ID="11111111-1111-1111-1111-111111111111"
MILL_PARTY="31111111-1111-1111-1111-111111111111"
MILL_FACILITY="41111111-1111-1111-1111-111111111111"
SUFFIX="$(date +%s)"

STEP_CODE="QA5_LASER_${SUFFIX}"
CLAIM_CODE="QA5_CLAIM_${SUFFIX}"
CERT_CODE="QA5_CERT_${SUFFIX}"
FACTOR_CODE="QA5_FACTOR_${SUFFIX}"

echo "=== QA5.1: Register new claim type, certificate type, process step, emission factor, and rule via config API (0 code edits) ==="
curl -sf -u "auditor:threadtrace-demo" -H "Content-Type: application/json" \
  -X POST "${BASE_URL}/api/v1/admin/config/claim-types" \
  -d "{\"code\":\"${CLAIM_CODE}\",\"name\":\"Dynamic Claim ${SUFFIX}\",\"publicLabel\":\"Verified dynamic attribute\"}" >/dev/null

curl -sf -u "auditor:threadtrace-demo" -H "Content-Type: application/json" \
  -X POST "${BASE_URL}/api/v1/admin/config/certificate-types" \
  -d "{\"code\":\"${CERT_CODE}\",\"name\":\"Dynamic Cert ${SUFFIX}\",\"claimCodes\":[\"${CLAIM_CODE}\"]}" >/dev/null

curl -sf -u "auditor:threadtrace-demo" -H "Content-Type: application/json" \
  -X POST "${BASE_URL}/api/v1/admin/config/process-steps" \
  -d "{\"code\":\"${STEP_CODE}\",\"name\":\"Laser Wash ${SUFFIX}\",\"sequence\":45}" >/dev/null

curl -sf -u "auditor:threadtrace-demo" -H "Content-Type: application/json" \
  -X POST "${BASE_URL}/api/v1/admin/config/emission-factors" \
  -d "{\"processStep\":\"${STEP_CODE}\",\"code\":\"${FACTOR_CODE}\",\"impactType\":\"ENERGY\",\"value\":2.5,\"numeratorUnit\":\"MJ\",\"denominatorUnit\":\"kg\",\"validFrom\":\"2025-01-01\"}" >/dev/null

curl -sf -u "auditor:threadtrace-demo" -H "Content-Type: application/json" \
  -X POST "${BASE_URL}/api/v1/admin/config/process-rules" \
  -d "{\"processStep\":\"${STEP_CODE}\",\"ruleCode\":\"DEFAULT\",\"allowedLossRatio\":0.10,\"enforcementMode\":\"FLAG\",\"allocationMethod\":\"MASS\",\"validFrom\":\"2025-01-01T00:00:00Z\"}" >/dev/null

echo "=== QA5.2: Execute transformation using the newly configured step and verify rolled-up footprint ==="
SRC_ID="$(uuidgen | tr '[:upper:]' '[:lower:]')"
OUT_ID="$(uuidgen | tr '[:upper:]' '[:lower:]')"

curl -sf -u "brand_a:threadtrace-demo" -H "X-Brand-Id: ${BRAND_ID}" -H "Content-Type: application/json" \
  -X POST "${BASE_URL}/api/v1/lots/events" -d "{
  \"brandId\":\"${BRAND_ID}\",\"eventTypeCode\":\"RECEIVE\",\"processStepCode\":\"RECEIVE\",
  \"occurredAt\":\"2026-12-01T08:00:00Z\",\"facilityId\":\"${MILL_FACILITY}\",
  \"newLots\":[{\"id\":\"${SRC_ID}\",\"lotCode\":\"QA5-SRC-${SUFFIX}\",\"lotKindCode\":\"FABRIC\",\"ownerPartyId\":\"${MILL_PARTY}\",\"facilityId\":\"${MILL_FACILITY}\",\"quantity\":10,\"unitCode\":\"kg\",\"massKg\":10}],
  \"links\":[{\"lotId\":\"${SRC_ID}\",\"role\":\"OUTPUT\",\"quantity\":10,\"unitCode\":\"kg\",\"massKg\":10}],
  \"edges\":[]
}" >/dev/null

curl -sf -u "brand_a:threadtrace-demo" -H "X-Brand-Id: ${BRAND_ID}" -H "Content-Type: application/json" \
  -X POST "${BASE_URL}/api/v1/lots/events" -d "{
  \"brandId\":\"${BRAND_ID}\",\"eventTypeCode\":\"FINISH\",\"processStepCode\":\"${STEP_CODE}\",
  \"occurredAt\":\"2026-12-01T10:00:00Z\",\"facilityId\":\"${MILL_FACILITY}\",
  \"newLots\":[{\"id\":\"${OUT_ID}\",\"lotCode\":\"QA5-OUT-${SUFFIX}\",\"lotKindCode\":\"GARMENT\",\"ownerPartyId\":\"${MILL_PARTY}\",\"facilityId\":\"${MILL_FACILITY}\",\"quantity\":10,\"unitCode\":\"pieces\",\"massKg\":10,\"pieceCount\":10}],
  \"links\":[{\"lotId\":\"${SRC_ID}\",\"role\":\"INPUT\",\"quantity\":10,\"unitCode\":\"kg\",\"massKg\":10},{\"lotId\":\"${OUT_ID}\",\"role\":\"OUTPUT\",\"quantity\":10,\"unitCode\":\"pieces\",\"massKg\":10,\"pieceCount\":10}],
  \"edges\":[{\"parentLotId\":\"${SRC_ID}\",\"childLotId\":\"${OUT_ID}\",\"transferredQuantity\":10,\"unitCode\":\"kg\",\"transferredMassKg\":10,\"transferredPieceCount\":10,\"allocationRatio\":1}]
}" >/dev/null

FOOTPRINT="$(curl -sf -u "brand_a:threadtrace-demo" -H "X-Brand-Id: ${BRAND_ID}" "${BASE_URL}/api/v1/lots/${OUT_ID}/footprint")"
echo "Footprint response: ${FOOTPRINT}"
echo "${FOOTPRINT}" | grep -Fq "25.0" || { echo "Expected 25.0 MJ ENERGY impact from dynamic factor"; exit 1; }
echo "PASS: Dynamic catalog types, process step, and emission factor applied with zero code edits."
echo "NOTE: PassportSectionContributor extensibility is verified in PassportBuilderTest & PhaseFourIntegrationTest (QA5_EXTENSION)."
