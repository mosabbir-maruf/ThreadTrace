<div align="center">

<img src="../../src/main/resources/static/favicon.svg" width="64" height="64" alt="ThreadTrace logo" />

# ADR-004: Audience Isolation, Unrelated DTOs & Brand Scoping

**Compile-Time & Runtime Tenant/Confidentiality Enforcement (FR8, QA3).**

[![status Accepted](https://img.shields.io/badge/status-Accepted-0E5A36?style=flat)](ADR-004-audience-isolation-and-brand-scoping.md)
[![qa QA3 Confidentiality](https://img.shields.io/badge/qa-QA3%20Zero%20Leaks-1A365D?style=flat)](../../scripts/verify-qa3-confidentiality.sh)
[![arch 14 ArchUnit Rules](https://img.shields.io/badge/archunit-14%20Rules%20Pass-2B6CB0?style=flat)](../../src/test/java/com/threadtrace/architecture/ArchitectureTest.java)
[![home README](https://img.shields.io/badge/back-README-4A4A4A?style=flat)](../../README.md)

</div>

## Overview

This ADR documents how ThreadTrace isolates consumer, brand/factory, and auditor data at both compile/test time and runtime using completely unrelated audience DTO hierarchies, `AudienceProtectionProxy`, `BrandScopeResolver` (`404` cross-brand denial), three isolated Spring Security filter chains, and ArchUnit structural guards.

---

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
