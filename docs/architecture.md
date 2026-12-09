<div align="center">

<img src="../src/main/resources/static/favicon.svg" width="64" height="64" alt="ThreadTrace logo" />

# ThreadTrace Architecture

**C4 System Views, Hexagonal Boundaries, ArchUnit Guardrails & Mini-ATAM Utility Tree (C7).**

[![doc Architecture](https://img.shields.io/badge/doc-Architecture%20%26%20ATAM-1A365D?style=flat)](architecture.md)
[![home README](https://img.shields.io/badge/back-README-4A4A4A?style=flat)](../README.md)
[![arch 14 ArchUnit Rules](https://img.shields.io/badge/archunit-14%20Rules%20Pass-2B6CB0?style=flat)](../src/test/java/com/threadtrace/architecture/ArchitectureTest.java)
[![runtime Docker Compose](https://img.shields.io/badge/stack-App%20%2B%20PG17%20%2B%20Redis%207.4-2496ED?style=flat&logo=docker&logoColor=white)](../docker-compose.yml)

</div>

## Overview

This document defines the structural architecture of ThreadTrace as a Java 21 / Spring Boot 4.0.10 modular monolith running on a 3-container Docker Compose stack (`app`, `postgres`, `redis`, with an optional `minio` storage profile). It covers C4 Context, Container, and Component views, hexagonal package boundaries enforced by `ArchitectureTest`, and the quality-attribute utility tree mapping stimuli, measured responses, sensitivity points, and architectural trade-offs.

---

## 1. C4 Context Diagram

```mermaid
flowchart LR
    Consumer["Consumer / Regulator\n(Unauthenticated Mobile/Web)"]
    BrandUser["Brand Compliance User\n(ROLE_BRAND)"]
    FactoryUser["Factory Operator\n(ROLE_FACTORY)"]
    Auditor["Compliance Auditor\n(ROLE_AUDITOR)"]

    ThreadTrace["ThreadTrace Platform\n(Spring Boot 4 · Java 21)"]

    Consumer -->|"GET /p/{code}, .json, /qr.svg, /integrity"| ThreadTrace
    BrandUser -->|"REST /api/v1/** & Portal /brand/**"| ThreadTrace
    FactoryUser -->|"CSV / XLSX Upload /api/v1/imports & /factory/imports"| ThreadTrace
    Auditor -->|"Verify & Configure /auditor/** & /api/v1/admin/**"| ThreadTrace
```

---

## 2. C4 Container Diagram (Exact 3-Container Compose Stack)

```mermaid
flowchart TB
    subgraph Compose["Docker Compose Stack (Default 3 Containers · 2.25 GiB Total Limit)"]
        App["threadtrace-app\nSpring Boot 4 · Java 21\nmem_limit: 1g · Caffeine L1"]
        Postgres["threadtrace-postgres\nPostgreSQL 17 Alpine\nmem_limit: 1g · Schemas: app, batch"]
        Redis["threadtrace-redis\nRedis 7.4 Alpine\nmem_limit: 256m · AOF + allkeys-lru"]
    end

    Minio["threadtrace-minio (Optional profile: minio)\nS3-compatible object store · mem_limit: 256m"]

    App -->|"JDBC / HikariCP (max 12 conns)\nFlyway Migrations V001..V040"| Postgres
    App -->|"Lettuce Client\npassport:public:{code}:current & :v:{n}"| Redis
    App -.->|"DocumentStoragePort (@Profile('minio'))"| Minio
```

---

## 3. C4 Component Diagram

```mermaid
flowchart LR
    subgraph Web["com.threadtrace.web (3 Isolated Security Filter Chains)"]
        PublicWeb["web.publicsite\nPublicPassportController\nQrSvgGenerator · PublicPassportDto"]
        BrandWeb["web.brand / web.factory / web.auditor\nBrandPortalController · FactoryImportPortalController\nAuditorPortalController · BrandPassportDto · AuditorPassportDto"]
        RestApi["web.api\nLotController · TraceController · PassportController\nImportController · EvidenceController · IntegrityController"]
    end

    subgraph Application["com.threadtrace.application"]
        LotSvc["LotEventApplicationService\nIntegrityVerificationService"]
        Phase3Svc["TransformationRuleService\nLineageQueryService · CertificateExpiryService"]
        PassportSvc["PassportApplicationService\nPassportBuilder · AudienceProtectionProxy\nPassportRefreshListener"]
        ImportSvc["ImportApplicationService\nPortalQueryService · AuditService"]
    end

    subgraph Batch["com.threadtrace.batch"]
        BatchJob["BulkImportJobConfiguration\nImportRowProcessor · ImportOutcomeWriter"]
    end

    subgraph Adapters["com.threadtrace.adapters"]
        Persistence["adapters.persistence\nJdbcThreadTraceRepository · JdbcPhaseThreeRepository\nJdbcPassportRepository · JdbcImportRepository"]
        Cache["adapters.cache\nCachingPassportProxy\nRedisPublicPassportCacheStore"]
        Storage["adapters.storage\nLocalDocumentStorageAdapter\nMinioDocumentStorageAdapter"]
        ImportAdapters["adapters.imports\nCuttingCsvAdapter · PackingListExcelAdapter"]
    end

    subgraph Domain["com.threadtrace.domain (Zero Framework Dependencies)"]
        DomainTypes["LotTransitionService (State)\nAllocationStrategy (Strategy)\nMassBalancePolicy (Strategy)\nLineageComponent / LineageVisitor (Composite + Visitor)\n@Confidential"]
    end

    PublicWeb --> Cache
    BrandWeb --> ImportSvc
    BrandWeb --> Phase3Svc
    RestApi --> LotSvc
    RestApi --> PassportSvc
    RestApi --> ImportSvc
    ImportSvc --> BatchJob
    BatchJob --> LotSvc
    BatchJob --> ImportAdapters
    Application --> Domain
    Adapters --> Application
    Adapters --> Domain
```

---

## 4. Package Structure & ArchUnit Governance

Root package `com.threadtrace`:

| Package | Responsibility | Enforced Constraints (`ArchitectureTest` — 14 rules) |
|---|---|---|
| `domain` | Pure Java domain rules (`LotState`, `AllocationStrategy`, `MassBalancePolicy`, `LineageVisitor`, `@Confidential`) | Must not depend on Spring, JPA, Hibernate, Thymeleaf, or Lettuce (`domainIsFrameworkIndependent`) |
| `application` | Use cases, ports, validation policies, `BrandScope`, `PassportBuilder`, `AudienceProtectionProxy` | Must not depend on `adapters` or `web`; cycle-free slices |
| `adapters` | JDBC repositories, `CachingPassportProxy`, `SecurityConfiguration`, `Local/MinioDocumentStorageAdapter`, `CuttingCsvAdapter`, `PackingListExcelAdapter`, `DemoDataSeeder` | Must not depend on `web` |
| `batch` | Spring Batch 6 `bulkImportJob` (`ImportRowProcessor`, `ImportOutcomeWriter`) | Must not depend on `web` |
| `web` | `web.publicsite` (stateless public passport UI/JSON/QR), `web.api` (REST), `web.brand`, `web.factory`, `web.auditor`, `web.portal` | Controllers never depend on `*Repository` or `adapters.persistence`; `web.publicsite` never depends on `web.brand`, `web.auditor`, `web.factory`, `web.portal`, `@Confidential`, or `@Transactional` |

---

## 5. Mini-ATAM Utility Tree & Trade-Off Analysis

| ID | Quality Attribute | Priority (Biz, Arch) | Concrete Scenario (Stimulus → Response & Measure) | Sensitivity Point(s) | Trade-Off Point(s) |
|---|---|---|---|---|---|
| **QA1** | Performance & Scalability | `(H, H)` | **Stimulus:** 10 concurrent users query 6-level backward/forward traces across 200,000 lots and 2,000,000 events. **Response:** Complete DAG paths returned with HTTP `p95 < 2000 ms` (measured **`34.02 ms` p95**, `24.06 ms` avg, `409.72 req/s`; SQL `4.026–5.369 ms`) within 8 GB RAM (`546.6 MiB` total). | Composite indexes `(brand_id, child_lot_id, parent_lot_id, event_id)` and `(brand_id, parent_lot_id, ...)` on `app.lot_edges`; short-TTL Caffeine auth verification cache & batched JDBC `= ANY(?)` queries. | Recursive CTE in PostgreSQL avoids dual-write closure maintenance on every event while keeping write throughput simple, trading bounded 6-hop traversal depth for zero closure-table write amplification. |
| **QA2** | Data & Claim Integrity | `(H, H)` | **Stimulus:** A factory attempts >12% cutting loss, an expired certificate, an orphan lot, or an overclaimed lot. **Response:** Blocking loss returns HTTP `422`; `StrictPassportValidationPolicy` + `LotTransitionService` + `QualityFindings` ensure 0 unsupported claims publish. | `StrictPassportValidationPolicy.publishable()`, `BlockingPolicy`, `app.lot_event_chain` immutability triggers (`V013`). | Strict `BLOCK` on `CUT` rejects non-compliant events immediately; `FLAG` on `SEW`/`WASH_DYE` records physical reality while stripping public claims until resolved. |
| **QA3** | Confidentiality & Tenant Isolation | `(H, H)` | **Stimulus:** Public user scrapes `/p/**` or Brand A queries Brand B's lot/passport/import. **Response:** Zero confidential fields (`unit_price`, `exact_address`, `worker_count`, `internalSupplierIds`) on public surfaces; cross-brand returns `404`; brand admin attempt returns `403`. | Unrelated DTO records (`PublicPassportDto`, `BrandPassportDto`, `AuditorPassportDto`), `BrandScopeResolver`, ArchUnit `publicDtoFieldsCannotBeConfidential`. | Completely separate DTO records duplicate structural mapping code slightly instead of sharing a base class, preventing accidental field serialization leaks at compile time. |
| **QA4** | Availability & Resilience | `(H, M)` | **Stimulus:** PostgreSQL stops while consumers scan `/p/{code}` QR codes on mobile. **Response:** `PublicPassportController` hits parsed/pre-ETagged Caffeine L1 + Redis (`CachingPassportProxy`), filters expired claims locally via `Clock`, and serves `< 40 KB` HTML+CSS (`29,262 bytes`) with `200`/`304` (`p95 = 110.33 ms`); DB-down cache misses return RFC 9457 `503`. | `@Order(1)` stateless `permitAll` filter chain, no `@Transactional` on `PublicPassportController`, `Clock`-based `filterExpired()`. | Dual-layer L1 (2 min TTL) + Redis (24h TTL) introduces up to 2 min local cache staleness unless refreshed by `PassportRefreshListener`, which is mitigated by local `Clock` expiry filtering on every read. |
| **QA5** | Adaptability & Extensibility | `(M, H)` | **Stimulus:** An auditor adds a new claim/certificate type, process step, emission factor, or custom passport extension section. **Response:** Catalog additions take effect immediately via `/api/v1/admin/config/*` (`0` code edits); new passport sections plug in via `PassportSectionContributor` beans. | Database-backed `app.config_*` tables, `PassportSectionContributor` SPI, `ImportSourceAdapter` SPI, `DocumentStoragePort`. | Dynamic catalog tables replace compile-time Java enums for steps/claims/factors, requiring runtime SQL lookup validation rather than static enum exhaustive switches. |
| **QA6** | Fault-Tolerant Bulk Ingestion | `(M, M)` | **Stimulus:** Factory uploads a mixed CSV/XLSX containing valid rows alongside malformed dates, negative quantities, cross-brand lots, and excess loss. **Response:** Valid rows commit with full SHA-256 hash chaining; all field errors per invalid row persist to `app.import_rejections` and export as formula-safe CSV. | `ImportRowProcessor` multi-error collection + `ImportOutcomeWriter` `PROPAGATION_REQUIRES_NEW` per accepted row. | Running each accepted row in `REQUIRES_NEW` isolates chunk failures from valid rows at the cost of per-row commit overhead (~25 rows/chunk). |
