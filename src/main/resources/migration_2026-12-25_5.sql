-- Migration: Add Learning Plan Async Generation Job Queue (ADR 053)
BEGIN;

CREATE TABLE IF NOT EXISTS learning_plan_generation_job (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
    lecture_number INTEGER,
    lecture_note_id UUID REFERENCES lecture_note(id) ON DELETE SET NULL,
    existing_plan_id UUID REFERENCES learning_plan(id) ON DELETE SET NULL,
    custom_title TEXT,
    custom_target_date DATE,
    use_ai BOOLEAN NOT NULL DEFAULT TRUE,
    status VARCHAR(20) NOT NULL DEFAULT 'QUEUED'
        CHECK (status IN ('QUEUED', 'RUNNING', 'COMPLETED', 'FAILED', 'CANCELLED')),
    result_plan_id UUID REFERENCES learning_plan(id) ON DELETE SET NULL,
    generation_mode VARCHAR(30),
    source_notes_count INTEGER,
    generated_topic_count INTEGER,
    message TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    started_at TIMESTAMPTZ,
    finished_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_lp_gen_job_status_created ON learning_plan_generation_job(status, created_at);
CREATE INDEX IF NOT EXISTS idx_lp_gen_job_course ON learning_plan_generation_job(course_id, created_at DESC);

COMMIT;
