-- Migration: Add Phase 2 Annual Tax Declaration columns (Anlage R, AV, Unterhalt) on tax_declaration (ADR 045)

BEGIN;

ALTER TABLE tax_declaration
    ADD COLUMN IF NOT EXISTS pension_taxable_pct NUMERIC(5, 2) NOT NULL DEFAULT 84.00,
    ADD COLUMN IF NOT EXISTS private_pension_ertragsanteil_pct NUMERIC(5, 2) NOT NULL DEFAULT 18.00,
    ADD COLUMN IF NOT EXISTS riester_zulage_received NUMERIC(10, 2) NOT NULL DEFAULT 0.00,
    ADD COLUMN IF NOT EXISTS unterhalt_recipient_own_income NUMERIC(12, 2) NOT NULL DEFAULT 0.00;

COMMIT;
