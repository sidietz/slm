-- Migration: Add Double-Entry Accounting Module (ADR 039)
BEGIN;

DO $$ BEGIN
    CREATE TYPE account_type AS ENUM (
        'ASSET',
        'BANK',
        'CASH',
        'CREDIT',
        'LIABILITY',
        'INCOME',
        'EXPENSE',
        'EQUITY'
    );
EXCEPTION
    WHEN duplicate_object THEN NULL;
END $$;

DO $$ BEGIN
    CREATE TYPE reconcile_state AS ENUM (
        'NEW',
        'CLEARED',
        'RECONCILED'
    );
EXCEPTION
    WHEN duplicate_object THEN NULL;
END $$;

CREATE TABLE IF NOT EXISTS accounting_account (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    parent_id UUID REFERENCES accounting_account(id) ON DELETE RESTRICT,
    account_type account_type NOT NULL,
    name TEXT NOT NULL,
    full_name TEXT NOT NULL UNIQUE,
    code TEXT,
    description TEXT,
    color TEXT,
    notes TEXT,
    currency TEXT NOT NULL DEFAULT 'EUR',
    namespace TEXT NOT NULL DEFAULT 'CURRENCY',
    hidden BOOLEAN NOT NULL DEFAULT FALSE,
    tax_related BOOLEAN NOT NULL DEFAULT FALSE,
    placeholder BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX IF NOT EXISTS idx_accounting_account_parent ON accounting_account(parent_id);
CREATE UNIQUE INDEX IF NOT EXISTS idx_accounting_account_full_name_lower ON accounting_account(LOWER(full_name));

CREATE TABLE IF NOT EXISTS accounting_transaction (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    entry_date DATE NOT NULL,
    num TEXT,
    description TEXT NOT NULL,
    notes TEXT,
    currency TEXT NOT NULL DEFAULT 'EUR',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_accounting_transaction_date ON accounting_transaction(entry_date DESC, created_at DESC);

CREATE TABLE IF NOT EXISTS accounting_split (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    transaction_id UUID NOT NULL REFERENCES accounting_transaction(id) ON DELETE CASCADE,
    account_id UUID NOT NULL REFERENCES accounting_account(id) ON DELETE RESTRICT,
    amount NUMERIC(14, 2) NOT NULL,
    memo TEXT,
    reconcile_state reconcile_state NOT NULL DEFAULT 'NEW'
);

CREATE INDEX IF NOT EXISTS idx_accounting_split_tx ON accounting_split(transaction_id);
CREATE INDEX IF NOT EXISTS idx_accounting_split_account ON accounting_split(account_id);

COMMIT;
