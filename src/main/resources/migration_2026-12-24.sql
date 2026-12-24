-- Migration: Link contracts to accounting split templates (ADR 046)
-- Adds nullable accounting_template_id FK on contract with ON DELETE SET NULL and supporting index.

BEGIN;

ALTER TABLE contract
    ADD COLUMN IF NOT EXISTS accounting_template_id UUID;

DO $$
BEGIN
    ALTER TABLE contract
        ADD CONSTRAINT fk_contract_accounting_template
        FOREIGN KEY (accounting_template_id) REFERENCES accounting_template(id) ON DELETE SET NULL;
EXCEPTION
    WHEN duplicate_object THEN NULL;
END $$;

CREATE INDEX IF NOT EXISTS idx_contract_accounting_template
    ON contract (accounting_template_id);

COMMIT;
