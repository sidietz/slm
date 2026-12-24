-- Migration: Integrate car_expense with /accounting via category-to-account mappings and 1:1 transaction linkage (ADR 047)
-- Runs cleanly regardless of whether an accounting_book has already been seeded.

BEGIN;

CREATE TABLE IF NOT EXISTS car_expense_account_mapping (
    expense_type car_expense_type PRIMARY KEY,
    account_full_name TEXT NOT NULL,
    default_payment_account_full_name TEXT
);

INSERT INTO car_expense_account_mapping (expense_type, account_full_name) VALUES
    ('INSURANCE', 'Aufwendungen:Fahrtkosten:Auto:Versicherungen'),
    ('INSPECTION', 'Aufwendungen:Fahrtkosten:Auto:TÜV'),
    ('MAINTENANCE', 'Aufwendungen:Fahrtkosten:Auto:Reparaturen'),
    ('REPAIR', 'Aufwendungen:Fahrtkosten:Auto:Reparaturen'),
    ('TIRE_CHANGE', 'Aufwendungen:Fahrtkosten:Auto:Reparaturen'),
    ('OIL_CHANGE', 'Aufwendungen:Fahrtkosten:Auto:Reparaturen'),
    ('SPARE_PARTS', 'Aufwendungen:Fahrtkosten:Auto:Reparaturen'),
    ('PARKING_FEE', 'Aufwendungen:Fahrtkosten:Auto:Parkgebühren'),
    ('TAX', 'Aufwendungen:Fahrtkosten:Auto:Abgaben'),
    ('TOLL', 'Aufwendungen:Fahrtkosten:Auto:Sonstiges'),
    ('FINE', 'Aufwendungen:Fahrtkosten:Auto:Sonstiges'),
    ('CARE', 'Aufwendungen:Fahrtkosten:Auto:Sonstiges'),
    ('ACCESSORIES', 'Aufwendungen:Fahrtkosten:Auto:Sonstiges'),
    ('REGISTRATION', 'Aufwendungen:Fahrtkosten:Auto:Sonstiges'),
    ('TUNING', 'Aufwendungen:Fahrtkosten:Auto:Sonstiges'),
    ('OTHER', 'Aufwendungen:Fahrtkosten:Auto:Sonstiges')
ON CONFLICT (expense_type) DO NOTHING;

ALTER TABLE car_expense
    ADD COLUMN IF NOT EXISTS accounting_transaction_id UUID;

DO $$
BEGIN
    ALTER TABLE car_expense
        ADD CONSTRAINT fk_car_expense_accounting_tx
        FOREIGN KEY (accounting_transaction_id) REFERENCES accounting_transaction(id) ON DELETE SET NULL;
EXCEPTION
    WHEN duplicate_object THEN NULL;
END $$;

CREATE INDEX IF NOT EXISTS idx_car_expense_accounting_tx
    ON car_expense (accounting_transaction_id);

COMMIT;
