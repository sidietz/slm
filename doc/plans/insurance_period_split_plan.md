# Architectural Analysis & Plan: Splitting Health & Care Insurance (`insurance_period`) from `working_contract`

## Verdict: **Yes — Strongly Recommended**

Extracting GKV/PKV & GPV/PPV into a separate, person-level, time-versioned **`insurance_period`** entity is both **domain-accurate for German payroll** and **architecturally cleaner** than storing insurance fields on `working_contract`.

---

## Why Splitting Makes Sense

1. **Insurance Belongs to the Person, Not the Contract**:
   - In Germany, you hold **one** health & care insurance membership at any point in time (e.g. *Techniker Krankenkasse (TK)*, *AOK Bayern*, or a *PKV* tariff), regardless of whether you have 1, 2, or 3 concurrent contracts or switch employers.
   - Keeping KV/PV on `working_contract` duplicates those fields across every contract and creates a subtle multi-contract bug: if you have a **Werkstudent** job *and* a **Minijob**, person-level self-paid student KV/PV should only be counted **once per month**, not per contract.
2. **Annual `Zusatzbeitrag` Changes & Switching Krankenkassen (`AOK` ↔ `TK`)**:
   - German GKVs adjust their `Zusatzbeitrag` almost every January 1st (and occasionally mid-year), and switching from e.g. AOK to TK happens independently of your employer.
   - With fields on `working_contract`, updating `gkv_zusatzbeitrag_pct` either **overwrites and corrupts historical 2025/2026 payroll calculations** (`LAST_YEAR` / `TOTAL`), or forces you to terminate and recreate an unchanged employment contract.
   - A time-versioned `insurance_period` (`valid_from`, `valid_to`, with partial unique index `WHERE valid_to IS NULL`) mirrors `salary_period` and preserves exact historical rates for every past month.
3. **Clean Domain Boundary (What Stays on `working_contract`)**:
   - **Stays on `working_contract`** (genuinely contract/workplace-specific in German payroll law):
     - `employer_id`, `title`, `start_date`, `end_date`, `active`, `employment_type` (`REGULAR` / `WERKSTUDENT` / `MINIJOB` / `MIDIJOB`)
     - `tax_class` (1–6 — e.g. main job StKl I, second job StKl VI) & `minijob_pauschalsteuer`
     - `federal_state` (German `Lohnsteuer`, `Kirchensteuer` 8% vs 9%, and the Saxony PV split are governed by the **workplace state** / *Betriebsstätte*, not residence!)
     - `pension_insurance_type` (`GRV` / `MINIJOB_OPT_OUT` / `NONE` — Minijob RV-Befreiung is per contract)
     - `church_tax`, `children_count`, `childless_over_23` (can remain on `working_contract` for now, or move later if a full personal Tax Profile is added for annual ESt)
   - **Moves to `insurance_period`** (person-level, time-versioned):
     - `provider_name` (e.g. `"Techniker Krankenkasse (TK)"`, `"AOK Bayern"`, `"Debeka PKV"`)
     - `health_insurance_type` (`GKV` / `PKV` / `NONE`), `gkv_zusatzbeitrag_pct`, `pkv_monthly_employee`
     - `care_insurance_type` (`GPV` / `PPV` / `NONE`), `ppv_monthly_employee`
     - `self_paid_student_kv_pv_monthly` (for Werkstudent / student GKV)
     - `valid_from DATE NOT NULL`, `valid_to DATE` (`NULL` = currently active), `notes TEXT`

---

## Trade-Offs

| Pros | Cons / Mitigations |
|---|---|
| Accurate historical payroll across annual `Zusatzbeitrag` hikes & AOK ↔ TK switches. | One extra table (`insurance_period`) and a compact UI section on `/working-contracts` (or `/tax`). |
| No contract recreation needed when changing Krankenkasse or switching GKV ↔ PKV. | `PayrollTaxService` needs a sensible fallback if no `insurance_period` covers a historical month (falls back to earliest/active period or default GKV 2.50%). |
| Eliminates double-counting of self-paid student KV/PV when holding multiple concurrent contracts. | Requires a small idempotent migration (`migration_2026-12-22.sql`) moving existing KV/PV columns from `working_contract` to `insurance_period`. |

---

## Proposed Refactoring Plan (If Approved)

### 1. Schema & Migration (`migration_2026-12-22.sql`)
- Add `insurance_period` table to [`tables.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/tables.sql), [`init.sql`](file:///home/simon/code/eclipse/slm/init.sql), and [`schema-init.sql`](file:///home/simon/code/eclipse/slm/src/test/resources/schema-init.sql):
  ```sql
  CREATE TABLE insurance_period (
      id UUID PRIMARY KEY DEFAULT uuidv7(),
      provider_name TEXT NOT NULL,
      health_insurance_type health_insurance_type NOT NULL DEFAULT 'GKV',
      gkv_zusatzbeitrag_pct NUMERIC(5, 2) DEFAULT 2.50,
      pkv_monthly_employee NUMERIC(10, 2),
      care_insurance_type care_insurance_type NOT NULL DEFAULT 'GPV',
      ppv_monthly_employee NUMERIC(10, 2),
      self_paid_student_kv_pv_monthly NUMERIC(10, 2),
      valid_from DATE NOT NULL,
      valid_to DATE,
      notes TEXT
  );
  CREATE UNIQUE INDEX uq_insurance_period_active ON insurance_period ((1)) WHERE valid_to IS NULL;
  ```
- Drop the 6 moved KV/PV columns from `working_contract` (`health_insurance_type`, `gkv_zusatzbeitrag_pct`, `pkv_monthly_employee`, `care_insurance_type`, `ppv_monthly_employee`, `self_paid_student_kv_pv_monthly`).
- In transactional `migration_2026-12-22.sql` (`BEGIN;` ... `COMMIT;`): create `insurance_period`, backfill one initial active `insurance_period` from the most recent active `working_contract` if any exists, then drop the 6 columns from `working_contract`.

### 2. Model, Service & Payroll Engine
- Add `InsurancePeriod.java` + `InsurancePeriodRepository.java` (`findAllByOrderByValidFromDesc()`, `findByValidToIsNull()`).
- Add `InsurancePeriodService.java` (list history, `addInsurancePeriod(...)` which atomically closes the previous active period on `validFrom.minusDays(1)` and activates the new one, and `resolveForDate(LocalDate)`).
- Update [`PayrollTaxService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/PayrollTaxService.java) to resolve the `InsurancePeriod` for each `YearMonth` being calculated (showing the active provider name e.g. `TK (2.45%)` in the `/tax` breakdown, and deducting `selfPaidStudentKvPvMonthly` **once per month** at the person/summary level when a Werkstudent contract is active rather than per contract).

### 3. UI & MCP Tools
- Add a **"Health & Care Insurance History (GKV / PKV)"** card at the top of [`working-contracts.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/working-contracts.html) with **"+ Switch Provider / Update Zusatzbeitrag"** modal (pre-filling `providerName`, `GKV`/`PKV`, `Zusatzbeitrag %`, etc.), and simplify the New Working Contract modal by removing the duplicated KV/PV fields.
- Add `listInsurancePeriods` and `addInsurancePeriod` tools to [`McpTaxTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpTaxTools.java) and simplify `createWorkingContract`.
- Update `PayrollTaxServiceTest.java`, `TaxAndWorkingContractIT.java`, **ADR 043** (or add **ADR 044**), and [`CHANGELOG.md`](file:///home/simon/code/eclipse/slm/CHANGELOG.md).
