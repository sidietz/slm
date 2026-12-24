# Implementation Plan: Integrating `/contracts` and `/purchases` with `/accounting`

## Confirmed Scope & Decisions

Based on your refinement answers, this plan integrates the two legacy Finance Management modules with the double-entry `/accounting` engine:

1. **`/purchases` (Accounting-Backed Expense View + Legacy Archive)**:
   - Primary view lists **Accounting `EXPENSE` splits** with `amount >= minAmount` (user-enterable threshold, **default `100.00 €`**).
   - Includes a **Fiscal Year selector** (defaults to the active open `AccountingBook` year, plus **"All Years"**) and an optional **Expense Account filter** (all non-placeholder `EXPENSE` accounts).
   - Existing legacy `purchase` table rows are preserved in a separate **read-only "Legacy Purchases" tab/section** (no data loss), while new expenses are booked via `/accounting` (quick button linking to `/accounting`).
2. **`/contracts` (Linked to `AccountingTemplate` + Automation)**:
   - `Contract` gains an optional FK `accounting_template_id UUID REFERENCES accounting_template(id) ON DELETE SET NULL`.
   - `Contract.fee` remains editable (for monthly commitment KPIs and percentage/variable templates), with an automatic JS prefill helper when selecting a fixed-amount `AccountingTemplate` in the modal.
   - Linked contracts expose a **1-click "Book Now"** action (`POST /contracts/{id}/book`) that invokes `AccountingTemplateService.applyTemplate(...)` (using `Contract.fee` as `totalAmount` for percentage-based templates, or the template's fixed amounts for fixed templates).
   - Terminating a contract (`POST /contracts/{id}/terminate`) **automatically deactivates** any active `AccountingScheduledTx` referencing that contract's linked `AccountingTemplate` (and displays a flash notice of how many schedules were deactivated).
   - **Fiscal-Year Rollover**: `AccountingBookService.closeAndOpenNextYear(...)` automatically re-links active `Contract`s from the source year's `AccountingTemplate` to the newly cloned `AccountingTemplate` in year `Y+1`.

---

## 1. Database Schema & Transactional Migration

> [!IMPORTANT]
> Per `AGENTS.md` Rules 5 & 6, all baseline files stay in sync and legacy databases upgrade via a `BEGIN; ... COMMIT;` transactional migration script dated `2026-12-24`.

### Schema Changes
- **`contract` table**:
  - Add column `accounting_template_id UUID REFERENCES accounting_template(id) ON DELETE SET NULL`
  - Add index `CREATE INDEX IF NOT EXISTS idx_contract_accounting_template ON contract (accounting_template_id);`
- **No schema change needed for `purchase`**: the legacy `purchase` table remains intact for the read-only archive section.

### Files to Synchronize
- [`src/main/resources/tables.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/tables.sql) — ensure `accounting_template` is created before `contract` (or add the FK constraint via `ALTER TABLE` after `accounting_template` if `contract` precedes it in `tables.sql`), plus `idx_contract_accounting_template`.
- [`init.sql`](file:///home/simon/code/eclipse/slm/init.sql) — mirror exact baseline change.
- [`src/test/resources/schema-init.sql`](file:///home/simon/code/eclipse/slm/src/test/resources/schema-init.sql) — mirror exact baseline change.
- **New** [`src/main/resources/migration_2026-12-24.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/migration_2026-12-24.sql) — idempotent transactional DDL (`BEGIN;` ... `COMMIT;`) adding `accounting_template_id` and its index to `contract`.

---

## 2. Backend Changes: `/contracts` ↔ `AccountingTemplate`

### Entities & Repositories
- **[`Contract.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Contract.java)**:
  - Add `@ManyToOne(fetch = FetchType.EAGER) @JoinColumn(name = "accounting_template_id") private @Nullable AccountingTemplate accountingTemplate;` with getter/setter.
- **[`AccountingTemplate.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/AccountingTemplate.java)**:
  - Add helper `@Transient public @Nullable BigDecimal getFixedTotalAmount()` returning the sum of positive `fixedAmount` lines (scale 2) when `!isPercentageBased()`, or `null` for percentage-based templates. Used to prefill `Contract.fee` in the UI modal.
- **[`ContractRepository.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/ContractRepository.java)**:
  - Add `List<Contract> findByIsActiveTrueAndAccountingTemplateIdIn(Collection<UUID> templateIds);` for fiscal-year rollover re-linking.
- **[`AccountingScheduledTxRepository.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/AccountingScheduledTxRepository.java)**:
  - Add `List<AccountingScheduledTx> findByTemplateIdAndActiveTrue(UUID templateId);` for schedule auto-deactivation on contract termination.

### Rollover & Controller Logic
- **[`AccountingBookService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/AccountingBookService.java)**:
  - Inject `ContractRepository`.
  - In `closeAndOpenNextYear(...)`, right after cloning templates (`oldToNewTemplate`), query `contractRepo.findByIsActiveTrueAndAccountingTemplateIdIn(oldToNewTemplate.keySet())` and re-point each active `Contract` to `oldToNewTemplate.get(oldTemplateId)`, saving the updated contracts.
  - Extend `RolloverResult` with `int contractsRelinked` (updating callers/tests cleanly).
- **[`ContractController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/ContractController.java)**:
  - Inject `AccountingBookService`, `AccountingTemplateService`, `AccountingTemplateRepository`, and `AccountingScheduledTxRepository`.
  - `GET /contracts`:
    - Load contracts (sorted by active/startDate DESC), contractors (sorted alphabetically ASC per Rule 8), and split templates from the active open `AccountingBook` (`templateService.listTemplates()`).
    - Also pass a `Map<UUID, Long>` of active schedule counts per template so each linked contract row can show if an active recurring schedule is attached.
  - `POST /contracts`:
    - Accept optional `@RequestParam(required = false) @Nullable UUID accountingTemplateId` and resolve/bind `contract.setAccountingTemplate(...)` (or `null` if cleared).
  - `POST /contracts/{id}/book` *(new)*:
    - Validates contract has a linked `AccountingTemplate` and its book is open.
    - Calls `templateService.applyTemplate(templateId, null, totalAmount, LocalDate.now(zone), contract.getTitle(), null)` where `totalAmount` is `BigDecimal.valueOf(contract.getFee())` when `template.isPercentageBased()` (and `null` for fixed-amount templates).
    - Redirects to `/contracts` with a success `RedirectAttributes` flash message (or error flash message if the template's fiscal year is closed or fee is `<= 0` on a percentage template).
  - `POST /contracts/{id}/terminate`:
    - Marks contract canceled/inactive (existing logic).
    - If `contract.getAccountingTemplate() != null`, finds all `AccountingScheduledTx` via `findByTemplateIdAndActiveTrue(templateId)`, sets `active = false`, saves them, and adds a flash message noting how many scheduled transactions were deactivated.

---

## 3. Backend Changes: `/purchases` ↔ Accounting `EXPENSE` Splits

### Repository & Query
- **[`AccountingSplitRepository.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/AccountingSplitRepository.java)**:
  - Add JPQL query returning `AccountingSplit` with `JOIN FETCH s.transaction t JOIN FETCH t.book JOIN FETCH s.account a`:
    ```java
    @Query("SELECT s FROM AccountingSplit s "
         + "JOIN FETCH s.transaction t "
         + "JOIN FETCH t.book b "
         + "JOIN FETCH s.account a "
         + "WHERE a.accountType = de.oberamsystems.slm.model.AccountType.EXPENSE "
         + "AND s.amount >= :minAmount "
         + "AND (:bookId IS NULL OR b.id = :bookId) "
         + "AND (:accountId IS NULL OR a.id = :accountId) "
         + "ORDER BY t.entryDate DESC, s.id DESC")
    List<AccountingSplit> findExpenseSplitsAboveThreshold(
            @Param("minAmount") BigDecimal minAmount,
            @Param("bookId") @Nullable UUID bookId,
            @Param("accountId") @Nullable UUID accountId);
    ```
  - Note: In SLM's double-entry convention, `EXPENSE` debits are stored as **positive** `s.amount` values, so `s.amount >= :minAmount` accurately filters expenses at or above the threshold while excluding credit refunds/year-end closing reversals (which are negative). Also exclude year-end closing transactions (`t.num IS NULL OR t.num NOT LIKE 'CLOSE-%'`) just in case.

### Controller
- **[`PurchaseController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/PurchaseController.java)**:
  - Inject `AccountingSplitRepository`, `AccountingBookService`, `AccountingAccountRepository`.
  - `GET /purchases`:
    - Query params:
      - `@RequestParam(required = false) @Nullable BigDecimal minAmount` → defaults to `new BigDecimal("100.00")`; clamps negative values to `BigDecimal.ZERO`.
      - `@RequestParam(required = false) @Nullable String year` → defaults to the active `AccountingBook`'s fiscal year (e.g. `"2026"`); `"all"` queries across all fiscal years (`bookId = null`).
      - `@RequestParam(required = false) @Nullable UUID accountId` → optional filter by specific `EXPENSE` account.
    - Populates:
      - `expenseSplits`: matched `AccountingSplit` list (sorted `entryDate DESC`, Rule 8)
      - `totalExpenses`: sum of matched split amounts
      - `minAmount`, `selectedYear`, `selectedAccountId`, `books` (descending), `expenseAccounts` (non-placeholder `EXPENSE` accounts sorted alphabetically ASC for the selected book, or distinct across books when `all`)
      - `legacyPurchases`: existing `purchaseRepo.findAll(Sort.by(DESC, "purchaseDate"))` and `legacyTotalPrice` for the separate read-only Legacy Purchases tab/section.
  - Keep legacy `POST /purchases` endpoint removed or disabled? Wait: keeping `GET /purchases` read-only for legacy rows (no "Add Purchase" modal in UI, replaced by a "Book Expense in Accounting" link to `/accounting`) cleanly enforces `/accounting` as the single source of truth while avoiding breaking any existing backend tests if needed — we'll update `PurchaseController` tests accordingly.

---

## 4. UI Templates (`contracts.html` & `purchases.html`)

### [`contracts.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/contracts.html)
- Add dismissible `successMessage` / `errorMessage` flash alert banners at top.
- Add **Split Template** column in the contracts table:
  - Shows a badge with the linked template name (and an optional small recurring clock badge if active `AccountingScheduledTx` exist for that template), linking to `/accounting?year=...#templates`.
  - Shows `—` if unlinked.
- In the **Actions** column:
  - Add a **1-click "Book Now"** button (`POST /contracts/{id}/book`) for active contracts that have a linked `AccountingTemplate`.
  - Keep **Edit** and **Terminate** buttons (Terminate confirmation message notes that linked active schedules will also be deactivated).
- In the **Add / Edit Contract Modal**:
  - Add an **Accounting Split Template** `<select name="accountingTemplateId">` with `— None —` plus all templates in the active fiscal year, each carrying `data-fixed-amount="${tpl.fixedTotalAmount}"` and `data-percentage="${tpl.percentageBased}"`.
  - When the user selects a fixed-amount template and the Fee field is empty (or via a small "Use template amount (€XX.XX)" helper button), prefill `#modalFee` automatically while keeping it editable.

### [`purchases.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/purchases.html)
- **Filter Bar Card**:
  - Minimum Amount input (`€`, step `0.01`, default `100.00`, quick-preset chips e.g. `50 €`, `100 €`, `250 €`, `500 €`)
  - Fiscal Year selector (`All Years` + each `AccountingBook` year, defaulting to active year)
  - Expense Account dropdown (`All Expense Accounts` + sorted `EXPENSE` accounts)
  - Submit ("Apply") + Reset buttons + **"Book in Accounting"** link button (`/accounting`).
- **Summary KPI Card**:
  - Displays Total Matched Expenses (`€`), Count of Expenses `>= minAmount`, and active filter badge.
- **Tabs**:
  - **Tab 1 — Accounting Expenses (default active)**: Table with Date (`dd.MM.yyyy`), Description (plus split memo if present), Expense Account badge, Fiscal Year badge (when `All Years`), Amount (`€`), and deep-link to `/accounting?year=<year>` to inspect/edit the transaction.
  - **Tab 2 — Legacy Purchases (Read-Only)**: Badge showing legacy record count; read-only table of historical `purchase` records (ID, Title, Vendor, Price, Purchase Date) with an info banner explaining that new purchases are now tracked via `/accounting`.

---

## 5. MCP Tools Co-Maintenance (`AGENTS.md` Rule 9)

- **[`McpSpendTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpSpendTools.java)**:
  - `listContracts`: include `accountingTemplateId` and `accountingTemplateName` in each returned map.
  - `createContract`: add optional `@Nullable UUID accountingTemplateId` parameter to link a split template at creation time.
  - Add `bookContract(Long contractId, @Nullable String dateStr)` `@Tool` to trigger 1-click booking of a contract's linked template via `AccountingTemplateService.applyTemplate(...)`.
  - Add `listLargeExpenses(@Nullable Double minAmount, @Nullable Integer fiscalYear, @Nullable Integer limit)` `@Tool` (default `minAmount = 100.0`, default active fiscal year, sorted by `entryDate DESC`) so LLMs can query `/purchases` data directly from Accounting alongside legacy `getPurchases`.

---

## 6. Verification, Documentation & Tests

### Automated Tests
1. **`ContractAccountingIT.java`** (`@Transactional` integration test extending `AbstractIntegrationTest`):
   - Link a `Contract` to a fixed-amount `AccountingTemplate` and verify `POST /contracts/{id}/book` creates a balanced `AccountingTransaction`.
   - Link a `Contract` to a percentage-based `AccountingTemplate` and verify `POST /contracts/{id}/book` uses `Contract.fee` as `totalAmount`.
   - Attach an active `AccountingScheduledTx` to the contract's template, call `POST /contracts/{id}/terminate`, and verify the contract is terminated **and** the scheduled transaction is automatically deactivated (`active == false`).
   - Run `AccountingBookService.closeAndOpenNextYear(...)` and verify the active `Contract` is automatically re-linked to the cloned `AccountingTemplate` in year `Y+1` (while inactive contracts are not re-linked).
2. **`PurchaseAccountingIT.java`** (`@Transactional` integration test extending `AbstractIntegrationTest`):
   - Seed `EXPENSE` splits below and above `100 €` across two fiscal years and two expense accounts, plus a legacy `Purchase`.
   - Verify `GET /purchases` defaults to `minAmount = 100.00` and active fiscal year, excluding `< 100 €` splits and negative closing/refund splits.
   - Verify custom `minAmount` (e.g. `50`, `250`), `year=all`, and `accountId` filters.
   - Verify legacy `Purchase` entries are rendered in the read-only Legacy Purchases section.
3. **Compilation & Test Run**:
   - Run `./gradlew test --tests "*Contract*" --tests "*Purchase*" --tests "*AccountingBook*" -x jacocoTestReport` and verify **0 NullAway warnings** and all tests pass.

### Living Documentation (`AGENTS.md` Rules 1–3)
- **[`DECISIONS.md`](file:///home/simon/code/eclipse/slm/DECISIONS.md)**: Add **ADR 046: Integrating Contracts with Accounting Split Templates and Purchases with Threshold-Filtered Accounting Expenses**.
- **[`CHANGELOG.md`](file:///home/simon/code/eclipse/slm/CHANGELOG.md)**: Document the new features, schema migration (`migration_2026-12-24.sql`), rollover behavior, and MCP tool updates under `[0.0.3-rc23]`.
