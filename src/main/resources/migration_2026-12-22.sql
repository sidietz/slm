-- Migration: Extract person-level, time-versioned Health & Care Insurance (insurance_period)
-- out of working_contract to support Krankenkasse switches (e.g. AOK/TK) and annual Zusatzbeitrag updates (ADR 044)

BEGIN;

CREATE TABLE IF NOT EXISTS insurance_period (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    provider_name TEXT NOT NULL,
    health_insurance_type health_insurance_type NOT NULL DEFAULT 'GKV',
    gkv_zusatzbeitrag_pct NUMERIC(5, 2) DEFAULT 2.50,
    pkv_monthly_employee NUMERIC(10, 2),
    care_insurance_type care_insurance_type NOT NULL DEFAULT 'GPV',
    ppv_monthly_employee NUMERIC(10, 2),
    self_paid_student_kv_pv_monthly NUMERIC(10, 2),
    valid_from DATE NOT NULL,
    valid_to DATE,
    notes TEXT
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_insurance_period_active ON insurance_period ((1)) WHERE valid_to IS NULL;
CREATE INDEX IF NOT EXISTS idx_insurance_period_valid_from ON insurance_period (valid_from DESC);

-- Backfill one initial active insurance_period from the most recent working_contract if columns still exist
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = current_schema()
          AND table_name = 'working_contract'
          AND column_name = 'health_insurance_type'
    ) AND NOT EXISTS (SELECT 1 FROM insurance_period) THEN
        INSERT INTO insurance_period (
            provider_name, health_insurance_type, gkv_zusatzbeitrag_pct, pkv_monthly_employee,
            care_insurance_type, ppv_monthly_employee, self_paid_student_kv_pv_monthly,
            valid_from, valid_to, notes
        )
        SELECT
            CASE WHEN health_insurance_type = 'PKV' THEN 'Private Health Insurance' ELSE 'Statutory Health Insurance (GKV)' END,
            health_insurance_type,
            gkv_zusatzbeitrag_pct,
            pkv_monthly_employee,
            care_insurance_type,
            ppv_monthly_employee,
            self_paid_student_kv_pv_monthly,
            start_date,
            NULL,
            'Migrated from working_contract'
        FROM working_contract
        ORDER BY active DESC, start_date DESC
        LIMIT 1;
    END IF;
END $$;

ALTER TABLE working_contract
    DROP COLUMN IF EXISTS health_insurance_type,
    DROP COLUMN IF EXISTS gkv_zusatzbeitrag_pct,
    DROP COLUMN IF EXISTS pkv_monthly_employee,
    DROP COLUMN IF EXISTS care_insurance_type,
    DROP COLUMN IF EXISTS ppv_monthly_employee,
    DROP COLUMN IF EXISTS self_paid_student_kv_pv_monthly;

COMMIT;
