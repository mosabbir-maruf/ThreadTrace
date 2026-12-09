# Checkpoint Change-Request Log (C10)

Template for documenting mid-project / checkpoint extension requests while demonstrating architectural isolation (QA5).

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
