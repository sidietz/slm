-- Migration: Drop deprecated legacy sleeptime table (replaced by sleep_session in v0.0.3-rc9; historical rows already migrated by migration_2026-10-18_3.sql)
BEGIN;

DROP TABLE IF EXISTS sleeptime;

COMMIT;
