<div align="center">

<img src="../../src/main/resources/static/favicon.svg" width="64" height="64" alt="ThreadTrace logo" />

# Bulk Import Demo Files

**Ready-to-Upload CSV Cutting Report & Excel Packing List for `/factory/imports`.**

[![back README](https://img.shields.io/badge/back-README-4A4A4A?style=flat)](../../README.md)
[![portal Factory Imports](https://img.shields.io/badge/ui-Factory%20Imports-1A365D?style=flat)](http://localhost:8080/factory/imports)
[![batch Spring Batch 6](https://img.shields.io/badge/batch-Spring%20Batch%206-6DB33F?style=flat)](https://spring.io/projects/spring-batch)

</div>

## Overview

These two sample files work immediately against the seeded demo dataset (`DemoDataSeeder`) when uploaded via **http://localhost:8080/factory/imports** (or `POST /api/v1/imports`). Each file intentionally mixes **valid rows** (which create hash-chained lots/events and shipments) with **invalid rows** (which demonstrate multi-error validation, cutting-loss blocking, cross-brand protection, and spreadsheet formula-injection neutralization).

---

## 1. Quick Demo Steps

1. Start a fresh stack (if these files were uploaded earlier, reset first so lot codes don't trigger `DUPLICATE_LOT_CODE`):
   ```bash
   docker compose up -d
   ```
2. Open **http://localhost:8080/login** and sign in as **`factory_a`** / **`threadtrace-demo`** (or **`brand_a`**).
3. Go to **http://localhost:8080/factory/imports**:
   - Upload `cutting-report-demo.csv` with Source Type **`CUTTING_CSV`**.
   - Upload `packing-list-demo.xlsx` with Source Type **`PACKING_XLSX`**.
4. Inspect the job detail page (Accepted vs. Rejected counts, per-field errors) and click **Download Rejection CSV**.
5. Open **http://localhost:8080/brand/trace** (as `brand_a`) or **http://localhost:8080/auditor/integrity** (as `auditor`) to trace or cryptographically verify **`DEMO-BULK-CUT-01`**, **`DEMO-BULK-CARTON-01`**, or **`DEMO-BULK-SHIP-01`**.

---

## 2. File Breakdown & Verified Expected Output

### `cutting-report-demo.csv` (`CUTTING_CSV`)

Expected job outcome: **`PARTIAL` — `5` total rows · `2` accepted · `3` rejected**

| CSV Line | Action / Source | Expected Result | What It Proves |
|---|---|---|---|
| Line 2 | `DEMO-FAB-REC-01 -> DEMO-BULK-CUT-01` (`20 -> 18.8 kg`, `40 pcs`) | **Accepted** | Valid 6% cutting loss creates hash-chained bundle lot |
| Line 3 | `DEMO-FAB-REC-01 -> DEMO-BULK-CUT-02` (`15 -> 14.1 kg`, `30 pcs`) | **Accepted** | Multiple valid splits in one batch job commit independently |
| Line 4 | `DEMO-BRANDB-LOT-01 -> DEMO-BULK-CROSS-ERR` | **Rejected** (`UNKNOWN_OR_UNAUTHORIZED_LOT`) | Brand B lot is hidden from Brand A factory imports |
| Line 5 | `DEMO-FAB-REC-01 -> DEMO-BULK-LOSS-ERR` (`20 -> 15.0 kg`, 25% loss) | **Rejected** (`EXCESS_PROCESS_LOSS`) | Exceeding `12%` cutting loss limit is blocked |
| Line 6 | `=cmd|calc` (`-5.0`, `not-a-timestamp`) | **Rejected** (3 errors on same row) | Collects all errors per row (`INVALID_QUANTITY`, `INVALID_TIMESTAMP`, `UNKNOWN_OR_UNAUTHORIZED_LOT`) and escapes `=cmd|calc` / `-5.0` with a leading `'` in `rejections.csv` |

### `packing-list-demo.xlsx` (`PACKING_XLSX`)

Expected job outcome: **`PARTIAL` — `3` total rows · `2` accepted · `1` rejected**

| Sheet Row | Action / Source | Expected Result | What It Proves |
|---|---|---|---|
| Row 2 | `PACK` merging `DEMO-CUT-BODY-01,DEMO-CUT-SLEEVE-01 -> DEMO-BULK-CARTON-01` (`120 pcs`, `94.0 kg`) | **Accepted** | Multi-parent merge into a carton lot with hash chaining |
| Row 3 | `SHIP` `DEMO-FIN-01 -> DEMO-BULK-SHIP-01` (`SHP-BULK-DEMO-01`, `DE`, `PO-BERLIN-2026`) | **Accepted** | Records `SHIP` event and creates shipment record `SHP-BULK-DEMO-01` |
| Row 4 | `SHIP` `UNKNOWN-CARTON-99` (missing `shipment_code`, bad facility/line/date) | **Rejected** (5 errors on same row) | Reports `UNKNOWN_OR_UNAUTHORIZED_LOT`, `INVALID_TIMESTAMP`, `REQUIRED_FIELD`, `UNKNOWN_PRODUCTION_LINE`, and `UNKNOWN_FACILITY` without rolling back Rows 2–3 |
