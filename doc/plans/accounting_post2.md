# Plan: Double-Entry Accounting Module under Spend Management (GnuCash-Inspired)

## Status Overview
- **Phase 1 — Must Haves**: ✅ **Implemented** (ADR 039, verified by `AccountingCsvServiceTest` & `AccountingIT`, 0 NullAway warnings).
- **Phase 2 — Should Haves**: ✅ **Implemented** (ADR 040, verified by `AccountingTransactionCsvServiceTest` & `AccountingPhase2IT`, 0 NullAway warnings).
- **Phase 3 — Nice to Haves**: 📝 **In Planning (Detailed Blueprint Below)**.
- **Too Complex / Out of Scope**: ❌ Excluded (HBCI/FinTS, investment lot/quote tracking, small-business ERP/invoicing, loan amortization calculators, Guile scripting, check printing).

---

## Part 1: Phase 1 — Must Haves (✅ Implemented — ADR 039)
- [x] **Hierarchical Chart of Accounts (`parent_id` + `full_name`)**: Evaluated and skipped `ltree`; implemented `accounting_account` with UUIDv7 PKs, 8 `account_type` values, placeholder grouping, case-insensitive `LOWER(full_name)` uniqueness, and full-path disambiguation (`Fremdkapital:Kredite:BAFöG` vs. `Erträge:BAFöG`).
- [x] **GnuCash CSV Account Tree Import & Export**: [`AccountingCsvService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/AccountingCsvService.java) with lossless RFC 4180 round-trip for both [`MYKR.csv`](file:///home/simon/code/eclipse/slm/MYKR.csv) and bundled [`GCCA.csv`](file:///home/simon/code/eclipse/slm/src/main/resources/accounting/GCCA.csv).
- [x] **Strict Multi-Split Double-Entry Ledger**: [`AccountingService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/AccountingService.java) enforcing `SUM(splits) == 0.00`, blocking placeholder posting, supporting 2-split and 3+ multi-split entries, and computing recursive parent rollups & Net Worth KPIs.
- [x] **UI, Register & Spend Management Tile**: Added **Accounting** tile on [`spend-management.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/spend-management.html), [`AccountingController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/AccountingController.java), [`accounting.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/accounting.html), and [`accounting-register.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/accounting-register.html).
- [x] **MCP Tools & Migration**: [`McpAccountingTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpAccountingTools.java) registered in [`McpServerConfig.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpServerConfig.java), transactional [`migration_2026-12-13.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/migration_2026-12-13.sql), and tests in [`AccountingIT.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/AccountingIT.java).

---

## Part 2: Phase 2 — Should Haves (✅ Implemented — ADR 040)
- [x] **Reusable Multi-Split Templates & BAföG 50/50 Preset**: `accounting_template` & `accounting_template_line` ([`migration_2026-12-13_2.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/migration_2026-12-13_2.sql)), [`AccountingTemplateService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/AccountingTemplateService.java) with exact odd-cent rounding safety, and one-click BAföG 50/50 booking on [`accounting.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/accounting.html).
- [x] **Core Financial Reports (`/accounting/reports`)**: [`AccountingReportService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/AccountingReportService.java) & [`accounting-reports.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/accounting-reports.html) with Balance Sheet, Income Statement, Savings Rate %, Expense Doughnut Chart, and 12-Month Cash Flow & Net Worth trend.
- [x] **Split Reconciliation (`N` / `C` / `R`)**: Clickable split state cycling and Statement Reconciliation bar (`Target − Cleared` + one-click Finalize) on [`accounting-register.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/accounting-register.html).
- [x] **Transaction CSV Import & Export**: [`AccountingTransactionCsvService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/AccountingTransactionCsvService.java) & [`accounting-import.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/accounting-import.html) with GnuCash multiline export and 2-step bank CSV import with duplicate flagging & counter-account suggestions.
- [x] **Cross-Ledger Search (`/accounting/ledger`), Auto-Complete & Phase 2 MCP Tools**: Subtree-aware [`accounting-ledger.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/accounting-ledger.html), `/accounting/api/suggestions`, 5 new MCP tools in [`McpAccountingTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpAccountingTools.java), and [`AccountingPhase2IT.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/AccountingPhase2IT.java).

---

## Part 3: Detailed Implementation Plan for Phase 3 — Nice to Haves

### 3.0 GnuCash XML (`.gnucash` / `.xml`) Full Import & Import Button Guards
Based on inspecting [`gnucash.gnucash`](file:///home/simon/code/eclipse/slm/gnucash.gnucash) (gzip-compressed `gnc-v2` XML containing **107 accounts** including 1 `ROOT`, **519 transactions**, plus an internal `<gnc:template-transactions>` block with 8 scheduled-transaction templates):

- **`AccountingGnuCashXmlService.java`**:
  - **Auto-detect GZIP vs. Plain XML**: Peek the first 2 bytes (`0x1F, 0x8B`); wrap in `GZIPInputStream` when gzipped, or parse directly when uncompressed `.xml`.
  - **XXE-Safe DOM/StAX Parsing**: Disable DTDs and external entities (`disallow-doctype-decl = true`).
  - **Scope to `<gnc:book>` Direct Children**: Import only direct `<gnc:account>` and `<gnc:transaction>` children of `<gnc:book>`, explicitly skipping `<act:type>ROOT</act:type>` and `<gnc:template-transactions>` (which use synthetic `template` commodities).
  - **Account Tree Reconstruction**: Map GnuCash GUIDs → `AccountingAccount`, resolve `<act:parent type="guid">` recursively to build `fullName` (`Aktiva:Barvermögen:Girokonto`), extract `<act:code>`, `<act:description>`, `<act:commodity>` (`currency`/`namespace`), and `<act:slots>` (`placeholder`, `hidden`, `color`, `notes`).
  - **Transactions & Exact Rational Splits**: Parse `<trn:description>`, `<trn:num>`, `<trn:date-posted>` (preferring `<slot:key>date-posted</slot:key><gdate>YYYY-MM-DD</gdate>`), and each `<trn:split>` (`<split:value>` rational fraction like `5000/100` → exact `BigDecimal("50.00")`, `<split:quantity>` for multi-currency `nativeAmount`, `<split:memo>`, `<split:reconciled-state>`: `n` → `NEW`, `c` → `CLEARED`, `y` → `RECONCILED`), verifying every imported transaction sums to `0.00`.
  - **Single Atomic Transaction**: Entire XML import executes in one `@Transactional` call — any malformed file rolls back cleanly.
- **Import Button Guards (UI Disabled State + Server-Side Enforcement)**:
  - **Import GnuCash Accounts CSV** & **Load German Standard (GCCA)**: Clickable/allowed **only when `accountCount == 0`** (disabled with tooltip `"Available only when no accounts exist"` otherwise).
  - **Import GnuCash XML (`.gnucash` / `.xml`)**: Clickable/allowed **only when `accountCount == 0 && transactionCount == 0`** (disabled with tooltip `"Available only when no accounts or transactions exist"` otherwise).
  - **Bank Statement CSV Import (`/accounting/import-transactions`)**: Enabled only when `accountCount > 0` (requires accounts to map statements to) — or let me know if you also want it disabled once transactions exist.
- **Verification**: Round-trip integration test in `AccountingPhase3IT` importing [`gnucash.gnucash`](file:///home/simon/code/eclipse/slm/gnucash.gnucash) directly and asserting all 106 non-root accounts and 519 balanced transactions are imported cleanly, plus asserting HTTP/server-side rejection when attempting to re-import into a non-empty ledger.

---

### 3.1 Scheduled / Recurring Transactions (`/accounting/scheduled`)
Automate recurring bookings (monthly rent, BAföG 50/50 payout, salary, insurance) by building directly on Phase 2's `accounting_template` so every scheduled transaction supports both 2-split and multi-split entries:

- **Enum `schedule_frequency`**: `DAILY`, `WEEKLY`, `BIWEEKLY`, `MONTHLY`, `QUARTERLY`, `YEARLY`.
- **Table `accounting_scheduled_tx`**:
  - `id UUID PRIMARY KEY DEFAULT uuidv7()`
  - `name TEXT NOT NULL UNIQUE`
  - `template_id UUID NOT NULL REFERENCES accounting_template(id) ON DELETE CASCADE`
  - `amount NUMERIC(14, 2)` (used for percentage-based templates like BAföG 50/50; nullable for fixed-amount templates)
  - `frequency schedule_frequency NOT NULL DEFAULT 'MONTHLY'`
  - `next_run_date DATE NOT NULL`
  - `end_date DATE` (optional stop date)
  - `last_run_date DATE`
  - `active BOOLEAN NOT NULL DEFAULT TRUE`
- **Workflow & UI**:
  - Dedicated `/accounting/scheduled` page (linked from the Accounting sub-nav) to create, pause/resume, delete, or manually run scheduled transactions.
  - Due-reminder banner on `/accounting` whenever `next_run_date <= today` for active schedules, with one-click **"Post Due"** (single or **"Post All Due"**) that calls `AccountingTemplateService.applyTemplate(...)`, advances `next_run_date` by `frequency`, records `last_run_date`, and auto-deactivates if `next_run_date > end_date`.

---

### 3.2 Monthly & Yearly Budgeting (`/accounting/budgets`)
Track planned vs. actual spending and income per account:

- **Table `accounting_budget`**:
  - `id UUID PRIMARY KEY DEFAULT uuidv7()`
  - `account_id UUID NOT NULL REFERENCES accounting_account(id) ON DELETE CASCADE`
  - `budget_year INTEGER NOT NULL`
  - `budget_month INTEGER CHECK (budget_month BETWEEN 1 AND 12)` (`NULL` = full-year budget target; `1..12` = monthly target)
  - `target_amount NUMERIC(14, 2) NOT NULL`
  - `notes TEXT`
  - Unique index on `(account_id, budget_year, COALESCE(budget_month, 0))`.
- **Workflow & UI**:
  - `/accounting/budgets?year=YYYY&month=M` (with Year-only toggle):
  - Displays each budgeted account alongside actual spend/income for that period, **remaining amount**, and a color-coded Bootstrap progress bar (green `< 80%`, yellow `80–100%`, red `> 100%`).
  - Summary KPI cards: **Total Budgeted**, **Total Actual**, **Remaining**, and **Over-Budget Count**.
  - Quick form to add/update/delete a budget target (plus "Copy Previous Month's Budgets" convenience action).

---

### 3.3 Receipt / Document Attachments (ADR 007 Path-Traversal-Safe Storage)
Attach invoices, PDFs, or receipt photos directly to any `AccountingTransaction`:

- **Table `accounting_attachment`**:
  - `id UUID PRIMARY KEY DEFAULT uuidv7()`
  - `transaction_id UUID NOT NULL REFERENCES accounting_transaction(id) ON DELETE CASCADE`
  - `original_filename TEXT NOT NULL`
  - `stored_filename TEXT NOT NULL UNIQUE` (`<uuid>.<ext>`)
  - `content_type TEXT NOT NULL`
  - `file_size BIGINT NOT NULL`
  - `uploaded_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP`
- **Storage Service (`AccountingAttachmentStorageService`)**:
  - Configurable root directory `slm.accounting.attachments-dir=${SLM_ACCOUNTING_ATTACHMENTS_DIR:./data/accounting-attachments}`.
  - Enforces ADR 007 canonical path boundary check: `targetPath.normalize().toAbsolutePath().startsWith(baseDir)`.
  - Preserves original bytes without transcoding; allows `.pdf`, `.jpg`, `.jpeg`, `.png`, `.webp`, `.heic`.
- **Endpoints & UI**:
  - `POST /accounting/transactions/{id}/attachments` (upload), `GET /accounting/attachments/{id}` (inline/download), `POST /accounting/attachments/{id}/delete`.
  - Paperclip count badge + attachment upload/view modal on `/accounting` and `/accounting/accounts/{id}`.

---

### 3.4 Basic Multi-Currency Support
Support non-EUR accounts (e.g. `USD`, `CHF`, `GBP`) cleanly without breaking the base-currency (`EUR`) zero-balance invariant:

- **Schema Additions on `accounting_split`**:
  - `native_amount NUMERIC(14, 2)` (amount in the account's own currency, e.g. `-100.00 USD`; `NULL` when account currency equals transaction currency `EUR`).
  - `exchange_rate NUMERIC(12, 6) DEFAULT 1.000000` (conversion rate from native currency to base currency `EUR`, so `amount ≈ native_amount * exchange_rate` and `SUM(amount) == 0.00` always holds in `EUR`).
- **UI & Register**:
  - Allow selecting currency (`EUR`, `USD`, `CHF`, `GBP`, or custom 3-letter ISO code) in the New Account modal.
  - When a split references a non-EUR account, show native amount + exchange rate fields in the transaction modal and display both native and EUR values in the account register.

---

### 3.5 Year-End Closing Entry Helper (`/accounting/year-end-close`)
Optional non-destructive wizard for users who want formal annual book closing:

- Select **Fiscal Year** (e.g. `2026`) and **Target Equity Account** (e.g. `Anfangsbestand` or `Eigenkapital:Jahresabschluss`).
- **Step 1 — Preview**: Lists every `INCOME` and `EXPENSE` account with a non-zero net balance in that calendar year, showing the exact reversing split for each account plus the balancing net profit/loss split into the chosen `EQUITY` account.
- **Step 2 — Post Closing Entry**: One-click button creates a single balanced `AccountingTransaction` dated `YYYY-12-31` (`num = CLOSE-YYYY`, `description = "Year-End Closing YYYY"`).

---

### 3.6 Schema, Migration, MCP Tools & Verification
- **Database Synchronization**: Update `enums.sql`, `tables.sql`, `init.sql`, `schema-init.sql`, and create transactional `migration_YYYY-MM-DD[_N].sql` (`BEGIN;` ... `COMMIT;`, using actual current calendar date per `AGENTS.md` Rule 6).
- **MCP Tools (`McpAccountingTools.java`)**:
  - `listScheduledTransactions()`, `postDueScheduledTransactions()`
  - `listBudgets(year, month)`, `setBudget(accountFullName, year, month, targetAmount, notes)`
  - `previewYearEndClose(year)`
- **Tests & Docs**:
  - `AccountingAttachmentStorageServiceTest` (including CWE-22 path traversal rejection test).
  - `AccountingPhase3IT` (scheduled BAföG recurrence + date advancement, monthly/yearly budget vs. actual calculation, attachment upload/download/delete, multi-currency split recording, year-end closing preview & execution, and Phase 3 MCP tools).
  - Document **ADR 041** in [`DECISIONS.md`](file:///home/simon/code/eclipse/slm/DECISIONS.md) and update [`CHANGELOG.md`](file:///home/simon/code/eclipse/slm/CHANGELOG.md).
