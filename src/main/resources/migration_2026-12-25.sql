-- Migration: Add Nextcloud CalDAV integration tables (caldav_calendar, caldav_event, caldav_task) (ADR 049)

BEGIN;

CREATE TABLE IF NOT EXISTS caldav_calendar (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    href TEXT NOT NULL UNIQUE,
    display_name TEXT NOT NULL,
    color TEXT,
    ctag TEXT,
    supports_events BOOLEAN NOT NULL DEFAULT TRUE,
    supports_tasks BOOLEAN NOT NULL DEFAULT FALSE,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    last_synced_at TIMESTAMPTZ,
    last_sync_error TEXT
);

CREATE TABLE IF NOT EXISTS caldav_event (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    calendar_id UUID NOT NULL REFERENCES caldav_calendar(id) ON DELETE CASCADE,
    uid TEXT NOT NULL,
    href TEXT NOT NULL,
    etag TEXT,
    summary TEXT NOT NULL,
    description TEXT,
    location TEXT,
    start_time TIMESTAMPTZ NOT NULL,
    end_time TIMESTAMPTZ NOT NULL,
    all_day BOOLEAN NOT NULL DEFAULT FALSE,
    rrule TEXT,
    status TEXT,
    categories TEXT,
    raw_ical TEXT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (calendar_id, href)
);

CREATE INDEX IF NOT EXISTS idx_caldav_event_start ON caldav_event(start_time);
CREATE INDEX IF NOT EXISTS idx_caldav_event_cal_start ON caldav_event(calendar_id, start_time);

CREATE TABLE IF NOT EXISTS caldav_task (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    calendar_id UUID NOT NULL REFERENCES caldav_calendar(id) ON DELETE CASCADE,
    uid TEXT NOT NULL,
    href TEXT NOT NULL,
    etag TEXT,
    summary TEXT NOT NULL,
    description TEXT,
    status TEXT NOT NULL DEFAULT 'NEEDS-ACTION',
    priority SMALLINT NOT NULL DEFAULT 0,
    percent_complete SMALLINT NOT NULL DEFAULT 0,
    due_date TIMESTAMPTZ,
    start_date TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    categories TEXT,
    parent_uid TEXT,
    raw_ical TEXT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (calendar_id, href)
);

CREATE INDEX IF NOT EXISTS idx_caldav_task_status_due ON caldav_task(status, due_date);
CREATE INDEX IF NOT EXISTS idx_caldav_task_cal ON caldav_task(calendar_id);

COMMIT;
