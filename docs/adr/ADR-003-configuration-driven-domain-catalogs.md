<div align="center">

<img src="../../src/main/resources/static/favicon.svg" width="64" height="64" alt="ThreadTrace logo" />

# ADR-003: Configuration-Driven Catalogs & Extensible Passports

**Dynamic Domain Catalogs & `PassportSectionContributor` SPI With Zero Core Edits (QA5).**

[![status Accepted](https://img.shields.io/badge/status-Accepted-0E5A36?style=flat)](ADR-003-configuration-driven-domain-catalogs.md)
[![qa QA5 Adaptability](https://img.shields.io/badge/qa-QA5%20Extensibility-1A365D?style=flat)](../../scripts/verify-qa5-adaptability.sh)
[![home README](https://img.shields.io/badge/back-README-4A4A4A?style=flat)](../../README.md)

</div>

## Overview

This ADR explains how ThreadTrace achieves **QA5** adaptability using PostgreSQL-backed `app.config_*` rule catalogs and Spring-injected `PassportSectionContributor` beans instead of hardcoded Java enums. New process steps, certification types, emission factors, and passport sections deploy with zero edits to lineage or mass-balance code.

---

- **Status:** Accepted
- **Date:** 2026-12-09
- **Deciders:** ThreadTrace Engineering

## Context

Garment sustainability programs evolve frequently: new process steps (e.g., laser finishing), new certification schemes, new emission factors, and new Digital Product Passport fields must be introduced without modifying core traceability, lineage, or mass-balance engines (QA5).

## Options Considered

1. **Database-backed `app.config_*` catalogs (`V020`) + `PassportSectionContributor` SPI (`PassportBuilder`):**
   - `config_process_steps`, `config_process_rules`, `config_certificate_types`, `config_claim_types`, and `config_emission_factors` drive runtime rule enforcement (`TransformationRuleService`) and passport claim labels (`JdbcPassportRepository`).
   - Spring-injected `List<PassportSectionContributor>` beans populate the `extensions` map inside `PassportBuilder.build(...)`.
2. **Hardcoded Java `enum`s for process steps, claims, and passport schema fields:**
   - Requires code edits, recompilation, and regression testing of lineage/mass-balance services for every new standard or field.

## Decision

Adopt **Option 1** (`ConfigurationAdminService`, `ConfigurationAdminController`, `PassportBuilder`, `PassportSectionContributor`, `StrictPassportValidationPolicy`).

## Measured Evidence

- **Live QA5 script (`./scripts/verify-qa5-adaptability.sh`):** Created a brand-new claim type, certificate type, process step, emission factor (`2.5 MJ/kg`), and `FLAG` rule via `/api/v1/admin/config/*` with zero code edits, recorded a `10 kg` transformation event using the new step, and verified `/api/v1/lots/{id}/footprint` returned `{"totals":{"ENERGY":25.000000000},"perPiece":{"ENERGY":2.500000000}}`.
- **Automated integration tests:**
  - `PhaseThreeIntegrationTest.qa5AddsNewConfigurationWithoutCodeChanges` (verifies dynamic factor & rule resolution).
  - `PassportBuilderTest.contributorAddsNewFieldWithoutChangingTraceabilityRules` & `PhaseFourIntegrationTest.publicSurfacesExcludeConfidentialSentinelsAndExtensionIsPublished` (registers a `PassportSectionContributor` bean adding `newPhase4Field = QA5_EXTENSION` and verifies it appears on both `/p/{code}` HTML and `/p/{code}.json`).

## Consequences

- **Positive:** Auditors and engineers can extend regulatory attributes, emission factors, and passport sections without touching lineage or mass-balance code.
- **Negative:** Catalog referential integrity relies on PostgreSQL foreign keys and `ConfigurationAdminController` validation instead of Java compiler enum checks.
