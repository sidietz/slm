-- Migration: Refactor human_category ENUM (remove SPD, add PARTNER, EX_PARTNER, RELATIVE, FORMER_FRIEND,
-- ACQUAINTANCE, NEIGHBOR, COLLEAGUE, BUSINESS_CONTACT, CLUB_MEMBER, HISTORICAL)
-- Date: 2026-12-01

BEGIN;

-- Reassign any legacy 'SPD' contacts to 'POLITICIAN' before dropping the old enum value
UPDATE human SET category = 'POLITICIAN' WHERE category = 'SPD';

ALTER TYPE human_category RENAME TO human_category_old;

CREATE TYPE human_category AS ENUM (
    'PARTNER',
    'EX_PARTNER',
    'FAMILY',
    'RELATIVE',
    'FRIEND',
    'FORMER_FRIEND',
    'FRIEND_OF_FRIEND',
    'ACQUAINTANCE',
    'NEIGHBOR',
    'COLLEAGUE',
    'BUSINESS_CONTACT',
    'CLASSMATE',
    'TEACHER',
    'LECTURER',
    'CLUB_MEMBER',
    'POLITICIAN',
    'CELEBRITY',
    'HISTORICAL',
    'OTHER'
);

ALTER TABLE human
    ALTER COLUMN category TYPE human_category
    USING category::text::human_category;

DROP TYPE human_category_old;

COMMIT;
