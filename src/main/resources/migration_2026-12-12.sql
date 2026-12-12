-- Migration: Replace Route & is_way_back on car_trip with start_point_id, end_point_id, and PostGIS distance (ADR 038)
BEGIN;

-- 1. Add new point FK columns and automatic PostGIS distance column to car_trip
ALTER TABLE car_trip
    ADD COLUMN IF NOT EXISTS start_point_id BIGINT REFERENCES point(id),
    ADD COLUMN IF NOT EXISTS end_point_id BIGINT REFERENCES point(id),
    ADD COLUMN IF NOT EXISTS distance DOUBLE PRECISION;

-- 2. Backfill start_point_id and end_point_id from route while preserving travel direction (is_way_back)
UPDATE car_trip ct
SET start_point_id = CASE WHEN COALESCE(ct.is_way_back, FALSE) THEN r.end_point ELSE r.start_point END,
    end_point_id   = CASE WHEN COALESCE(ct.is_way_back, FALSE) THEN r.start_point ELSE r.end_point END
FROM route r
WHERE ct.route_id = r.id
  AND (ct.start_point_id IS NULL OR ct.end_point_id IS NULL);

-- 3. Backfill PostGIS geodesic distance (km) for all migrated car trips
UPDATE car_trip ct
SET distance = ROUND((ST_Distance(p1.geom, p2.geom) / 1000.0)::numeric, 2)
FROM point p1, point p2
WHERE ct.start_point_id = p1.id
  AND ct.end_point_id = p2.id
  AND p1.geom IS NOT NULL
  AND p2.geom IS NOT NULL;

-- 4. Enforce NOT NULL constraints on the new point FKs and drop legacy route/direction columns
ALTER TABLE car_trip
    ALTER COLUMN start_point_id SET NOT NULL,
    ALTER COLUMN end_point_id SET NOT NULL,
    DROP COLUMN IF EXISTS route_id,
    DROP COLUMN IF EXISTS is_way_back;

-- 5. Remove obsolete route triggers, functions, and table
DROP TRIGGER IF EXISTS trg_route_air_distance ON route;
DROP TRIGGER IF EXISTS trg_point_update_route_air_distance ON point;
DROP FUNCTION IF EXISTS calculate_route_air_distance();
DROP FUNCTION IF EXISTS update_routes_on_point_change();
DROP TABLE IF EXISTS route;

-- 6. Install PostGIS distance triggers on car_trip and point
CREATE OR REPLACE FUNCTION calculate_car_trip_distance()
RETURNS TRIGGER AS $$
DECLARE
    start_geom geography;
    end_geom geography;
BEGIN
    SELECT geom INTO start_geom FROM point WHERE id = NEW.start_point_id;
    SELECT geom INTO end_geom FROM point WHERE id = NEW.end_point_id;

    IF start_geom IS NOT NULL AND end_geom IS NOT NULL THEN
        NEW.distance := ROUND((ST_Distance(start_geom, end_geom) / 1000.0)::numeric, 2);
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_car_trip_distance ON car_trip;
CREATE TRIGGER trg_car_trip_distance
BEFORE INSERT OR UPDATE OF start_point_id, end_point_id ON car_trip
FOR EACH ROW
EXECUTE FUNCTION calculate_car_trip_distance();

CREATE OR REPLACE FUNCTION update_car_trips_on_point_change()
RETURNS TRIGGER AS $$
BEGIN
    UPDATE car_trip ct
    SET distance = ROUND((ST_Distance(p1.geom, p2.geom) / 1000.0)::numeric, 2)
    FROM point p1, point p2
    WHERE ct.start_point_id = p1.id
      AND ct.end_point_id = p2.id
      AND (p1.id = NEW.id OR p2.id = NEW.id);
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_point_update_car_trip_distance ON point;
CREATE TRIGGER trg_point_update_car_trip_distance
AFTER UPDATE OF latitude, longitude ON point
FOR EACH ROW
EXECUTE FUNCTION update_car_trips_on_point_change();

COMMIT;
