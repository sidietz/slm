-- Migration: Add Learning Plans (Lernpläne) and Learning Plan Topics (ADR 052)
BEGIN;

CREATE TABLE IF NOT EXISTS learning_plan (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    title TEXT NOT NULL,
    course_id BIGINT REFERENCES course(id) ON DELETE SET NULL,
    description TEXT,
    target_date DATE,
    status status_type NOT NULL DEFAULT 'IN_PROGRESS',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_updated TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_learning_plan_course ON learning_plan(course_id);
CREATE INDEX IF NOT EXISTS idx_learning_plan_status ON learning_plan(status);

CREATE TABLE IF NOT EXISTS learning_plan_topic (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    learning_plan_id UUID NOT NULL REFERENCES learning_plan(id) ON DELETE CASCADE,
    lecture_note_id UUID REFERENCES lecture_note(id) ON DELETE SET NULL,
    title TEXT NOT NULL,
    details TEXT,
    sort_order INTEGER NOT NULL DEFAULT 0,
    priority SMALLINT NOT NULL DEFAULT 3 CHECK (priority BETWEEN 1 AND 5),
    status VARCHAR(20) NOT NULL DEFAULT 'TODO' CHECK (status IN ('TODO', 'IN_PROGRESS', 'REVIEW', 'MASTERED')),
    estimated_minutes INTEGER CHECK (estimated_minutes IS NULL OR estimated_minutes >= 0),
    target_date DATE,
    last_reviewed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_updated TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_learning_plan_topic_plan ON learning_plan_topic(learning_plan_id, sort_order);
CREATE INDEX IF NOT EXISTS idx_learning_plan_topic_note ON learning_plan_topic(lecture_note_id);

COMMIT;
