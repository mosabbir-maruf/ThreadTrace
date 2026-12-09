# ADR-004: Audience Isolation, Unrelated DTOs & Brand Scoping

- **Status:** Accepted
- **Date:** 2026-12-09
- **Deciders:** ThreadTrace Engineering

## Context

ThreadTrace serves three distinct audiences with incompatible confidentiality requirements (FR8, QA3):
1. **Public consumers:** Must never see `unit_price`, `currency`, `exact_address`, `worker_count`, or internal supplier IDs (`SENTINEL_*` leak = critical security failure).
2. **Brand & Factory users:** Must see their own brand's internal supplier IDs and operational lots/imports, but receive **`404 Not Found`** for any cross-brand resource (preventing existence oracle leaks).
3. **Auditors:** Must inspect everything, including confidential supplier unit prices, exact addresses, worker counts, and open quality findings.

## Options Considered

1. **Completely unrelated audience DTO records (`PublicPassportDto`, `BrandPassportDto`, `AuditorPassportDto`) + `AudienceProtectionProxy` + `BrandScopeResolver` + ArchUnit + 3-chain `SecurityConfiguration`:**
   - Zero shared inheritance hierarchy between public, brand, and auditor DTOs.
   - `ArchitectureTest` enforces at build/test time that `web.publicsite` never depends on `web.brand`, `web.auditor`, `web.factory`, `web.portal`, `@Confidential`, or repositories.
2. **Single shared DTO with `@JsonView` or runtime field-nulling:**
   - Prone to serialization misconfigurations (e.g., Jackson/Thymeleaf exposing nulled or newly added confidential fields to public templates/JSON).

## Decision

Adopt **Option 1**.

## Measured Evidence

- **ArchUnit (`ArchitectureTest` — 14/14 rules passing):** Statically verifies `publicDtoFieldsCannotBeConfidential`, `publicWebDoesNotDependOnConfidentialTypes`, `publicWebDoesNotDependOnBrandOrAuditorWeb`, and `publicControllersAreNotTransactional`.
- **Integration & live verification:**
  - `PhaseFourIntegrationTest.publicSurfacesExcludeConfidentialSentinelsAndExtensionIsPublished`: verifies zero occurrences of `SENTINEL_EXACT_ADDR_PLOT_42`, `999.99`, and `847` across `/p/{code}`, `.json`, `/qr.svg`, `/integrity` (body + headers), while Auditor API receives all three.
  - `./scripts/verify-qa3-confidentiality.sh` + `k6/cross-brand-denial.js`: **150/150 checks passed** (`100%` `404` on cross-brand lot/passport queries and `403` on brand-to-admin attempts), zero confidential sentinels on all public surfaces.
  - `PhaseFiveIntegrationTest.portalPagesEnforceRoleGuardsBrandIsolationAndCsrf`: verifies `404` on cross-brand `/brand/trace`, `403` for Brand on `/auditor/**`, and `403` on missing CSRF tokens.

## Consequences

- **Positive:** Compile-time and test-time structural guarantee against accidental confidential data leaks and cross-tenant oracle leaks.
- **Negative:** Separate snapshot records (`PublicPassportSnapshot`, `BrandPassportSnapshot`, `AuditorPassportSnapshot`) are persisted per passport version in `app.passport_versions`.
