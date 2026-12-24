# Implementation Plan: Integrating `/car-expenses` with `/accounting`

## Feasibility Assessment

**Yes — linking `CarExpenseType` to an Accounting account (e.g. `INSURANCE` → `Aufwendungen:Fahrtkosten:Auto:Versicherungen`, `MAINTENANCE` / `REPAIR` → `Aufwendungen:Fahrtkosten:Auto:Reparaturen`) is not only feasible, it is the cleanest architecture for SLM.**

### Key Architectural Insight: Map by `account_full_name`, Not by `account_id`
Because `AccountingAccount` rows are cloned per fiscal year (`AccountingBook`), storing a raw `UUID` foreign key in the category mapping would break every January unless migrated. Instead, storing the hierarchical **`account_full_name`** (e.g. `Aufwendungen:Fahrtkosten:Auto:Versicherungen`) in a dedicated `car_expense_account_mapping` table means:
- A single mapping works seamlessly across **all fiscal years** (`2025`, `2026`, `2027`, …) by resolving `(bookId_for_expenseDate, accountFullName)` at booking/import time.
- Multiple `CarExpenseType`s (e.g. `MAINTENANCE`, `REPAIR`, `TIRE_CHANGE`, `OIL_CHANGE`, `SPARE_PARTS`) can cleanly map to the same ledger account (`Aufwendungen:Fahrtkosten:Auto:Reparaturen`), preserving granular Spritmonitor TCO analytics in `/car-expenses` without bloating the Chart of Accounts.
- Every synced `CarExpense` links 1:1 to its ledger entry via `car_expense.accounting_transaction_id`, enabling **bidirectional integration** without duplicate bookings.

---

## 1. Database Schema & Transactional Migration (`migration_2026-12-24_3.sql`)

### Schema Additions
1. **New table `car_expense_account_mapping`**:
   ```sql
   CREATE TABLE car_expense_account_mapping (
       expense_type car_expense_type PRIMARY KEY,
       account_full_name TEXT NOT NULL,
       default_payment_account_full_name TEXT
   );
   ```
   - Maps each `CarExpenseType` to its target Accounting `account_full_name` (and optional default counter/payment account like `Aktiva:Barvermögen:Girokonto`).
   - Pre-seeded (idempotently via `ON CONFLICT DO NOTHING`) with sensible German defaults matching GCCA/MYKR:
     - `INSURANCE` → `Aufwendungen:Fahrtkosten:Auto:Versicherungen`
     - `INSPECTION` → `Aufwendungen:Fahrtkosten:Auto:TÜV` *(added to [`src/main/resources/accounting/GCCA.csv`](file:///home/simon/code/eclipse/slm/src/main/resources/accounting/GCCA.csv) for fresh setups; no `accounting_account` rows are inserted during migration so the migration works regardless of whether an account book is loaded)*
     - `MAINTENANCE`, `REPAIR`, `TIRE_CHANGE`, `OIL_CHANGE`, `SPARE_PARTS` → `Aufwendungen:Fahrtkosten:Auto:Reparaturen`
     - `PARKING_FEE` → `Aufwendungen:Fahrtkosten:Auto:Parkgebühren`
     - `TAX` → `Aufwendungen:Fahrtkosten:Auto:Abgaben`
     - `TOLL`, `FINE`, `CARE`, `ACCESSORIES`, `REGISTRATION`, `TUNING`, `OTHER` → `Aufwendungen:Fahrtkosten:Auto:Sonstiges`
   - All mappings are fully editable/removable in the UI (and any unmapped type or account not yet created in a given fiscal year simply shows a clear notice until created or remapped).
2. **Linkage column on `car_expense`**:
   - Add `accounting_transaction_id UUID REFERENCES accounting_transaction(id) ON DELETE SET NULL`
   - Add index `CREATE INDEX idx_car_expense_accounting_tx ON car_expense (accounting_transaction_id);`

### Files to Synchronize (`AGENTS.md` Rules 5 & 6)
- [`src/main/resources/tables.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/tables.sql)
- [`init.sql`](file:///home/simon/code/eclipse/slm/init.sql)
- [`src/test/resources/schema-init.sql`](file:///home/simon/code/eclipse/slm/src/test/resources/schema-init.sql)
- **New** [`src/main/resources/migration_2026-12-24_3.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/migration_2026-12-24_3.sql) (`BEGIN;` ... `COMMIT;`, idempotent).

---

## 2. Backend Domain & Service Layer

### Entities & Repositories
- **New [`CarExpenseAccountMapping.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/CarExpenseAccountMapping.java)** (mutable JavaBean per ADR 002) & **[`CarExpenseAccountMappingRepository.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/CarExpenseAccountMappingRepository.java)**.
- **[`CarExpense.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/CarExpense.java)**:
  - Add `@ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "accounting_transaction_id") private @Nullable AccountingTransaction accountingTransaction;` with getter/setter.
- **[`CarExpenseRepository.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/CarExpenseRepository.java)**:
  - Add `boolean existsByAccountingTransactionId(UUID transactionId);` and `@Query("SELECT e.accountingTransaction.id FROM CarExpense e WHERE e.accountingTransaction IS NOT NULL") Set<UUID> findLinkedAccountingTransactionIds();`.

### New Service: [`CarExpenseAccountingService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/CarExpenseAccountingService.java)
1. **Mapping Management**:
   - `getMappingsMap()` → `Map<CarExpenseType, CarExpenseAccountMapping>`
   - `saveMapping(CarExpenseType type, @Nullable String accountFullName, @Nullable String defaultPaymentAccountFullName)` (deletes mapping if `accountFullName` is blank).
2. **Direction 1 — Book `CarExpense` → `/accounting`**:
   - `bookExpenseInAccounting(CarExpense expense, @Nullable UUID paymentAccountId)`:
     - Resolves the `AccountingBook` for `expense.getExpenseDate().getYear()` (asserting it exists and is open).
     - Looks up the mapped `accountFullName` for `expense.getExpenseType()` and resolves the `AccountingAccount` in that fiscal year's book.
     - Resolves the counter/payment account (`paymentAccountId`, falling back to `defaultPaymentAccountFullName` or `Aktiva:Barvermögen:Girokonto`).
     - Handles debit vs. credit automatically:
       - Standard expense (`!expense.isCredit()`): Debit `+amount` on mapped expense account, Credit `-amount` on payment account.
       - Credit (`REFUND`, `GHG_QUOTA`): Credit `-amount` on mapped account, Debit `+amount` on payment account.
     - Calls `accountingService.recordTransaction(...)` with description `"[Car Name] " + expense.getTitle()`, attaches `expense.setAccountingTransaction(tx)`, and saves.
3. **Direction 2 — Discover & Import Unlinked `/accounting` Splits → `/car-expenses`**:
   - `findUnlinkedAccountingSplits(@Nullable Integer fiscalYear)`:
     - Finds all `AccountingSplit`s whose account `fullName` matches any configured `car_expense_account_mapping` (ignoring `CLOSE-%` entries) and whose `transaction.id` is not already in `findLinkedAccountingTransactionIds()`.
     - Returns a clean DTO (`UnlinkedCarSplit`) with `splitId`, `transactionId`, `entryDate`, `description`, `accountFullName`, `amount`, and `suggestedExpenseType` (inferred from the mapping, with `REFUND` suggested if split amount is negative).
   - `importAccountingSplitAsCarExpense(UUID splitId, Long carId, CarExpenseType expenseType, @Nullable BigDecimal odometer)`:
     - Validates the transaction is not already linked.
     - Creates a `CarExpense` with `amount = split.getAmount().abs()`, `expenseDate = tx.getEntryDate()`, `title = tx.getDescription()`, `note = split.getMemo()`, `accountingTransaction = tx`, and saves it.

---

## 3. Controller & UI (`/car-expenses`)

### [`CarExpenseController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/CarExpenseController.java)
- `GET /car-expenses`:
  - Loads category mappings, postable `EXPENSE` & `ASSET`/`LIABILITY` (payment) accounts from the active fiscal year, and the count/list of unlinked accounting car splits.
- `POST /car-expenses`:
  - Accepts optional `bookInAccounting` (`boolean`, default `false`) and `paymentAccountId` (`@Nullable UUID`).
  - Saves `CarExpense`; if `bookInAccounting == true`, calls `carExpenseAccountingService.bookExpenseInAccounting(...)` (with clear flash feedback if the target year's book is closed or account doesn't exist yet in that year).
- `POST /car-expenses/{id}/book` *(new)*:
  - 1-click "Book in Accounting" for an existing unlinked `CarExpense` row.
- `POST /car-expenses/mappings` *(new)*:
  - Saves updated `CarExpenseType` → `accountFullName` + default payment account mappings from the Account Mapping modal.
- `POST /car-expenses/import-from-accounting` *(new)*:
  - Imports a selected unlinked Accounting split into `car_expense` for a chosen vehicle, `CarExpenseType`, and optional odometer reading.
- `POST /car-expenses/{id}/delete`:
  - Deletes the `CarExpense` row while **leaving the linked `AccountingTransaction` untouched** (preserving accounting audit integrity).

### [`car-expenses.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/car-expenses.html)
- **Header Actions** (next to **Add Expense**):
  - **Account Mapping** button (opens modal mapping each `CarExpenseType` to an `EXPENSE` account from a dropdown/datalist + default payment account).
  - **Import from Accounting** button with badge showing count of unlinked car-related accounting splits (opens modal listing unlinked splits where you pick Vehicle, Category, optional Odometer, and click **Import**).
- **Add Expense Modal**:
  - Adds **"Also book in Accounting"** toggle switch + **Payment Account** dropdown (auto-displays which mapped expense account will be debited when you change the Category dropdown!).
- **Expenses Log Table**:
  - Shows a green **Accounting** badge (linking to `/accounting?year=...`) on linked rows, or a small 1-click **Book** button on unlinked rows that have a mapped category.

---

## 4. MCP Tools, Tests & Documentation

- **[`McpVehicleTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpVehicleTools.java)** (`AGENTS.md` Rule 9):
  - Add `listCarExpenseAccountMappings` and `setCarExpenseAccountMapping` tools.
  - Extend `logCarExpense` (if present, or add it) with optional `bookInAccounting` and `paymentAccountFullName` parameters.
- **Integration Tests (`CarExpenseAccountingIT.java`)**:
  - Verify `CarExpenseType` → `account_full_name` mapping persistence and resolution across fiscal years.
  - Verify logging a `CarExpense` with `bookInAccounting=true` posts a balanced `AccountingTransaction` (both standard debit and `REFUND`/`GHG_QUOTA` credit) and sets `accountingTransaction`.
  - Verify importing an unlinked `AccountingSplit` on `Aufwendungen:Fahrtkosten:Auto:Versicherungen` creates a linked `CarExpense` and removes it from the unlinked queue.
  - Verify deleting the `CarExpense` does not delete the `AccountingTransaction`.
- **Living Docs**:
  - Add **ADR 047** in [`DECISIONS.md`](file:///home/simon/code/eclipse/slm/DECISIONS.md) and update [`CHANGELOG.md`](file:///home/simon/code/eclipse/slm/CHANGELOG.md).
