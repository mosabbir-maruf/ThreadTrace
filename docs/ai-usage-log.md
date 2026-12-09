<div align="center">

<img src="../src/main/resources/static/favicon.svg" width="64" height="64" alt="ThreadTrace logo" />

# AI Usage Log

**Engineering Review Checkpoints, Architectural Resolutions & Verified Defect Fixes.**

[![doc AI Log](https://img.shields.io/badge/doc-AI%20Usage%20Log-1A365D?style=flat)](ai-usage-log.md)
[![home README](https://img.shields.io/badge/back-README-4A4A4A?style=flat)](../README.md)
[![evidence Evidence Report](https://img.shields.io/badge/see-Evidence%20Report-2B6CB0?style=flat)](evidence-report.md)

</div>

## Overview

This log records material AI-assisted engineering design decisions, human verification checkpoints, and concrete defects caught and resolved across schema design, Spring Batch 6 bulk imports, Thymeleaf passport rendering, observability wiring, and live benchmark runs. Every AI-generated change remained subject to code inspection, ArchUnit boundaries, and full Testcontainers verification.

---

## Pre-Implementation Architecture & Schema Review

| Item | AI-assisted finding | Resolution locked by the team |
|---|---|---|
| Certificate scopes | A nullable `party_id`/`lot_id` XOR cannot be represented by a composite PostgreSQL primary key. | Use a surrogate UUID primary key, XOR check, and two partial unique indexes. |
| Emission factors | PostgreSQL does not allow an expression such as `COALESCE` inside an inline table `UNIQUE` constraint. | Use `UNIQUE NULLS NOT DISTINCT` on PostgreSQL 15+ or a standalone expression index. |
| Cross-unit conservation | Comparing `pieces` or `cartons` directly with kilograms produces invalid loss and claim ratios. | Persist primary quantity plus `mass_kg` and `piece_count`; drive conversion/yield rules from process configuration. |
| Confidentiality | Supplier price was named confidential but absent, and the initial auditor matrix was too restrictive. | Persist confidential price/currency; auditors see full records, brands only their scope, public DTOs contain none. |
| Orphan lots | “Orphan” lacked a testable definition. | Flag every non-receive lot without a parent or whose backward trace does not terminate at a registered source supplier/mill; block verified publication and claims. |

## Immutable Ledger & Hash-Chained Events

- AI assistance was used to draft Flyway SQL migrations, `LotState` transitions, JDBC transaction boundaries, canonical JSON serialization, SHA-256 hash chaining, REST DTOs, and automated integration tests.
- Human review checkpoints: Flyway SQL immutability triggers (`V013`), authorization scope isolation, canonical hash inputs, and full Testcontainers test verification.

## Versioned Passports & Public Caching UI

- **Thymeleaf `th:each` + `th:replace` precedence bug:** `templates/public/passport.html` placed `th:each` and `th:replace` on the same `<th:block>` element for supply-chain journey stages, causing `th:replace` to evaluate before iteration (`item == null` -> `TemplateProcessingException`). Fixed by nesting `<th:block th:replace>` inside an outer `<th:block th:each>`.
- **Footprint aggregation across stale `calculation_version` rows:** `JdbcPassportRepository.footprint()` summed `app.lot_impact_ledger.amount` across all rows for a lot instead of taking only the latest `calculation_version` per `(impact_type_code, provenance_event_id)`. Fixed using a `DISTINCT ON` subquery matching `JdbcPhaseThreeRepository.impacts()`.

## Spring Batch Bulk Imports & Operational Portals

- AI assistance was used to implement Flyway migration `V040`, Spring Batch 6 chunk-oriented bulk CSV/Excel import adapters (`CuttingCsvAdapter`, `PackingListExcelAdapter`), formula-safe CSV rejection reporting, `SecurityConfiguration` three-chain split, and the 4 editorial Thymeleaf portal pages.
- Human review checkpoints: Spring Batch 6 `JobOperator` / `ChunkOrientedStepBuilder` wiring, `REQUIRES_NEW` row fault tolerance, CSRF protection on portal mutations, cross-brand `404` isolation, and ArchUnit verification.
- **Bugs caught & resolved:** `PackingListExcelAdapter` allowed Apache POI's checked `IOException` to escape on malformed non-XLSX payloads (fixed to emit a `MALFORMED_XLSX` `FieldRejection`), and `PhaseFiveIntegrationTest` initially triggered a 50% cutting-loss `BLOCK` rejection in test setup plus cross-test user-brand membership collisions.

## Scale Benchmarking, Observability & Production Hardening

- **Tools & workflows:** Antigravity AI assistant + Dockerized Maven (`maven:3.9.11-eclipse-temurin-21`), Testcontainers (PostgreSQL 17, Redis 7.4), and `grafana/k6:0.55.0`.
- **Key tasks assisted:** Implementing `DemoDataSeeder`, `MinioDocumentStorageAdapter` (pure `RestClient` + AWS SigV4 with zero Jackson 2 dependencies), `scripts/generate-scale-data.sql` (200k lots / 2M events), runnable QA1–QA5 verification + k6 scripts, N+1 batch query refactoring, and parsed L1 / auth caching optimizations.
- **Bugs caught & resolved during live verification:**
  1. `scripts/generate-scale-data.sql` initially failed `lot_event_chain_event_hash_check` (`16`-byte `md5` vs required `32`-byte SHA-256); fixed using PostgreSQL's `sha256(...::bytea)`.
  2. `/actuator/prometheus` initially redirected to `/login` (`302`) and HTTP request JSON logs omitted `traceId`/`spanId`; fixed by adding `spring-boot-micrometer-tracing-brave` to `pom.xml` and exposing `/actuator/prometheus` and `/actuator/metrics/**` on `@Order(2)` stateless `apiSecurity`.
  3. Post-restart readiness race in `verify-qa4-db-down.sh` where `pg_isready` returned before app DB readiness recovered; fixed by polling `/actuator/health/readiness` alongside `pg_isready`.
  3. `DemoDataSeeder` initially inserted synthetic certificate document keys without writing files to `DocumentStoragePort`, causing `500` on demo certificate download; fixed by persisting real demo certificate bytes via `DocumentStoragePort.store(...)`.
