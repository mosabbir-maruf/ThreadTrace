<div align="center">

<img src="../src/main/resources/static/favicon.svg" width="64" height="64" alt="ThreadTrace logo" />

# ThreadTrace Design Patterns

**Pattern Justification Catalog & Implemented GoF / Architectural Class Diagrams (C8).**

[![doc C8](https://img.shields.io/badge/deliverable-C8%20Patterns-1A365D?style=flat)](../README.md)
[![home README](https://img.shields.io/badge/back-README-4A4A4A?style=flat)](../README.md)
[![arch Architecture](https://img.shields.io/badge/see-Architecture-2B6CB0?style=flat)](architecture.md)
[![patterns 11 Patterns](https://img.shields.io/badge/patterns-8%20GoF%20%2B%20MVC%20%2F%20Port%20%2F%20Builder-2D5B45?style=flat)](patterns.md)

</div>

## Overview

This catalog documents every design and architectural pattern implemented in ThreadTrace, mapping each pattern directly to its functional requirements (FR1–FR10), quality attributes (QA1–QA5), concrete Java types in `com.threadtrace`, and the rejected alternatives. UML class diagrams below reflect actual verified classes and interfaces on disk.

---

## Pattern Justification Table

| Pattern | FR / QA Addressed | Real Java Types in This Repository | Alternative Rejected & Why |
|---|---|---|---|
| **Composite** | FR3, FR4, QA1 | `domain.lineage.LineageComponent`, `LotNode`, `LineageEdgeNode` | Hardcoded nested `Map` traversal in service methods; rejected because splits/merges and diamond DAGs require uniform node/edge composition. |
| **Visitor** | FR3, FR5, FR6, QA5 | `domain.lineage.LineageVisitor`, `ClaimVerificationVisitor`, `FootprintRollupVisitor`, `HashChainIntegrityVisitor`, `TraversalContext` | Mixing claim rollup, CO2e/water footprint math, and SHA-256 chain checks into one monolithic traversal method; rejected because each concern evolves independently. |
| **Strategy** | FR4, FR5, FR6, QA2, QA5 | `domain.allocation.AllocationStrategy` (`MassAllocationStrategy`, `PieceCountAllocationStrategy`), `domain.massbalance.MassBalancePolicy` (`BlockingPolicy`, `FlaggingPolicy`), `application.passport.PassportValidationPolicy` (`StrictPassportValidationPolicy`) | `if/else` branching on process step names or units; rejected because cross-unit (`kg` -> `pieces`) allocation and `BLOCK` vs `FLAG` enforcement are driven by runtime configuration rules. |
| **Builder** | FR7, QA2, QA5 | `application.passport.PassportBuilder`, `PassportSectionContributor`, `PassportModels.PassportBuildSource`, `BuiltPassport` | Telescoping constructors on DTOs; rejected because passport assembly must validate claims via `PassportValidationPolicy`, compute SHA-256/ETag, and invoke pluggable `PassportSectionContributor` beans. |
| **Adapter** | FR9, QA5 | `application.imports.ImportSourceAdapter`, `adapters.imports.CuttingCsvAdapter`, `adapters.imports.PackingListExcelAdapter` | Separate Spring Batch pipelines per file format; rejected because normalizing CSV and `.xlsx` rows into `UnifiedImportRow` lets one fault-tolerant batch step validate and record immutable events uniformly. |
| **Protection Proxy** | FR8, QA3 | `application.passport.AudienceProtectionProxy`, `web.publicsite.dto.PublicPassportDto`, `web.brand.dto.BrandPassportDto`, `web.auditor.dto.AuditorPassportDto` | Single shared passport DTO with `@JsonView` filtering; rejected because compile-time isolation between unrelated DTOs guarantees zero confidential leaks even if serialization config changes. |
| **Caching Proxy** | FR7, QA4, FR5 | `adapters.cache.CachingPassportProxy` (`PublicPassportCacheReader`, `PublicPassportCacheWriter`), `RedisPublicPassportCacheStore` | Putting `@Cacheable` directly on repository methods; rejected because public reads require atomic L1/Redis pointer updates (`passport:public:{code}:current`), local `Clock`-based expiry filtering during DB outages, and `ETag` computation. |
| **State** | FR2, QA2 | `domain.lot.LotState`, `CreatedState`, `ActiveState`, `PackedState`, `ShippedState`, `QuarantinedState`, `ClosedState`, `LotTransitionService` | String-comparison `switch` scattered across controllers and batch writers; rejected because state objects centralize legal transitions (`CREATED` -> `ACTIVE` -> `PACKED` -> `SHIPPED`) and block illegal operations cleanly. |
| **Observer** | FR5, FR7, QA2 | `CertificateExpiryService` / `CertificateExpiryListener`, `PassportRefreshListener` (`@EventListener` on `CertificateExpiredEvent` and `ClaimRecalculatedEvent`) | Synchronous coupling inside `CertificateExpiryService` to passport/Redis code; rejected because domain events decouple Phase 3 expiry sweeps from Phase 4 passport version regeneration and cache invalidation. |
| **MVC** | FR7, FR8, FR9, QA3, QA4 | `PublicPassportController` + `templates/public/*`, `BrandPortalController`, `AuditorPortalController`, `FactoryImportPortalController` + `templates/portal/*` | SPA client bundle requiring external JS frameworks/CDNs; rejected because public QR passports must stay `< 40 KB` uncompressed without JS and operational portals use server-rendered CSRF-protected forms + bounded SVG DAGs. |
| **Dependency Inversion / Port** | QA4, QA5, Clean Architecture | Ports in `application.*`: `TraceabilityRepository`, `PhaseThreeRepository`, `PassportRepository`, `ImportRepository`, `AuditRepository`, `DocumentStoragePort`, `ImportJobLauncher`, `PublicPassportCacheStore`; adapters in `adapters.*` & `batch.*` | Direct JDBC/Redis/MinIO calls from `application` or `web`; rejected so `ArchitectureTest` can verify dependency direction and `MinioDocumentStorageAdapter` can swap with `LocalDocumentStorageAdapter` via `@Profile("minio")`. |

---

## Class Diagrams (Actual Implemented Symbols)

### 1. Lineage Composite + Visitor + Allocation/MassBalance Strategy

```mermaid
classDiagram
    class LineageComponent {
        <<interface>>
        +accept(LineageVisitor, TraversalContext)
    }
    class LotNode
    class LineageEdgeNode
    LineageComponent <|.. LotNode
    LineageComponent <|.. LineageEdgeNode

    class LineageVisitor {
        <<interface>>
        +visitLot(LotNode, TraversalContext)
        +visitEdge(LineageEdgeNode, TraversalContext)
    }
    LineageVisitor <|.. ClaimVerificationVisitor
    LineageVisitor <|.. FootprintRollupVisitor
    LineageVisitor <|.. HashChainIntegrityVisitor

    class AllocationStrategy {
        <<interface>>
        +allocate(BigDecimal, List~AllocationTarget~, int) Map
    }
    AllocationStrategy <|.. MassAllocationStrategy
    AllocationStrategy <|.. PieceCountAllocationStrategy

    class MassBalancePolicy {
        <<interface>>
        +enforce(MassBalanceAssessment, Runnable)
    }
    MassBalancePolicy <|.. BlockingPolicy
    MassBalancePolicy <|.. FlaggingPolicy
```

### 2. Passport Builder, Protection Proxy & Caching Proxy

```mermaid
classDiagram
    class PublicPassportCacheReader {
        <<interface>>
        +read(String, Integer) PublicPassportEnvelope
    }
    class PublicPassportCacheWriter {
        <<interface>>
        +publish(BuiltPassport)
        +evict(String)
    }
    class CachingPassportProxy
    PublicPassportCacheReader <|.. CachingPassportProxy
    PublicPassportCacheWriter <|.. CachingPassportProxy
    PublicPassportController --> PublicPassportCacheReader

    class PassportBuilder {
        +build(PassportBuildSource) BuiltPassport
    }
    class PassportValidationPolicy {
        <<interface>>
        +publishable(BuildClaim, Instant) boolean
    }
    class PassportSectionContributor {
        <<interface>>
        +contribute(PassportBuildSource, Map)
    }
    PassportBuilder --> PassportValidationPolicy
    PassportBuilder --> PassportSectionContributor
    PassportValidationPolicy <|.. StrictPassportValidationPolicy

    class AudienceProtectionProxy {
        +brand(BrandScope, String, Integer) BrandPassportSnapshot
        +auditor(String, Integer) AuditorPassportSnapshot
    }
    PassportController --> AudienceProtectionProxy
```

### 3. Bulk Import Adapter + Spring Batch 6 + Storage DIP

```mermaid
classDiagram
    class ImportSourceAdapter {
        <<interface>>
        +sourceType() ImportSourceType
        +parse(InputStream) List~UnifiedImportRow~
    }
    ImportSourceAdapter <|.. CuttingCsvAdapter
    ImportSourceAdapter <|.. PackingListExcelAdapter

    class ImportJobLauncher {
        <<interface>>
        +runImport(UUID, UUID, UUID, ImportSourceType, String)
    }
    ImportJobLauncher <|.. SpringBatchImportLauncher
    ImportApplicationService --> ImportJobLauncher
    SpringBatchImportLauncher --> BulkImportJobConfiguration

    class DocumentStoragePort {
        <<interface>>
        +store(InputStream, DocumentMetadata) StoredDocument
        +open(String) InputStream
    }
    DocumentStoragePort <|.. LocalDocumentStorageAdapter
    DocumentStoragePort <|.. MinioDocumentStorageAdapter
```
