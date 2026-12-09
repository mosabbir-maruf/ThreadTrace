<div align="center">

<img src="../src/main/resources/static/favicon.svg" width="64" height="64" alt="ThreadTrace logo" />

# ThreadTrace Evidence Report

**Measured QA1–QA5 Benchmarks, Query Plans, DB-Down Load Results & Footprint Proof.**

[![doc Evidence](https://img.shields.io/badge/doc-Evidence%20Report-1A365D?style=flat)](evidence-report.md)
[![home README](https://img.shields.io/badge/back-README-4A4A4A?style=flat)](../README.md)
[![tests 57 Passed](https://img.shields.io/badge/tests-57%2F57%20Passed-0E5A36?style=flat)](../pom.xml)
[![load Grafana k6](https://img.shields.io/badge/load-Grafana%20k6-7D64FF?style=flat&logo=k6&logoColor=white)](../k6/trace-six-levels.js)

</div>

## Overview

This report captures raw measured verification outputs across all quality attributes (`QA1`–`QA5`), container memory utilization (`docker stats --no-stream`), Spring Boot Actuator / Prometheus telemetry, structured Brave `traceId` logging, and real engineering defects caught and resolved during live runs. All measurements were executed inside Docker (`maven:3.9.11-eclipse-temurin-21`, Testcontainers PostgreSQL 17 / Redis 7.4, and Docker Compose with `grafana/k6:0.55.0`).

---

## 1. Automated Test Suite Summary

Command: `mvn -B -ntp test` (executed in Docker against Testcontainers PostgreSQL 17 and Redis 7.4):

- **Total tests:** **57 passed**, **0 failed**, **0 errors**, **0 skipped**.
- **Suites included:**
  - `ArchitectureTest` (14 ArchUnit rules — domain purity, layer direction, cycle-free slices, public DTO/controller isolation)
  - `InfrastructureSmokeTest` (1)
  - `PhaseTwoIntegrationTest` (6)
  - `PhaseThreeIntegrationTest` (6 — including proportional claim scaling under cutting loss)
  - `PhaseFourIntegrationTest` (5 — including real `POSTGRES.stop()` survival, `< 40 KB` page weight, sentinel isolation, chronological journey & HTML formatting, QA5 extension)
  - `PhaseFiveIntegrationTest` (3 — Spring Batch 6 CSV/XLSX imports, formula-safe rejection CSV, portal RBAC/CSRF/SVG DAG)
  - Unit tests (`22` across domain State/Strategy/Composite/Visitor, `CanonicalJsonTest`, `PassportBuilderTest`, `CachingPassportProxyTest`, `PublicPassportControllerTest`, `CuttingCsvAdapterTest`, `PackingListExcelAdapterTest`, `CsvRejectionReportFormatterTest`, `LocalDocumentStorageAdapterTest`, `MinioDocumentStorageAdapterTest`)

---

## 2. QA1: 200k-Lot / 2M-Event Scale & Traceability Performance

Executed via `./scripts/verify-qa1-scale.sh` (`scripts/generate-scale-data.sql` + `scripts/benchmark-qa1.sh` + `k6/trace-six-levels.js`).

### Dataset Counts (`psql`)

```text
  lots  | events  | edges  | chain_entries 
--------+---------+--------+---------------
 200020 | 2000019 | 200011 |       2000030
(1 row)
```

### PostgreSQL Query Plan Comparison (`EXPLAIN (ANALYZE, BUFFERS)`)

| Experiment | Plan Strategy | Buffers Touched | SQL Execution Time |
|---|---|---|---|
| **Baseline Comparison** (Backward 6 levels with `enable_indexscan=off, enable_bitmapscan=off`) | `Parallel Seq Scan` + `Seq Scan` + `Hash Join` | `shared hit=20702` | **101.656 ms** |
| **Tuned Production Plan** (Backward 6 levels) | `Index Scan using ix_lot_edges_child` + `Nested Loop` | `shared hit=15 read=13` | **5.369 ms** (**18.9x faster**) |
| **Tuned Production Plan** (Forward 6 levels) | `Index Scan using ix_lot_edges_parent` + `Nested Loop` | `shared hit=30 read=14` | **4.026 ms** |

### End-to-End `k6` API Benchmark (`10 VUs`, `200` iterations = `400` 6-level backward/forward HTTP requests)

```text
     ✓ backward status 200
     ✓ backward has paths
     ✓ forward status 200
     ✓ forward has paths

     checks.........................: 100.00% 800 out of 800
   ✓ http_req_duration..............: avg=24.06ms min=1.4ms  med=9.81ms  max=596.33ms p(90)=20.7ms  p(95)=34.02ms
   ✓ http_req_failed................: 0.00%   0 out of 400
     http_reqs......................: 400     409.724836/s
```

- **Target:** `p95 < 2000 ms` — **Measured:** **`34.02 ms`** (**PASS**).
- **Finding:** Batch `= ANY(?)` repository queries plus the short-TTL Caffeine user/HMAC credential cache reduced HTTP API trace latency by **12.3x** compared to the initial uncached BCrypt run (`417.91 ms` p95 -> `34.02 ms` p95; throughput `29.99 -> 409.72 req/s`).

---

## 3. QA2: Claim & Mass-Balance Integrity

Executed via `./scripts/verify-qa2-claims.sh` against the live Compose stack:

```text
=== QA2.1: Cutting loss > 12% is blocked (HTTP 422) ===
PASS: >12% cutting loss blocked with HTTP 422
=== QA2.2: Expired certificate claim is never published ===
PASS: Expired certificate claim excluded from PP-QA2-EXP-1796759656.json
=== QA2.3 & QA2.4: Overclaimed & Orphan lots flagged and excluded from passports ===
PASS: ORPHAN_LOT and OVERCLAIMED_CONTENT detected and excluded from PP-QA2-ORPHAN-1796759656.json
```

---

## 4. QA3: Confidentiality & Cross-Brand Isolation

Executed via `./scripts/verify-qa3-confidentiality.sh` + `k6/cross-brand-denial.js`:

- Public surfaces `/p/PP-DEMO-001`, `/p/PP-DEMO-001.json`, `/p/PP-DEMO-001/qr.svg`, `/p/PP-DEMO-001/integrity`, and `/p/NON-EXISTENT-999`: **0 occurrences** of any confidential address, unit price, worker count, or internal supplier ID.
- Auditor API `/api/v1/passports/PP-DEMO-001`: exposes full confidential supplier details (`Rua Industrial 48`, `24.9`).
- `k6/cross-brand-denial.js` (`5 VUs`, `50` iterations, `150` requests): **`100.00%` (`150/150` checks passed)** — `404` on cross-brand lot/passport lookups, `403` on Brand user admin config attempt (`p95 = 21.47 ms`, `492.47 req/s`).

---

## 5. QA4: Public Passport Resilience (Real PostgreSQL Shutdown & < 40 KB Weight)

Executed via `./scripts/verify-qa4-db-down.sh` + `k6/public-passport.js`:

- **Page weight:** HTML `13,869 bytes` + CSS `15,393 bytes` = **`29,262 bytes`** (< `40,960` bytes limit; `0` external `http://`/`https://` URLs).
- **With `threadtrace-postgres-1` explicitly stopped (`docker compose stop postgres`):**
  - `GET /p/PP-DEMO-001` -> **HTTP `200`**
  - `GET /p/PP-DEMO-001.json` -> **HTTP `200`**
  - `GET /p/PP-DEMO-001/qr` & `GET /p/PP-DEMO-001/qr.svg` -> **HTTP `200`**
  - `GET /p/PP-DEMO-001/integrity` -> **HTTP `200`**
  - `GET /p/PP-DEMO-001.json` (`If-None-Match` ETag) -> **HTTP `304 Not Modified`**
  - `GET /p/CACHE-MISS-WHILE-DB-DOWN.json` -> **HTTP `503 Service Unavailable`** (RFC 9457)
- **k6 while PostgreSQL is stopped (`10 VUs`, `100` iterations, `300` requests):**

```text
     checks.........................: 100.00% 500 out of 500
   ✓ http_req_duration..............: avg=25.12ms min=247.29µs med=5.14ms  max=149.91ms p(90)=78.24ms p(95)=110.33ms
   ✓ http_req_failed................: 0.00%   0 out of 300
     http_reqs......................: 300     386.59032/s
```

---

## 6. QA5: Runtime Catalog & Passport Adaptability

Executed via `./scripts/verify-qa5-adaptability.sh`:

- Added dynamic claim type, certificate type, process step (`QA5_LASER_*`), emission factor (`2.5 MJ/kg`), and process rule via `/api/v1/admin/config/*` (0 code edits), recorded a `10 kg` event, and verified footprint output:
  `{"lotId":"20dd6d37-2252-440f-96cd-b8a19a8b84c9","pieceCount":10,"totals":{"ENERGY":25.000000000},"perPiece":{"ENERGY":2.500000000}}`
- `PassportSectionContributor` pluggability verified in `PassportBuilderTest` & `PhaseFourIntegrationTest` (`QA5_EXTENSION`).

---

## 7. Container Memory Footprint & Observability Proof

### Container Memory (`docker stats --no-stream` after 200k-lot / 2M-event load)

```text
NAME                     CPU %     MEM USAGE / LIMIT     MEM %
threadtrace-app-1        0.21%     303.8MiB / 1GiB       29.66%
threadtrace-postgres-1   0.05%     233.1MiB / 1GiB       22.76%
threadtrace-redis-1      0.38%     9.688MiB / 256MiB     3.78%
```

Total live 3-container footprint: **`546.6 MiB`** (within `2.25 GiB` Compose limits and `8 GiB` host budget).

### Actuator Health, Prometheus Metrics & Structured JSON Log with `traceId`

- `/actuator/health`: `{"groups":["liveness","readiness"],"status":"UP"}`
- `/actuator/prometheus` sample:
  ```text
  hikaricp_connections_active{pool="HikariPool-1"} 0.0
  http_server_requests_seconds_count{application="threadtrace",error="none",exception="none",method="GET",outcome="SUCCESS",status="200",uri="/api/v1/evidence/certificates/{id}/document"} 1
  jvm_memory_used_bytes{area="heap",id="Eden Space"} 1.8141704E7
  ```
- Structured JSON log (`logstash` format with Brave `traceId` & `spanId`):
  ```json
  {"@timestamp":"2026-12-08T19:54:01.770234584Z","@version":"1","message":"Audit event action=EVIDENCE_DOCUMENT_DOWNLOAD targetType=CERTIFICATE targetId=2322c85f-b7fe-4c46-82cf-05bdfca8d24e actor=auditor","logger_name":"com.threadtrace.application.audit.AuditService","thread_name":"http-nio-8080-exec-6","level":"INFO","level_value":20000,"traceId":"6b1860598693e0f6114e82f7aa678cec","spanId":"6b98deeb9788854b"}
  ```

### Live Bulk Import Sample Verification (`samples/imports/`)

- Uploaded `samples/imports/cutting-report-demo.csv` (`CUTTING_CSV` via `POST /api/v1/imports` as `factory_a`): returned `status: "PARTIAL"`, `totalRows: 5`, `acceptedRows: 2`, `rejectedRows: 3`; `rejections.csv` flagged `UNKNOWN_OR_UNAUTHORIZED_LOT` (`DEMO-BRANDB-LOT-01`), `EXCESS_PROCESS_LOSS` (`0.2500 > 0.120000`), and formula-escaped `'=cmd|calc` / `'-5.0` with all 3 field errors.
- Uploaded `samples/imports/packing-list-demo.xlsx` (`PACKING_XLSX`): returned `status: "PARTIAL"`, `totalRows: 3`, `acceptedRows: 2`, `rejectedRows: 1` (`DEMO-BULK-CARTON-01`, `DEMO-BULK-SHIP-01`, and `SHP-BULK-DEMO-01` persisted; missing carton/shipment/line/date row logged cleanly).

---

## 8. Engineering Failures Caught & Resolved During Verification

1. **Spring Boot 4 Tracing & Actuator Security Exposure:**
   - *Initial failure:* `curl /actuator/prometheus` returned `HTTP 302 -> /login` (caught by `@Order(3)` fallback instead of stateless chain) and HTTP request logs lacked `traceId`/`spanId` because Spring Boot 4 modularized Brave auto-configuration into `spring-boot-micrometer-tracing-brave`.
   - *Fix:* Added `spring-boot-micrometer-tracing-brave` to `pom.xml` and exposed `/actuator/prometheus`, `/actuator/metrics/**`, `/actuator/info` on `@Order(2)` stateless `apiSecurity` in `SecurityConfiguration.java`, verified with live `traceId`/`spanId` and Prometheus metrics above.
2. **Scale Seeder `event_hash` Byte-Length Constraint:**
   - *Initial failure:* `scripts/generate-scale-data.sql` initially failed on `app.lot_event_chain` check constraint `lot_event_chain_event_hash_check` (`16` bytes from `decode(md5(...), 'hex')` vs required `32` bytes).
   - *Fix:* Switched to PostgreSQL's native `sha256(...::bytea)` function, producing valid 32-byte hashes across all 2,000,030 chain entries.
3. **Thymeleaf Loop/Fragment Precedence & Stale Footprint Version Sum:**
   - *Initial failure:* `PhaseFourIntegrationTest` caught a `TemplateProcessingException` (`item.processStep()` on null) because `th:each` and `th:replace` shared the same `<th:block>`; also `JdbcPassportRepository.footprint()` summed across stale `calculation_version` rows.
   - *Fix:* Nested `<th:block th:replace>` inside `<th:block th:each>` and added a `DISTINCT ON` latest-version subquery.
4. **Malformed XLSX Checked `IOException` & Multi-Brand Test Isolation:**
   - *Initial failure:* `PackingListExcelAdapter` let POI's checked `IOException` escape on non-XLSX bytes instead of emitting a structured `MALFORMED_XLSX` row rejection.
   - *Fix:* Caught `IOException | RuntimeException` in `PackingListExcelAdapter.parse` to emit `MALFORMED_XLSX`.
5. **Stateless HTTP Basic Auth Bottleneck & N+1 Persistence Loops:**
   - *Initial failure:* Initial QA1 k6 API latency measured `417.91 ms` p95 (`29.99 req/s`) due to per-request 3-query auth lookup + full BCrypt re-hashing, plus per-lot repository queries in passport/integrity assembly.
   - *Fix:* Removed unused JPA/Hibernate starter in favor of `spring-boot-starter-jdbc`, consolidated queries with `= ANY(?)` batch SQL and `JdbcTemplate.batchUpdate`, cached parsed/pre-ETagged public projections in `CachingPassportProxy`, and added a 15-second keyed HMAC verification cache (`34.02 ms` p95, `409.72 req/s` — **12.3x faster**).
