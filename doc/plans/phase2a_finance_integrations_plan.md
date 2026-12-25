# Implementation Plan — Phase 2A: Finance & Bookkeeping Automation (`I1`, `I2`, `I5`)

This plan details the exact schema, backend services, UI, MCP tools, documentation, and tests for **Phase 2A** from [`doc/tmp/part2_cross_module_integrations_plan.md`](file:///home/simon/code/eclipse/slm/doc/tmp/part2_cross_module_integrations_plan.md).

---

## 1. Database Schema & Transactional Migration (`migration_2026-12-25_3.sql`)

Synchronized across [`src/main/resources/tables.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/tables.sql), [`init.sql`](file:///home/simon/code/eclipse/slm/init.sql), [`src/test/resources/schema-init.sql`](file:///home/simon/code/eclipse/slm/src/test/resources/schema-init.sql), and transactional [`src/main/resources/migration_2026-12-25_3.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/migration_2026-12-25_3.sql) (`BEGIN;` ... `COMMIT;`):

```sql
-- 1. I1: Refueling <-> Accounting linkage & fiscal-year-agnostic account mapping
ALTER TABLE refueling
    ADD COLUMN IF NOT EXISTS accounting_transaction_id UUID REFERENCES accounting_transaction(id) ON DELETE SET NULL;
CREATE INDEX IF NOT EXISTS idx_refueling_accounting_tx ON refueling(accounting_transaction_id);

CREATE TABLE IF NOT EXISTS refueling_account_mapping (
    mapping_key TEXT PRIMARY KEY,
    account_full_name TEXT NOT NULL,
    default_payment_account_full_name TEXT
);

INSERT INTO refueling_account_mapping (mapping_key, account_full_name, default_payment_account_full_name) VALUES
    ('DEFAULT', 'Aufwendungen:Fahrtkosten:Auto:Benzin', 'Aktiva:Barvermögen:Girokonto')
ON CONFLICT (mapping_key) DO NOTHING;

-- 2. I2: Payroll component -> Accounting account mapping (exact GCCA.csv paths)
CREATE TABLE IF NOT EXISTS payroll_account_mapping (
    component_key TEXT PRIMARY KEY,
    account_full_name TEXT NOT NULL
);

INSERT INTO payroll_account_mapping (component_key, account_full_name) VALUES
    ('NET_PAY',        'Aktiva:Barvermögen:Girokonto'),
    ('REGULAR_GROSS',  'Erträge:Gehalt:Gehalt'),
    ('SPECIAL_GROSS',  'Erträge:Gehalt:Zulagen'),
    ('LOHNSTEUER',     'Aufwendungen:Steuern:Einkommensteuer'),
    ('SOLI',           'Aufwendungen:Steuern:Solidaritätszuschlag'),
    ('KIRCHENSTEUER',  'Aufwendungen:Steuern:Sonstige'),
    ('KV',             'Aufwendungen:Versicherungen:Krankenversicherung'),
    ('PV',             'Aufwendungen:Steuern:Pflegeversicherung'),
    ('RV',             'Aufwendungen:Steuern:Rentenversicherung'),
    ('AV',             'Aufwendungen:Steuern:Sozialabgaben'),
    ('STUDENT_KV_PV',  'Aufwendungen:Versicherungen:Krankenversicherung')
ON CONFLICT (component_key) DO NOTHING;

-- 3. I5: Auto-post flag on scheduled transactions + Bank CSV categorization rules
ALTER TABLE accounting_scheduled_tx
    ADD COLUMN IF NOT EXISTS auto_post BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE IF NOT EXISTS accounting_bank_import_rule (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    name TEXT NOT NULL,
    pattern TEXT NOT NULL,
    match_type TEXT NOT NULL DEFAULT 'CONTAINS',
    direction TEXT NOT NULL DEFAULT 'ANY',
    target_account_full_name TEXT NOT NULL,
    priority INTEGER NOT NULL DEFAULT 100,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_bank_import_rule_priority ON accounting_bank_import_rule(priority, name);
```

> [!NOTE]
> All pre-seeded account paths match [`src/main/resources/accounting/GCCA.csv`](file:///home/simon/code/eclipse/slm/src/main/resources/accounting/GCCA.csv) verbatim and remain fully editable in the UI without requiring a book to exist before running the migration.

---

## 2. `I1` — Refuelings (`/refuelings`) ↔ `/accounting`

Mirrors the established pattern of [`CarExpenseAccountingService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/CarExpenseAccountingService.java) (ADR 047) and [`GiftAccountingService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/GiftAccountingService.java) (ADR 048):

### Model & Repositories
- [`Refueling.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Refueling.java): Add `@Column(name = "accounting_transaction_id", columnDefinition = "uuid") private @Nullable UUID accountingTransactionId;` with getter/setter.
- [`RefuelingRepository.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/RefuelingRepository.java): Add `List<Refueling> findByAccountingTransactionIdIsNotNull();` and `boolean existsByAccountingTransactionId(UUID txId);`.
- New [`RefuelingAccountMapping.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/RefuelingAccountMapping.java) (mutable JavaBean `@Entity`, `mappingKey` PK: `"DEFAULT"` or `FuelType.name()`) + [`RefuelingAccountMappingRepository.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/RefuelingAccountMappingRepository.java).

### Service (`RefuelingAccountingService.java`)
- `getMappingsMap()`, `saveMapping(String mappingKey, @Nullable String accountFullName, @Nullable String defaultPaymentAccountFullName)`
- `resolveMapping(@Nullable FuelType fuelType)`: tries `fuelType.name()` first, falls back to `"DEFAULT"`.
- `bookRefueling(UUID refuelingId, @Nullable String paymentAccountFullNameOverride)`:
  - Guards: already linked, `totalCost <= 0`, closed fiscal year, missing account in target book (`fuelingDate.getYear()`).
  - Posts balanced 2-split `AccountingTransaction` (Debit mapped fuel expense account `+totalCost`, Credit payment account `-totalCost`, description `"<Car> — Refueling (<Station/Location>)"`, memo `"<Liters> L @ <Price/L> €/L"`).
  - Persists `refueling.setAccountingTransactionId(tx.getId())`.
- `findUnlinkedFuelSplits()`: finds `EXPENSE` splits across open/all books matching mapped fuel account paths whose `transaction.id` is not linked to any `Refueling`.
- `importSplitAsRefueling(UUID splitId, Long carId, BigDecimal liters, @Nullable FuelType fuelType)`: creates a `Refueling` pre-linked to the split's `accountingTransactionId`.
- `findRegisterAccountIdsByTxIds(Collection<UUID> txIds)`: resolves linked fuel account IDs so the UI's **Booked** badge links straight into `/accounting/accounts/{accountId}`.

### Controller & UI ([`RefuelingController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/RefuelingController.java), [`refuelings.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/refuelings.html))
- **Endpoints**:
  - `POST /refuelings`: add optional `bookInAccounting` (`boolean`, default `false`) & `paymentAccountFullName` params; auto-books immediately on save (reporting warning flash if booking fails without rolling back the refueling).
  - `POST /refuelings/{id}/book`: 1-click book for unbooked rows.
  - `POST /refuelings/mappings`: save `DEFAULT` and optional per-`FuelType` mappings.
  - `POST /refuelings/import-from-accounting`: import an unlinked fuel split as a `Refueling`.
  - `POST /refuelings/import` (Spritmonitor CSV): add optional `bookInAccounting` (`boolean`, default `false`) checkbox; books each imported refueling (counting booked vs. skipped e.g. closed years) and reports both counts in the flash message.
- **UI (`refuelings.html`)**:
  - Header buttons: **Account Mapping** modal button and **Import from Accounting** modal button (with count badge when unlinked fuel splits exist).
  - Table column / action: **Booked** green badge linking to `/accounting/accounts/{id}` or 1-click **Book** button.
  - Add Refueling modal & Spritmonitor CSV modal: *"Also book in Accounting"* checkbox.

### MCP Tools ([`McpVehicleTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpVehicleTools.java))
- `listRefuelingAccountMappings()`
- `setRefuelingAccountMapping(String mappingKey, @Nullable String accountFullName, @Nullable String defaultPaymentAccountFullName)`
- `bookRefuelingInAccounting(String refuelingId, @Nullable String paymentAccountFullName)`

---

## 3. `I2` — Payroll (`/tax`) ↔ `/accounting` & `/tax-items`

### Model & Repositories
- New [`PayrollAccountMapping.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/PayrollAccountMapping.java) (`componentKey` PK, `accountFullName`) + [`PayrollAccountMappingRepository.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/PayrollAccountMappingRepository.java).
- [`AccountingTransactionRepository.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/AccountingTransactionRepository.java): Add `Optional<AccountingTransaction> findFirstByBookIdAndNum(UUID bookId, String num);` (used for idempotent duplicate detection via `num = "PAYROLL-YYYY-MM-<shortContractId>"`).

### Service (`PayrollAccountingService.java`)
- `PayrollComponent` enum: `NET_PAY`, `REGULAR_GROSS`, `SPECIAL_GROSS`, `LOHNSTEUER`, `SOLI`, `KIRCHENSTEUER`, `KV`, `PV`, `RV`, `AV`, `STUDENT_KV_PV` (with display labels and `taxRelevantByDefault` flag).
- `getMappingsMap()`, `saveMapping(PayrollComponent component, String accountFullName)`.
- `buildPayrollTxNum(UUID contractId, YearMonth month)`: returns `"PAYROLL-" + month + "-" + contractId.toString().substring(0, 8)`.
- `bookMonthlyPayslip(UUID contractId, YearMonth month, @Nullable LocalDate entryDate, boolean markTaxRelevant, boolean bookSelfPaidStudentKvPv, boolean allowDuplicate)`:
  1. Computes single-month `PayrollBreakdown` via [`PayrollTaxService.calculateMonthlyPayroll(...)`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/PayrollTaxService.java#L359).
  2. Rejects if `totalGross <= 0` or (when `!allowDuplicate`) a transaction with `buildPayrollTxNum(...)` already exists in that year's book.
  3. Resolves target open `AccountingBook` for `effectiveDate.getYear()` (default `entryDate = month.atEndOfMonth()`).
  4. Constructs balanced multi-split entry (omitting any `0.00` lines):
     - **Credits (`-`)**: `REGULAR_GROSS`, `SPECIAL_GROSS`
     - **Debits (`+`)**: `NET_PAY`, `LOHNSTEUER`, `SOLI`, `KIRCHENSTEUER`, `KV`, `PV`, `RV`, `AV`
     - Sanity check: verifies exact zero sum (`regularGross + specialGross == netPayroll + taxes + socialInsurance`).
  5. Records transaction via `AccountingService.recordTransaction(...)` with `num = buildPayrollTxNum(...)` and description `"Payslip <YYYY-MM> — <Contract> (<Employer>)"`.
  6. If `markTaxRelevant = true`, marks every non-`NET_PAY` split (`REGULAR_GROSS`, `SPECIAL_GROSS`, `LOHNSTEUER`, `SOLI`, `KIRCHENSTEUER`, `KV`, `PV`, `RV`, `AV`) with `split.setTaxRelevant(true)` so they surface immediately in `/tax-items` for `/tax-declaration`!
  7. If `bookSelfPaidStudentKvPv = true` and `breakdown.selfPaidStudentKvPv() > 0`: posts a separate 2-split transaction (`num = txNum + "-STUKV"`, Debit `STUDENT_KV_PV` `+amount` with `taxRelevant = markTaxRelevant`, Credit `NET_PAY` `-amount`), keeping the main employer payslip transaction exact to the cent!
  8. Returns a `PayslipBookingResult(UUID payslipTransactionId, @Nullable UUID studentKvTransactionId, int splitsCreated, int taxRelevantSplits, BigDecimal netPayroll, BigDecimal totalGross)`.

### Controller & UI ([`TaxController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/TaxController.java), [`tax.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/tax.html))
- **Endpoints**:
  - `POST /tax/book-payslip`: invokes `PayrollAccountingService.bookMonthlyPayslip(...)` and redirects back to `/tax` with flash confirmation (and link to `/accounting`).
  - `POST /tax/mappings`: saves updated `PayrollAccountMapping` entries.
- **UI (`tax.html`)**:
  - Header action button: **Accounting Mappings** modal (all 11 payroll components mapped to accounts from active book).
  - On each contract breakdown card: **Book Monthly Payslip** button opening a clean modal pre-filled with that contract, default month (current/last month matching active range), entry date (`month.atEndOfMonth()`), checkboxes for *"Mark gross, tax & SV splits as Tax-Relevant (`/tax-items`)"* (checked) and *"Also book self-paid Student KV/PV"* (shown/checked when applicable), plus a **Booked** badge when that month is already booked.

### MCP Tools ([`McpTaxTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpTaxTools.java))
- `listPayrollAccountMappings()`
- `setPayrollAccountMapping(String componentKey, String accountFullName)`
- `bookMonthlyPayslipInAccounting(String contractId, int year, int month, @Nullable String entryDate, @Nullable Boolean markTaxRelevant, @Nullable Boolean bookSelfPaidStudentKvPv)`

---

## 4. `I5` — Auto-Post Scheduled Transactions & Bank CSV Categorization Rules

### Scheduled Transaction Auto-Posting
- [`AccountingScheduledTx.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/AccountingScheduledTx.java): Add `@Column(name = "auto_post", nullable = false) private boolean autoPost = false;` with getter/setter.
- [`AccountingScheduledTxRepository.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/AccountingScheduledTxRepository.java): Add `List<AccountingScheduledTx> findByActiveTrueAndAutoPostTrueAndNextRunDateLessThanEqualOrderByNextRunDateAsc(LocalDate asOf);`.
- [`AccountingScheduledService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/AccountingScheduledService.java):
  - Overload `createSchedule(..., boolean autoPost)` (keeping existing 7-arg overload defaulting to `false` for backward compatibility).
  - Add `toggleAutoPost(UUID scheduleId)`.
  - Add `postDueAutoSchedules()` (and `postDueAutoSchedules(LocalDate asOf)`): iterates active `autoPost = true` schedules across open fiscal books (`!sched.getTemplate().getBook().isClosed()`), posts each via `postSchedule(...)` inside per-schedule try/catch so one invalid schedule never aborts the rest, and logs/returns posted transactions.
- [`AccountingBookService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/AccountingBookService.java): Copy `newSched.setAutoPost(oldSched.isAutoPost())` during annual fiscal-year rollover!
- [`MasterScheduler.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/MasterScheduler.java): Inject `AccountingScheduledService` (optional/autowired) and invoke `postDueAutoSchedules()` inside the daily 06:00 AM `@Scheduled` job (catching exceptions cleanly so email reminders still run).
- [`AccountingController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/AccountingController.java) & [`accounting-scheduled.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/accounting-scheduled.html):
  - Add `autoPost` checkbox on schedule creation form + 1-click **Auto / Manual** badge toggle (`POST /accounting/scheduled/{id}/toggle-auto-post`) per row.

### Bank CSV Auto-Categorization Rules
- New [`AccountingBankImportRule.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/AccountingBankImportRule.java) + [`AccountingBankImportRuleRepository.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/AccountingBankImportRuleRepository.java) (`findAllByOrderByPriorityAscNameAsc()`, `findByActiveTrueOrderByPriorityAscNameAsc()`).
- New [`AccountingBankImportRuleService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/AccountingBankImportRuleService.java):
  - CRUD (`listAll`, `createRule`, `toggleActive`, `deleteRule`) with regex syntax validation when `matchType = REGEX`.
  - `matchAccountId(String description, @Nullable String memo, BigDecimal amount, Map<String, UUID> accountIdsByFullNameLower)`:
    - Evaluates active rules in `priority ASC, name ASC` order.
    - Respects `direction` (`EXPENSE` matches `amount < 0`, `INCOME` matches `amount > 0`, `ANY` matches both).
    - Matches `CONTAINS` (case-insensitive substring) or `REGEX` (`Pattern.CASE_INSENSITIVE`, safe `try/catch` guard).
    - Returns first matching rule's resolved account UUID in the target book!
- [`AccountingTransactionCsvService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/AccountingTransactionCsvService.java):
  - Update `parseBankStatementCsv(InputStream, UUID targetAccountId)` to run `bankImportRuleService.matchAccountId(...)` **first**, falling back to the existing historical description lookup only when no rule matches. Also add `@Nullable String matchedRuleName` to `ParsedBankRow` so the preview table shows a green badge (e.g. `Rule: REWE`) when auto-matched!
- [`AccountingController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/AccountingController.java) & [`accounting-import.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/accounting-import.html):
  - Endpoints: `POST /accounting/import-rules`, `POST /accounting/import-rules/{id}/toggle`, `POST /accounting/import-rules/{id}/delete`.
  - UI on `/accounting/import-transactions`: collapsible **Auto-Categorization Rules** card showing configured rules, an inline Add Rule form (`Name`, `Pattern`, `Match Type`, `Direction`, `Target Account`, `Priority`), toggle/delete buttons, and rule-match badges in the Step 2 CSV preview table!

### MCP Tools ([`McpAccountingTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpAccountingTools.java))
- `listBankImportRules()`
- `createBankImportRule(String name, String pattern, @Nullable String matchType, @Nullable String direction, String targetAccountFullName, @Nullable Integer priority)`
- `deleteBankImportRule(String ruleId)`
- Add optional `@Nullable Boolean autoPost` parameter to `createScheduledTransaction(...)`.

---

## 5. Living Documentation & Verification

1. **[`DECISIONS.md`](file:///home/simon/code/eclipse/slm/DECISIONS.md)**: Add **ADR 050: Finance & Bookkeeping Automation (Refueling & Payroll ↔ Accounting Integration, Auto-Post Schedules & Bank CSV Rules)**.
2. **[`CHANGELOG.md`](file:///home/simon/code/eclipse/slm/CHANGELOG.md)**: Document Phase 2A additions under the active version section (`## [Unreleased]` or `## [0.0.4]` — or bump on completion).
3. **Tests (`FinanceIntegrationsIT.java` + unit tests)**:
   - **`I1`**: Refueling auto-book on create, 1-click book, unlinked fuel split import, Spritmonitor CSV import with `bookInAccounting=true`, and MCP vehicle mapping/booking tools.
   - **`I2`**: Balanced multi-split payslip booking (`REGULAR_GROSS`, `SPECIAL_GROSS`, `NET_PAY`, `LOHNSTEUER`, `SOLI`, `KV`, `PV`, `RV`, `AV`), automatic `taxRelevant = true` marking verified in `/tax-items`, separate `Werkstudent` `selfPaidStudentKvPv` booking, duplicate-month guard, and MCP tax booking tools.
   - **`I5`**: `autoPost` due scheduled tx execution (skipping manual schedules & closed books), fiscal-year rollover preservation of `autoPost`, Bank CSV `CONTAINS` + `REGEX` + `direction` rule matching taking priority over history, and MCP rule tools.
4. **Full Regression Run**: `./gradlew compileJava compileTestJava --rerun-tasks test -x jacocoTestReport` (0 errors, 0 NullAway warnings, 100% tests passing).

---

Approve this plan and I will implement Phase 2A (`I1`, `I2`, `I5`) end-to-end!
