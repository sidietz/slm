-- Migration: Add Gift Management module (gift_direction, gift_occasion, gift_status enums & gift table)
-- Date: 2026-12-02

BEGIN;

CREATE TYPE gift_direction AS ENUM (
    'GIVEN',
    'RECEIVED'
);

CREATE TYPE gift_occasion AS ENUM (
    'CHRISTMAS',
    'BIRTHDAY',
    'ANNIVERSARY',
    'WEDDING',
    'VALENTINES_DAY',
    'MOTHERS_DAY',
    'FATHERS_DAY',
    'EASTER',
    'GRADUATION',
    'HOUSEWARMING',
    'THANK_YOU',
    'JUST_BECAUSE',
    'OTHER'
);

CREATE TYPE gift_status AS ENUM (
    'IDEA',
    'PLANNED',
    'ORDERED',
    'BOUGHT',
    'WRAPPED',
    'GIVEN',
    'RECEIVED',
    'CANCELLED'
);

CREATE TABLE gift (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    title TEXT NOT NULL,
    description TEXT,
    direction gift_direction NOT NULL DEFAULT 'GIVEN',
    human_id BIGINT NOT NULL REFERENCES human(id) ON DELETE CASCADE,
    human_event_id BIGINT REFERENCES human_event(id) ON DELETE SET NULL,
    occasion gift_occasion NOT NULL DEFAULT 'OTHER',
    occasion_year INTEGER,
    occasion_date DATE,
    status gift_status NOT NULL DEFAULT 'IDEA',
    price NUMERIC(10, 2),
    budget NUMERIC(10, 2),
    vendor_id BIGINT REFERENCES vendor(id) ON DELETE SET NULL,
    purchase_date DATE,
    url TEXT,
    notes TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_gift_human ON gift(human_id);
CREATE INDEX idx_gift_occasion_year ON gift(occasion, occasion_year DESC);
CREATE INDEX idx_gift_status ON gift(status);

COMMIT;
