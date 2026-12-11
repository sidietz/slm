-- Migration: Add Romantic Dates Management module (date_category, date_status enums & romantic_date table)
-- Date: 2026-12-08

BEGIN;

CREATE TYPE date_category AS ENUM (
    'ACTIVITY',
    'CINEMA',
    'CLUB',
    'COFFEE',
    'CONCERT',
    'COOKING_AT_HOME',
    'DINNER',
    'DRINKS',
    'FESTIVAL',
    'KARAOKE',
    'LAKE',
    'MUSEUM',
    'NETFLIX',
    'PICNIC',
    'SAUNA',
    'SHOPPING',
    'SWIMMING_POOL',
    'VACATION',
    'WALK',
    'WEEKEND_TRIP',
    'WELLNESS',
    'ZOO',
    'OTHER'
);

CREATE TYPE date_status AS ENUM (
    'IDEA',
    'PLANNED',
    'COMPLETED',
    'CANCELLED'
);

CREATE TABLE romantic_date (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    human_id BIGINT NOT NULL REFERENCES human(id) ON DELETE CASCADE,
    title TEXT NOT NULL,
    date_number INTEGER,
    category date_category NOT NULL DEFAULT 'OTHER',
    status date_status NOT NULL DEFAULT 'PLANNED',
    starttime TIMESTAMPTZ NOT NULL,
    endtime TIMESTAMPTZ,
    duration INTERVAL GENERATED ALWAYS AS (endtime - starttime) STORED,
    location TEXT,
    point_id BIGINT REFERENCES point(id) ON DELETE SET NULL,
    cost NUMERIC(10, 2),
    significance INTEGER CHECK (significance BETWEEN 1 AND 5),
    rating INTEGER CHECK (rating BETWEEN 1 AND 5),
    highlights TEXT,
    notes TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_romantic_date_human ON romantic_date(human_id);
CREATE INDEX idx_romantic_date_start ON romantic_date(starttime DESC);
CREATE INDEX idx_romantic_date_status ON romantic_date(status);

COMMIT;
