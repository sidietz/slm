-- Migration: Add paused_at column to session for reload-proof Live Session Timer pause/resume (ADR 054)
BEGIN;

ALTER TABLE session ADD COLUMN IF NOT EXISTS paused_at TIMESTAMPTZ;

COMMIT;
