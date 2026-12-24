# Implementation Plan: Finance Management Rename & `/salary` Module

## Goal
1. Rename **Spend Management** (`/spend-management`) to **Finance Management** (`/finance-management`) across the dashboard, navigation headers, security config, and tests (keeping a `/spend-management` redirect for backwards compatibility).
2. Add a new **Salary** tile on **Finance Management** linking to `/salary`.
3. Build `/salary` with a duration range picker modeled after `/sessions` (`This Month`, `Last Month`, `This Quarter`, `Last Quarter`, `This Year`, `Last Year`, `Total`) that calculates and displays the sum of `billable_hours × hourly_rate` across all billable `WorkingSession` records in the selected period.

> [!TIP]
> An interactive UI mockup is available alongside this plan in [`salary_ui_mockup.html`](file:///home/simon/.gemini/antigravity/brain/91cabee8-a6af-4f8d-9129-90c119c66f24/salary_ui_mockup.html) — switch between `/salary` and `/finance-management`, click the duration pills, and test the Employer filter and Non-billable toggle to refine the layout before implementation.

---

## Confirmed Design Decisions
- **Duration Basis**: Use `netDuration` (excluding breaks; falling back to `duration - breakDuration` if needed, clamped to `>= 0`).
- **Employer Filter & Breakdown**: Include both the Employer filter dropdown (sorted alphabetically) and the **Breakdown by Employer** proportional share card.
- **Non-Billable Sessions**: Hide non-billable working sessions by default, with a toggle (`includeNonBillable=true`) to display them dimmed at `€0.00` without affecting billable totals.
- **Legacy Route**: Keep `/spend-management` redirecting (`redirect:/finance-management`) for backwards compatibility while updating all internal links and templates to `/finance-management`.

---

## Proposed Architecture & Changes

### 1. Rename Spend Management → Finance Management
- **Controller**: Rename [`SpendManagementController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/SpendManagementController.java) to `FinanceManagementController.java`:
  - `@GetMapping("/finance-management")` → returns `"finance-management"`.
  - `@GetMapping("/spend-management")` → returns `"redirect:/finance-management"` so existing bookmarks continue working seamlessly.
- **Template**: Rename [`spend-management.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/spend-management.html) → `finance-management.html`:
  - Update title and hero header to **Finance Management**.
  - Add the new **Salary** tile (`/salary`, `bi-cash-stack` / `€`, `border-success` accent) alongside **Accounting**, **Working Sessions**, **Purchases**, and **Contracts** in a clean responsive grid (`col-md-6 col-lg-4` or 5-tile layout).
- **Navigation & Back-Links**:
  - Update [`index.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/index.html) card title to **Finance Management** and link to `/finance-management`.
  - Update header back-links from `/spend-management` ("Spend Management" / "Spend Dashboard") to `/finance-management` ("Finance Management" / "Finance Dashboard") in:
    - [`accounting.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/accounting.html)
    - [`purchases.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/purchases.html)
    - [`contracts.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/contracts.html)
    - [`contractors.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/contractors.html)
    - [`employers.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/employers.html)
    - [`vendors.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/vendors.html)
- **Security**: Update [`SecurityConfig.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/SecurityConfig.java) to permit `/finance-management`, `/spend-management`, `/salary`, and `/salary/**`.

---

### 2. Duration Range Utility (`SalaryTimeRange.java`)
Create `de.oberamsystems.slm.util.SalaryTimeRange` following the exact pattern of [`SessionTimeRange.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/util/SessionTimeRange.java) using `TimeZoneConfig.getZoneId()`:

| Enum Value | Display Label | Date Window (`[startInclusive, endExclusive)`) |
|---|---|---|
| `THIS_MONTH` *(default)* | This Month | 1st of current month → tomorrow `00:00` |
| `LAST_MONTH` | Last Month | 1st of previous month → 1st of current month `00:00` |
| `THIS_QUARTER` | This Quarter | 1st of current calendar quarter (`Jan/Apr/Jul/Oct 1`) → tomorrow `00:00` |
| `LAST_QUARTER` | Last Quarter | 1st of previous calendar quarter → 1st of current quarter `00:00` |
| `THIS_YEAR` | This Year | `Jan 1` of current year → tomorrow `00:00` |
| `LAST_YEAR` | Last Year | `Jan 1` of previous year → `Jan 1` of current year `00:00` |
| `TOTAL` | Total | Unbounded (`All Time`) |

---

### 3. Salary Calculation & Controller (`SalaryController.java` + `salary.html`)
No database schema changes are needed — all required fields already exist on [`WorkingSession.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/WorkingSession.java) (`billable`, `hourlyRate`, `employer`, `project`, `taskCategory`) and [`Session.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Session.java) (`start`, `end`, `netDuration`, `duration`, `breakDuration`).

- **Exact Calculation Rules (`BigDecimal`)**:
  - Filter `WorkingSessionRepository.findAllByOrderByStartDesc()` (sorted `start DESC` per `AGENTS.md` Rule 8.3) by `SalaryTimeRange.matches(ws.getStart(), now)` and optional `employerId`.
  - Compute each session's billable net duration: prefer `ws.getNetDuration()`, falling back to `ws.getDuration().minus(breakDuration)` if needed (clamped to `>= 0`).
  - Convert seconds to decimal hours with high intermediate precision (`scale = 6`, `RoundingMode.HALF_UP`) and multiply by `hourlyRate`:
    $$\text{sessionEarnings} = \left(\frac{\text{netSeconds}}{3600}\right) \times \text{hourlyRate}$$
    rounded to 2 decimal places (`HALF_UP`) for display and summation.
  - Only sessions with `Boolean.TRUE.equals(ws.getBillable())` and a non-null `hourlyRate` contribute to **Total Earnings**.
- **UI Components in `src/main/resources/templates/salary.html`**:
  1. **Header**: Standard SLM layout header with back-link to `/finance-management` and quick link to `/working-sessions`.
  2. **Duration Picker Bar**: Pill tabs matching `/sessions` + active date-window badge (`dd.MM.yyyy – dd.MM.yyyy` / `All Time`).
  3. **Filter Bar**: Optional **Employer** filter dropdown (sorted alphabetically per Rule 8.4) + toggle to include/exclude non-billable sessions in the table.
  4. **KPI Row (4 Cards)**:
     - **Total Earnings (Gross)** (`€ X,XXX.XX`)
     - **Billable Hours** (`XX.XX h` + `Xh Ym`)
     - **Effective Avg. Rate** (`€ XX.XX / h`)
     - **Billable Sessions** (count + indicator if any billable session is missing an hourly rate)
  5. **Employer Breakdown Card**: Horizontal share bars showing each employer's sessions, hours, subtotal, and % of period earnings.
  6. **Working Sessions Table**: Date/time, Employer/Project, Category, Net Hours, Hourly Rate, Earnings (`€`), and Billable badge, with a `<tfoot>` period total row.

---

### 4. MCP Tool Synchronization (`AGENTS.md` Rule 9)
- Add `getSalarySummary(@Nullable String range, @Nullable Long employerId)` to [`McpSessionTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpSessionTools.java) returning the selected period window, total earnings, total billable hours, effective average rate, employer breakdown, and per-session summary (with `@Nullable` annotations for 0 NullAway warnings).

---

### 5. Verification & Documentation
- **Unit Tests**: `SalaryTimeRangeTest.java` verifying all 7 range boundaries (including quarter/year rollovers and leap years).
- **Integration Tests**: `SalaryIT.java` (extending `AbstractIntegrationTest`) verifying `/finance-management`, `/spend-management` redirect, `/salary` across duration ranges, billable vs. non-billable exclusion, `BigDecimal` calculation accuracy, and `McpSessionTools.getSalarySummary`.
- **Update Existing Tests**: [`ManagementControllersTest.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/controller/ManagementControllersTest.java), [`DashboardAndManagementIT.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/DashboardAndManagementIT.java), [`AccountingIT.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/AccountingIT.java).
- **Run Full Test Suite**: `./gradlew test -x jacocoTestReport -x compileAotTestJava`.
- **Living Documentation**: Update [`CHANGELOG.md`](file:///home/simon/code/eclipse/slm/CHANGELOG.md).
