-- Migration: Allow excluding specific accounting expense accounts from /purchases (ADR 046)
-- Adds exclude_from_purchases boolean flag on accounting_account and pre-excludes non-cash depreciation accounts.

BEGIN;

ALTER TABLE accounting_account
    ADD COLUMN IF NOT EXISTS exclude_from_purchases BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE accounting_account
SET exclude_from_purchases = TRUE
WHERE LOWER(full_name) IN (
    'aufwendungen:sonstiges:abschreibungen',
    'aufwendungen:fahrtkosten:auto:wertverlust'
);

COMMIT;
