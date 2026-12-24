# Implementation Plan: Integrating Gift Management (`/gifts`) with `/accounting`

## Overview & Design Consistency

Following the same proven fiscal-year-agnostic pattern established for `/car-expenses` (ADR 047), `/gifts` integrates bidirectionally with `/accounting` using hierarchical **`account_full_name`** mappings and a **1:1 `accounting_transaction_id`** link on `gift`:

- **Default Mappings (matching bundled `GCCA.csv`)**:
  - `GIVEN` → **`Aufwendungen:Geschenke`** *(expense)*
  - `RECEIVED` → **`Erträge:Geschenke`** *(income, e.g. received cash gifts)*
- Because mappings are stored by `account_full_name` (not fiscal-year-specific UUIDs), they work automatically across all fiscal years (`AccountingBook`) and survive annual rollovers without migration.
- Migration [`migration_2026-12-24_4.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/migration_2026-12-24_4.sql) does **not** insert into `accounting_account`, so it executes cleanly regardless of whether an account book is already loaded.

---

## 1. Database Schema & Transactional Migration (`migration_2026-12-24_4.sql`)

### Schema Additions
1. **New table `gift_account_mapping`**:
   ```sql
   CREATE TABLE gift_account_mapping (
       direction gift_direction PRIMARY KEY,
       account_full_name TEXT NOT NULL,
       default_payment_account_full_name TEXT
   );

   INSERT INTO gift_account_mapping (direction, account_full_name) VALUES
       ('GIVEN', 'Aufwendungen:Geschenke'),
       ('RECEIVED', 'Erträge:Geschenke')
   ON CONFLICT (direction) DO NOTHING;
   ```
2. **Linkage column on `gift`**:
   - Add `accounting_transaction_id UUID REFERENCES accounting_transaction(id) ON DELETE SET NULL`
   - Add index `CREATE INDEX idx_gift_accounting_tx ON gift (accounting_transaction_id);`

### Files to Synchronize (`AGENTS.md` Rules 5 & 6)
- [`src/main/resources/tables.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/tables.sql)
- [`init.sql`](file:///home/simon/code/eclipse/slm/init.sql)
- [`src/test/resources/schema-init.sql`](file:///home/simon/code/eclipse/slm/src/test/resources/schema-init.sql)
- **New** [`src/main/resources/migration_2026-12-24_4.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/migration_2026-12-24_4.sql) (`BEGIN;` ... `COMMIT;`, idempotent).

---

## 2. Backend Domain & Service Layer

### Entities & Repositories
- **New [`GiftAccountMapping.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/GiftAccountMapping.java)** (mutable JavaBean per ADR 002) & **[`GiftAccountMappingRepository.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/GiftAccountMappingRepository.java)**.
- **[`Gift.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Gift.java)**:
  - Add `@ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "accounting_transaction_id") private @Nullable AccountingTransaction accountingTransaction;` with getter/setter.
- **[`GiftRepository.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/GiftRepository.java)**:
  - Add `boolean existsByAccountingTransactionId(UUID transactionId);` and `@Query("SELECT g.accountingTransaction.id FROM Gift g WHERE g.accountingTransaction IS NOT NULL") Set<UUID> findLinkedAccountingTransactionIds();`.

### New Service: [`GiftAccountingService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/GiftAccountingService.java)
1. **Mapping Management**:
   - `getMappingsMap()` → `Map<GiftDirection, GiftAccountMapping>`
   - `saveMapping(GiftDirection direction, @Nullable String accountFullName, @Nullable String defaultPaymentAccountFullName)`
2. **Direction 1 — Book `Gift` → `/accounting`**:
   - `bookGiftInAccounting(Gift gift, @Nullable UUID paymentAccountId, @Nullable String paymentAccountFullNameOverride)`:
     - Validates `gift.getAccountingTransaction() == null`, `gift.getStatus() != GiftStatus.CANCELLED`, and `gift.getPrice() > 0`.
     - Determines entry date: `purchaseDate` → fallback `occasionDate` → fallback today (`TimeZoneConfig.getZoneId()`). If `purchaseDate` was null for a `GIVEN` gift, sets `purchaseDate = entryDate`.
     - Resolves the open `AccountingBook` for `entryDate.getYear()`, the mapped account (`Aufwendungen:Geschenke` for `GIVEN` / `Erträge:Geschenke` for `RECEIVED`), and the counter/payment account (`paymentAccountId` → mapping default → `Aktiva:Barvermögen:Girokonto`).
     - Posts a balanced 2-split transaction:
       - `GIVEN`: Debit `+price` on `Aufwendungen:Geschenke`, Credit `-price` on payment account.
       - `RECEIVED`: Credit `-price` on `Erträge:Geschenke`, Debit `+price` on target/payment account.
     - Description: `"Geschenk für <Contact>: <Title>"` (or `"Geschenk von <Contact>: <Title>"` for `RECEIVED`).
     - Attaches `gift.setAccountingTransaction(tx)` and saves.
3. **Direction 2 — Discover & Import Unlinked `/accounting` Splits → `/gifts`**:
   - `findUnlinkedAccountingSplits(@Nullable Integer fiscalYear)`:
     - Queries `AccountingSplitRepository.findSplitsByAccountFullNamesLower(...)` for all mapped gift accounts, filters out transactions already linked in `gift`, and returns `UnlinkedGiftSplit` DTOs (with `suggestedDirection` inferred from `AccountType.INCOME` → `RECEIVED`, else `GIVEN`).
   - `importAccountingSplitAsGift(UUID splitId, Long humanId, GiftDirection direction, GiftOccasion occasion)`:
     - Validates transaction is not yet linked.
     - Creates a `Gift` with `title = tx.getDescription()`, `price = split.getAmount().abs()`, `purchaseDate = tx.getEntryDate()`, `occasionYear = tx.getEntryDate().getYear()`, `status = (direction == RECEIVED ? RECEIVED : BOUGHT)`, `accountingTransaction = tx`, and saves it.

---

## 3. Controller & UI (`/gifts`)

### [`GiftController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/GiftController.java)
- `GET /gifts`:
  - Adds `giftMappings` (keyed by `direction.name()` for SpEL safety), `accountingGiftAccounts` (postable `EXPENSE` & `INCOME` accounts), `accountingPaymentAccounts`, and `unlinkedGiftSplits`.
- `POST /gifts`:
  - Accepts optional `bookInAccounting` (`boolean`, default `false`) and `paymentAccountId` (`@Nullable UUID`).
  - Saves the gift; if `bookInAccounting == true` and not yet linked, books it in Accounting (gracefully reporting a warning if price is missing or the fiscal year is closed).
- `POST /gifts/{id}/book` *(new)*:
  - 1-click booking of an existing unlinked gift with a positive price.
- `POST /gifts/mappings` *(new)*:
  - Saves `GIVEN` and `RECEIVED` account mappings from the **Account Mapping** modal.
- `POST /gifts/import-from-accounting` *(new)*:
  - Imports an unlinked Accounting split into `/gifts` for a selected contact (`humanId`), `direction`, and `occasion`.
- `POST /gifts/{id}/delete`:
  - Preserves any linked `AccountingTransaction` (safe audit default).

### [`gifts.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/gifts.html)
- **Header Actions**: Add **Account Mapping** button and **Import from Accounting** button (with badge showing unlinked split count) next to **Add Gift**.
- **Gifts Table**: Show a green **Booked** badge (linking to `/accounting?year=...`) on linked rows, or a 1-click **Book** button on unlinked non-cancelled gifts with `price > 0` whose direction is mapped.
- **Add / Edit Gift Modal**: Add **"Also book in Accounting"** toggle + live mapped-account preview (`→ Aufwendungen:Geschenke` / `→ Erträge:Geschenke`) + optional **Payment Account** dropdown.
- **Account Mapping Modal** & **Import from Accounting Modal**: Matching the clean UX of `/car-expenses`.

---

## 4. MCP Tools, Tests & Documentation

- **[`McpGiftTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpGiftTools.java)** (`AGENTS.md` Rule 9):
  - Include `accountingTransactionId` in `toDto(Gift)`.
  - Add `listGiftAccountMappings`, `setGiftAccountMapping`, and `bookGiftInAccounting(String giftId, @Nullable String paymentAccountFullName)` `@Tool` methods.
- **Integration Tests (`GiftAccountingIT.java`)**:
  - Verify default seeded mappings (`GIVEN` → `Aufwendungen:Geschenke`, `RECEIVED` → `Erträge:Geschenke`).
  - Verify creating a `GIVEN` gift with `bookInAccounting=true` creates a balanced debit/credit transaction and links `accountingTransaction`.
  - Verify importing an unlinked `Aufwendungen:Geschenke` split creates a linked `Gift` and removes it from the unlinked list.
  - Verify deleting a `Gift` preserves the linked `AccountingTransaction`.
- **Living Docs**:
  - Add **ADR 048** in [`DECISIONS.md`](file:///home/simon/code/eclipse/slm/DECISIONS.md) and update [`CHANGELOG.md`](file:///home/simon/code/eclipse/slm/CHANGELOG.md).
