# Implementation Plan — Part 2: Cross-Module Integrations (`I1`–`I5`)

Based on [`doc/future/slm_roadmap_and_improvements.md`](file:///home/simon/code/eclipse/slm/doc/future/slm_roadmap_and_improvements.md), Part 2 closes the remaining cross-module silos across **Finance**, **Daily Scheduling**, and **Nextcloud CalDAV**.

Because these 5 integrations span ~25 files and introduce new database tables, this plan splits execution into **two cleanly verifiable phases**:
- **Phase 2A — Finance & Bookkeeping Automation (`I1` + `I2` + `I5`)**: Single transactional schema migration (`migration_2026-12-25_3.sql`) + ADR 050.
- **Phase 2B — Unified Daily Briefing & Calendar Power-Up (`I3` + `I4`)**: Zero schema changes + ADR 051.

---

## Phase 2A — Finance & Bookkeeping Automation (`I1`, `I2`, `I5`)

### Schema Synchronization & Migration (`migration_2026-12-25_3.sql`)
Synchronized across [`tables.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/tables.sql), [`init.sql`](file:///home/simon/code/eclipse/slm/init.sql), [`schema-init.sql`](file:///home/simon/code/eclipse/slm/src/test/resources/schema-init.sql), and transactional [`migration_2026-12-25_3.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/migration_2026-12-25_3.sql) (`BEGIN;` ... `COMMIT;`):

1. **`I1` (Refuelings ↔ Accounting)**:
   - `ALTER TABLE refueling ADD COLUMN IF NOT EXISTS accounting_transaction_id UUID REFERENCES accounting_transaction(id) ON DELETE SET NULL;` (+ index `idx_refueling_accounting_tx`).
   - `CREATE TABLE IF NOT EXISTS refueling_account_mapping`:
     - `mapping_key TEXT PRIMARY KEY` (e.g. `DEFAULT`, or per-`FuelType` override such as `ELECTRICITY` / `DIESEL`)
     - `account_full_name TEXT NOT NULL`
     - `default_payment_account_full_name TEXT`
     - Pre-seeded idempotently (`ON CONFLICT DO NOTHING`): `DEFAULT` → `Aufwendungen:Fahrtkosten:Auto:Benzin` (exact path from [`GCCA.csv`](file:///home/simon/code/eclipse/slm/src/main/resources/accounting/GCCA.csv)), payment → `Aktiva:Barvermögen:Girokonto`.
2. **`I2` (Payroll ↔ Accounting & Tax Items)**:
   - `CREATE TABLE IF NOT EXISTS payroll_account_mapping`:
     - `component_key TEXT PRIMARY KEY` (`NET_PAY`, `REGULAR_GROSS`, `SPECIAL_GROSS`, `LOHNSTEUER`, `SOLI`, `KIRCHENSTEUER`, `KV`, `PV`, `RV`, `AV`, `STUDENT_KV_PV`)
     - `account_full_name TEXT NOT NULL`
     - Pre-seeded idempotently with exact [`GCCA.csv`](file:///home/simon/code/eclipse/slm/src/main/resources/accounting/GCCA.csv) paths:
       - `NET_PAY` → `Aktiva:Barvermögen:Girokonto`
       - `REGULAR_GROSS` → `Erträge:Gehalt:Gehalt`
       - `SPECIAL_GROSS` → `Erträge:Gehalt:Zulagen`
       - `LOHNSTEUER` → `Aufwendungen:Steuern:Einkommensteuer`
       - `SOLI` → `Aufwendungen:Steuern:Solidaritätszuschlag`
       - `KIRCHENSTEUER` → `Aufwendungen:Steuern:Sonstige`
       - `KV` / `STUDENT_KV_PV` → `Aufwendungen:Versicherungen:Krankenversicherung`
       - `PV` → `Aufwendungen:Steuern:Pflegeversicherung`
       - `RV` → `Aufwendungen:Steuern:Rentenversicherung`
       - `AV` → `Aufwendungen:Steuern:Sozialabgaben`
3. **`I5` (Auto-Post Scheduled Tx & Bank CSV Categorization Rules)**:
   - `ALTER TABLE accounting_scheduled_tx ADD COLUMN IF NOT EXISTS auto_post BOOLEAN NOT NULL DEFAULT FALSE;`
   - `CREATE TABLE IF NOT EXISTS accounting_bank_import_rule`:
     - `id UUID PRIMARY KEY DEFAULT uuidv7()`
     - `name TEXT NOT NULL`
     - `pattern TEXT NOT NULL`
     - `match_type TEXT NOT NULL DEFAULT 'CONTAINS'` (`CONTAINS` | `REGEX`)
     - `direction TEXT NOT NULL DEFAULT 'ANY'` (`ANY` | `EXPENSE` | `INCOME`)
     - `target_account_full_name TEXT NOT NULL`
     - `priority INTEGER NOT NULL DEFAULT 100`
     - `active BOOLEAN NOT NULL DEFAULT TRUE`
     - `created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()`

---

### `I1` — Refuelings (`/refuelings`) ↔ `/accounting`
Follows the exact fiscal-year-agnostic mapping pattern established in [ADR 047](file:///home/simon/code/eclipse/slm/DECISIONS.md#adr-047-bidirectional-car-expenses--accounting-integration-via-fiscal-year-agnostic-category-mappings) (`CarExpenseAccountingService`) and [ADR 048](file:///home/simon/code/eclipse/slm/DECISIONS.md#adr-048-bidirectional-gift-management-gifts--accounting-integration) (`GiftAccountingService`):
- **Service (`RefuelingAccountingService`)**:
  - `bookRefueling(UUID refuelingId, @Nullable String paymentAccountOverride)`: resolves target fiscal book by `fuelingDate.getYear()`, resolves `FuelType`-specific mapping or `DEFAULT` (`Aufwendungen:Fahrtkosten:Auto:Benzin`), posts a balanced 2-split `AccountingTransaction` (memo includes car name, liters, price/L, station), and links `refueling.accountingTransactionId`.
  - `findUnlinkedFuelSplits()`: lists Accounting splits on mapped fuel account(s) not yet linked to any `Refueling` for 1-click import into `/refuelings`.
  - `saveMapping(...)` / `listMappings()`.
- **Controller & UI ([`RefuelingController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/RefuelingController.java), `refuelings.html`)**:
  - **Account Mapping** modal (configure `DEFAULT` and optional per-`FuelType` accounts + default payment account).
  - *"Also book in Accounting"* checkbox on the Add Refueling form.
  - Per-row **Booked** badge (linking to the Accounting account register) or 1-click **Book** button.
  - **Import from Accounting** modal for unlinked fuel splits.
  - Optional *"Also book imported refuelings in Accounting"* checkbox on the Spritmonitor CSV upload form (skipping duplicates / closed fiscal years cleanly with a summary count).
- **MCP Tools ([`McpVehicleTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpVehicleTools.java))**:
  - `bookRefuelingInAccounting`, `listRefuelingAccountMappings`, `setRefuelingAccountMapping`.

---

### `I2` — Payroll (`/tax` & `/salary`) ↔ `/accounting` & `/tax-items`
- **Service (`PayrollAccountingService`)**:
  - Given `(UUID contractId, YearMonth month, @Nullable LocalDate entryDate, boolean markTaxRelevant)`:
    1. Calculates that single month's `PayrollBreakdown` via [`PayrollTaxService`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/PayrollTaxService.java).
    2. Resolves the target fiscal year's `AccountingBook` and looks up mapped accounts from `payroll_account_mapping`.
    3. Builds a **balanced multi-split transaction** (skipping any `0.00` lines):
       - **Credits (negative)**: `REGULAR_GROSS` (`Erträge:Gehalt:Gehalt`), `SPECIAL_GROSS` (`Erträge:Gehalt:Zulagen`)
       - **Debits (positive)**: `NET_PAY` (`Aktiva:Barvermögen:Girokonto`), `LOHNSTEUER`, `SOLI`, `KIRCHENSTEUER`, `KV`, `PV`, `RV`, `AV`
       - Optional separate line (or separate self-paid transaction) if `selfPaidStudentKvPv > 0` (so payroll gross = net + payroll deductions stays exact to the cent!).
       - Sets `tx.num = "PAYROLL-" + month + "-" + shortContractId` so already-booked months are automatically detected and prevented from accidental double-booking (with an explicit override flag if needed).
    4. When `markTaxRelevant = true` (default), sets `taxRelevant = true` on the gross income, tax (`LOHNSTEUER`/`SOLI`/`KIRCHENSTEUER`), and social insurance (`KV`/`PV`/`RV`/`AV`) splits so they appear immediately in `/tax-items` for `/tax-declaration`!
- **Controller & UI ([`TaxController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/TaxController.java), `tax.html`)**:
  - **Account Mapping** modal on `/tax` for all payroll components.
  - **"Book Payslip in Accounting"** button/modal on `/tax` (pick contract + month + entry date + `markTaxRelevant` toggle, with live preview of the exact splits before posting, and a **Booked** badge for already-booked months).
- **MCP Tools ([`McpTaxTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpTaxTools.java))**:
  - `bookMonthlyPayslipInAccounting`, `listPayrollAccountMappings`, `setPayrollAccountMapping`.

---

### `I5` — Auto-Post Scheduled Transactions & Bank CSV Categorization Rules
- **Scheduled Transaction Auto-Posting**:
  - Extend `AccountingScheduledTx` with `boolean autoPost` (preserved during fiscal-year rollover in [`AccountingBookService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/AccountingBookService.java)!).
  - Add `postDueAutoSchedules()` in [`AccountingScheduledService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/AccountingScheduledService.java): finds active schedules in open books with `autoPost = true` and `nextRunDate <= today`, posts them (catching per-schedule errors so one failure never blocks others), and returns a summary list of posted transactions.
  - Add an **Auto-Post** checkbox on creation + toggle button per schedule row in `accounting-scheduled.html`.
  - Wire `postDueAutoSchedules()` into [`MasterScheduler.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/MasterScheduler.java) (runs daily at 06:00 AM).
- **Bank CSV Auto-Categorization Rules**:
  - New `AccountingBankImportRule` entity + `AccountingBankImportRuleRepository` (ordered by `priority ASC, name ASC`) + `AccountingBankImportRuleService` (with safe regex validation on save).
  - Update [`AccountingTransactionCsvService.parseBankStatementCsv(...)`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/AccountingTransactionCsvService.java#L83): evaluate active rules (matching `description + " " + memo` and optional `EXPENSE`/`INCOME` direction) **first** to populate `suggestedCounterAccountId`, falling back to historical description lookup if no rule matches.
  - Add a **Categorization Rules** collapsible panel/modal on `accounting-import.html` (create, toggle active, delete rules, plus quick **"Save as Rule"** from parsed preview rows).
- **MCP Tools ([`McpAccountingTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpAccountingTools.java))**:
  - `listBankImportRules`, `createBankImportRule`, `deleteBankImportRule`, plus `autoPost` parameter support on `createScheduledTransaction`.

---

## Phase 2B — Unified Daily Briefing & Calendar Power-Up (`I3`, `I4`)

### `I3` — Unified Daily Briefing ([`MasterScheduler.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/MasterScheduler.java) + [`index.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/index.html))
- **New `DailyBriefingService`**:
  - Aggregates a `DailyBriefing` record for `today`:
    1. **Today's Events**: Expanded Nextcloud CalDAV events for today (`CalDavSyncService.getExpandedEvents(startOfDay, endOfDay, null)`), merged with any legacy `CalendarEvent`s for today.
    2. **Tasks Due / Overdue**: Open `CalDavTask`s due today or overdue (sorted overdue first, then priority).
    3. **Upcoming Milestones & Birthdays**: `HumanEvent`s within next 7 days.
    4. **Upcoming Medical Appointments**: `Appointment`s within next 7 days.
    5. **Upcoming University Exams**: `Course`s with `examDate` within next 14 days.
    6. **Finance Attention**: Due `AccountingScheduledTx` items (plus count of auto-posted bills from today's run).
    7. **Habits Pending Today**: Active habits not yet logged today (with current streak / last-done date).
- **Upgraded Morning Digest Email**:
  - Add `EmailService.sendDailyBriefingEmail(String subject, DailyBriefing briefing)` rendering new [`src/main/resources/templates/mail/briefing.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/mail/briefing.html) (keeping existing `sendHtmlEmail(String, List<CalendarEvent>)` intact for backward compatibility).
  - Update [`MasterScheduler.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/MasterScheduler.java) (`@Scheduled(cron = "0 0 6 * * *")`):
    1. Execute `accountingScheduledService.postDueAutoSchedules()`.
    2. Build `DailyBriefing` and send the digest email whenever there is at least one event, due/overdue task, milestone, appointment, exam, or due bill.
- **Upgraded Dashboard Homepage ([`IndexController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/IndexController.java) + [`index.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/index.html))**:
  - Add a clean **"Today at a Glance"** 4-card command strip above the module grid:
    - **Today's Schedule** (next/today's CalDAV events → `/calendar`)
    - **Tasks Due / Overdue** (count + top 3 tasks → `/calendar?tab=TASKS`)
    - **Upcoming Milestones & Appointments** (birthdays, doctor visits, exams → `/human-events` / `/appointments` / `/courses`)
    - **Finance & Habits** (due scheduled bills + habits pending today → `/accounting/scheduled` / `/last-done-habit-entries`)

---

### `I4` — Unified `/calendar` Overlays + Full CalDAV Write-Back
1. **Toggleable SLM Native Overlays on `/calendar`**:
   - Extend `/calendar/api/events` in [`CalendarController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/CalendarController.java) with boolean query params (default `true`):
     - `includeBirthdays` → `HumanEvent` next occurrences inside `[from, to]` (pink `#ec4899`, links to `/human-events`)
     - `includeAppointments` → `Appointment` items in `[from, to]` (teal `#0d9488`, links to `/appointments`)
     - `includeExams` → `Course.examDate` in `[from, to]` (sky `#0284c7`, links to `/courses/{id}`)
     - `includeBills` → `AccountingScheduledTx` projected due dates in `[from, to]` (amber `#d97706`, links to `/accounting/scheduled`)
   - Add toggle pills in [`calendar.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/calendar.html) right beside the calendar filter bar so each overlay layer can be toggled on/off dynamically (FullCalendar refetches cleanly).
2. **Full CalDAV Write-Back (`VEVENT` Create / Edit / Delete & `VTODO` Edit / Delete / Reparenting)**:
   - [`CalDavClient.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/CalDavClient.java): Add `deleteCalendarObject(String objectHref, @Nullable String ifMatchEtag)` sending HTTP `DELETE` (with `If-Match` when ETag present).
   - [`CalDavIcalService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/CalDavIcalService.java):
     - Add `buildNewEventIcal(uid, summary, description, location, startTime, endTime, allDay)`.
     - Add `updateEventInIcal(existingRawIcal, summary, description, location, startTime, endTime, allDay)` (lossless update preserving `VALARM`, `CATEGORIES`, `X-*`).
     - Add `updateTaskDetailsInIcal(existingRawIcal, ..., summary, description, dueDate, priority, parentUid)` (lossless update supporting reparenting / clearing `RELATED-TO`).
   - [`CalDavSyncService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/CalDavSyncService.java):
     - Add `createEvent(...)`, `updateEvent(...)`, `deleteEvent(UUID eventId)` (pushing `PUT`/`DELETE` to Nextcloud and updating `caldav_event`).
     - Add `updateTask(...)`, `deleteTask(UUID taskId)` (pushing `PUT`/`DELETE` to Nextcloud and updating `caldav_task`; guards against reparenting a task that already has children to preserve the 0/1-level subtask invariant).
   - [`CalendarController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/CalendarController.java) & [`calendar.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/calendar.html):
     - **+ New Event** modal + **Edit / Delete** actions inside the event detail modal for Nextcloud events.
     - FullCalendar `editable: true` drag-and-drop & resize for non-recurring Nextcloud events (`POST /calendar/api/events/{id}/move` returning JSON, reverting smoothly if Nextcloud rejects).
     - **Edit** & **Delete** buttons on tasks and subtasks in the Tasks tab (including due date, priority, description, and parent task selection).
3. **1-Click "Start Session" Synergy**:
   - Add a **"Track Session"** dropdown/button inside the event & task detail modals on `calendar.html` that opens `/working-sessions`, `/coding-sessions`, `/lecture-sessions`, or `/learning-sessions` with the event/task title pre-populated in the quick-log/comment field.
4. **MCP Tools ([`McpCalendarTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpCalendarTools.java))**:
   - Add `createNextcloudEvent`, `updateNextcloudEvent`, `deleteNextcloudEvent`, `updateNextcloudTask`, `deleteNextcloudTask`.

---

## Documentation, Tests & Verification

1. **ADRs & Changelog**:
   - Add **ADR 050** (Phase 2A: Refueling/Payroll ↔ Accounting & Scheduled Auto-Post / Bank Import Rules) and **ADR 051** (Phase 2B: Unified Daily Briefing & CalDAV Write-Back / Native Overlays) in [`DECISIONS.md`](file:///home/simon/code/eclipse/slm/DECISIONS.md).
   - Update [`CHANGELOG.md`](file:///home/simon/code/eclipse/slm/CHANGELOG.md).
2. **Test Coverage**:
   - Phase 2A IT: `FinanceIntegrationsIT.java` (Refueling booking + Spritmonitor auto-book + unlinked split import; Payroll balanced multi-split booking + `tax_relevant` marking + duplicate guard; Auto-post due scheduled tx + Bank CSV regex/contains rules + rollover preservation).
   - Phase 2B unit + IT: `DailyBriefingServiceTest.java`, expanded `CalDavIcalServiceTest.java` (new/edited `VEVENT` & lossless `VTODO` details/reparenting), and expanded `CalDavIntegrationIT.java` (native overlays on `/calendar/api/events`, event/task edit & delete, MCP tools).
   - Full regression run: `./gradlew compileJava compileTestJava --rerun-tasks test -x jacocoTestReport` (0 errors, 0 NullAway warnings).

---

### Quick Questions Before Proceeding
1. **Execution order**: Would you like me to implement **Phase 2A first** (`I1` + `I2` + `I5`), verify it with the full test suite so you can review/commit it cleanly, and then proceed to **Phase 2B** (`I3` + `I4`) — or implement both phases together in one go? *(Recommended: Phase 2A first, then Phase 2B.)*
2. **Payroll booking scope (`I2`)**: When booking a monthly payslip from `/tax`, should it mark the tax/social-insurance splits as `tax_relevant = true` automatically (so they surface in `/tax-items` right away, default **Yes**), and for a `Werkstudent` with `selfPaidStudentKvPv > 0`, should that self-paid student KV/PV be posted as a separate optional 2-split transaction (Debit `Krankenversicherung` ↔ Credit `Girokonto`) since it is paid directly to the Krankenkasse rather than deducted by the employer? *(Recommended: Yes to both!)*
