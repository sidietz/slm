# Plan: Double-Entry Accounting Module under Spend Management (GnuCash-Inspired)

## Insights from [`MYKR.csv`](file:///home/simon/code/eclipse/slm/MYKR.csv) & [`GCCA.csv`](file:///home/simon/code/eclipse/slm/GCCA.csv) (Including BAföG)

Both [`GCCA.csv`](file:///home/simon/code/eclipse/slm/GCCA.csv) (102 accounts — GnuCash's German standard personal Chart of Accounts) and [`MYKR.csv`](file:///home/simon/code/eclipse/slm/MYKR.csv) (106 accounts — your personalized German CoA) share the exact same 12-column German GnuCash CSV format and highlight three key design requirements:

1. **BAföG Dual-Account Multi-Split Pattern (`INCOME` + `LIABILITY`)**:
   - Both files explicitly split BAföG into two separate accounts:
     - `INCOME`: `Erträge:BAFöG` (`GCCA.csv`) / `Erträge:BAföG` (`MYKR.csv`) — *"BAFöG-Leistungen"* (50% non-repayable grant / *Zuschuss*).
     - `LIABILITY`: `Fremdkapital:Kredite:BAFöG` — *"Darlehensanteil des BAFöGs"* (50% interest-free loan portion).
   - Every monthly BAföG payout is therefore a **3-way multi-split transaction** (e.g. for €934.00: Debit `Girokonto` `+934.00`, Credit `Erträge:BAFöG` `-467.00`, Credit `Fremdkapital:Kredite:BAFöG` `-467.00`). Later repayment—and any early-repayment discount (*Nachlass*) or statutory debt-cap waiver (*Darlehensobergrenze*)—also uses a multi-split entry across `BANK`, `LIABILITY`, and `INCOME`.
   - **Design impact**: Multi-split entry (3+ splits) must be a **first-class Must Have** in both the UI (live Debit/Credit/Imbalance indicator + quick "Add Split" / "Split Remaining" helper) and `McpAccountingTools`.
2. **Duplicate Short Account Names Across Branches (`full_name` Disambiguation)**:
   - Names like `BAFöG`, `Bausparvertrag` (4×), `Auto` (3×), `Sonstige` (5×), and `Reparaturen` (2×) appear under different parent branches (`ASSET`, `LIABILITY`, `INCOME`, `EXPENSE`).
   - **Design impact**: Every UI dropdown, register header, and MCP tool must display and resolve accounts by **`fullName`** (e.g. `Fremdkapital:Kredite:BAFöG` vs. `Erträge:BAFöG`) along with an `AccountType` badge—never by ambiguous short `name` alone.
3. **Case-Variant Paths & Investment Accounts**:
   - `GCCA.csv` uses `Erträge:BAFöG` while `MYKR.csv` uses `Erträge:BAföG`. CSV upsert and MCP path lookup should match `full_name` **case-insensitively** to avoid accidental duplicates.
   - Both files model brokerage/depot accounts (`Aktiendepot`, `Depot comdirect`, `Depot TR`) as `ASSET` (`EUR` / `CURRENCY`) accounts rather than share-lot `STOCK`/`MUTUAL` accounts—confirming that full securities/lot tracking belongs in *Too Complex*.

---

## Part 1: GnuCash Feature Analysis & 4-Tier Prioritization

### 1. Must Haves (Core MVP — Phase 1)
| Feature | Description & SLM Fit |
|---|---|
| **Hierarchical Chart of Accounts (CoA)** | Tree of accounts with `:` full-path hierarchy, `AccountType` (`ASSET`, `BANK`, `CASH`, `CREDIT`, `LIABILITY`, `INCOME`, `EXPENSE`, `EQUITY`), `code`, `description`, `color`, `notes`, `currency/symbol` (`EUR`), `namespace` (`CURRENCY`), `hidden`, `taxRelated`, and `placeholder` (grouping-only, blocks direct posting). Always disambiguated by `fullName` + type badge. |
| **GnuCash CSV Account Tree Import & Export** | Lossless round-trip CSV import & export compatible with both [`MYKR.csv`](file:///home/simon/code/eclipse/slm/MYKR.csv) and [`GCCA.csv`](file:///home/simon/code/eclipse/slm/GCCA.csv) — supporting German & English GnuCash headers, RFC 4180 quoted values (`"Fahrkarten Bus, Bahn, Flugzeug"`, `"rgb(237,236,235)"`), case-insensitive `full_name` upsert, automatic parent linking, and an optional one-click *"Load German Standard CoA (GCCA)"* starter seed. |
| **Strict Double-Entry & First-Class Multi-Split Ledger** | Every `AccountingTransaction` has 2+ `AccountingSplit` rows enforced to balance to zero (`SUM(amount) == 0.00`). Supports both quick 2-account transfers and smooth **3+ multi-split entries** (essential for **BAföG 50/50 grant+loan**, gross-to-net salary with taxes/insurance, and loan repayments with interest/waivers), with a live imbalance indicator in the UI. |
| **Opening Balances (`Anfangsbestand`)** | Record initial balances against an `EQUITY` account (`Anfangsbestand`) as standard balanced transactions. |
| **Account Register & Recursive Rollup Balances** | Click any account to inspect its register with running balance, date/search filters, and add/edit/delete transactions. Placeholder parent accounts (`Aktiva`, `Fremdkapital`, `Fremdkapital:Kredite`, `Aufwendungen`, `Erträge`) display live recursive subtree totals. |
| **Spend Management Integration** | New **Accounting** tile on [`spend-management.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/spend-management.html) (`/accounting`); legacy `Purchase`/`Contract` data is untouched (no migration). |
| **SLM MCP Tools (`McpAccountingTools`)** | Required per `AGENTS.md` Rule 9: `listAccounts`, `getAccountBalances`, `listLedgerTransactions`, `recordLedgerTransaction` (accepting 2-split shorthand OR arbitrary multi-split list for BAföG/salary), resolving accounts by `accountId` or `fullName`. |

---

### 2. Should Haves (High-Value Personal Finance — Phase 2)
| Feature | Description & SLM Fit |
|---|---|
| **Reusable Multi-Split Templates / Presets** | Save named split templates (e.g. **"BAföG 50/50 Payout"** splitting any entered total 50% to `Erträge:BAFöG` and 50% to `Fremdkapital:Kredite:BAFöG`, or **"Monthly Salary"**) for one-click booking with custom total amount. |
| **Core Financial Reports** | **Net Worth / Balance Sheet** (`Assets − Liabilities`, explicitly surfacing debt like `Fremdkapital:Kredite:BAFöG`), **Income Statement / Cash Flow** (`Income − Expenses` by WTD/MTD/Month/Year/Custom), and **Expense Breakdown by Category Tree** (Chart.js). |
| **Transaction Reconciliation (`N` / `C` / `R`)** | Mark splits as *New (`N`)*, *Cleared (`C`)*, or *Reconciled (`R`)* against bank statements with a statement-balance check. |
| **Transaction CSV Import & Export** | Import bank CSV statements (Sparkasse / comdirect / N26 / Amex) with column mapping + duplicate detection, and export transactions in GnuCash-compatible CSV format. |
| **Quick-Entry Auto-Complete & Cross-Ledger Search** | Remember recent descriptions + default counter-accounts, and filter across all accounts by date range, account subtree, amount range, description/memo, or reconciliation status. |

---

### 3. Nice to Haves (Polished Power-User Features — Phase 3)
| Feature | Description & SLM Fit |
|---|---|
| **Scheduled / Recurring Transactions** | Templates for monthly rent, BAföG, salary, insurance, and subscriptions with due reminders and one-click "Post Due Transactions". |
| **Budgeting (Monthly / Yearly Targets)** | Set monthly/annual target amounts per `EXPENSE` / `INCOME` account with Budget vs. Actual progress bars. |
| **Receipt / Document Attachment** | Attach PDF/image receipts to an `AccountingTransaction` via SLM's path-traversal-safe storage service pattern (ADR 007). |
| **Basic Multi-Currency Support** | Non-EUR accounts (`USD`, `CHF`) with manual exchange rates on cross-currency splits (`EUR` single-currency in Phase 1). |
| **Year-End Closing Entry Helper** | Optional wizard to generate closing entries zeroing `INCOME`/`EXPENSE` into `EQUITY`. |

---

### 4. Too Complex / Out of Scope (Explicitly Excluded)
| Feature | Why Excluded |
|---|---|
| **HBCI / FinTS / AqBanking / OFX Direct Connect** | Heavy FinTS/HBCI protocol maintenance, TAN/2FA flows (chipTAN, photoTAN, pushTAN), bank-specific quirks, and PSD2 compliance. Bank CSV import (Phase 2) covers 95% of the value safely. |
| **Investment Portfolio, Lot Tracking & Live Stock Quotes (`Finance::Quote`)** | Share counts, FIFO/LIFO tax lots, splits, dividends, realized/unrealized gains, and live price scrapers belong in a dedicated tool (e.g. Portfolio Performance). Both `MYKR.csv` and `GCCA.csv` model depots as `ASSET` (`EUR`) accounts. |
| **Small Business ERP Suite (A/R, A/P, Invoicing, Payroll)** | Accrual invoicing, dunning, payroll, and VAT/UStVA returns are out of scope for personal spend management. |
| **Loan / Mortgage Amortization Calculators** | Complex compounding schedules and variable-rate tables (simple multi-split principal/interest/waiver entries suffice, including BAföG). |
| **Custom Guile/Scheme Report Scripting & Tax Forms (TXF / ELSTER)** | Embedded scripting engine and country-specific tax export formats add disproportionate complexity. |
| **Check Printing Layouts** | Obsolete in European/German personal banking. |

---

## Part 2: Proposed Phase 1 Architecture (Must Haves)

### 0. Hierarchy Storage Evaluation: PostgreSQL `ltree` vs. `parent_id` + `full_name`
We evaluated PostgreSQL's `ltree` extension (`CREATE EXTENSION ltree;` with GIST index) for storing the hierarchical Chart of Accounts:

| Criterion | PostgreSQL `ltree` | `parent_id` (Adjacency List) + `full_name` (Materialized GnuCash Path) |
|---|---|---|
| **Character Restrictions** | **Strict**: `ltree` labels reject spaces, slashes, dots, and colons. Real accounts in `MYKR.csv`/`GCCA.csv` contain spaces (`Girokonto comdirect`, `Kreditkarte N26`), slashes (`Musik/Kino`), and German umlauts (`Barvermögen`, `BAFöG`, `Möbel`) — requiring a separate slugified or ID-based shadow path. | **None**: `full_name` stores the exact GnuCash `Volle Kontobezeichnung` (`Aufwendungen:Unterhaltung:Musik/Kino`) verbatim with 1:1 CSV round-trip fidelity. |
| **JPA / Hibernate 7 Support** | Requires a custom Hibernate `UserType` or `@ColumnTransformer` cast (`::ltree`) and native SQL for `<@` / `@>` operators. | Native JPA (`UUID parent_id` + `String fullName`), zero custom types, full Spring Data JPA compatibility. |
| **Reparenting / Renaming** | Requires rewriting all descendant `ltree` paths via trigger or bulk update. | `parent_id` handles structural moves naturally; only `full_name` prefix updates on rename/move (trivial for ~100 rows). |
| **Performance at SLM Scale** | Built for 100k–10M+ node trees with ad-hoc wildcard path queries (`*.Auto.*`). | A personal CoA has **~100–300 accounts** (`GCCA.csv` = 102, `MYKR.csv` = 106). One `GROUP BY account_id` SQL query on `accounting_split` + in-memory tree rollup runs in `< 1 ms`; SQL subtree filtering also works natively via `full_name LIKE 'prefix:%'` or `WITH RECURSIVE`. |

**Recommendation**: **Do not use `ltree`.** Use **`parent_id` + `full_name`** — it is simpler, avoids shadow-path synchronization and Hibernate `UserType` friction, natively supports every character in `MYKR.csv`/`GCCA.csv`, and is already sub-millisecond at personal-finance scale. (We will capture this evaluation in **ADR 039**.)

### 1. Database Schema (`enums.sql`, `tables.sql`, `init.sql`, `schema-init.sql`, `migration_2026-12-13.sql`)
- **Enum `account_type`**: `ASSET`, `BANK`, `CASH`, `CREDIT`, `LIABILITY`, `INCOME`, `EXPENSE`, `EQUITY`.
- **Enum `reconcile_state`**: `NEW`, `CLEARED`, `RECONCILED`.
- **Table `accounting_account`**: `id UUID PRIMARY KEY DEFAULT uuidv7()`, `parent_id UUID REFERENCES accounting_account(id) ON DELETE RESTRICT`, `account_type`, `name`, `full_name` (unique, case-insensitive index `LOWER(full_name)`), `code`, `description`, `color`, `notes`, `currency` (`EUR`), `namespace` (`CURRENCY`), `hidden`, `tax_related`, `placeholder`.
- **Table `accounting_transaction`**: `id UUID PRIMARY KEY DEFAULT uuidv7()`, `entry_date DATE NOT NULL`, `num`, `description NOT NULL`, `notes`, `currency` (`EUR`), `created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP`.
- **Table `accounting_split`**: `id UUID PRIMARY KEY DEFAULT uuidv7()`, `transaction_id UUID NOT NULL REFERENCES accounting_transaction(id) ON DELETE CASCADE`, `account_id UUID NOT NULL REFERENCES accounting_account(id) ON DELETE RESTRICT`, `amount NUMERIC(14, 2) NOT NULL` (`+` Debit / `-` Credit), `memo`, `reconcile_state`.

### 2. Services, Controller, UI & MCP
- **`AccountingCsvService`**: Lossless import/export of `MYKR.csv` and `GCCA.csv` (German & English GnuCash headers, RFC 4180 quoting, parent-first resolution, case-insensitive `full_name` upsert) + built-in seed loader for `GCCA.csv`.
- **`AccountingService`**: Enforces `SUM(splits) == 0.00`, blocks posting to `placeholder = true` accounts, calculates leaf & recursive subtree balances, and computes Net Worth / Assets / Liabilities / Monthly Income & Expense KPIs.
- **`AccountingController` (`/accounting`, `/accounting/**`)**:
  - Chart of Accounts tree view with collapsible hierarchy, rollup balances, KPI cards, CSV Import/Export, optional "Load German Standard CoA (GCCA)" button when empty, Add Account modal, and **New Transaction** modal with both **Simple Transfer (2 splits)** and **Multi-Split (3+ splits, e.g. BAföG 50/50)** with live imbalance readout.
  - Account Register view (`/accounting/accounts/{id}`) with running balance and pre-selected quick entry.
- **Navigation & Security**: Add **Accounting** tile on [`spend-management.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/spend-management.html) and permit `/accounting` and `/accounting/**` in [`SecurityConfig.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/SecurityConfig.java).
- **MCP Tools (`McpAccountingTools.java`)**: Registered in [`McpServerConfig.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpServerConfig.java) with `listAccounts`, `getAccountBalances`, `listLedgerTransactions`, and `recordLedgerTransaction` (supporting multi-split arrays and `fullName` resolution).
- **Tests & Docs**: `AccountingCsvServiceTest` (round-tripping **both** [`MYKR.csv`](file:///home/simon/code/eclipse/slm/MYKR.csv) and [`GCCA.csv`](file:///home/simon/code/eclipse/slm/GCCA.csv)), `AccountingIT` (verifying BAföG 3-split booking, zero-balance enforcement, placeholder blocking, rollup balances, UI, and MCP tools), **ADR 039** in `DECISIONS.md`, and `CHANGELOG.md`.
