-- Migration: Add accounting_split.tax_relevant, tax_item, tax_document, and tax_declaration
-- for year-wise tax income/expenses (/tax-items) and modular annual tax calculator (/tax-declaration) (ADR 045)

BEGIN;

DO $$ BEGIN
    CREATE TYPE tax_item_direction AS ENUM ('INCOME', 'EXPENSE');
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
    CREATE TYPE tax_filing_status AS ENUM ('SINGLE', 'MARRIED_JOINT');
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
    CREATE TYPE tax_document_type AS ENUM (
        'INVOICE', 'PAYSLIP_MONTHLY', 'LOHNSTEUERBESCHEINIGUNG',
        'DONATION_RECEIPT', 'INSURANCE_CERTIFICATE', 'BANK_TAX_CERTIFICATE',
        'RENTAL_STATEMENT', 'OTHER'
    );
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

ALTER TABLE accounting_split
    ADD COLUMN IF NOT EXISTS tax_relevant BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE IF NOT EXISTS tax_item (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    tax_year INTEGER NOT NULL,
    direction tax_item_direction NOT NULL,
    accounting_split_id UUID UNIQUE REFERENCES accounting_split(id) ON DELETE SET NULL,
    entry_date DATE NOT NULL,
    amount NUMERIC(14, 2) NOT NULL CHECK (amount >= 0),
    deductible_pct NUMERIC(5, 2) NOT NULL DEFAULT 100.00 CHECK (deductible_pct >= 0 AND deductible_pct <= 100),
    anlage_code TEXT NOT NULL DEFAULT 'UNASSIGNED',
    category_code TEXT NOT NULL DEFAULT 'UNCATEGORIZED',
    subcategory_code TEXT NOT NULL DEFAULT 'OTHER',
    description TEXT NOT NULL,
    notes TEXT
);

CREATE INDEX IF NOT EXISTS idx_tax_item_year_dir ON tax_item (tax_year DESC, direction, entry_date DESC);

CREATE TABLE IF NOT EXISTS tax_document (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    tax_item_id UUID NOT NULL UNIQUE REFERENCES tax_item(id) ON DELETE CASCADE,
    document_type tax_document_type NOT NULL DEFAULT 'INVOICE',
    accounting_attachment_id UUID REFERENCES accounting_attachment(id) ON DELETE SET NULL,
    original_filename TEXT,
    stored_filename TEXT UNIQUE,
    content_type TEXT,
    file_size BIGINT,
    uploaded_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS tax_declaration (
    tax_year INTEGER PRIMARY KEY,
    filing_status tax_filing_status NOT NULL DEFAULT 'SINGLE',
    federal_state TEXT NOT NULL DEFAULT 'BY',
    church_tax BOOLEAN NOT NULL DEFAULT FALSE,
    children_count SMALLINT NOT NULL DEFAULT 0 CHECK (children_count >= 0),
    kindergeld_received NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    lohnsteuer_withheld NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    soli_withheld NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    kist_withheld NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    kap_tax_withheld NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    commuting_days INTEGER NOT NULL DEFAULT 0 CHECK (commuting_days >= 0),
    commuting_km_one_way INTEGER NOT NULL DEFAULT 0 CHECK (commuting_km_one_way >= 0),
    homeoffice_days INTEGER NOT NULL DEFAULT 0 CHECK (homeoffice_days >= 0),
    notes TEXT
);

COMMIT;
