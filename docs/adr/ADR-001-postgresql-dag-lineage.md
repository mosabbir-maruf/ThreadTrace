<div align="center">

<img src="../../src/main/resources/static/favicon.svg" width="64" height="64" alt="ThreadTrace logo" />

# ADR-001: PostgreSQL DAG Lineage & Indexed Recursive CTE

**Bidirectional Supply-Chain Graph Traversal Inside a 3-Container Footprint (QA1).**

[![status Accepted](https://img.shields.io/badge/status-Accepted-0E5A36?style=flat)](ADR-001-postgresql-dag-lineage.md)
[![qa QA1 Scale](https://img.shields.io/badge/qa-QA1%20Trace%20%3C2s-1A365D?style=flat)](../../scripts/verify-qa1-scale.sh)
[![db PostgreSQL 17](https://img.shields.io/badge/db-PostgreSQL%2017-4169E1?style=flat&logo=postgresql&logoColor=white)](https://www.postgresql.org/)
[![home README](https://img.shields.io/badge/back-README-4A4A4A?style=flat)](../../README.md)

</div>

## Overview

This Architecture Decision Record explains why ThreadTrace models apparel production DAGs in PostgreSQL (`app.lot_edges` with bidirectional covering indexes and `WITH RECURSIVE` CTEs) rather than adding Neo4j or eagerly maintaining a materialized transitive-closure projection table. It documents context, rejected alternatives, live 200k-lot / 2M-event benchmark evidence, and operational trade-offs.

---

- **Status:** Accepted
- **Date:** 2026-12-09
- **Deciders:** ThreadTrace Engineering

## Context

Garment supply chains form directed acyclic graphs (DAGs) with 1-to-N splits (`CUT`), N-to-1 merges (`SEW` combining fabric bundles and trims), and diamond topologies. QA1 requires 6-level backward and forward lineage queries across **200,000 lots and 2,000,000 immutable events** to complete with `p95 < 2000 ms` inside an 8 GB host memory envelope.

## Options Considered

1. **Adjacency table (`app.lot_edges`) + composite indexes (`ix_lot_edges_child`, `ix_lot_edges_parent`) + PostgreSQL `WITH RECURSIVE` CTE:**
   - Stores direct edges `(brand_id, event_id, parent_lot_id, child_lot_id)` in `app.lot_edges` indexed in both traversal directions.
   - Uses `NOT next_lot = ANY(visited)` cycle guards and `depth < maxDepth` bounds.
2. **Materialized transitive closure table (`trace_closure_projection`) maintained on every write:**
   - Pre-computes all `(ancestor, descendant, depth)` pairs on each event insert.
   - Adds $O(\text{ancestors} \times \text{descendants})$ write amplification and extra schema complexity for multi-path diamond edge reconstruction.
3. **Dedicated Graph Database (Neo4j):**
   - Adds a 4th runtime container, violates the 3-container Compose budget, and breaks single-transaction ACID consistency with PostgreSQL hash chains and mass-balance ledgers.

## Decision

Adopt **Option 1** (`app.lot_edges` with bidirectional composite covering indexes `ix_lot_edges_child` and `ix_lot_edges_parent` and bounded `WITH RECURSIVE` CTEs in `JdbcPhaseThreeRepository.trace(...)` and `JdbcThreadTraceRepository.upstreamLots(...)`), keeping Option 2 (`trace_closure_projection`) deferred unless benchmarks exceed the 2.0s SLA.

## Measured Evidence (200,020 Lots / 2,000,019 Events / 200,011 Edges)

Executed via `./scripts/verify-qa1-scale.sh` against PostgreSQL 17 (`mem_limit: 1g`):

| Benchmark / Query Plan | Buffers | Measured Execution / API Latency |
|---|---|---|
| Forced Sequential Scan Baseline (`enable_indexscan=off`, Backward 6 levels) | `shared hit=20702` | **101.656 ms** (SQL) |
| Indexed Recursive CTE (`ix_lot_edges_child`, Backward 6 levels) | `shared hit=15 read=13` | **5.369 ms** (SQL — **18.9x faster**, **739x fewer buffer touches**) |
| Indexed Recursive CTE (`ix_lot_edges_parent`, Forward 6 levels) | `shared hit=30 read=14` | **4.026 ms** (SQL) |
| End-to-End `k6` HTTP API (`10 VUs`, `200` iterations, `400` backward+forward calls) | — | **avg 24.06 ms**, **p95 34.02 ms** (`409.72 req/s`, `< 2000 ms` SLA, `0%` errors) |

*(Note: Adding batch `= ANY(?)` repository queries and short-TTL Caffeine user/HMAC credential caching reduced API p95 latency from `417.91 ms` to `34.02 ms`.)*

## Consequences

- **Positive:** Single ACID database, zero dual-write closure drift, 2–3 ms SQL query time at 200k-lot / 2M-event scale, and `postgres` RAM stays at `189.8 MiB / 1 GiB`.
- **Negative:** Very high fan-out deep graphs (>6 hops) would require a bounded closure projection if depth requirements expand beyond 6–10 hops.
