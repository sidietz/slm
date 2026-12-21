-- Migration: Add Double-Entry Accounting Phase 3 (Scheduled Transactions, Budgets, Attachments, Multi-Currency Splits — ADR 041)
BEGIN;

DO $$ BEGIN
    CREATE TYPE schedule_frequency AS ENUM (
        'DAILY',
        'WEEKLY',
        'BIWEEKLY',
        'MONTHLY',
        'QUARTERLY',
        'YEARLY'
    );
EXCEPTION
    WHEN duplicate_object THEN NULL;
END $$;

ALTER TABLE accounting_split
    ADD COLUMN IF NOT EXISTS native_amount NUMERIC(14, 2),
    ADD COLUMN IF NOT EXISTS exchange_rate NUMERIC(12, 6) NOT NULL DEFAULT 1.000000;

CREATE TABLE IF NOT EXISTS accounting_scheduled_tx (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    name TEXT NOT NULL UNIQUE,
    template_id UUID NOT NULL REFERENCES accounting_template(id) ON DELETE CASCADE,
    amount NUMERIC(14, 2),
    frequency schedule_frequency NOT NULL DEFAULT 'MONTHLY',
    next_run_date DATE NOT NULL,
    end_date DATE,
    last_run_date DATE,
    active BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE IF NOT EXISTS accounting_budget (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    account_id UUID NOT NULL REFERENCES accounting_account(id) ON DELETE CASCADE,
    budget_year INTEGER NOT NULL,
    budget_month INTEGER CHECK (budget_month BETWEEN 1 AND 12),
    target_amount NUMERIC(14, 2) NOT NULL,
    notes TEXT
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_accounting_budget_unique ON accounting_budget(account_id, budget_year, COALESCE(budget_month, 0));

CREATE TABLE IF NOT EXISTS accounting_attachment (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    transaction_id UUID NOT NULL REFERENCES accounting_transaction(id) ON DELETE CASCADE,
    original_filename TEXT NOT NULL,
    stored_filename TEXT NOT NULL UNIQUE,
    content_type TEXT NOT NULL,
    file_size BIGINT NOT NULL,
    uploaded_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_accounting_attachment_tx ON accounting_attachment(transaction_id);

COMMIT;
