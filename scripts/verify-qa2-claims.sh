#!/usr/bin/env bash
set -euo pipefail

BASE_URL="${BASE_URL:-http://localhost:8080}"
BRAND_ID="11111111-1111-1111-1111-111111111111"
MILL_PARTY="31111111-1111-1111-1111-111111111111"
MILL_FACILITY="41111111-1111-1111-1111-111111111111"
SUFFIX="$(date +%s)"

api_post_brand() {
  curl -sS -u "brand_a:threadtrace-demo" -H "X-Brand-Id: ${BRAND_ID}" -H "Content-Type: application/json" "$@"
}

echo "=== QA2.1: Cutting loss > 12% is blocked (HTTP 422) ==="
SRC_LOT="$(uuidgen | tr '[:upper:]' '[:lower:]')"
OUT_LOT_LOSS="$(uuidgen | tr '[:upper:]' '[:lower:]')"
api_post_brand -X POST "${BASE_URL}/api/v1/lots/events" -d "{
  \"brandId\":\"${BRAND_ID}\",\"eventTypeCode\":\"RECEIVE\",\"processStepCode\":\"RECEIVE\",
  \"occurredAt\":\"2026-12-01T08:00:00Z\",\"facilityId\":\"${MILL_FACILITY}\",
  \"newLots\":[{\"id\":\"${SRC_LOT}\",\"lotCode\":\"QA2-SRC-${SUFFIX}\",\"lotKindCode\":\"FABRIC\",\"ownerPartyId\":\"${MILL_PARTY}\",\"facilityId\":\"${MILL_FACILITY}\",\"quantity\":10,\"unitCode\":\"kg\",\"massKg\":10}],
  \"links\":[{\"lotId\":\"${SRC_LOT}\",\"role\":\"OUTPUT\",\"quantity\":10,\"unitCode\":\"kg\",\"massKg\":10}],
  \"edges\":[]
}" >/dev/null

LOSS_STATUS="$(curl -s -o /dev/null -w '%{http_code}' -u "brand_a:threadtrace-demo" -H "X-Brand-Id: ${BRAND_ID}" -H "Content-Type: application/json" \
  -X POST "${BASE_URL}/api/v1/lots/events" -d "{
  \"brandId\":\"${BRAND_ID}\",\"eventTypeCode\":\"CUT\",\"processStepCode\":\"CUT\",
  \"occurredAt\":\"2026-12-01T09:00:00Z\",\"facilityId\":\"${MILL_FACILITY}\",
  \"newLots\":[{\"id\":\"${OUT_LOT_LOSS}\",\"lotCode\":\"QA2-LOSS-${SUFFIX}\",\"lotKindCode\":\"CUT_BUNDLE\",\"ownerPartyId\":\"${MILL_PARTY}\",\"facilityId\":\"${MILL_FACILITY}\",\"quantity\":10,\"unitCode\":\"pieces\",\"massKg\":7,\"pieceCount\":10}],
  \"links\":[{\"lotId\":\"${SRC_LOT}\",\"role\":\"INPUT\",\"quantity\":10,\"unitCode\":\"kg\",\"massKg\":10},{\"lotId\":\"${OUT_LOT_LOSS}\",\"role\":\"OUTPUT\",\"quantity\":10,\"unitCode\":\"pieces\",\"massKg\":7,\"pieceCount\":10}],
  \"edges\":[{\"parentLotId\":\"${SRC_LOT}\",\"childLotId\":\"${OUT_LOT_LOSS}\",\"transferredQuantity\":7,\"unitCode\":\"kg\",\"transferredMassKg\":7,\"transferredPieceCount\":10,\"allocationRatio\":1}]
}")"
[[ "${LOSS_STATUS}" == "422" ]] || { echo "Expected 422 for >12% cutting loss, got ${LOSS_STATUS}"; exit 1; }
echo "PASS: >12% cutting loss blocked with HTTP ${LOSS_STATUS}"

echo "=== QA2.2: Expired certificate claim is never published ==="
EXP_LOT="$(uuidgen | tr '[:upper:]' '[:lower:]')"
api_post_brand -X POST "${BASE_URL}/api/v1/lots/events" -d "{
  \"brandId\":\"${BRAND_ID}\",\"eventTypeCode\":\"RECEIVE\",\"processStepCode\":\"RECEIVE\",
  \"occurredAt\":\"2026-12-01T08:00:00Z\",\"facilityId\":\"${MILL_FACILITY}\",
  \"newLots\":[{\"id\":\"${EXP_LOT}\",\"lotCode\":\"QA2-EXP-${SUFFIX}\",\"lotKindCode\":\"GARMENT\",\"ownerPartyId\":\"${MILL_PARTY}\",\"facilityId\":\"${MILL_FACILITY}\",\"quantity\":10,\"unitCode\":\"pieces\",\"massKg\":10,\"pieceCount\":10}],
  \"links\":[{\"lotId\":\"${EXP_LOT}\",\"role\":\"OUTPUT\",\"quantity\":10,\"unitCode\":\"pieces\",\"massKg\":10,\"pieceCount\":10}],
  \"edges\":[]
}" >/dev/null

CERT_TMP="$(mktemp)"
echo "demo-cert-pdf" > "${CERT_TMP}"
curl -sS -u "brand_a:threadtrace-demo" -H "X-Brand-Id: ${BRAND_ID}" \
  -F "certificate={\"brandId\":\"${BRAND_ID}\",\"type\":\"GRS\",\"issuer\":\"Verifier\",\"number\":\"QA2-EXP-${SUFFIX}\",\"validFrom\":\"2025-01-01\",\"validTo\":\"2025-12-31\",\"lotId\":\"${EXP_LOT}\",\"claims\":[{\"claimType\":\"RECYCLED_CONTENT\",\"quantity\":8,\"unitCode\":\"kg\"}]};type=application/json" \
  -F "document=@${CERT_TMP};type=application/pdf" \
  "${BASE_URL}/api/v1/evidence/certificates" >/dev/null
rm -f "${CERT_TMP}"

EXP_PASS="PP-QA2-EXP-${SUFFIX}"
api_post_brand -X POST "${BASE_URL}/api/v1/passports" -d "{
  \"brandId\":\"${BRAND_ID}\",\"passportCode\":\"${EXP_PASS}\",\"styleCode\":\"QA2-EXP\",\"shipmentId\":\"${EXP_LOT}\"
}" >/dev/null
EXP_JSON="$(curl -sS "${BASE_URL}/p/${EXP_PASS}.json")"
if echo "${EXP_JSON}" | grep -q "RECYCLED_CONTENT"; then
  echo "FAIL: Expired certificate claim leaked into ${EXP_PASS}.json" >&2
  exit 1
fi
echo "PASS: Expired certificate claim excluded from ${EXP_PASS}.json"

echo "=== QA2.3 & QA2.4: Overclaimed & Orphan lots flagged and excluded from passports ==="
ORPHAN_PARENT="$(uuidgen | tr '[:upper:]' '[:lower:]')"
ORPHAN_OUT="$(uuidgen | tr '[:upper:]' '[:lower:]')"
api_post_brand -X POST "${BASE_URL}/api/v1/lots/events" -d "{
  \"brandId\":\"${BRAND_ID}\",\"eventTypeCode\":\"SEW\",\"processStepCode\":\"SEW\",
  \"occurredAt\":\"2026-12-01T10:00:00Z\",\"facilityId\":\"${MILL_FACILITY}\",
  \"newLots\":[{\"id\":\"${ORPHAN_OUT}\",\"lotCode\":\"QA2-ORPHAN-${SUFFIX}\",\"lotKindCode\":\"GARMENT\",\"ownerPartyId\":\"${MILL_PARTY}\",\"facilityId\":\"${MILL_FACILITY}\",\"quantity\":10,\"unitCode\":\"pieces\",\"massKg\":10,\"pieceCount\":10}],
  \"links\":[{\"lotId\":\"${ORPHAN_OUT}\",\"role\":\"OUTPUT\",\"quantity\":10,\"unitCode\":\"pieces\",\"massKg\":10,\"pieceCount\":10}],
  \"edges\":[],
  \"payload\":{\"claimType\":\"RECYCLED_CONTENT\",\"claimedPercent\":80}
}" >/dev/null

FINDINGS="$(curl -sS -u "auditor:threadtrace-demo" "${BASE_URL}/api/v1/findings?size=50")"
echo "${FINDINGS}" | grep -q "ORPHAN_LOT" || { echo "Expected ORPHAN_LOT finding"; exit 1; }
echo "${FINDINGS}" | grep -q "OVERCLAIMED_CONTENT" || { echo "Expected OVERCLAIMED_CONTENT finding"; exit 1; }

ORPHAN_PASS="PP-QA2-ORPHAN-${SUFFIX}"
api_post_brand -X POST "${BASE_URL}/api/v1/passports" -d "{
  \"brandId\":\"${BRAND_ID}\",\"passportCode\":\"${ORPHAN_PASS}\",\"styleCode\":\"QA2-ORPH\",\"shipmentId\":\"${ORPHAN_OUT}\"
}" >/dev/null
ORPHAN_JSON="$(curl -sS "${BASE_URL}/p/${ORPHAN_PASS}.json")"
if echo "${ORPHAN_JSON}" | grep -q "RECYCLED_CONTENT"; then
  echo "FAIL: Unsupported claim leaked into ${ORPHAN_PASS}.json" >&2
  exit 1
fi
echo "PASS: ORPHAN_LOT and OVERCLAIMED_CONTENT detected and excluded from ${ORPHAN_PASS}.json"
