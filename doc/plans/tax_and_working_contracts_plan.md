# Implementation Plan: Tax & Social Insurance Module (`/tax`), `WorkingContract`, `SalaryPeriod`, `SpecialPayment`, and `FreelanceSession` / `WorkingSession` Split

## Confirmed Scope & Decisions
1. **Pay Models on `SalaryPeriod` + Overtime & Special Payments**:
   - `SalaryPeriod` supports both `HOURLY` (hourly wage × logged net hours) and `MONTHLY_FIXED` (fixed monthly gross salary across the selected period).
   - Dedicated **`SpecialPayment`** (`special_payment`) entity supports **overtime compensation** (`OVERTIME_PAYOUT`, optionally computed from `overtime_hours × rate × multiplier` or entered as a gross amount) and **special payments** (`WEIHNACHTSGELD`, `URLAUBSGELD`, `BONUS`, `OTHER`), distinguishing `einmalbezug = true` (*Sonstiger Bezug*, `§ 39b Abs. 3 EStG` + annualized BBG) vs. `einmalbezug = false` (*laufender Arbeitslohn*).
2. **Tax Engine Scope (Phase 1)**: **Brutto → Netto payroll deductions** (`Lohnsteuer`, `Solidaritätszuschlag`, `Kirchensteuer`, `RV`, `KV`, `PV`, `AV`, plus optional self-paid student KV/PV). Structured cleanly so a full annual income tax return / `Werbungskosten` calculator can be layered on later.
3. **German Payroll Rules (DB-Backed `tax_year_parameters` Table)**:
   - Statutory numeric parameters for **2025, 2026, and 2027** are stored in a PostgreSQL `tax_year_parameters` table (pre-seeded in baseline schemas and migration, editable via `/tax` or MCP without redeploying), while the calculation formulas (`§ 32a EStG`, `§ 39b Abs. 3 EStG` *Einmalbezug*, `Midijob` sliding scale `F`, `Werkstudentenprivileg`, `Minijob`, child-dependent `PV`, `Sachsen` PV split) live in `PayrollTaxService.java`.
4. **Employment vs. Freelance Separation**:
   - Existing `WorkingSession` is renamed to **`FreelanceSession`** (`/freelance-sessions`, `FREELANCE` discriminator, `freelance_session` table) preserving all current freelance billing logic.
   - New **`WorkingSession`** (`/working-sessions`, `WORKING` discriminator, `working_session` table) links to an active `WorkingContract` and freezes its resolved `SalaryPeriod`.
   - **`/salary`** covers **Employment only** (`WorkingSession` + `WorkingContract` / `SalaryPeriod` + `SpecialPayment`); Freelance stays in `/freelance-sessions` and `/sessions?type=FREELANCE`.
5. **Salary Period Resolution**: When logging a `WorkingSession` (including retroactively), automatically resolve the `SalaryPeriod` covering `session.start.toLocalDate()` (falling back to the contract's currently active period) and freeze `salary_period_id` on the session.
6. **Self-Paid Student KV/PV**: Under `employment_type = WERKSTUDENT`, `WorkingContract` supports an optional `self_paid_student_kv_pv_monthly` amount displayed as net-cash outflow and factored into `Vorsorgepauschale`.

> [!TIP]
> An interactive UI mockup of `/tax` and `/working-contracts` is available in [`tax_and_contracts_mockup.html`](file:///home/simon/.gemini/antigravity/brain/91cabee8-a6af-4f8d-9129-90c119c66f24/tax_and_contracts_mockup.html).

---

## Architectural Trade-Off: DB Table (`tax_year_parameters`) vs. Java-Only Constants

| Aspect | Java-Only (`GermanTaxParameters.java`) | DB-Backed (`tax_year_parameters` table) *(Selected)* |
|---|---|---|
| **Annual Updates (2027, 2028, …)** | Requires editing Java code, rebuilding, and redeploying the JAR whenever Bundestag finalizes new `Grundfreibetrag`, `BBG`, or `Minijob` limits. | Add or edit a year's row directly via `/tax` UI, SQL, or MCP tool with **zero redeployment**. |
| **Formula Structural Changes** | Both formula and constants live together in Java. | Formulas (`§ 32a EStG` zones, Midijob `F`, `Einmalbezug`) remain in type-safe Java (`PayrollTaxService`); numeric constants live in PostgreSQL. |
| **Auditability & Data Integrity** | Compile-time immutable; cannot be accidentally mutated at runtime. | Primary key `tax_year INT` with `CHECK` constraints and pre-seeded authoritative rows (2025, 2026, 2027); fallback to latest configured year if a future year is queried. |
| **Testing** | Zero DB dependency for pure unit tests. | `PayrollTaxService` accepts a `TaxYearParameters` entity/object directly, so unit tests remain 100% pure/fast while ITs verify DB loading. |

**Decision**: Use a **hybrid DB-backed `tax_year_parameters` table** seeded with 2025, 2026, and 2027 statutory values, paired with a pure calculation service (`PayrollTaxService`) that accepts `TaxYearParameters` as input.

---

## 1. Database Schema & Transactional Migration (`migration_2026-12-21.sql`)

Synchronized across [`enums.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/enums.sql), [`tables.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/tables.sql), [`init.sql`](file:///home/simon/code/eclipse/slm/init.sql), [`schema-init.sql`](file:///home/simon/code/eclipse/slm/src/test/resources/schema-init.sql), plus transactional migration `src/main/resources/migration_2026-12-21.sql` (`BEGIN;` ... `COMMIT;`):

### New PostgreSQL Enums
- `employment_type`: `'REGULAR'`, `'WERKSTUDENT'`, `'MINIJOB'`, `'MIDIJOB'` *(no separate `werkstudentenprivileg` boolean — `WERKSTUDENT` is the single source of truth)*
- `pay_type`: `'HOURLY'`, `'MONTHLY_FIXED'`
- `special_payment_type`: `'WEIHNACHTSGELD'`, `'URLAUBSGELD'`, `'BONUS'`, `'OVERTIME_PAYOUT'`, `'OTHER'`
- `health_insurance_type`: `'GKV'`, `'PKV'`, `'NONE'`
- `care_insurance_type`: `'GPV'`, `'PPV'`, `'NONE'`
- `pension_insurance_type`: `'GRV'`, `'MINIJOB_OPT_OUT'`, `'NONE'`

### New Tables
1. **`tax_year_parameters`** (`tax_year INTEGER PRIMARY KEY`):
   - Income tax constants: `grundfreibetrag`, `zone2_limit`, `zone3_limit`, `zone4_limit`, `werbungskostenpauschale`, `sonderausgabenpauschale`, `soli_rate_pct`, `soli_freigrenze_single`, `kist_rate_low_pct` (8.00%), `kist_rate_high_pct` (9.00%).
   - Social insurance constants: `minijob_limit_monthly`, `midijob_limit_monthly`, `midijob_factor_f`, `bbg_kv_pv_monthly`, `bbg_rv_av_monthly`, `rv_total_rate_pct`, `rv_minijob_employee_rate_pct`, `av_total_rate_pct`, `gkv_base_rate_pct`, `gpv_base_rate_pct`, `gpv_childless_surcharge_pct`, `gpv_child_discount_pct`.
   - Pre-seeded with authoritative rows for **2025**, **2026**, and **2027** (`INSERT ... ON CONFLICT (tax_year) DO NOTHING`).
2. **`working_contract`** (`id UUID PRIMARY KEY DEFAULT uuidv7()`):
   - `employer_id BIGINT NOT NULL REFERENCES employer(id)`
   - `title TEXT NOT NULL` (e.g. `"Werkstudent Software Dev"`, `"Minijob Café"`)
   - `start_date DATE NOT NULL`, `end_date DATE` (`NULL` = ongoing), `active BOOLEAN NOT NULL DEFAULT TRUE`
   - `employment_type employment_type NOT NULL DEFAULT 'REGULAR'`
   - `tax_class SMALLINT NOT NULL DEFAULT 1` (`CHECK (tax_class BETWEEN 1 AND 6)`)
   - `minijob_pauschalsteuer BOOLEAN NOT NULL DEFAULT FALSE` (2% employer flat tax → €0 employee Lohnsteuer)
   - `church_tax BOOLEAN NOT NULL DEFAULT FALSE`
   - `federal_state TEXT NOT NULL DEFAULT 'BY'` (`BY`/`BW` → 8% KiSt, others → 9%; `SN` → Saxony PV split)
   - `children_count SMALLINT NOT NULL DEFAULT 0`, `childless_over_23 BOOLEAN NOT NULL DEFAULT FALSE`
   - `health_insurance_type health_insurance_type NOT NULL DEFAULT 'GKV'`
   - `gkv_zusatzbeitrag_pct NUMERIC(5, 2) DEFAULT 2.50`
   - `pkv_monthly_employee NUMERIC(10, 2)`
   - `care_insurance_type care_insurance_type NOT NULL DEFAULT 'GPV'`
   - `ppv_monthly_employee NUMERIC(10, 2)`
   - `pension_insurance_type pension_insurance_type NOT NULL DEFAULT 'GRV'`
   - `self_paid_student_kv_pv_monthly NUMERIC(10, 2)` (optional when `employment_type = 'WERKSTUDENT'`)
   - `weekly_hours NUMERIC(5, 2)`, `notes TEXT`
3. **`salary_period`** (`id UUID PRIMARY KEY DEFAULT uuidv7()`):
   - `working_contract_id UUID NOT NULL REFERENCES working_contract(id) ON DELETE CASCADE`
   - `pay_type pay_type NOT NULL DEFAULT 'HOURLY'`
   - `hourly_rate NUMERIC(10, 2)` (required when `HOURLY`)
   - `monthly_gross NUMERIC(12, 2)` (required when `MONTHLY_FIXED`)
   - `valid_from DATE NOT NULL`, `valid_to DATE` (`NULL` = currently active)
   - `notes TEXT`
   - Partial unique index `CREATE UNIQUE INDEX uq_salary_period_active_per_contract ON salary_period (working_contract_id) WHERE valid_to IS NULL;` enforcing **at most one active `salary_period` per `working_contract`**.
4. **`special_payment`** (`id UUID PRIMARY KEY DEFAULT uuidv7()`):
   - `working_contract_id UUID NOT NULL REFERENCES working_contract(id) ON DELETE CASCADE`
   - `payment_type special_payment_type NOT NULL` (`WEIHNACHTSGELD`, `URLAUBSGELD`, `BONUS`, `OVERTIME_PAYOUT`, `OTHER`)
   - `payment_date DATE NOT NULL`
   - `gross_amount NUMERIC(12, 2) NOT NULL CHECK (gross_amount >= 0)`
   - `overtime_hours NUMERIC(6, 2)` (optional, for `OVERTIME_PAYOUT` transparency)
   - `einmalbezug BOOLEAN NOT NULL DEFAULT TRUE` (`TRUE` for Weihnachtsgeld/Urlaubsgeld/Bonus → `§ 39b Abs. 3 EStG` + annualized BBG; `FALSE` for regular monthly overtime payout)
   - `description TEXT`

### Non-Destructive Rename & New `working_session` Table
In `migration_2026-12-21.sql`:
1. `ALTER TABLE working_session RENAME TO freelance_session;`
2. `UPDATE session SET session_type = 'FREELANCE' WHERE session_type = 'WORKING';`
3. Create new `working_session`:
   ```sql
   CREATE TABLE working_session (
       id UUID PRIMARY KEY REFERENCES session(id) ON DELETE CASCADE,
       working_contract_id UUID NOT NULL REFERENCES working_contract(id) ON DELETE RESTRICT,
       salary_period_id UUID NOT NULL REFERENCES salary_period(id) ON DELETE RESTRICT,
       project TEXT,
       task_category TEXT
   );
   ```

---

## 2. Domain Entities & Repositories (`de.oberamsystems.slm.model`)
All entities remain mutable JavaBeans (ADR 002) with UUIDv7 PKs (except `TaxYearParameters` keyed by `Integer taxYear`) and JSpecify `@Nullable` annotations (0 NullAway warnings):
- **`TaxYearParameters.java`** + `TaxYearParametersRepository.java`
- **`FreelanceSession.java`** (`@Table(name = "freelance_session")`, `@DiscriminatorValue("FREELANCE")`) + `FreelanceSessionRepository.java`
- **`WorkingContract.java`** + `WorkingContractRepository.java`
- **`SalaryPeriod.java`** + `SalaryPeriodRepository.java`
- **`SpecialPayment.java`** + `SpecialPaymentRepository.java`
- **`WorkingSession.java`** (`@Table(name = "working_session")`, `@DiscriminatorValue("WORKING")`) + `WorkingSessionRepository.java`
- Both `FreelanceSession` and `WorkingSession` belong to the **Productivity** pillar in [`SessionController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/SessionController.java) and [`McpSessionTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpSessionTools.java) (ADR 011 / ADR 012).

---

## 3. German Payroll Tax & Social Insurance Engine (`de.oberamsystems.slm.service`)

### `PayrollTaxService.java`
Loads `TaxYearParameters` for the target year (falling back to the latest available year) and computes Brutto → Netto per `WorkingContract` across the selected `SalaryTimeRange`:
1. **Regular Gross (`laufender Arbeitslohn`)**:
   - `HOURLY` periods: `sum(netDuration × period.hourlyRate)` for `WorkingSession`s in period + any `special_payment` with `einmalbezug = false` (e.g. monthly overtime payout).
   - `MONTHLY_FIXED` periods: fixed monthly gross prorated/multiplied by active months in the selected period + any `einmalbezug = false` overtime payouts.
2. **One-Time Special Payments (`einmalbezug = true`, e.g. Weihnachtsgeld / Urlaubsgeld / Bonus)**:
   - **Income Tax (`§ 39b Abs. 3 EStG`)**: Computed via the statutory annual difference method:
     $$\text{LSt}_{\text{Einmalbezug}} = \text{JahresLSt}(\text{JahresBrutto} + \text{Einmalbezug}) - \text{JahresLSt}(\text{JahresBrutto})$$
     plus proportional `Solidaritätszuschlag` and `Kirchensteuer`.
   - **Social Insurance**: Checked against the **annualized BBG** (`anteilige Jahres-BBG`) up to the payment month so contributions don't exceed statutory annual caps.
3. **Employment-Type Rules**:
   - **`MINIJOB`**: KV/PV/AV = €0.00; RV = `rv_minijob_employee_rate_pct` (3.6%) unless `MINIJOB_OPT_OUT`; Lohnsteuer = €0.00 if `minijobPauschalsteuer = true` (otherwise regular tax class).
   - **`WERKSTUDENT`**: Employer payroll KV/PV/AV = €0.00; RV = full employee share (with Midijob `Übergangsbereich` sliding scale if gross falls in `(minijobLimit, midijobLimit]`); Lohnsteuer / Soli / KiSt with `Vorsorgepauschale` (incorporating RV + optional `selfPaidStudentKvPvMonthly`). Displays `selfPaidStudentKvPvMonthly` as an explicit post-payroll net-cash line ("Net After Student KV/PV").
   - **`REGULAR` / `MIDIJOB`**: Full RV, AV, KV (`GKV` capped at KV BBG or `PKV` fixed), PV (`GPV` capped at KV BBG with child count & Saxony rules, or `PPV` fixed), automatically applying the statutory Midijob sliding scale (`Übergangsbereich` factor `F`) when `minijobLimit < monthlyGross <= midijobLimit`.
4. **Multi-Contract Aggregation**: Evaluates each active contract individually using its own `taxClass` and SV rules, then aggregates Gross (Regular + Special Payments), Taxes, Social Insurance, Self-Paid Student KV/PV, and Net Pay across all selected contracts.

### `WorkingContractService.java` & Updated `SalaryService.java`
- `WorkingContractService`: CRUD for `WorkingContract`, atomic `addSalaryPeriod(contractId, ...)` (closes previous active period and opens the new one), CRUD for `SpecialPayment` (Weihnachtsgeld, Urlaubsgeld, Bonus, Overtime Payout), and `resolveSalaryPeriodForDate(contractId, LocalDate)`.
- `SalaryService`: Updated to calculate **Employment** gross earnings (`WorkingSession` regular hours + `MONTHLY_FIXED` salary + `SpecialPayment`s) for `/salary`, with duration pills and breakdown by Employer/Contract.

---

## 4. UI & Navigation
1. **Finance Management Hub ([`finance-management.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/finance-management.html))**:
   - Add **Tax & Deductions** tile (`/tax`), link to **Working Contracts** (`/working-contracts`), and keep **Freelance Sessions** (`/freelance-sessions`) accessible alongside **Working Sessions** (`/working-sessions`).
2. **Tax & Payroll Page (`/tax`, `tax.html`)**:
   - Duration range picker (`SalaryTimeRange`) + Contract filter (`All Contracts` or specific contract).
   - KPI row: **Gross Salary (incl. Special Payments)**, **Payroll Taxes (LSt + Soli + KiSt)**, **Social Insurance (RV + KV + PV + AV)**, **Estimated Net Pay** (plus **Net After Student KV/PV** when applicable).
   - Per-contract Brutto → Netto itemized breakdown (separating regular gross vs. `Einmalbezug` special payments / overtime payouts), plus a collapsible **Tax Year Parameters (2025–2027)** reference/editor modal backed by `tax_year_parameters`.
3. **Working Contracts, Salary Periods & Special Payments (`/working-contracts`, `working-contracts.html`)**:
   - Create/edit/deactivate `WorkingContract` (employer, `employment_type`, tax class, church tax, state, children, GKV/PKV/NONE, GPV/PPV/NONE, RV, self-paid student KV/PV).
   - Inline **Salary Periods** history per contract with **"+ Add Wage Increase"** modal.
   - Inline **Special Payments & Overtime Payouts** section per contract with **"+ Add Special Payment / Overtime"** modal (auto-computes `overtime_hours × active hourly_rate` when `OVERTIME_PAYOUT` is selected, with editable gross amount and `Einmalbezug` toggle).
4. **Sessions Hub (`/sessions`), `/working-sessions`, and `/freelance-sessions`**:
   - Rename current `working-sessions.html` → `freelance-sessions.html` (`/freelance-sessions`) and update `sessions.html` to distinguish **Freelance** (`FREELANCE`) and **Working** (`WORKING`).
   - New `working-sessions.html` (`/working-sessions`) and `#form-working` in `sessions.html`: select an active `WorkingContract` (displaying its active `SalaryPeriod` rate/type), start/end/break, optional project & task category.

---

## 5. MCP Tools (`AGENTS.md` Rule 9) & Documentation
- Update [`McpSessionTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpSessionTools.java):
  - Rename legacy freelance tools to `getRecentFreelanceSessions` / `logFreelanceSession`.
  - Add contract-backed `getRecentWorkingSessions` / `logWorkingSession(workingContractId, start, end, ...)`.
  - Update `getSalarySummary` for employment contracts (including special payments & overtime payouts).
- Add **`McpTaxTools.java`** and register it in [`McpServerConfig.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpServerConfig.java):
  - `listWorkingContracts`, `createWorkingContract`, `addSalaryPeriod`, `logSpecialPayment`, `getPayrollTaxSummary(range, contractId)`, `listTaxYearParameters`.
- Document architectural decisions in **ADR 043** in [`DECISIONS.md`](file:///home/simon/code/eclipse/slm/DECISIONS.md) and update [`CHANGELOG.md`](file:///home/simon/code/eclipse/slm/CHANGELOG.md).

---

## 6. Verification Plan
- **Unit Tests**: `PayrollTaxServiceTest.java` covering Regular (GKV/GPV & PKV/PPV), `WERKSTUDENT` (with & without self-paid student KV/PV), `MINIJOB` (with & without RV opt-out and 2% Pauschalsteuer), `MIDIJOB` sliding scale, BBG caps, `Einmalbezug` (`Weihnachtsgeld` via `§ 39b Abs. 3 EStG` + annualized BBG), regular overtime payout (`einmalbezug = false`), multi-contract (StKl I + Minijob & StKl I + StKl VI), and 2025 vs. 2026 DB parameter rows.
- **Integration Tests**: `TaxAndWorkingContractIT.java` (extending `AbstractIntegrationTest`, `@Transactional`) testing `tax_year_parameters` seeding, contract creation, wage-increase period rollover (freezing historical sessions' `salary_period_id`), retroactive session logging, special payments & overtime payouts, `/tax`, `/working-contracts`, `/working-sessions`, `/freelance-sessions`, `/salary`, and MCP tools.
- Update existing session tests (`SessionHierarchyIT`, `SessionHubIT`, `SessionControllerTest`, `SlmChatServiceTest`, `SalaryIT`) for the `FreelanceSession` / `WorkingSession` split.
- Run `./gradlew test -x jacocoTestReport` with 0 NullAway warnings.
