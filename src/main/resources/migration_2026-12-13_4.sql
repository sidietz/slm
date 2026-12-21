-- Migration: Double-Entry Accounting Phase 4 — Year-Wise Accounting Books (Fiscal Years & Rollover)
-- Date: 2026-12-13 (4th migration of the day)
-- ADR 042

BEGIN;

CREATE TABLE IF NOT EXISTS accounting_book (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    fiscal_year INTEGER NOT NULL UNIQUE,
    name TEXT NOT NULL,
    closed BOOLEAN NOT NULL DEFAULT FALSE,
    closed_at TIMESTAMPTZ,
    notes TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- Add nullable book_id columns first so existing data can be safely backfilled
ALTER TABLE accounting_account
    ADD COLUMN IF NOT EXISTS book_id UUID REFERENCES accounting_book(id) ON DELETE RESTRICT;

ALTER TABLE accounting_transaction
    ADD COLUMN IF NOT EXISTS book_id UUID REFERENCES accounting_book(id) ON DELETE RESTRICT;

ALTER TABLE accounting_template
    ADD COLUMN IF NOT EXISTS book_id UUID REFERENCES accounting_book(id) ON DELETE RESTRICT;

-- Backfill existing accounting rows into an initial fiscal year book
DO $$
DECLARE
    v_has_rows BOOLEAN;
    v_year INTEGER;
    v_book_id UUID;
BEGIN
    SELECT EXISTS(SELECT 1 FROM accounting_account WHERE book_id IS NULL)
        OR EXISTS(SELECT 1 FROM accounting_transaction WHERE book_id IS NULL)
        OR EXISTS(SELECT 1 FROM accounting_template WHERE book_id IS NULL)
      INTO v_has_rows;

    IF v_has_rows THEN
        SELECT COALESCE(MAX(EXTRACT(YEAR FROM entry_date))::INTEGER, EXTRACT(YEAR FROM CURRENT_DATE)::INTEGER)
          INTO v_year
          FROM accounting_transaction;

        SELECT id INTO v_book_id FROM accounting_book WHERE fiscal_year = v_year;
        IF v_book_id IS NULL THEN
            INSERT INTO accounting_book (fiscal_year, name, closed)
            VALUES (v_year, v_year::TEXT, FALSE)
            RETURNING id INTO v_book_id;
        END IF;

        UPDATE accounting_account SET book_id = v_book_id WHERE book_id IS NULL;
        UPDATE accounting_transaction SET book_id = v_book_id WHERE book_id IS NULL;
        UPDATE accounting_template SET book_id = v_book_id WHERE book_id IS NULL;
    END IF;
END $$;

-- Enforce NOT NULL and switch global uniqueness to per-book uniqueness
ALTER TABLE accounting_account ALTER COLUMN book_id SET NOT NULL;
ALTER TABLE accounting_transaction ALTER COLUMN book_id SET NOT NULL;
ALTER TABLE accounting_template ALTER COLUMN book_id SET NOT NULL;

ALTER TABLE accounting_account DROP CONSTRAINT IF EXISTS accounting_account_full_name_key;
DROP INDEX IF EXISTS idx_accounting_account_full_name_lower;
CREATE INDEX IF NOT EXISTS idx_accounting_account_book ON accounting_account(book_id);
CREATE UNIQUE INDEX IF NOT EXISTS idx_accounting_account_book_full_name_lower
    ON accounting_account(book_id, LOWER(full_name));

DROP INDEX IF EXISTS idx_accounting_transaction_date;
CREATE INDEX IF NOT EXISTS idx_accounting_transaction_book_date
    ON accounting_transaction(book_id, entry_date DESC, created_at DESC);

ALTER TABLE accounting_template DROP CONSTRAINT IF EXISTS accounting_template_name_key;
CREATE UNIQUE INDEX IF NOT EXISTS idx_accounting_template_book_name_lower
    ON accounting_template(book_id, LOWER(name));

ALTER TABLE accounting_scheduled_tx DROP CONSTRAINT IF EXISTS accounting_scheduled_tx_name_key;

COMMIT;
