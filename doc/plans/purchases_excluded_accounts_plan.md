# Implementation Plan: Exclude Specific Expense Accounts from `/purchases`

## Goal
Allow the user to persistently exclude specific Accounting `EXPENSE` accounts from `/purchases` — pre-excluding non-cash depreciation accounts (`Aufwendungen:Sonstiges:Abschreibungen` and `Aufwendungen:Fahrtkosten:Auto:Wertverlust`) while letting the user manage exclusions directly from `/purchases` (and preserving them across fiscal-year rollovers).

---

## 1. Database Schema & Transactional Migration (`migration_2026-12-24_2.sql`)

Add a persistent boolean flag directly on `accounting_account` alongside `hidden`, `tax_related`, and `placeholder`:

- **Column**: `exclude_from_purchases BOOLEAN NOT NULL DEFAULT FALSE` on `accounting_account`.
- **Baseline Synchronization**:
  - [`src/main/resources/tables.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/tables.sql)
  - [`init.sql`](file:///home/simon/code/eclipse/slm/init.sql)
  - [`src/test/resources/schema-init.sql`](file:///home/simon/code/eclipse/slm/src/test/resources/schema-init.sql)
- **Transactional Migration** ([`src/main/resources/migration_2026-12-24_2.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/migration_2026-12-24_2.sql)):
  - Wrapped in `BEGIN;` ... `COMMIT;`.
  - Adds `exclude_from_purchases BOOLEAN NOT NULL DEFAULT FALSE` (`IF NOT EXISTS`).
  - Pre-seeds `exclude_from_purchases = TRUE` for existing accounts where `LOWER(full_name) IN ('aufwendungen:sonstiges:abschreibungen', 'aufwendungen:fahrtkosten:auto:wertverlust')`.

---

## 2. Entity, Repository & Rollover Updates

- **[`AccountingAccount.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/AccountingAccount.java)**:
  - Add `@Column(name = "exclude_from_purchases", nullable = false) private boolean excludeFromPurchases = false;` with `isExcludeFromPurchases()` / `setExcludeFromPurchases(boolean)`.
- **[`AccountingBookService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/AccountingBookService.java)**:
  - In `cloneAccounts(...)`, copy `copy.setExcludeFromPurchases(oldAcc.isExcludeFromPurchases())` so excluded accounts remain excluded automatically in year `Y+1`.
- **[`AccountingSplitRepository.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/AccountingSplitRepository.java)**:
  - Extend `findExpenseSplitsAboveThreshold(BigDecimal minAmount, @Nullable UUID bookId, @Nullable UUID accountId, boolean includeExcluded)` (keeping the 3-arg overload defaulting to `includeExcluded = false`).
  - When `includeExcluded == false` (and no explicit single `accountId` filter is selected), filter out splits where `a.excludeFromPurchases = true`.
  - *(Note: If the user explicitly picks an excluded account in the "Expense Account" dropdown, or enables the "Show excluded" toggle, those splits are shown so the user is never locked out of inspecting them.)*

---

## 3. Controller & UI (`/purchases`)

- **[`PurchaseController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/PurchaseController.java)**:
  - `GET /purchases`:
    - Add `@RequestParam(defaultValue = "false") boolean includeExcluded`.
    - Pass `includeExcluded` and `excludedExpenseAccounts` (list of currently excluded `EXPENSE` accounts for the active scope) to the view.
  - `POST /purchases/excluded-accounts` *(new)*:
    - Accepts `@RequestParam(required = false) @Nullable List<UUID> excludedAccountIds`, `@RequestParam(defaultValue = "true") boolean syncAcrossYears`, plus current filter params (`minAmount`, `year`, `accountId`, `includeExcluded`) to preserve filter state on redirect.
    - Updates `excludeFromPurchases` for all `EXPENSE` accounts in the selected fiscal year (and when `syncAcrossYears == true`, syncs the same `fullName` case-insensitively across all fiscal years so depreciation accounts stay consistently excluded across years).
    - Redirects back to `/purchases` with a confirmation flash message.
- **[`SecurityConfig.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/SecurityConfig.java)**:
  - Add `"/purchases/**"` alongside `"/purchases"`.
- **[`purchases.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/purchases.html)**:
  - Add a **"Excluded Accounts"** button in the filter bar (with badge showing excluded count, e.g. `2 excluded`) that opens a modal listing all `EXPENSE` accounts with checkboxes (plus a *"Apply to all fiscal years with the same account name"* checkbox, checked by default).
  - Add a subtle **"Show excluded"** switch in the filter bar (`includeExcluded=true`) so excluded accounts can be temporarily inspected without altering saved exclusions.
  - Display a muted badge next to excluded accounts when `Show excluded` is active.

---

## 4. MCP Tools & Verification

- **[`McpSpendTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpSpendTools.java)**:
  - Update `listLargeExpenses` to respect `excludeFromPurchases = false` by default (with optional `@Nullable Boolean includeExcluded`).
  - Add `setAccountExcludedFromPurchases(String accountFullName, boolean excluded)` `@Tool` to toggle exclusion across fiscal years by account full name.
- **Tests**:
  - Extend [`PurchaseAccountingIT.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/PurchaseAccountingIT.java) to verify:
    - Excluded accounts (`Aufwendungen:Sonstiges:Abschreibungen`, `Aufwendungen:Fahrtkosten:Auto:Wertverlust`) are hidden on `/purchases` by default.
    - `includeExcluded=true` reveals them.
    - `POST /purchases/excluded-accounts` persists exclusions and syncs across fiscal years.
    - Fiscal-year rollover (`closeAndOpenNextYear`) preserves `excludeFromPurchases = true` on cloned accounts.
- **Living Docs**:
  - Update **ADR 046** in [`DECISIONS.md`](file:///home/simon/code/eclipse/slm/DECISIONS.md) and [`CHANGELOG.md`](file:///home/simon/code/eclipse/slm/CHANGELOG.md).
