-- Migration: Integrate gift management with /accounting via direction-to-account mappings and 1:1 transaction linkage (ADR 048)
-- Runs cleanly regardless of whether an accounting_book has already been seeded.

BEGIN;

CREATE TABLE IF NOT EXISTS gift_account_mapping (
    direction gift_direction PRIMARY KEY,
    account_full_name TEXT NOT NULL,
    default_payment_account_full_name TEXT
);

INSERT INTO gift_account_mapping (direction, account_full_name) VALUES
    ('GIVEN', 'Aufwendungen:Geschenke'),
    ('RECEIVED', 'Erträge:Geschenke')
ON CONFLICT (direction) DO NOTHING;

ALTER TABLE gift
    ADD COLUMN IF NOT EXISTS accounting_transaction_id UUID;

DO $$
BEGIN
    ALTER TABLE gift
        ADD CONSTRAINT fk_gift_accounting_tx
        FOREIGN KEY (accounting_transaction_id) REFERENCES accounting_transaction(id) ON DELETE SET NULL;
EXCEPTION
    WHEN duplicate_object THEN NULL;
END $$;

CREATE INDEX IF NOT EXISTS idx_gift_accounting_tx
    ON gift (accounting_transaction_id);

COMMIT;
