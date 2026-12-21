-- Migration: Add Double-Entry Accounting Multi-Split Templates (Phase 2, ADR 040)
BEGIN;

CREATE TABLE IF NOT EXISTS accounting_template (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    name TEXT NOT NULL UNIQUE,
    default_description TEXT NOT NULL,
    notes TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS accounting_template_line (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    template_id UUID NOT NULL REFERENCES accounting_template(id) ON DELETE CASCADE,
    account_id UUID NOT NULL REFERENCES accounting_account(id) ON DELETE RESTRICT,
    line_order INTEGER NOT NULL DEFAULT 0,
    percentage NUMERIC(7, 4),
    fixed_amount NUMERIC(14, 2),
    memo TEXT
);

CREATE INDEX IF NOT EXISTS idx_accounting_template_line_tpl ON accounting_template_line(template_id);

COMMIT;
