# Implementation Plan: Tax-Relevant Accounting Items (`/tax-items`) & Modular Annual Tax Declaration (`/tax-declaration`)

## Confirmed Architecture & Scope
1. **Routes & Finance Management Integration**:
   - **`/tax-items`**: Year-wise (tab per year) **Tax Income & Expenses** hub — displays all Accounting splits marked as tax-relevant alongside standalone manual tax entries, with 2-level Category & Subcategory classification and 1 typed PDF receipt per entry.
   - **`/tax-declaration`**: Year-wise **Annual Income Tax Calculator (`Einkommensteuererklärung`)** built on a modular **`TaxAnlageCalculator` SPI**, supporting both `SINGLE` (*Einzelveranlagung*) and `MARRIED_JOINT` (*Zusammenveranlagung / Splittingtarif*) assessments.
   - Both tiles are accessible from [`/finance-management`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/finance-management.html) and cross-linked with `/tax`.
2. **Accounting Split Marking + Manual Entries**:
   - Add `tax_relevant BOOLEAN NOT NULL DEFAULT FALSE` on `accounting_split` (auto-checked when `accounting_account.tax_related = true`, toggleable via checkbox in Accounting register/ledger/transaction modal).
   - Toggling a split as `tax_relevant = true` automatically creates/syncs a linked `tax_item` for the transaction's year; standalone manual `tax_item`s (e.g. *Pendlerpauschale*, *Homeoffice-Pauschale*, *Lohnsteuerbescheinigung*) are also supported directly in `/tax-items`.
3. **Typed PDF Receipts (`tax_document`, ADR 007)**:
   - One optional typed PDF per `tax_item` (`INVOICE`, `PAYSLIP_MONTHLY`, `LOHNSTEUERBESCHEINIGUNG`, `DONATION_RECEIPT`, `INSURANCE_CERTIFICATE`, `BANK_TAX_CERTIFICATE`, `RENTAL_STATEMENT`, `OTHER`) stored via canonical path-checked `TaxDocumentStorageService`, plus the option to reference an existing `AccountingAttachment` from the linked Accounting transaction.
4. **Payroll Integration (`PayrollTaxService` → `Anlage N` & `Anlage Vorsorgeaufwand`)**:
   - One-click **"Import from Payroll"** on `/tax-declaration` pre-fills annual gross salary, withheld `Lohnsteuer`/`Soli`/`KiSt`, and paid `RV`/`AV`/`KV`/`PV` from `PayrollTaxService`, while allowing manual override with official *elektronische Lohnsteuerbescheinigung* figures.
5. **Two-Phase Delivery on a Single Modular `TaxAnlageCalculator` SPI**:
   - **Phase 1 (Immediate)**: Schema & migration, Accounting `tax_relevant` checkboxes, `/tax-items` year-wise categorization + typed PDF receipts, core `/tax-declaration` engine (`§ 32a EStG` Single & Splittingtarif), 1-click Payroll import, and 4 core Anlagen: **`Anlage N`**, **`Sonderausgaben`**, **`Anlage Vorsorgeaufwand`**, and **`Anlage KAP`** (with *Sparer-Pauschbetrag* & *Günstigerprüfung*).
   - **Phase 2 (Follow-up Plug-ins)**: Drop-in `TaxAnlageCalculator` beans for **`Anlage Kind`** (*Kindergeld vs. Kinderfreibetrag Günstigerprüfung*), **`Anlage R`**, **`Anlage V`**, **`Anlage AV`** (*Riester*), **`Anlage Unterhalt`**, and **`Anlage Außergewöhnliche Belastungen`** (staged *zumutbare Belastung*).

---

## 1. Modular `TaxAnlageCalculator` SPI Architecture

```mermaid
flowchart LR
    Acc["Accounting Splits<br/>(tax_relevant = true)"] --> TI["/tax-items<br/>(Year-wise TaxItem + TaxDocument)"]
    Man["Manual Entries<br/>(LStB, Homeoffice, etc.)"] --> TI
    Pay["PayrollTaxService<br/>(1-Click Import)"] --> TD["TaxDeclaration<br/>(Year Profile)"]
    TI --> Engine["AnnualTaxDeclarationService"]
    TD --> Engine
    Engine --> P1["AnlageNCalculator"]
    Engine --> P2["SonderausgabenCalculator"]
    Engine --> P3["AnlageVorsorgeaufwandCalculator"]
    Engine --> P4["AnlageKapCalculator"]
    Engine -. "Phase 2 Plug-ins" .-> P5["Kind / R / V / AV / Unterhalt / AgB"]
    P1 & P2 & P3 & P4 & P5 --> Result["AnnualTaxResult<br/>zvE · ESt · Soli · KiSt · Refund/Due"]
```

- Every *Anlage* implements a single Spring-discovered interface:
  ```java
  public interface TaxAnlageCalculator {
      TaxAnlageCode getAnlageCode();
      String getDisplayName();
      int getSortOrder();
      AnlageCalculationResult calculate(TaxDeclarationContext ctx);
  }
  ```
- `AnlageCalculationResult` returns structured contributions:
  - `taxableIncomeDelta` (added to `Summe der Einkünfte`, e.g. Anlage N net income, Anlage R, Anlage V)
  - `deductionFromGdEDelta` (subtracted between `GdE` and `zvE`, e.g. Sonderausgaben, Vorsorgeaufwand, AgB, Unterhalt, Kinderfreibetrag)
  - `directTaxCreditDelta` (subtracted directly from `ESt`, e.g. `§ 34g EStG` political party donations 50% up to €825/€1,650)
  - `separateFlatTaxDelta` (e.g. `Anlage KAP` 25% *Abgeltungsteuer* when *Günstigerprüfung* does not favor progressive ESt)
  - `withheldTaxCreditDelta` (e.g. withheld `Kapitalertragsteuer` / `Lohnsteuer`)
  - `lineItems` (human-readable breakdown rows for the `/tax-declaration` UI)
- Adding any future *Anlage* (e.g. `Anlage G`, `Anlage S`, `Anlage SO`, `Anlage Energetische Maßnahmen`) requires **only** adding a new `@Component implements TaxAnlageCalculator` bean and enum values — zero changes to the core orchestrator.

---

## 2. Database Schema & Transactional Migration (`migration_2026-12-22_2.sql`)

Synchronized across [`enums.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/enums.sql), [`tables.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/tables.sql), [`init.sql`](file:///home/simon/code/eclipse/slm/init.sql), [`schema-init.sql`](file:///home/simon/code/eclipse/slm/src/test/resources/schema-init.sql), plus `src/main/resources/migration_2026-12-22_2.sql` (`BEGIN;` ... `COMMIT;`):

### New PostgreSQL Enums
- `tax_item_direction`: `'INCOME'`, `'EXPENSE'`
- `tax_filing_status`: `'SINGLE'`, `'MARRIED_JOINT'`
- `tax_document_type`: `'INVOICE'`, `'PAYSLIP_MONTHLY'`, `'LOHNSTEUERBESCHEINIGUNG'`, `'DONATION_RECEIPT'`, `'INSURANCE_CERTIFICATE'`, `'BANK_TAX_CERTIFICATE'`, `'RENTAL_STATEMENT'`, `'OTHER'`

### Schema Changes
1. **`accounting_split`**:
   - Add `tax_relevant BOOLEAN NOT NULL DEFAULT FALSE`.
2. **`tax_item`** (`id UUID PRIMARY KEY DEFAULT uuidv7()`):
   - `tax_year INTEGER NOT NULL`
   - `direction tax_item_direction NOT NULL` (`INCOME` / `EXPENSE`)
   - `accounting_split_id UUID UNIQUE REFERENCES accounting_split(id) ON DELETE SET NULL` (nullable for standalone manual entries)
   - `entry_date DATE NOT NULL`
   - `amount NUMERIC(14, 2) NOT NULL CHECK (amount >= 0)` (positive magnitude; `direction` carries sign)
   - `deductible_pct NUMERIC(5, 2) NOT NULL DEFAULT 100.00` (e.g. 50% mixed-use laptop)
   - `anlage_code TEXT NOT NULL DEFAULT 'UNASSIGNED'` (`N`, `SONDERAUSGABEN`, `VORSORGEAUFWAND`, `KAP`, `KIND`, `R`, `V`, `AV`, `UNTERHALT`, `AGB`, `UNASSIGNED`)
   - `category_code TEXT NOT NULL DEFAULT 'UNCATEGORIZED'`
   - `subcategory_code TEXT NOT NULL DEFAULT 'OTHER'`
   - `description TEXT NOT NULL`
   - `notes TEXT`
   - Index `idx_tax_item_year_dir ON tax_item (tax_year DESC, direction, entry_date DESC)`.
3. **`tax_document`** (`id UUID PRIMARY KEY DEFAULT uuidv7()`):
   - `tax_item_id UUID NOT NULL UNIQUE REFERENCES tax_item(id) ON DELETE CASCADE` (1 PDF per tax item)
   - `document_type tax_document_type NOT NULL DEFAULT 'INVOICE'`
   - `accounting_attachment_id UUID REFERENCES accounting_attachment(id) ON DELETE SET NULL` (optional reference to an existing Accounting attachment)
   - `original_filename TEXT`, `stored_filename TEXT UNIQUE`, `content_type TEXT`, `file_size BIGINT`
   - `uploaded_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP`
4. **`tax_declaration`** (`tax_year INTEGER PRIMARY KEY`):
   - `filing_status tax_filing_status NOT NULL DEFAULT 'SINGLE'`
   - `federal_state TEXT NOT NULL DEFAULT 'BY'`
   - `church_tax BOOLEAN NOT NULL DEFAULT FALSE`
   - `children_count SMALLINT NOT NULL DEFAULT 0`, `kindergeld_received NUMERIC(12, 2) NOT NULL DEFAULT 0.00`
   - `lohnsteuer_withheld NUMERIC(12, 2) NOT NULL DEFAULT 0.00`
   - `soli_withheld NUMERIC(12, 2) NOT NULL DEFAULT 0.00`
   - `kist_withheld NUMERIC(12, 2) NOT NULL DEFAULT 0.00`
   - `kap_tax_withheld NUMERIC(12, 2) NOT NULL DEFAULT 0.00`
   - `commuting_days INTEGER NOT NULL DEFAULT 0`, `commuting_km_one_way INTEGER NOT NULL DEFAULT 0`
   - `homeoffice_days INTEGER NOT NULL DEFAULT 0`
   - `notes TEXT`

---

## 3. 2-Level Category & Subcategory Taxonomy (`TaxCategoryCatalog.java`)

Structured, type-safe catalog mapping every `(Category → Subcategory)` to its `direction` and `TaxAnlageCode`:

| Direction | Category | Subcategories | Anlage |
|---|---|---|---|
| **EXPENSE** | Werbungskosten (Arbeitnehmer) | Arbeitsmittel, Fachliteratur, Fortbildung, Bewerbungskosten, Arbeitszimmer, Kontoführung, Sonstige WK | `N` |
| **EXPENSE** | Spenden & Mitgliedsbeiträge | Gemeinnützige Spenden (§ 10b), Politische Parteien (§ 34g/10b), Kirchliche Zwecke | `SONDERAUSGABEN` |
| **EXPENSE** | Sonderausgaben (Sonstige) | Gezahlte Kirchensteuer, Erstausbildung / Studium, Berufsausbildung | `SONDERAUSGABEN` |
| **EXPENSE** | Vorsorgeaufwendungen | Gesetzliche RV, Rürup / Basisrente, Basis-KV, Basis-PV, Arbeitslosenversicherung, Haftpflicht / Unfall / BU | `VORSORGEAUFWAND` |
| **EXPENSE** | Altersvorsorge (Riester) | Riester-Beiträge | `AV` *(Phase 2)* |
| **EXPENSE** | Vermietung & Verpachtung (WK) | Schuldzinsen, AfA / Abschreibung, Erhaltungsaufwand, Grundsteuer / Nebenkosten | `V` *(Phase 2)* |
| **EXPENSE** | Kinderbetreuung & Schulgeld | Kinderbetreuungskosten, Schulgeld | `KIND` *(Phase 2)* |
| **EXPENSE** | Unterhalt (§ 33a EStG) | Unterhaltsleistungen an Bedürftige | `UNTERHALT` *(Phase 2)* |
| **EXPENSE** | Außergewöhnliche Belastungen | Krankheitskosten, Pflegekosten, Behinderungsbedingte Kosten, Bestattungskosten | `AGB` *(Phase 2)* |
| **INCOME** | Nichtselbständige Arbeit | Bruttoarbeitslohn (Monatsgehalt), Sonderzahlung / Weihnachtsgeld, Jahres-Lohnsteuerbescheinigung | `N` |
| **INCOME** | Renteneinkünfte | Gesetzliche Rente (GRV), Private Rentenversicherung, Riester-Rente, Betriebsrente | `R` *(Phase 2)* |
| **INCOME** | Kapitalerträge | Zinsen, Dividenden, Kursgewinne / Fonds (ETF), Sonstige Kapitalerträge | `KAP` |
| **INCOME** | Vermietung & Verpachtung | Mieteinnahmen, Nebenkostenvorauszahlungen | `V` *(Phase 2)* |

---

## 4. Phase 1 Deliverables (Immediate Implementation)

1. **Accounting Tax-Relevant Checkbox**:
   - Add `taxRelevant` toggle endpoint (`POST /accounting/splits/{splitId}/toggle-tax`) and checkbox column on [`accounting-register.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/accounting-register.html) and [`accounting-ledger.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/accounting-ledger.html), plus auto-marking when posting to an account with `taxRelated = true`.
   - Syncing `tax_relevant = true` creates a `tax_item` (inferring `INCOME` vs. `EXPENSE` from `AccountingAccount.accountType` and `tax_year` from `entry_date.getYear()`); unchecking removes the linked `tax_item`.
2. **`/tax-items` Year-Wise Hub (`TaxItemController` + `tax-items.html`)**:
   - Year tabs (all years with items/books + current year), `All` / `Income` / `Expenses` filter pills, and KPI totals (`Total Tax Income`, `Total Tax Expenses`, `Uncategorized Count`, `Receipts Attached`).
   - Inline/modal 2-level Category + Subcategory + `deductiblePct` editor, **"+ Add Manual Tax Item"** modal, and **PDF Receipt Upload / Link Accounting Attachment / Download** (`TaxDocumentStorageService` with ADR 007 path boundary defense, configured via `slm.tax.documents-dir`).
3. **`/tax-declaration` Annual Tax Calculator (`TaxDeclarationController` + `tax-declaration.html`)**:
   - Year tabs, personal assessment profile form (`Einzelveranlagung` / `Zusammenveranlagung`, state, church tax, commuting km/days, homeoffice days, withheld `LSt`/`Soli`/`KiSt`/`KapESt`), and **1-click "Import from Payroll"** button.
   - Modular `AnnualTaxDeclarationService` running Phase 1 `TaxAnlageCalculator` beans:
     - `AnlageNCalculator` (with `Arbeitnehmer-Pauschbetrag` €1,230 vs. actual WK + `Pendlerpauschale` + `Homeoffice-Pauschale`)
     - `SonderausgabenCalculator` (`§ 10b` donations, `§ 34g` political party 50% direct tax credit, church tax, €36 Pauschbetrag)
     - `AnlageVorsorgeaufwandCalculator` (RV 100%, Basis-KV/PV, sonstige capped at €1,900/€2,800)
     - `AnlageKapCalculator` (`Sparer-Pauschbetrag` €1,000/€2,000, 25% `Abgeltungsteuer` + *Günstigerprüfung*)
   - Clear **Annual Tax Waterfall** (`Summe der Einkünfte` → `GdE` → `zvE` → `ESt` + `Soli` + `KiSt` − Direct Credits − Withheld Taxes = **Estimated Refund / Payment Due**) + per-Anlage expandable cards.
4. **Navigation, Security, MCP Tools, Tests & Docs**:
   - Add **Tax Items** (`/tax-items`) and **Annual Tax Declaration** (`/tax-declaration`) tiles on [`finance-management.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/finance-management.html) and permit them in [`SecurityConfig.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/SecurityConfig.java).
   - Extend [`McpTaxTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpTaxTools.java) with `listTaxItems`, `markSplitTaxRelevant`, `categorizeTaxItem`, `createManualTaxItem`, and `calculateAnnualTaxDeclaration`.
   - Unit tests (`AnnualTaxDeclarationServiceTest.java`, `TaxDocumentStorageServiceTest.java`) + integration tests (`TaxDeclarationIT.java`, `@Transactional`), **ADR 045** in [`DECISIONS.md`](file:///home/simon/code/eclipse/slm/DECISIONS.md), and [`CHANGELOG.md`](file:///home/simon/code/eclipse/slm/CHANGELOG.md).

---

## 5. Phase 2 Deliverables (Follow-Up)
Drop-in `TaxAnlageCalculator` beans (zero changes to core engine or schema):
- `AnlageKindCalculator` (*Kindergeld vs. Kinderfreibetrag Günstigerprüfung* + childcare costs)
- `AnlageRCalculator` (Federal pension `Besteuerungsanteil` & private pension `Ertragsanteil`)
- `AnlageVCalculator` (Rental income minus `Werbungskosten`)
- `AnlageAvCalculator` (*Riester* § 10a EStG + *Günstigerprüfung*)
- `AnlageUnterhaltCalculator` (`§ 33a Abs. 1 EStG`)
- `AnlageAgbCalculator` (*Außergewöhnliche Belastungen* § 33 EStG with 3-tier staged `zumutbare Belastung`).
