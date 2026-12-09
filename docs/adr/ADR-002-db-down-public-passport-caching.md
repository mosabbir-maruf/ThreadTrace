# ADR-002: DB-Down Public Passport Caching (Redis + Caffeine + Clock Filter)

- **Status:** Accepted
- **Date:** 2026-12-09
- **Deciders:** ThreadTrace Engineering

## Context

Consumers scan garment QR codes on mobile networks (`/p/{code}`, `/p/{code}.json`, `/p/{code}/qr.svg`, `/p/{code}/integrity`). QA4 requires public pages to remain under **40 KB** (HTML + CSS, zero external CDNs) and remain **100% available (`200` / `304`) even if PostgreSQL goes down**, while **never** serving expired claims (FR5 / QA2).

## Options Considered

1. **Multi-tier Cache-Aside / Write-Through Proxy (`CachingPassportProxy` with Caffeine L1 + Redis L2) + Stateless Public Security Chain + Read-Time `Clock` Filter:**
   - `PassportApplicationService` & `PassportRefreshListener` atomically write `passport:public:{code}:v:{n}` and `passport:public:{code}:current` to Redis via `MULTI/EXEC` (`RedisPublicPassportCacheStore`) and warm Caffeine L1.
   - `PublicPassportController` depends exclusively on `PublicPassportCacheReader` (no `@Transactional`, no repository injection, enforced by ArchUnit).
   - Security chain `@Order(1)` for `/p/**` and `/css/**` is stateless `permitAll` with zero DB user lookups.
   - Every cache read runs `filterExpired()` against `clock.instant()` using each claim's embedded `validUntil`.
2. **Direct PostgreSQL reads with HTTP CDN / reverse proxy only:**
   - Fails if PostgreSQL is down on cache expiry/revalidation and cannot strip newly expired claims in-flight without invalidation.
3. **Database-backed Spring Security session/auth across all routes:**
   - Breaks DB-down survival if any filter queries `app_users`.

## Decision

Adopt **Option 1** (`CachingPassportProxy`, `RedisPublicPassportCacheStore`, `PublicPassportController`, `GlobalProblemHandler` returning RFC 9457 `503` only on DB-down cache misses).

## Measured Evidence

Executed via `./scripts/verify-qa4-db-down.sh` (`docker compose stop postgres`):

- **Uncompressed page weight:** HTML `13,715 bytes` + CSS `15,393 bytes` = **`29,108 bytes`** (`71.1%` of 40,960-byte limit; `0` `http://`/`https://` links).
- **PostgreSQL stopped (`threadtrace-postgres-1 Stopped`):**
  - `/p/PP-DEMO-001`, `/p/PP-DEMO-001.json`, `/p/PP-DEMO-001/qr`, `/p/PP-DEMO-001/qr.svg`, `/p/PP-DEMO-001/integrity`: all **HTTP `200`**.
  - `If-None-Match` with cached `ETag`: **HTTP `304 Not Modified`**.
  - Uncached `/p/CACHE-MISS-WHILE-DB-DOWN.json`: **HTTP `503 Service Unavailable`** (RFC 9457 ProblemDetail).
  - `k6` (`10 VUs`, `100` iterations, `300` requests while Postgres stopped): **500/500 checks passed**, **`0.00%` failures**, **`avg 28.07 ms`**, **`p95 109.2 ms`**, **`350.1 req/s`**.
- **Clock expiry unit proof:** `CachingPassportProxyTest.filtersExpiredClaimsOnCacheHitWithoutRepositoryAccess` verifies expired claims are stripped with `verifyNoInteractions(repository)`.

## Consequences

- **Positive:** Zero PostgreSQL connections touched on public cache hits; instant local claim expiry without DB polling.
- **Negative:** Requires Redis (`19.5 MiB` used in live run) and an immutable snapshot rebuild (`v+1`) on `CertificateExpiredEvent` to persist new historical version pointers.
