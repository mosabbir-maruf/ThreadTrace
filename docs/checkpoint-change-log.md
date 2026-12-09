<div align="center">

<img src="../src/main/resources/static/favicon.svg" width="64" height="64" alt="ThreadTrace logo" />

# Checkpoint Change-Request Log

**Mid-Project Extension Log & Architectural Isolation Matrix (C10 / QA5).**

[![doc C10](https://img.shields.io/badge/deliverable-C10%20Change%20Log-1A365D?style=flat)](../README.md)
[![home README](https://img.shields.io/badge/back-README-4A4A4A?style=flat)](../README.md)
[![qa5 Verify QA5](https://img.shields.io/badge/qa5-Verify%20Adaptability-0E5A36?style=flat)](../scripts/verify-qa5-adaptability.sh)

</div>

## Overview

This log provides a ready-to-fill record for mid-project or defense checkpoint change requests to demonstrate ThreadTrace's **QA5 adaptability**. It tracks whether a new requirement is fulfilled purely via configuration catalogs (`/api/v1/admin/config/*`), additive SPI extensions (`PassportSectionContributor`, `ImportSourceAdapter`, `@Profile` storage adapter), or core domain edits—keeping core DAG lineage and mass-balance conservation untouched.

---

## Change Request #1: *(Template — Fill During Checkpoint)*

- **Requested Change:** `<Describe new requirement, e.g., new process step / claim standard / passport field / import adapter>`
- **Impact Classification:**
  - [ ] Configuration-only (`POST /api/v1/admin/config/*`, 0 code changes)
  - [ ] Additive SPI extension (`PassportSectionContributor` or `ImportSourceAdapter`, 0 core edits)
  - [ ] Core domain/application modification *(explain why existing extension points were insufficient)*

### Files Changed vs. Core Modules Untouched

| Layer / Module | Extension Point Available | Modified? | Notes |
|---|---|---|---|
| `com.threadtrace.domain.lineage` / `massbalance` / `allocation` | Strategy & Visitor SPIs | No | Core traversal & mass-balance conservation untouched |
| `com.threadtrace.application.lot` (`LotEventApplicationService`) | `EventRuleEngine` | No | Immutable event & SHA-256 hash-chain engine untouched |
| `com.threadtrace.application.passport` (`PassportBuilder`) | `PassportSectionContributor` | Add bean only | New `extensions` entries appear on `/p/{code}` & `.json` |
| `com.threadtrace.adapters.imports` | `ImportSourceAdapter` | Add adapter only | Normalized to `UnifiedImportRow` for Spring Batch 6 |
| `com.threadtrace.adapters.storage` | `DocumentStoragePort` | Add `@Profile` adapter | Swappable via Spring profile (`local` vs `minio`) |
| `app.config_*` Catalog Tables | `/api/v1/admin/config/*` | Data only | Add certificate types, claim types, steps, factors, rules |

### Verification Checklist After Change

- [ ] `mvn -B -ntp test` passes (including all 14 `ArchitectureTest` rules)
- [ ] `./scripts/verify-qa2-claims.sh` & `./scripts/verify-qa3-confidentiality.sh` pass
- [ ] `./scripts/verify-qa5-adaptability.sh` passes
