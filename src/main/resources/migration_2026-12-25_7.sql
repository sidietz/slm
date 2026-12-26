-- Migration: Part 4 (v0.0.5) - Polymorphic Job Hierarchy (ADR 055), Personal Document Vault (P3),
-- Health Hub with Lab & Drug-Level PDF-OCR / Biometrics / Medications / Vaccinations (P5),
-- and Receipt Vision-OCR -> Accounting Pipeline (P8) (ADR 056).

BEGIN;

-- 1. New PostgreSQL Enum Types (idempotent)
DO $$ BEGIN
    CREATE TYPE document_category AS ENUM (
        'WARRANTY', 'INSURANCE', 'UNIVERSITY_CERTIFICATE', 'VEHICLE_PAPER',
        'MEDICAL_LAB', 'ID_PASSPORT', 'CONTRACT_DOC', 'RECEIPT_INVOICE', 'TAX_RECORD', 'OTHER'
    );
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
    CREATE TYPE lab_result_category AS ENUM (
        'BLOOD_PANEL', 'VITAMINS_MINERALS', 'HORMONES_THYROID', 'METABOLIC_LIPIDS',
        'LIVER_KIDNEY', 'INFLAMMATION', 'DRUG_LEVEL', 'URINE_OTHER'
    );
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
    CREATE TYPE lab_result_flag AS ENUM (
        'LOW', 'NORMAL', 'HIGH', 'CRITICAL_LOW', 'CRITICAL_HIGH',
        'SUBTHERAPEUTIC', 'THERAPEUTIC', 'SUPRATHERAPEUTIC', 'UNKNOWN'
    );
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
    CREATE TYPE drug_level_timing AS ENUM (
        'NOT_APPLICABLE', 'TROUGH', 'PEAK', 'RANDOM', 'STEADY_STATE'
    );
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
    CREATE TYPE medication_category AS ENUM ('PRESCRIPTION', 'OTC', 'SUPPLEMENT');
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

DO $$ BEGIN
    CREATE TYPE receipt_draft_status AS ENUM (
        'QUEUED', 'RUNNING', 'NEEDS_REVIEW', 'BOOKED', 'DISCARDED', 'FAILED'
    );
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

-- 2. Polymorphic root table `job` (mirroring `session` InheritanceType.JOINED)
CREATE TABLE IF NOT EXISTS job (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    job_type VARCHAR(40) NOT NULL,
    queue_name VARCHAR(30) NOT NULL DEFAULT 'LLM',
    status VARCHAR(20) NOT NULL DEFAULT 'QUEUED'
        CHECK (status IN ('QUEUED', 'RUNNING', 'COMPLETED', 'FAILED', 'CANCELLED')),
    title TEXT,
    progress_percent SMALLINT CHECK (progress_percent IS NULL OR (progress_percent >= 0 AND progress_percent <= 100)),
    message TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    started_at TIMESTAMPTZ,
    finished_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_job_status_created ON job(status, created_at);
CREATE INDEX IF NOT EXISTS idx_job_queue_status_created ON job(queue_name, status, created_at);
CREATE INDEX IF NOT EXISTS idx_job_type_created ON job(job_type, created_at DESC);

-- 3. Migrate legacy standalone `learning_plan_generation_job` rows into `job` (idempotent)
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'public' AND table_name = 'learning_plan_generation_job' AND column_name = 'status'
    ) THEN
        INSERT INTO job (id, job_type, queue_name, status, title, message, created_at, started_at, finished_at)
        SELECT lpj.id,
               'LEARNING_PLAN',
               'LLM',
               lpj.status,
               COALESCE(lpj.custom_title, c.title, 'Learning Plan Generation'),
               lpj.message,
               lpj.created_at,
               lpj.started_at,
               lpj.finished_at
        FROM learning_plan_generation_job lpj
        LEFT JOIN course c ON c.id = lpj.course_id
        ON CONFLICT (id) DO NOTHING;

        DROP INDEX IF EXISTS idx_lp_gen_job_status_created;
        DROP INDEX IF EXISTS idx_lp_gen_job_course;

        ALTER TABLE learning_plan_generation_job
            DROP COLUMN IF EXISTS status,
            DROP COLUMN IF EXISTS message,
            DROP COLUMN IF EXISTS created_at,
            DROP COLUMN IF EXISTS started_at,
            DROP COLUMN IF EXISTS finished_at;

        ALTER TABLE learning_plan_generation_job
            ALTER COLUMN id DROP DEFAULT;

        IF NOT EXISTS (
            SELECT 1 FROM pg_constraint WHERE conname = 'fk_lp_gen_job_root'
        ) THEN
            ALTER TABLE learning_plan_generation_job
                ADD CONSTRAINT fk_lp_gen_job_root FOREIGN KEY (id) REFERENCES job(id) ON DELETE CASCADE;
        END IF;

        CREATE INDEX IF NOT EXISTS idx_lp_gen_job_course ON learning_plan_generation_job(course_id);
    END IF;
END $$;

-- 4. Personal Document Vault (P3)
CREATE TABLE IF NOT EXISTS vault_document (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    title TEXT NOT NULL,
    category document_category NOT NULL DEFAULT 'OTHER',
    document_date DATE,
    expiry_date DATE,
    reminder_days_before INTEGER NOT NULL DEFAULT 30 CHECK (reminder_days_before >= 0),
    issuer TEXT,
    tags TEXT,
    notes TEXT,
    original_filename TEXT NOT NULL,
    stored_filename TEXT NOT NULL UNIQUE,
    content_type TEXT NOT NULL,
    file_size BIGINT NOT NULL CHECK (file_size >= 0),
    sha256_hash VARCHAR(64),
    extracted_text TEXT,
    contract_id BIGINT REFERENCES contract(id) ON DELETE SET NULL,
    car_id BIGINT REFERENCES car(id) ON DELETE SET NULL,
    doctor_id BIGINT REFERENCES doctor(id) ON DELETE SET NULL,
    appointment_id BIGINT REFERENCES appointment(id) ON DELETE SET NULL,
    course_id BIGINT REFERENCES course(id) ON DELETE SET NULL,
    human_id BIGINT REFERENCES human(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_vault_document_category ON vault_document(category);
CREATE INDEX IF NOT EXISTS idx_vault_document_expiry ON vault_document(expiry_date) WHERE expiry_date IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_vault_document_sha256 ON vault_document(sha256_hash);

-- 5. Health Hub: Medications, Dosage Changes, Lab Reports & Drug Levels, Biometrics, Vaccinations (P5)
CREATE TABLE IF NOT EXISTS medication (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    name TEXT NOT NULL,
    active_ingredient TEXT,
    category medication_category NOT NULL DEFAULT 'PRESCRIPTION',
    dosage TEXT NOT NULL,
    frequency TEXT,
    start_date DATE NOT NULL,
    end_date DATE,
    prescribing_doctor_id BIGINT REFERENCES doctor(id) ON DELETE SET NULL,
    tdm_target_min NUMERIC(14, 4),
    tdm_target_max NUMERIC(14, 4),
    tdm_unit TEXT,
    notes TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS medication_dose_change (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    medication_id UUID NOT NULL REFERENCES medication(id) ON DELETE CASCADE,
    effective_date DATE NOT NULL,
    previous_dosage TEXT,
    new_dosage TEXT NOT NULL,
    reason TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_med_dose_change_med ON medication_dose_change(medication_id, effective_date DESC);

CREATE TABLE IF NOT EXISTS lab_report (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    title TEXT NOT NULL,
    report_date DATE NOT NULL,
    sample_datetime TIMESTAMPTZ,
    lab_name TEXT,
    doctor_id BIGINT REFERENCES doctor(id) ON DELETE SET NULL,
    appointment_id BIGINT REFERENCES appointment(id) ON DELETE SET NULL,
    vault_document_id UUID REFERENCES vault_document(id) ON DELETE SET NULL,
    extraction_status VARCHAR(20) NOT NULL DEFAULT 'MANUAL'
        CHECK (extraction_status IN ('MANUAL', 'QUEUED', 'RUNNING', 'NEEDS_REVIEW', 'CONFIRMED', 'FAILED')),
    notes TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_lab_report_date ON lab_report(report_date DESC);

CREATE TABLE IF NOT EXISTS lab_result (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    lab_report_id UUID NOT NULL REFERENCES lab_report(id) ON DELETE CASCADE,
    sample_date DATE NOT NULL,
    category lab_result_category NOT NULL DEFAULT 'BLOOD_PANEL',
    analyte_name TEXT NOT NULL,
    analyte_key TEXT NOT NULL,
    numeric_value NUMERIC(14, 4),
    value_text TEXT,
    unit TEXT,
    reference_min NUMERIC(14, 4),
    reference_max NUMERIC(14, 4),
    reference_text TEXT,
    flag lab_result_flag NOT NULL DEFAULT 'UNKNOWN',
    medication_id UUID REFERENCES medication(id) ON DELETE SET NULL,
    dose_timing drug_level_timing NOT NULL DEFAULT 'NOT_APPLICABLE',
    hours_since_last_dose NUMERIC(6, 2),
    confirmed BOOLEAN NOT NULL DEFAULT TRUE,
    notes TEXT
);

CREATE INDEX IF NOT EXISTS idx_lab_result_report ON lab_result(lab_report_id);
CREATE INDEX IF NOT EXISTS idx_lab_result_analyte_date ON lab_result(analyte_key, sample_date DESC);
CREATE INDEX IF NOT EXISTS idx_lab_result_category ON lab_result(category);

CREATE TABLE IF NOT EXISTS health_biometric (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    measured_at TIMESTAMPTZ NOT NULL,
    weight_kg NUMERIC(6, 2),
    body_fat_pct NUMERIC(5, 2),
    systolic_bp SMALLINT,
    diastolic_bp SMALLINT,
    resting_hr SMALLINT,
    blood_glucose_mg_dl NUMERIC(6, 1),
    body_temp_c NUMERIC(4, 1),
    notes TEXT
);

CREATE INDEX IF NOT EXISTS idx_health_biometric_measured_at ON health_biometric(measured_at DESC);

CREATE TABLE IF NOT EXISTS vaccination (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    vaccine_name TEXT NOT NULL,
    disease_target TEXT,
    dose_number SMALLINT,
    administered_date DATE NOT NULL,
    next_booster_date DATE,
    batch_number TEXT,
    doctor_id BIGINT REFERENCES doctor(id) ON DELETE SET NULL,
    vault_document_id UUID REFERENCES vault_document(id) ON DELETE SET NULL,
    notes TEXT
);

CREATE INDEX IF NOT EXISTS idx_vaccination_booster ON vaccination(next_booster_date) WHERE next_booster_date IS NOT NULL;

-- 6. Receipt / Invoice OCR Drafts (P8)
CREATE TABLE IF NOT EXISTS receipt_ocr_draft (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    vault_document_id UUID NOT NULL REFERENCES vault_document(id) ON DELETE CASCADE,
    status receipt_draft_status NOT NULL DEFAULT 'QUEUED',
    merchant_name TEXT,
    receipt_date DATE,
    currency VARCHAR(10) NOT NULL DEFAULT 'EUR',
    total_amount NUMERIC(14, 2),
    vat_amount NUMERIC(14, 2),
    vat_rate_pct NUMERIC(5, 2),
    line_items_json TEXT,
    suggested_expense_account TEXT,
    suggested_payment_account TEXT,
    matched_rule_name TEXT,
    target_domain VARCHAR(20) NOT NULL DEFAULT 'ACCOUNTING'
        CHECK (target_domain IN ('ACCOUNTING', 'REFUELING', 'CAR_EXPENSE')),
    tax_relevant BOOLEAN NOT NULL DEFAULT FALSE,
    booked_transaction_id UUID REFERENCES accounting_transaction(id) ON DELETE SET NULL,
    error_message TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_receipt_ocr_draft_status ON receipt_ocr_draft(status, created_at DESC);

-- 7. Joined OCR Job Subclasses (ADR 055 & ADR 056)
CREATE TABLE IF NOT EXISTS vault_tagging_job (
    id UUID PRIMARY KEY REFERENCES job(id) ON DELETE CASCADE,
    vault_document_id UUID NOT NULL REFERENCES vault_document(id) ON DELETE CASCADE,
    use_ai BOOLEAN NOT NULL DEFAULT TRUE,
    extraction_mode VARCHAR(30)
);

CREATE TABLE IF NOT EXISTS lab_report_ocr_job (
    id UUID PRIMARY KEY REFERENCES job(id) ON DELETE CASCADE,
    vault_document_id UUID NOT NULL REFERENCES vault_document(id) ON DELETE CASCADE,
    lab_report_id UUID NOT NULL REFERENCES lab_report(id) ON DELETE CASCADE,
    use_ai BOOLEAN NOT NULL DEFAULT TRUE,
    extraction_mode VARCHAR(30),
    extracted_result_count INTEGER
);

CREATE TABLE IF NOT EXISTS receipt_ocr_job (
    id UUID PRIMARY KEY REFERENCES job(id) ON DELETE CASCADE,
    vault_document_id UUID NOT NULL REFERENCES vault_document(id) ON DELETE CASCADE,
    receipt_draft_id UUID NOT NULL REFERENCES receipt_ocr_draft(id) ON DELETE CASCADE,
    use_ai BOOLEAN NOT NULL DEFAULT TRUE,
    extraction_mode VARCHAR(30),
    extracted_line_item_count INTEGER
);

COMMIT;
