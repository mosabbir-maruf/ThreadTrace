<div align="center">

<img src="src/main/resources/static/favicon.svg" width="64" height="64" alt="ThreadTrace logo" />

# ThreadTrace

**Garment Supply-Chain DAG Traceability &amp; Digital Product Passports.**

[![by Mosabbir Maruf](https://img.shields.io/badge/by-Mosabbir%20Maruf-4A4A4A?style=flat)](https://github.com/mosabbir-maruf)
[![language Java 21](https://img.shields.io/badge/language-Java%2021-ED8B00?style=flat&logo=openjdk&logoColor=white)](https://www.java.com/)
[![framework Spring Boot 4.0.10](https://img.shields.io/badge/framework-Spring%20Boot%204.0.10-6DB33F?style=flat&logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![batch Spring Batch 6.0.6](https://img.shields.io/badge/batch-Spring%20Batch%206.0.6-6DB33F?style=flat&logo=spring&logoColor=white)](https://spring.io/projects/spring-batch)
[![ui Thymeleaf](https://img.shields.io/badge/ui-Thymeleaf-005F0F?style=flat&logo=thymeleaf&logoColor=white)](https://www.thymeleaf.org/)
<br />
[![db PostgreSQL 17](https://img.shields.io/badge/db-PostgreSQL%2017-4169E1?style=flat&logo=postgresql&logoColor=white)](https://www.postgresql.org/)
[![cache Redis 7.4](https://img.shields.io/badge/cache-Redis%207.4-DC382D?style=flat&logo=redis&logoColor=white)](https://redis.io/)
[![runtime Docker Compose](https://img.shields.io/badge/runtime-Docker%20Compose-2496ED?style=flat&logo=docker&logoColor=white)](https://docs.docker.com/compose/)
[![test Testcontainers](https://img.shields.io/badge/test-Testcontainers%20%2B%20ArchUnit-2B6CB0?style=flat)](https://testcontainers.com/)
[![load Grafana k6](https://img.shields.io/badge/load-Grafana%20k6-7D64FF?style=flat&logo=k6&logoColor=white)](https://k6.io/)
<br />
[![ci GitHub Actions](https://img.shields.io/badge/ci-GitHub%20Actions-2088FF?style=flat&logo=githubactions&logoColor=white)](https://github.com/features/actions)
[![license MIT](https://img.shields.io/badge/license-MIT-C53030?style=flat)](LICENSE)

</div>

## Overview

ThreadTrace is an apparel supply-chain traceability and Digital Product Passport platform built on PostgreSQL DAG lineage (`app.lot_edges`), immutable SHA-256 event hash chains (`app.lot_event_chain`), proportional mass-balance claim conservation, and Spring Batch 6 factory imports. It publishes versioned consumer passports backed by Redis and Caffeine so public QR pages stay sub-40 KB and 100% available even when PostgreSQL is offline, while isolating confidential supplier commercial data at compile and test time via unrelated audience DTOs and 14 ArchUnit fitness rules.

## Architecture

```mermaid
flowchart LR
    Consumer["Consumer / QR Scan"] -->|"/p/** (permitAll, stateless)"| WebPublic["PublicPassportController"]
    Operator["Brand / Factory / Auditor"] -->|"/brand, /factory, /auditor (Session)"| WebPortal["Operational Portals"]
    ApiClient["API Client / k6"] -->|"/api/v1/** (HTTP Basic)"| WebApi["REST Controllers"]

    subgraph Stack["Docker Compose Default Stack (3 Containers) + Optional Profile"]
        direction TB
        subgraph App["app (Spring Boot 4.0.10, mem_limit: 1g)"]
            WebPublic --> CacheProxy["CachingPassportProxy (Caffeine L1 + Clock Filter)"]
            WebPortal --> AppCore["Application Services + PassportBuilder + Spring Batch 6"]
            WebApi --> AppCore
            AppCore --> Domain["Domain Core (Lineage, Mass-Balance, Hash Chain)"]
        end
        CacheProxy <-->|"L2 Write-Through & MULTI/EXEC"| Redis[("redis 7.4 (mem_limit: 256m)")]
        AppCore <-->|"JDBC + Flyway V001..V040"| Postgres[("postgres 17 (mem_limit: 1g)")]
        AppCore -.->|"Optional profile: minio"| Minio[("minio S3 (mem_limit: 256m)")]
    end
```

### Package Boundaries & Architectural Guardrails (`com.threadtrace`)
- `domain` — Framework-independent domain primitives, conservation rules, allocation logic, and policy contracts.
- `application` — Use cases, ports, `PassportBuilder` / `PassportSectionContributor`, and event-driven refresh listeners.
- `adapters` — PostgreSQL JDBC repositories & Flyway migrations, Redis + Caffeine cache store, Local/MinIO document storage, 3-chain security, and CSV/XLSX import adapters.
- `web` — Unrelated public, brand, factory, and auditor DTOs & controllers, plus operational Thymeleaf views.
- `batch` — Spring Batch 6 chunk-oriented bulk import jobs (`JobOperator` / `ChunkOrientedStepBuilder`).
- **14 ArchUnit rules** (`ArchitectureTest`) enforce compile/test boundaries: public web packages cannot touch `@Confidential` types, entities, repositories, brand/auditor/factory web packages, or `@Transactional`.

### Design Patterns Mapped to Requirements

| Pattern | Implementation | Satisfies | Reference |
|---|---|---|---|
| **Builder + SPI Extension** | `PassportBuilder`, `PassportSectionContributor`, `StrictPassportValidationPolicy` | FR7, QA2, QA5 | [`docs/patterns.md`](docs/patterns.md) |
| **Protection Proxy + Unrelated DTOs** | `AudienceProtectionProxy`, separate `PublicPassportDto` / `BrandPassportDto` / `AuditorPassportDto` | FR8, QA3 | [`ADR-004`](docs/adr/ADR-004-audience-isolation-and-brand-scoping.md) |
| **Multi-Tier Cache Proxy** | `CachingPassportProxy` (Caffeine L1 + Redis L2 `MULTI/EXEC`) + read-time `Clock` expiry filter | FR5, QA4 | [`ADR-002`](docs/adr/ADR-002-db-down-public-passport-caching.md) |
| **Adapter + Batch Chunk Pipeline** | `ImportSourceAdapter` (`CuttingCsvAdapter`, `PackingListExcelAdapter`) -> `UnifiedImportRow` | FR9 | [`docs/patterns.md`](docs/patterns.md) |
| **Strategy / Rule Engine** | `TransformationRuleService` backed by `app.config_*` DB catalogs | FR3, QA2, QA5 | [`ADR-003`](docs/adr/ADR-003-configuration-driven-domain-catalogs.md) |
| **Immutable Hash-Chained Ledger** | `app.lot_event_chain` append-only SHA-256 canonical chaining + DB immutability triggers | FR2, QA2 | [`docs/architecture.md`](docs/architecture.md) |
| **Domain Event Observer** | `CertificateExpiredEvent` -> `PassportRefreshListener` (versioned immutable `v+1` rebuild) | FR5, FR7 | [`docs/patterns.md`](docs/patterns.md) |

---

## Quality Attributes & Benchmark Scorecard

All measurements below are verbatim results captured from [`docs/evidence-report.md`](docs/evidence-report.md) against the 3-container Docker Compose stack.

| Quality Attribute | Requirement / SLA | Measured Result | Verification |
|---|---|---|---|
| **QA1 — Scale & Trace Latency** | 6-level backward + forward trace across 200k lots / 2M events (`p95 < 2000 ms`) | **`34.02 ms` p95** (`24.06 ms` avg, `409.72 req/s`, `800/800` checks; SQL `5.369 ms` backward / `4.026 ms` forward vs `101.656 ms` forced seq scan = `18.9x` faster) across `200,020` lots & `2,000,019` events | [`verify-qa1-scale.sh`](scripts/verify-qa1-scale.sh) |
| **QA2 — Integrity & Claim Safety** | Block excessive cutting loss; never publish expired, overclaimed, or orphan claims | `>12%` cutting loss blocked (`HTTP 422`); expired cert claims omitted; `ORPHAN_LOT` & `OVERCLAIMED_CONTENT` flagged & excluded | [`verify-qa2-claims.sh`](scripts/verify-qa2-claims.sh) |
| **QA3 — Audience Isolation** | Zero confidential data on public routes; cross-brand `404`; brand-to-admin `403` | **0 sentinel leaks** across 5 public endpoints; **`150/150`** cross-brand & RBAC denials (`100%`, `21.47 ms` p95); 14/14 ArchUnit rules passing | [`verify-qa3-confidentiality.sh`](scripts/verify-qa3-confidentiality.sh) |
| **QA4 — DB-Down Availability & Weight** | Public passport `< 40 KB` HTML+CSS, 0 external CDNs, `200`/`304` while DB down | **`29,262 bytes`** (`13,869` HTML + `15,393` CSS, `71.4%` of limit, `0` external URLs); **`110.33 ms` p95** (`25.12 ms` avg, `386.59 req/s`, `500/500` checks) with `postgres` stopped; uncached miss `503` | [`verify-qa4-db-down.sh`](scripts/verify-qa4-db-down.sh) |
| **QA5 — Config & Schema Extensibility** | Add claim/cert types, process steps, emission factors & passport fields with zero core edits | Dynamic `QA5_LASER_*` + `2.5 MJ/kg` factor rolled up `{"totals":{"ENERGY":25.000000000},"perPiece":{"ENERGY":2.500000000}}`; `PassportSectionContributor` tested | [`verify-qa5-adaptability.sh`](scripts/verify-qa5-adaptability.sh) |
| **Stack Memory Footprint** | Stay well inside 8 GB host RAM budget | **`546.6 MiB` total** (`app` `303.8 MiB`, `postgres` `233.1 MiB`, `redis` `9.688 MiB`) | [`evidence-report.md`](docs/evidence-report.md) |
| **Automated Test Suite** | Unit + ArchUnit + Testcontainers (PostgreSQL 17, Redis 7.4) | **`57/57` passed** (`0` failed, `0` errors, `0` skipped) | [`pom.xml`](pom.xml) |

---

## Quick Start (One Command)

**Prerequisite:** Docker Engine and Docker Compose v2 only (no local JDK, Maven, or database installation required).

Optional configuration overrides live in [`.env.example`](.env.example); the stack runs out of the box with built-in defaults (`cp .env.example .env` only if overriding ports or MinIO settings).

1. **Start the 3-container stack (`app`, `postgres`, `redis`) with demo seed data:**
   ```bash
   docker compose up -d --build
   ```

2. **Wait for application readiness:**
   ```bash
   curl -sS http://localhost:8080/actuator/health/readiness
   ```
   Expected response: `{"status":"UP"}` (all Flyway migrations `V001`–`V040`, demo DAG, and `PP-DEMO-001` Redis warm-up complete automatically).

3. **Open the live Digital Product Passport:**
   - Public Consumer Passport: http://localhost:8080/p/PP-DEMO-001

4. **Stop and clean up containers and volumes:**
   ```bash
   docker compose down -v
   ```

---

## Live Demo Accounts & Endpoints

All seeded accounts use the password **`threadtrace-demo`**.

| User | Role / Scope | Primary Responsibilities |
|---|---|---|
| `brand_a` | Brand User (`BRAND_A`: `11111111-1111-1111-1111-111111111111`) | Explore Brand A lineage DAG, publish passports, view Brand A lots/claims (`404` on Brand B) |
| `brand_b` | Brand User (`BRAND_B`: `22222222-2222-2222-2222-222222222222`) | Tenant-isolated Brand B scope for cross-brand isolation checks |
| `factory_a` | Factory Operator (`BRAND_A`) | Upload bulk cutting CSV & packing-list XLSX imports, inspect row rejections |
| `auditor` | Auditor / Admin | Inspect full hash-chain integrity, findings, confidential supplier pricing/addresses, expiry & dynamic catalogs |

| Surface | URL | Auth / Account |
|---|---|---|
| Control Plane Hub | http://localhost:8080/ | Anonymous (DB-down resilient) |
| QA Evidence & Telemetry UI | http://localhost:8080/evidence | Anonymous (DB-down resilient) |
| Architecture & ADR Docs UI | http://localhost:8080/docs | Anonymous (DB-down resilient) |
| Public Passport HTML | http://localhost:8080/p/PP-DEMO-001 (immutable version: `?v=1`) | Anonymous (DB-down resilient) |
| Public Passport JSON | http://localhost:8080/p/PP-DEMO-001.json | Anonymous (ETag + `Cache-Control`) |
| Public Passport QR Code SVG | http://localhost:8080/p/PP-DEMO-001/qr.svg | Anonymous |
| Public Integrity Summary | http://localhost:8080/p/PP-DEMO-001/integrity | Anonymous |
| Operational Portal Login | http://localhost:8080/login | Session form login + CSRF |
| Brand Trace Explorer | http://localhost:8080/brand/trace (and `/brand/lots`) | `brand_a` / `threadtrace-demo` |
| Auditor Integrity & Findings | http://localhost:8080/auditor/integrity & http://localhost:8080/auditor/findings | `auditor` / `threadtrace-demo` |
| Auditor Evidence & Expiry | http://localhost:8080/auditor/evidence | `auditor` / `threadtrace-demo` |
| Factory Bulk CSV/XLSX Import | http://localhost:8080/factory/imports | `factory_a` / `threadtrace-demo` |
| Swagger UI & OpenAPI Spec | http://localhost:8080/swagger-ui.html & http://localhost:8080/v3/api-docs | OpenAPI 3 docs (`apiSecurity` Basic auth for endpoints) |
| Actuator Health / Metrics / Prometheus | http://localhost:8080/actuator/health, http://localhost:8080/actuator/metrics, http://localhost:8080/actuator/prometheus | Public probes & scrape endpoint |

---

## Interface Preview

| Control Plane & Public Passport UI | Interactive REST API (`Swagger UI`) |
|---|---|
| ![ThreadTrace UI](public/ThreadTrace-UI.webp) | ![ThreadTrace Swagger UI](public/ThreadTrace-SwaggerUI.webp) |

---

## Running Tests, QA Benchmarks & Optional Profiles

### 1. Automated Unit, Architecture & Testcontainers Suite
CI runs `mvn -B -ntp test` via [`.github/workflows/ci.yml`](.github/workflows/ci.yml). With Docker only (no local JDK/Maven), run the full 57-test suite using the Eclipse Temurin Maven image:
```bash
docker run --rm \
  -v /var/run/docker.sock:/var/run/docker.sock \
  -v "$(pwd)":/workspace -w /workspace \
  -e TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal \
  maven:3.9.11-eclipse-temurin-21 mvn -B -ntp test
```

### 2. Runnable QA1–QA5 Verification Scripts (Against Running Compose Stack)
Start the stack first (`docker compose up -d --build`), then run any QA suite:
```bash
./scripts/verify-qa1-scale.sh            # Seeds 200k lots / 2M events + EXPLAIN + k6 (<2s SLA)
./scripts/benchmark-qa1.sh               # Re-runs SQL plans & k6 benchmark without re-seeding
./scripts/verify-qa2-claims.sh           # Cutting loss block (422), expired certs, orphan/overclaim checks
./scripts/verify-qa3-confidentiality.sh  # 0 public sentinels, auditor fields, k6 404/403 denial check
./scripts/verify-qa4-db-down.sh          # <40 KB payload check, stops Postgres -> 200/304/503 + k6, restarts DB
./scripts/verify-qa5-adaptability.sh     # Registers new catalog step/factor/claim via API (0 code edits)
```

### 3. Manual DB-Down Public Passport Demo
```bash
curl -i http://localhost:8080/p/PP-DEMO-001.json       # 1. Warm cache & inspect ETag
docker compose stop postgres                           # 2. Take PostgreSQL offline
curl -i http://localhost:8080/p/PP-DEMO-001            # 3. Still HTTP 200 (< 40 KB)
curl -i http://localhost:8080/p/MISSING-CACHE.json     # 4. Uncached lookup returns HTTP 503
docker compose start postgres                          # 5. Restore PostgreSQL
```

### 4. Bulk CSV & Excel Import Demo Files
Ready-to-upload factory sample files live in [`samples/imports/`](samples/imports/README.md):
1. Sign in at http://localhost:8080/login as **`factory_a`** / **`threadtrace-demo`** and open http://localhost:8080/factory/imports.
2. Upload [`samples/imports/cutting-report-demo.csv`](samples/imports/cutting-report-demo.csv) as **`CUTTING_CSV`** (`PARTIAL`: `2` accepted bundles, `3` rejected rows including `>12%` cutting loss, cross-brand denial & formula-injection escaping).
3. Upload [`samples/imports/packing-list-demo.xlsx`](samples/imports/packing-list-demo.xlsx) as **`PACKING_XLSX`** (`PARTIAL`: `2` accepted `PACK`/`SHIP` lots + `SHP-BULK-DEMO-01`, `1` rejected row).

### 5. Optional MinIO S3 Document Storage Profile
By default, evidence documents and import files use the local volume adapter. To enable the optional `minio` container (`minio/minio`, ports `9000`/`9001`):
```bash
SPRING_PROFILES_ACTIVE=docker,demo,minio docker compose --profile minio up -d --build
```
Clean up all containers and volumes (including MinIO):
```bash
docker compose --profile minio down -v
```

---

## Documentation & Assessment Map (C1–C11)

| Deliverable / Focus | Repository Artifact | Contents |
|---|---|---|
| **C5 — Architecture Diagrams** | [`docs/architecture.md`](docs/architecture.md) | C4 Context, Container & Component Mermaid diagrams + 14 ArchUnit rules |
| **C6 — Architecture Decision Records** | [`docs/adr/ADR-001`](docs/adr/ADR-001-postgresql-dag-lineage.md), [`ADR-002`](docs/adr/ADR-002-db-down-public-passport-caching.md), [`ADR-003`](docs/adr/ADR-003-configuration-driven-domain-catalogs.md), [`ADR-004`](docs/adr/ADR-004-audience-isolation-and-brand-scoping.md) | PostgreSQL DAG CTE vs closure, Redis/Caffeine DB-down cache, Config/SPI catalogs, Audience isolation |
| **C7 — Mini-ATAM Analysis** | [`docs/architecture.md`](docs/architecture.md#5-mini-atam-utility-tree--trade-off-analysis) | Sensitivity points, architectural tradeoffs & risk mitigations |
| **C8 — Design Patterns & Class Diagrams** | [`docs/patterns.md`](docs/patterns.md) | Pattern Justification Table & UML Mermaid class diagrams |
| **C9 — Quality Evidence Report** | [`docs/evidence-report.md`](docs/evidence-report.md) | Captured Maven, SQL `EXPLAIN`, `k6`, `curl`, `docker stats` & Actuator telemetry |
| **C10 — Checkpoint Change Log** | [`docs/checkpoint-change-log.md`](docs/checkpoint-change-log.md) | Mid-checkpoint extension impact template & QA5 verification checklist |
| **C11 — AI Usage Log** | [`docs/ai-usage-log.md`](docs/ai-usage-log.md) | Material AI-assisted design decisions, human checkpoints & resolved bugs |
| **Bulk Import Samples** | [`samples/imports/`](samples/imports/README.md) | Ready-to-upload CSV cutting report & XLSX packing list for `/factory/imports` |
| **Scale & k6 Harnesses** | [`scripts/`](scripts) & [`k6/`](k6) | PostgreSQL scale generator (`generate-scale-data.sql`), QA1–QA5 bash runners & k6 scripts |
| **CI Pipeline** | [`.github/workflows/ci.yml`](.github/workflows/ci.yml) | Maven test suite, Compose validation, script syntax & Docker build checks |

---

## Out of Scope

ThreadTrace intentionally omits blockchain/distributed-ledger consensus and external CDN assets on public passports. The default runtime is strictly bounded to the 3-container Compose stack (`app`, `postgres`, `redis`, plus the optional `minio` storage profile) with no second application worker or reverse proxy.

---

## License

Released under the [MIT License](LICENSE).

<div align="center">

<br />

<sub><a href="https://github.com/mosabbir-maruf">Mosabbir Maruf</a> · <a href="https://github.com/mosabbir-maruf/ThreadTrace">ThreadTrace</a> · <a href="LICENSE">MIT License</a></sub>

</div>
