#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

echo "=== Seeding 200,000 lots and 2,000,000 events ==="
docker compose exec -T postgres psql -U threadtrace -d threadtrace -v ON_ERROR_STOP=1 < "${SCRIPT_DIR}/generate-scale-data.sql"

"${SCRIPT_DIR}/benchmark-qa1.sh"

echo "=== Container Memory Proof (docker stats --no-stream) ==="
docker stats --no-stream --format "table {{.Name}}\t{{.CPUPerc}}\t{{.MemUsage}}\t{{.MemPerc}}"
