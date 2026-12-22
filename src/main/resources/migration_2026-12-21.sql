-- Migration: Rename legacy working_session -> freelance_session, add tax_year_parameters,
-- working_contract, salary_period, special_payment, and contract-backed working_session (ADR 043)

BEGIN;

DO $$ BEGIN
    CREATE TYPE employment_type AS ENUM ('REGULAR', 'WERKSTUDENT', 'MINIJOB', 'MIDIJOB');
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
    CREATE TYPE pay_type AS ENUM ('HOURLY', 'MONTHLY_FIXED');
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
    CREATE TYPE special_payment_type AS ENUM ('WEIHNACHTSGELD', 'URLAUBSGELD', 'BONUS', 'OVERTIME_PAYOUT', 'OTHER');
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
    CREATE TYPE health_insurance_type AS ENUM ('GKV', 'PKV', 'NONE');
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
    CREATE TYPE care_insurance_type AS ENUM ('GPV', 'PPV', 'NONE');
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
    CREATE TYPE pension_insurance_type AS ENUM ('GRV', 'MINIJOB_OPT_OUT', 'NONE');
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

-- 1. Safely rename legacy working_session (with hourly_rate) to freelance_session and update discriminator
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = current_schema() AND table_name = 'freelance_session')
       AND EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = current_schema() AND table_name = 'working_session' AND column_name = 'hourly_rate') THEN
        ALTER TABLE working_session RENAME TO freelance_session;
        UPDATE session SET session_type = 'FREELANCE' WHERE session_type = 'WORKING';
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS freelance_session (
    id UUID PRIMARY KEY REFERENCES session(id) ON DELETE CASCADE,
    employer_id BIGINT REFERENCES employer(id),
    project TEXT,
    billable BOOLEAN DEFAULT TRUE,
    hourly_rate NUMERIC(10, 2),
    task_category TEXT
);

-- 2. Year-parameterized German tax & social insurance statutory constants
CREATE TABLE IF NOT EXISTS tax_year_parameters (
    tax_year INTEGER PRIMARY KEY,
    grundfreibetrag NUMERIC(12, 2) NOT NULL,
    zone2_limit NUMERIC(12, 2) NOT NULL,
    zone3_limit NUMERIC(12, 2) NOT NULL,
    zone4_limit NUMERIC(12, 2) NOT NULL,
    werbungskostenpauschale NUMERIC(10, 2) NOT NULL DEFAULT 1230.00,
    sonderausgabenpauschale NUMERIC(10, 2) NOT NULL DEFAULT 36.00,
    soli_rate_pct NUMERIC(5, 2) NOT NULL DEFAULT 5.50,
    soli_freigrenze_single NUMERIC(12, 2) NOT NULL,
    kist_rate_low_pct NUMERIC(5, 2) NOT NULL DEFAULT 8.00,
    kist_rate_high_pct NUMERIC(5, 2) NOT NULL DEFAULT 9.00,
    minijob_limit_monthly NUMERIC(10, 2) NOT NULL,
    midijob_limit_monthly NUMERIC(10, 2) NOT NULL DEFAULT 2000.00,
    midijob_factor_f NUMERIC(6, 4) NOT NULL DEFAULT 0.6619,
    bbg_kv_pv_monthly NUMERIC(10, 2) NOT NULL,
    bbg_rv_av_monthly NUMERIC(10, 2) NOT NULL,
    rv_total_rate_pct NUMERIC(5, 2) NOT NULL DEFAULT 18.60,
    rv_minijob_employee_rate_pct NUMERIC(5, 2) NOT NULL DEFAULT 3.60,
    av_total_rate_pct NUMERIC(5, 2) NOT NULL DEFAULT 2.60,
    gkv_base_rate_pct NUMERIC(5, 2) NOT NULL DEFAULT 14.60,
    gpv_base_rate_pct NUMERIC(5, 2) NOT NULL DEFAULT 3.60,
    gpv_childless_surcharge_pct NUMERIC(5, 2) NOT NULL DEFAULT 0.60,
    gpv_child_discount_pct NUMERIC(5, 2) NOT NULL DEFAULT 0.25
);

INSERT INTO tax_year_parameters (
    tax_year, grundfreibetrag, zone2_limit, zone3_limit, zone4_limit,
    werbungskostenpauschale, sonderausgabenpauschale, soli_rate_pct, soli_freigrenze_single,
    kist_rate_low_pct, kist_rate_high_pct, minijob_limit_monthly, midijob_limit_monthly, midijob_factor_f,
    bbg_kv_pv_monthly, bbg_rv_av_monthly, rv_total_rate_pct, rv_minijob_employee_rate_pct,
    av_total_rate_pct, gkv_base_rate_pct, gpv_base_rate_pct, gpv_childless_surcharge_pct, gpv_child_discount_pct
) VALUES
    (2025, 12096.00, 17443.00, 68480.00, 277825.00, 1230.00, 36.00, 5.50, 19950.00, 8.00, 9.00, 556.00, 2000.00, 0.6619, 5512.50, 8050.00, 18.60, 3.60, 2.60, 14.60, 3.60, 0.60, 0.25),
    (2026, 12348.00, 17799.00, 69878.00, 277825.00, 1230.00, 36.00, 5.50, 20350.00, 8.00, 9.00, 603.00, 2000.00, 0.6619, 5812.50, 8450.00, 18.60, 3.60, 2.60, 14.60, 3.60, 0.60, 0.25),
    (2027, 12600.00, 18150.00, 71200.00, 277825.00, 1230.00, 36.00, 5.50, 20750.00, 8.00, 9.00, 603.00, 2000.00, 0.6619, 6000.00, 8750.00, 18.60, 3.60, 2.60, 14.60, 3.60, 0.60, 0.25)
ON CONFLICT (tax_year) DO NOTHING;

-- 3. Working Contracts, Salary Periods, Special Payments & new contract-backed working_session
CREATE TABLE IF NOT EXISTS working_contract (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    employer_id BIGINT NOT NULL REFERENCES employer(id) ON DELETE RESTRICT,
    title TEXT NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    employment_type employment_type NOT NULL DEFAULT 'REGULAR',
    tax_class SMALLINT NOT NULL DEFAULT 1 CHECK (tax_class BETWEEN 1 AND 6),
    minijob_pauschalsteuer BOOLEAN NOT NULL DEFAULT FALSE,
    church_tax BOOLEAN NOT NULL DEFAULT FALSE,
    federal_state TEXT NOT NULL DEFAULT 'BY',
    children_count SMALLINT NOT NULL DEFAULT 0 CHECK (children_count >= 0),
    childless_over_23 BOOLEAN NOT NULL DEFAULT FALSE,
    health_insurance_type health_insurance_type NOT NULL DEFAULT 'GKV',
    gkv_zusatzbeitrag_pct NUMERIC(5, 2) DEFAULT 2.50,
    pkv_monthly_employee NUMERIC(10, 2),
    care_insurance_type care_insurance_type NOT NULL DEFAULT 'GPV',
    ppv_monthly_employee NUMERIC(10, 2),
    pension_insurance_type pension_insurance_type NOT NULL DEFAULT 'GRV',
    self_paid_student_kv_pv_monthly NUMERIC(10, 2),
    weekly_hours NUMERIC(5, 2),
    notes TEXT
);

CREATE TABLE IF NOT EXISTS salary_period (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    working_contract_id UUID NOT NULL REFERENCES working_contract(id) ON DELETE CASCADE,
    pay_type pay_type NOT NULL DEFAULT 'HOURLY',
    hourly_rate NUMERIC(10, 2),
    monthly_gross NUMERIC(12, 2),
    valid_from DATE NOT NULL,
    valid_to DATE,
    notes TEXT
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_salary_period_active_per_contract ON salary_period (working_contract_id) WHERE valid_to IS NULL;
CREATE INDEX IF NOT EXISTS idx_salary_period_contract_valid ON salary_period (working_contract_id, valid_from DESC);

CREATE TABLE IF NOT EXISTS special_payment (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    working_contract_id UUID NOT NULL REFERENCES working_contract(id) ON DELETE CASCADE,
    payment_type special_payment_type NOT NULL,
    payment_date DATE NOT NULL,
    gross_amount NUMERIC(12, 2) NOT NULL CHECK (gross_amount >= 0),
    overtime_hours NUMERIC(6, 2),
    einmalbezug BOOLEAN NOT NULL DEFAULT TRUE,
    description TEXT
);

CREATE INDEX IF NOT EXISTS idx_special_payment_contract_date ON special_payment (working_contract_id, payment_date DESC);

CREATE TABLE IF NOT EXISTS working_session (
    id UUID PRIMARY KEY REFERENCES session(id) ON DELETE CASCADE,
    working_contract_id UUID NOT NULL REFERENCES working_contract(id) ON DELETE RESTRICT,
    salary_period_id UUID NOT NULL REFERENCES salary_period(id) ON DELETE RESTRICT,
    project TEXT,
    task_category TEXT
);

CREATE INDEX IF NOT EXISTS idx_working_session_contract ON working_session (working_contract_id);
CREATE INDEX IF NOT EXISTS idx_working_session_salary_period ON working_session (salary_period_id);

COMMIT;
