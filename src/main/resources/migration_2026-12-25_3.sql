-- Migration: Phase 2A Finance & Bookkeeping Automation (ADR 050)
--   1. Refueling <-> Accounting linkage & fiscal-year-agnostic account mapping (I1)
--   2. Payroll component -> Accounting account mapping (I2)
--   3. Auto-post flag on scheduled transactions & Bank CSV auto-categorization rules (I5)
BEGIN;

-- 1. Refueling <-> Accounting linkage & mappings
ALTER TABLE refueling
    ADD COLUMN IF NOT EXISTS accounting_transaction_id UUID REFERENCES accounting_transaction(id) ON DELETE SET NULL;
CREATE INDEX IF NOT EXISTS idx_refueling_accounting_tx ON refueling(accounting_transaction_id);

CREATE TABLE IF NOT EXISTS refueling_account_mapping (
    mapping_key TEXT PRIMARY KEY,
    account_full_name TEXT NOT NULL,
    default_payment_account_full_name TEXT
);

INSERT INTO refueling_account_mapping (mapping_key, account_full_name, default_payment_account_full_name) VALUES
    ('DEFAULT', 'Aufwendungen:Fahrtkosten:Auto:Benzin', 'Aktiva:Barvermögen:Girokonto')
ON CONFLICT (mapping_key) DO NOTHING;

-- 2. Payroll component -> Accounting account mapping (exact GCCA.csv paths)
CREATE TABLE IF NOT EXISTS payroll_account_mapping (
    component_key TEXT PRIMARY KEY,
    account_full_name TEXT NOT NULL
);

INSERT INTO payroll_account_mapping (component_key, account_full_name) VALUES
    ('NET_PAY',       'Aktiva:Barvermögen:Girokonto'),
    ('REGULAR_GROSS', 'Erträge:Gehalt:Gehalt'),
    ('SPECIAL_GROSS', 'Erträge:Gehalt:Zulagen'),
    ('LOHNSTEUER',    'Aufwendungen:Steuern:Einkommensteuer'),
    ('SOLI',          'Aufwendungen:Steuern:Solidaritätszuschlag'),
    ('KIRCHENSTEUER', 'Aufwendungen:Steuern:Sonstige'),
    ('KV',            'Aufwendungen:Versicherungen:Krankenversicherung'),
    ('PV',            'Aufwendungen:Steuern:Pflegeversicherung'),
    ('RV',            'Aufwendungen:Steuern:Rentenversicherung'),
    ('AV',            'Aufwendungen:Steuern:Sozialabgaben'),
    ('STUDENT_KV_PV', 'Aufwendungen:Versicherungen:Krankenversicherung')
ON CONFLICT (component_key) DO NOTHING;

-- 3. Auto-post flag on scheduled transactions + Bank CSV categorization rules
ALTER TABLE accounting_scheduled_tx
    ADD COLUMN IF NOT EXISTS auto_post BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE IF NOT EXISTS accounting_bank_import_rule (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    name TEXT NOT NULL,
    pattern TEXT NOT NULL,
    match_type TEXT NOT NULL DEFAULT 'CONTAINS',
    direction TEXT NOT NULL DEFAULT 'ANY',
    target_account_full_name TEXT NOT NULL,
    priority INTEGER NOT NULL DEFAULT 100,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_bank_import_rule_priority ON accounting_bank_import_rule(priority, name);

COMMIT;
