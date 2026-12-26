-- Database Initialization for Simon's Life Manager (SLM)
-- PostgreSQL 18 with PostGIS 3.6 Extension

CREATE EXTENSION IF NOT EXISTS postgis;

-- 1. Helper Functions
CREATE OR REPLACE FUNCTION this_years_birthday(_dut date)
  RETURNS date
  LANGUAGE plpgsql STABLE AS
$func$
DECLARE
   cur_year int := EXTRACT(YEAR FROM current_date);
   b_month int := EXTRACT(MONTH FROM _dut);
   b_day int := EXTRACT(DAY FROM _dut);
BEGIN
   IF _dut IS NULL THEN
      RETURN NULL;
   END IF;
   IF b_month = 2 AND b_day = 29 THEN
      IF (cur_year % 4 = 0 AND (cur_year % 100 != 0 OR cur_year % 400 = 0)) THEN
         RETURN make_date(cur_year, 2, 29);
      ELSE
         RETURN make_date(cur_year, 2, 28);
      END IF;
   END IF;
   RETURN make_date(cur_year, b_month, b_day);
END
$func$;

CREATE OR REPLACE FUNCTION next_annual_occurrence(_date date)
  RETURNS date
  LANGUAGE plpgsql STABLE AS
$func$
DECLARE
   cur_date date := current_date;
   cur_year int := EXTRACT(YEAR FROM cur_date);
   b_month int := EXTRACT(MONTH FROM _date);
   b_day int := EXTRACT(DAY FROM _date);
   this_year_occ date := this_years_birthday(_date);
   next_year int := cur_year + 1;
BEGIN
   IF _date IS NULL THEN
      RETURN NULL;
   END IF;
   IF this_year_occ >= cur_date THEN
      RETURN this_year_occ;
   END IF;
   IF b_month = 2 AND b_day = 29 THEN
      IF (next_year % 4 = 0 AND (next_year % 100 != 0 OR next_year % 400 = 0)) THEN
         RETURN make_date(next_year, 2, 29);
      ELSE
         RETURN make_date(next_year, 2, 28);
      END IF;
   END IF;
   RETURN make_date(next_year, b_month, b_day);
END
$func$;

CREATE OR REPLACE FUNCTION days_until_annual_occurrence(_date date)
  RETURNS integer
  LANGUAGE sql STABLE AS
$$
  SELECT (next_annual_occurrence(_date) - current_date);
$$;

-- 2. Enums
CREATE TYPE book_genre AS ENUM ('ACTION', 'BIOGRAPHY', 'CHILDREN', 'CRIME', 'ESSAY', 'FANTASY',
'FOODDRINK', 'GRAPHICNOVEL', 'GUIDE', 'HISTORICALFICTION', 'HISTORY', 'HORROR' ,'HUMANITIES',
'HUMOR', 'IT', 'NEWADULT', 'PARENTING', 'PHILOSOPHICFICTION', 'PHOTOGRAPHY', 'RELIGION', 'ROMANCE',
'SCIENCE', 'SCIFI', 'SELFHELP', 'SHORTSTORY', 'THRILLER', 'TRAVEL', 'TRUECRIME', 'YOUNGADULT');

CREATE TYPE book_type AS ENUM ('FICTION', 'NONFICTION');
CREATE TYPE source_type AS ENUM ('BOOK', 'COURSE', 'LECTURE', 'TUTORIAL', 'YOUTUBE');
CREATE TYPE status_type AS ENUM('PLANNED', 'IN_PROGRESS', 'COMPLETED');
CREATE TYPE academic_activity_type AS ENUM ('LECTURE', 'PREPARATION', 'LEARNING', 'HOMEWORK', 'LAB', 'PROJECT', 'PRESENTATION');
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
CREATE TYPE event_type AS ENUM ('BIRTHDAY', 'MEMORIAL', 'WEDDING_ANNIVERSARY', 'RELATIONSHIP_ANNIVERSARY', 'WORK_ANNIVERSARY', 'CUSTOM');

CREATE TYPE fuel_type AS ENUM (
    'DIESEL',
    'SUPER_E10',
    'SUPER_E5',
    'SUPER_PLUS',
    'PREMIUM_DIESEL',
    'LPG',
    'CNG',
    'ELECTRIC',
    'HYDROGEN',
    'OTHER'
);

CREATE TYPE fueling_type AS ENUM (
    'FULL',
    'PARTIAL',
    'INITIAL'
);

CREATE TYPE driving_style AS ENUM (
    'ECONOMICAL',
    'NORMAL',
    'FAST'
);

CREATE TYPE tire_type AS ENUM (
    'SUMMER',
    'WINTER',
    'ALL_SEASON'
);

CREATE TYPE station_type AS ENUM (
    'GAS_STATION',
    'CHARGING_STATION',
    'H2_STATION',
    'OTHER'
);

CREATE TYPE plug_type AS ENUM (
    'CCS_TYPE2',
    'CHADEMO',
    'GBT',
    'OTHER',
    'TESLA',
    'TYPE_1',
    'TYPE_2',
    'UNKNOWN'
);

CREATE TYPE car_expense_type AS ENUM (
    'MAINTENANCE',
    'REPAIR',
    'TIRE_CHANGE',
    'OIL_CHANGE',
    'INSURANCE',
    'TAX',
    'INSPECTION',
    'TUNING',
    'ACCESSORIES',
    'PURCHASE_PRICE',
    'OTHER',
    'CARE',
    'LEASING_RATE',
    'REGISTRATION',
    'FINANCING_RATE',
    'REFUND',
    'FINE',
    'PARKING_FEE',
    'TOLL',
    'SPARE_PARTS',
    'CHARGING_BASE_FEE',
    'DIGITAL_SERVICES',
    'GHG_QUOTA'
);

CREATE TYPE drone_category AS ENUM (
    'C0',
    'C1',
    'C2',
    'C3',
    'C4'
);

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

-- 3. Core Tables & Sessions Hierarchy
CREATE TABLE sporttype(id BIGSERIAL PRIMARY KEY, name TEXT UNIQUE);

CREATE TABLE session(
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    session_type TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'COMPLETED',
    starttime TIMESTAMPTZ NOT NULL,
    endtime TIMESTAMPTZ,
    paused_at TIMESTAMPTZ,
    break_duration INTERVAL NOT NULL DEFAULT '0 seconds',
    duration INTERVAL GENERATED ALWAYS AS (endtime - starttime) STORED,
    net_duration INTERVAL GENERATED ALWAYS AS (endtime - starttime - break_duration) STORED,
    focus_rating SMALLINT CHECK (focus_rating BETWEEN 1 AND 5),
    comment TEXT,
    outcome_summary TEXT
);

CREATE TABLE sport_session(id UUID PRIMARY KEY REFERENCES session(id) ON DELETE CASCADE, type BIGINT REFERENCES sporttype(id));
CREATE TABLE meditation_session(id UUID PRIMARY KEY REFERENCES session(id) ON DELETE CASCADE);

CREATE TABLE human(id BIGSERIAL PRIMARY KEY, firstname TEXT, lastname TEXT, birthday DATE, category human_category, death_date DATE);
CREATE TABLE human_event (
    id BIGSERIAL PRIMARY KEY,
    human_id BIGINT NOT NULL REFERENCES human(id) ON DELETE CASCADE,
    secondary_human_id BIGINT REFERENCES human(id) ON DELETE SET NULL,
    title TEXT NOT NULL,
    event_type event_type NOT NULL DEFAULT 'CUSTOM',
    event_date DATE NOT NULL,
    annual_recurrence BOOLEAN NOT NULL DEFAULT TRUE,
    notes TEXT
);
CREATE INDEX IF NOT EXISTS idx_human_event_human ON human_event(human_id);
CREATE INDEX IF NOT EXISTS idx_human_event_secondary_human ON human_event(secondary_human_id);
CREATE INDEX IF NOT EXISTS idx_human_event_type ON human_event(event_type);
CREATE TABLE address(id BIGSERIAL PRIMARY KEY, human_id BIGSERIAL NOT NULL REFERENCES human(id), street TEXT, streetnumber INTEGER, plz CHAR(5), place TEXT, country TEXT);

CREATE TABLE calendar_event(id BIGSERIAL PRIMARY KEY, title TEXT, description TEXT, starttime TIMESTAMPTZ, endtime TIMESTAMPTZ, duration INTERVAL GENERATED ALWAYS AS (endtime - starttime) STORED);

CREATE TABLE train_station(id BIGSERIAL PRIMARY KEY, ds100 TEXT, name TEXT);
CREATE TABLE train_trip(id BIGSERIAL PRIMARY KEY, line TEXT, origin_id BIGSERIAL NOT NULL REFERENCES train_station(id), destination_id BIGSERIAL NOT NULL REFERENCES train_station(id), starttime TIMESTAMPTZ, endtime TIMESTAMPTZ, duration INTERVAL GENERATED ALWAYS AS (endtime - starttime) STORED);

CREATE TABLE activity_type(id BIGSERIAL PRIMARY KEY, name TEXT UNIQUE);
CREATE TABLE activity(id BIGSERIAL PRIMARY KEY, type BIGINT NOT NULL REFERENCES activity_type(id), title TEXT, location TEXT, starttime TIMESTAMPTZ, endtime TIMESTAMPTZ, duration INTERVAL GENERATED ALWAYS AS (endtime - starttime) STORED);

CREATE TABLE vendor(id BIGSERIAL PRIMARY KEY, name TEXT UNIQUE);
CREATE TABLE purchase(id BIGSERIAL PRIMARY KEY, title TEXT, vendor BIGSERIAL NOT NULL REFERENCES vendor(id), price REAL, purchase_date DATE);

CREATE TABLE habit(id BIGSERIAL PRIMARY KEY, name TEXT UNIQUE, description TEXT);
CREATE TABLE habit_entry(id BIGSERIAL PRIMARY KEY, habit BIGINT NOT NULL REFERENCES habit(id), last_done TIMESTAMPTZ);

CREATE TABLE gratitude(id BIGSERIAL PRIMARY KEY, created_at DATE, description TEXT);
CREATE TABLE diary(id BIGSERIAL PRIMARY KEY, created_at DATE, description TEXT);

CREATE TABLE trainline(id BIGSERIAL PRIMARY KEY, name TEXT, description TEXT);
CREATE TABLE trainstation2(id BIGSERIAL PRIMARY KEY, ds100 TEXT, name TEXT);
CREATE TABLE line_station(line_id BIGINT NOT NULL REFERENCES trainline(id), station_id BIGINT NOT NULL REFERENCES trainstation2(id));

CREATE TABLE train_trip2(id BIGSERIAL PRIMARY KEY, line_id BIGSERIAL NOT NULL REFERENCES trainline(id),
origin_id BIGSERIAL NOT NULL REFERENCES trainstation2(id), destination_id BIGSERIAL NOT NULL REFERENCES trainstation2(id),
starttime TIMESTAMPTZ, endtime TIMESTAMPTZ, duration INTERVAL GENERATED ALWAYS AS (endtime - starttime) STORED);

CREATE TABLE mood(id BIGSERIAL PRIMARY KEY, tracked_at DATE UNIQUE NOT NULL, happiness INTEGER, impetus INTEGER, stress INTEGER,
CHECK (happiness BETWEEN 1 AND 10), CHECK (impetus BETWEEN 1 AND 10), CHECK (stress BETWEEN 1 AND 10));

CREATE TABLE author(id BIGSERIAL PRIMARY KEY, firstname TEXT, lastname TEXT, birthday DATE);
CREATE TABLE press(id BIGSERIAL PRIMARY KEY, name TEXT, hq TEXT, founding_date DATE);

CREATE TABLE book(id BIGSERIAL PRIMARY KEY, isbn VARCHAR(13) UNIQUE, title TEXT, series TEXT, page_count INTEGER,
price REAL, buy_date DATE, last_read DATE, author_id BIGSERIAL NOT NULL REFERENCES author(id), press_id BIGSERIAL NOT NULL REFERENCES press(id),
book_type book_type, book_genre book_genre);

CREATE TABLE point(
    id BIGSERIAL PRIMARY KEY,
    name TEXT NOT NULL,
    description TEXT,
    latitude DOUBLE PRECISION NOT NULL,
    longitude DOUBLE PRECISION NOT NULL,
    is_home BOOLEAN DEFAULT FALSE,
    geom geography(Point, 4326) GENERATED ALWAYS AS (ST_SetSRID(ST_MakePoint(longitude, latitude), 4326)::geography) STORED
);
CREATE INDEX IF NOT EXISTS idx_point_geom ON point USING GIST (geom);

CREATE TABLE manufacturer(id BIGSERIAL PRIMARY KEY, name TEXT, hq TEXT, founding_date DATE);
CREATE TABLE device_type(id BIGSERIAL PRIMARY KEY, name TEXT);
CREATE TABLE device(id BIGSERIAL PRIMARY KEY, name TEXT, model_name TEXT,
serial_number TEXT, type BIGINT NOT NULL REFERENCES device_type(id),
purchase_date DATE, price REAL, vendor_id BIGINT NOT NULL REFERENCES vendor(id), manufacturer_id
BIGINT NOT NULL REFERENCES manufacturer(id));

CREATE TABLE car(id BIGSERIAL PRIMARY KEY, vin TEXT, name TEXT, model_name TEXT, key_number TEXT, manufacturer_id BIGINT NOT NULL REFERENCES manufacturer(id), vendor_id BIGINT NOT NULL REFERENCES vendor(id), purchase_date DATE, approval_date DATE, manufacturing_date DATE, purchase_price REAL, sell_price REAL, purchase_kilometers BIGINT, sell_kilometers BIGINT, price_per_100_km REAL, target_sell_date DATE, residual_value NUMERIC(10, 2));
CREATE TABLE car_trip(id BIGSERIAL PRIMARY KEY, car_id BIGINT NOT NULL REFERENCES car(id), start_point_id BIGINT NOT NULL REFERENCES point(id), end_point_id BIGINT NOT NULL REFERENCES point(id), distance DOUBLE PRECISION, starttime TIMESTAMPTZ, endtime TIMESTAMPTZ, duration INTERVAL GENERATED ALWAYS AS (endtime - starttime) STORED);

CREATE TABLE reading_session(id UUID PRIMARY KEY REFERENCES session(id) ON DELETE CASCADE, book_id BIGINT REFERENCES book(id), start_page_count INTEGER, end_page_count INTEGER, reading_speed REAL);

CREATE TABLE learning_item(id BIGSERIAL PRIMARY KEY, title TEXT, description TEXT, author TEXT, source source_type, status status_type, progress REAL, start_date DATE, end_date DATE, last_updated TIMESTAMPTZ);
CREATE TABLE learning_session(id UUID PRIMARY KEY REFERENCES session(id) ON DELETE CASCADE, learning_item_id BIGINT REFERENCES learning_item(id), units_completed INTEGER);

CREATE TABLE publisher(id BIGSERIAL PRIMARY KEY, name TEXT, hq TEXT, founding_date DATE);
CREATE TABLE studio(id BIGSERIAL PRIMARY KEY, name TEXT, hq TEXT, founding_date DATE);

CREATE TABLE game(id BIGSERIAL PRIMARY KEY, title TEXT, series TEXT, publisher_id BIGINT NOT NULL REFERENCES publisher(id), studio_id BIGINT NOT NULL REFERENCES studio(id), price REAL, release_date DATE, last_played DATE);
CREATE TABLE gaming_session(id UUID PRIMARY KEY REFERENCES session(id) ON DELETE CASCADE, game_id BIGINT NOT NULL REFERENCES game(id), device_id BIGINT REFERENCES device(id), game_mode TEXT);
CREATE TABLE coding_session(id UUID PRIMARY KEY REFERENCES session(id) ON DELETE CASCADE, project TEXT, repository TEXT, branch TEXT, ticket TEXT, language TEXT);

CREATE TABLE employer(id BIGSERIAL PRIMARY KEY, name TEXT NOT NULL);
CREATE TABLE freelance_session(id UUID PRIMARY KEY REFERENCES session(id) ON DELETE CASCADE, employer_id BIGINT REFERENCES employer(id), project TEXT, billable BOOLEAN DEFAULT TRUE, hourly_rate NUMERIC(10, 2), task_category TEXT);
CREATE TABLE sleep_session(id UUID PRIMARY KEY REFERENCES session(id) ON DELETE CASCADE, is_nap BOOLEAN DEFAULT FALSE, deep_sleep_duration INTERVAL, rem_sleep_duration INTERVAL, light_sleep_duration INTERVAL, awake_count INTEGER DEFAULT 0);
CREATE TABLE course (id BIGSERIAL PRIMARY KEY, title TEXT NOT NULL, code TEXT, semester TEXT, ects_credits NUMERIC(3, 1), lecturer_id BIGINT REFERENCES human(id) ON DELETE SET NULL, default_room TEXT, meeting_link TEXT, syllabus TEXT, exam_date TIMESTAMPTZ, exam_location TEXT, grade NUMERIC(3, 2), exam_passed BOOLEAN, status status_type DEFAULT 'IN_PROGRESS', created_at TIMESTAMPTZ, last_updated TIMESTAMPTZ);
CREATE TABLE lecture_session (id UUID PRIMARY KEY REFERENCES session(id) ON DELETE CASCADE, course_id BIGINT REFERENCES course(id) ON DELETE SET NULL, lecture_number INTEGER, topic TEXT, room TEXT, recording_url TEXT, slides_url TEXT, activity_type academic_activity_type NOT NULL DEFAULT 'LECTURE');
CREATE TABLE lecture_note (id UUID PRIMARY KEY DEFAULT uuidv7(), course_id BIGINT REFERENCES course(id) ON DELETE CASCADE, lecture_session_id UUID REFERENCES lecture_session(id) ON DELETE SET NULL, title TEXT NOT NULL, lecture_number INTEGER, lecture_date DATE, content_markdown TEXT, key_concepts TEXT, summary TEXT, has_homework BOOLEAN DEFAULT FALSE, homework_todo TEXT, exam_relevance_rating INTEGER, created_at TIMESTAMPTZ, last_updated TIMESTAMPTZ);
CREATE INDEX IF NOT EXISTS idx_course_lecturer ON course(lecturer_id);
CREATE INDEX IF NOT EXISTS idx_course_semester ON course(semester);
CREATE INDEX IF NOT EXISTS idx_lecture_session_course ON lecture_session(course_id);
CREATE INDEX IF NOT EXISTS idx_lecture_session_activity_type ON lecture_session(activity_type);
CREATE INDEX IF NOT EXISTS idx_lecture_note_course ON lecture_note(course_id);
CREATE INDEX IF NOT EXISTS idx_lecture_note_session ON lecture_note(lecture_session_id);

CREATE TABLE contractor(id BIGSERIAL PRIMARY KEY, name TEXT UNIQUE);
CREATE TABLE contract(id BIGSERIAL PRIMARY KEY, title TEXT, contractor_id BIGINT REFERENCES contractor(id), fee REAL, start_date DATE, initial_end_date DATE, auto_extension BOOL NOT NULL DEFAULT TRUE, auto_extension_months INT NOT NULL DEFAULT 1, is_canceled BOOL NOT NULL DEFAULT FALSE, cancellation_date DATE, termination_date DATE, active BOOL, accounting_template_id UUID);

CREATE TABLE speciality(id BIGSERIAL PRIMARY KEY, title TEXT UNIQUE);
CREATE TABLE doctor(id BIGSERIAL PRIMARY KEY, firstname TEXT, lastname TEXT, speciality BIGINT NOT NULL REFERENCES speciality(id), place TEXT, city TEXT, plz TEXT, point_id BIGINT REFERENCES point(id), base_point_id BIGINT REFERENCES point(id), air_distance DOUBLE PRECISION);
CREATE TABLE appointment(id BIGSERIAL PRIMARY KEY, doctor_id BIGINT NOT NULL REFERENCES doctor(id), title TEXT, location TEXT, departure TIMESTAMPTZ, arrival TIMESTAMPTZ, travel_duration INTERVAL GENERATED ALWAYS AS (arrival - departure) STORED, starttime TIMESTAMPTZ, endtime TIMESTAMPTZ, duration INTERVAL GENERATED ALWAYS AS (endtime - starttime) STORED, arrival_home TIMESTAMPTZ, complete_duration INTERVAL GENERATED ALWAYS AS (arrival_home - departure) STORED, comment TEXT);

CREATE TABLE selfie(id BIGSERIAL PRIMARY KEY, created_at DATE, location TEXT);

-- 4. Car Trip Distance Triggers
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

-- 5. Doctor Air Distance Triggers
CREATE OR REPLACE FUNCTION calculate_doctor_air_distance()
RETURNS TRIGGER AS $$
DECLARE
    practice_geom geography;
    origin_geom geography;
    origin_id bigint;
BEGIN
    origin_id := NEW.base_point_id;
    IF origin_id IS NULL THEN
        SELECT id INTO origin_id FROM point WHERE is_home = TRUE LIMIT 1;
    END IF;

    IF NEW.point_id IS NOT NULL AND origin_id IS NOT NULL THEN
        SELECT geom INTO practice_geom FROM point WHERE id = NEW.point_id;
        SELECT geom INTO origin_geom FROM point WHERE id = origin_id;

        IF practice_geom IS NOT NULL AND origin_geom IS NOT NULL THEN
            NEW.air_distance := ROUND((ST_Distance(origin_geom, practice_geom) / 1000.0)::numeric, 2);
        END IF;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_doctor_air_distance ON doctor;
CREATE TRIGGER trg_doctor_air_distance
BEFORE INSERT OR UPDATE OF point_id, base_point_id ON doctor
FOR EACH ROW
EXECUTE FUNCTION calculate_doctor_air_distance();

CREATE OR REPLACE FUNCTION update_doctor_air_distances_on_point_change()
RETURNS TRIGGER AS $$
BEGIN
    UPDATE doctor d
    SET air_distance = ROUND((ST_Distance(origin.geom, practice.geom) / 1000.0)::numeric, 2)
    FROM point origin, point practice
    WHERE d.point_id = practice.id
      AND d.base_point_id = origin.id
      AND (practice.id = NEW.id OR origin.id = NEW.id);
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_point_update_doctor_air_distance ON point;
CREATE TRIGGER trg_point_update_doctor_air_distance
AFTER UPDATE OF latitude, longitude ON point
FOR EACH ROW
EXECUTE FUNCTION update_doctor_air_distances_on_point_change();

CREATE OR REPLACE FUNCTION check_sleep_session_duration()
RETURNS TRIGGER AS $$
DECLARE
    v_starttime TIMESTAMPTZ;
    v_endtime TIMESTAMPTZ;
    v_break INTERVAL;
    v_total INTERVAL;
    v_sum INTERVAL;
BEGIN
    SELECT starttime, endtime, break_duration
      INTO v_starttime, v_endtime, v_break
      FROM session
     WHERE id = NEW.id;

    IF v_starttime IS NOT NULL AND v_endtime IS NOT NULL THEN
        v_total := v_endtime - v_starttime;
        v_sum := COALESCE(NEW.deep_sleep_duration, '0 seconds'::interval)
               + COALESCE(NEW.rem_sleep_duration, '0 seconds'::interval)
               + COALESCE(NEW.light_sleep_duration, '0 seconds'::interval)
               + COALESCE(v_break, '0 seconds'::interval);

        IF v_sum <> v_total THEN
            RAISE EXCEPTION 'Sleep stages sum (%) does not equal total session duration (%) for sleep_session id %',
                v_sum, v_total, NEW.id;
        END IF;
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_check_sleep_session_duration ON sleep_session;
CREATE TRIGGER trg_check_sleep_session_duration
BEFORE INSERT OR UPDATE ON sleep_session
FOR EACH ROW
EXECUTE FUNCTION check_sleep_session_duration();

CREATE OR REPLACE FUNCTION check_session_sleep_duration()
RETURNS TRIGGER AS $$
DECLARE
    v_deep INTERVAL;
    v_rem INTERVAL;
    v_light INTERVAL;
    v_total INTERVAL;
    v_sum INTERVAL;
BEGIN
    IF NEW.session_type = 'SLEEP' AND NEW.starttime IS NOT NULL AND NEW.endtime IS NOT NULL THEN
        SELECT deep_sleep_duration, rem_sleep_duration, light_sleep_duration
          INTO v_deep, v_rem, v_light
          FROM sleep_session
         WHERE id = NEW.id;

        IF FOUND THEN
            v_total := NEW.endtime - NEW.starttime;
            v_sum := COALESCE(v_deep, '0 seconds'::interval)
                   + COALESCE(v_rem, '0 seconds'::interval)
                   + COALESCE(v_light, '0 seconds'::interval)
                   + COALESCE(NEW.break_duration, '0 seconds'::interval);

            IF v_sum <> v_total THEN
                RAISE EXCEPTION 'Sleep stages sum (%) does not equal total session duration (%) for session id %',
                    v_sum, v_total, NEW.id;
            END IF;
        END IF;
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_check_session_sleep_duration ON session;
CREATE CONSTRAINT TRIGGER trg_check_session_sleep_duration
AFTER UPDATE ON session
DEFERRABLE INITIALLY DEFERRED
FOR EACH ROW
EXECUTE FUNCTION check_session_sleep_duration();

-- Polymorphic Base Station (Native UUIDv7)
CREATE TABLE station (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    name TEXT NOT NULL,
    brand TEXT,
    station_type station_type NOT NULL,
    street TEXT,
    house_number TEXT,
    postal_code TEXT,
    city TEXT,
    country VARCHAR(2) CHECK (country ~ '^[A-Z]{2}$'),
    latitude DOUBLE PRECISION,
    longitude DOUBLE PRECISION,
    point_id BIGINT REFERENCES point(id) ON DELETE SET NULL,
    note TEXT,
    created_at TIMESTAMPTZ DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_station_name ON station(name);
CREATE INDEX idx_station_country_city ON station(country, city);

-- Gas Station (Combustion fuels with TankenTanken UUID)
CREATE TABLE gas_station (
    id UUID PRIMARY KEY REFERENCES station(id) ON DELETE CASCADE,
    tankentanken_id UUID UNIQUE
);
CREATE INDEX idx_gas_station_tankentanken ON gas_station(tankentanken_id);

-- Charging Station (Electric vehicles)
CREATE TABLE charging_station (
    id UUID PRIMARY KEY REFERENCES station(id) ON DELETE CASCADE,
    operator TEXT
);

-- Charging Point (1:N under Charging Station with individual power ratings)
CREATE TABLE charging_point (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    charging_station_id UUID NOT NULL REFERENCES charging_station(id) ON DELETE CASCADE,
    point_identifier TEXT,
    max_power_kw NUMERIC(6, 1) NOT NULL,
    plug_type plug_type NOT NULL,
    created_at TIMESTAMPTZ DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_charging_point_station ON charging_point(charging_station_id);

-- Vehicle Refueling Event (Native UUIDv7)
CREATE TABLE refueling (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    car_id BIGINT NOT NULL REFERENCES car(id) ON DELETE CASCADE,
    station_id UUID REFERENCES station(id) ON DELETE SET NULL,
    charging_point_id UUID REFERENCES charging_point(id) ON DELETE SET NULL,
    fueling_date TIMESTAMPTZ NOT NULL,
    odometer NUMERIC(10, 2),
    trip_distance NUMERIC(10, 2),
    liters NUMERIC(8, 2) NOT NULL,
    cost_per_liter NUMERIC(8, 3),
    total_cost NUMERIC(8, 2) NOT NULL,
    currency VARCHAR(3) DEFAULT 'EUR' CHECK (currency ~ '^[A-Z]{3}$'),
    fuel_type fuel_type,
    fueling_type fueling_type DEFAULT 'FULL',
    driving_style driving_style,
    tire_type tire_type,
    country VARCHAR(2) CHECK (country ~ '^[A-Z]{2}$'),
    location TEXT,
    routes TEXT,
    -- Calculated physical consumption from pump receipt: (liters * 100) / trip_distance
    calculated_consumption NUMERIC(6, 2),
    -- BC = Bordcomputer (Board Computer / On-Board Trip Computer telemetry from vehicle dashboard)
    board_computer_consumption NUMERIC(6, 2), -- BC-Verbrauch (L/100km)
    board_computer_quantity NUMERIC(8, 2),    -- BC-Spritmenge (Liters)
    board_computer_speed NUMERIC(6, 2),       -- BC-Geschwindigkeit (km/h)
    note TEXT,
    accounting_transaction_id UUID,
    created_at TIMESTAMPTZ DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_refueling_car_date ON refueling(car_id, fueling_date DESC);
CREATE INDEX idx_refueling_station ON refueling(station_id);

-- Vehicle Operating & Capital Expenses (Spritmonitor Taxonomy, Native UUIDv7)
CREATE TABLE car_expense (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    car_id BIGINT NOT NULL REFERENCES car(id) ON DELETE CASCADE,
    expense_type car_expense_type NOT NULL,
    expense_date DATE NOT NULL,
    odometer NUMERIC(10, 2),
    amount NUMERIC(10, 2) NOT NULL,
    title TEXT NOT NULL,
    note TEXT,
    accounting_transaction_id UUID,
    created_at TIMESTAMPTZ DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_car_expense_car_date ON car_expense(car_id, expense_date DESC);
CREATE INDEX idx_car_expense_type ON car_expense(expense_type);

CREATE TABLE car_expense_account_mapping (
    expense_type car_expense_type PRIMARY KEY,
    account_full_name TEXT NOT NULL,
    default_payment_account_full_name TEXT
);

INSERT INTO car_expense_account_mapping (expense_type, account_full_name) VALUES
    ('INSURANCE', 'Aufwendungen:Fahrtkosten:Auto:Versicherungen'),
    ('INSPECTION', 'Aufwendungen:Fahrtkosten:Auto:TÜV'),
    ('MAINTENANCE', 'Aufwendungen:Fahrtkosten:Auto:Reparaturen'),
    ('REPAIR', 'Aufwendungen:Fahrtkosten:Auto:Reparaturen'),
    ('TIRE_CHANGE', 'Aufwendungen:Fahrtkosten:Auto:Reparaturen'),
    ('OIL_CHANGE', 'Aufwendungen:Fahrtkosten:Auto:Reparaturen'),
    ('SPARE_PARTS', 'Aufwendungen:Fahrtkosten:Auto:Reparaturen'),
    ('PARKING_FEE', 'Aufwendungen:Fahrtkosten:Auto:Parkgebühren'),
    ('TAX', 'Aufwendungen:Fahrtkosten:Auto:Abgaben'),
    ('TOLL', 'Aufwendungen:Fahrtkosten:Auto:Sonstiges'),
    ('FINE', 'Aufwendungen:Fahrtkosten:Auto:Sonstiges'),
    ('CARE', 'Aufwendungen:Fahrtkosten:Auto:Sonstiges'),
    ('ACCESSORIES', 'Aufwendungen:Fahrtkosten:Auto:Sonstiges'),
    ('REGISTRATION', 'Aufwendungen:Fahrtkosten:Auto:Sonstiges'),
    ('TUNING', 'Aufwendungen:Fahrtkosten:Auto:Sonstiges'),
    ('OTHER', 'Aufwendungen:Fahrtkosten:Auto:Sonstiges')
ON CONFLICT (expense_type) DO NOTHING;

-- Unmanned Aerial Vehicles (Drones / UAVs) & Flight Logs
CREATE TABLE drone (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    name TEXT NOT NULL,
    model_name TEXT,
    category drone_category NOT NULL,
    weight_grams INTEGER NOT NULL,
    buy_date DATE,
    serial_number TEXT,
    uas_operator_id TEXT,
    purchase_price NUMERIC(10, 2),
    manufacturer_id BIGINT REFERENCES manufacturer(id),
    vendor_id BIGINT REFERENCES vendor(id),
    notes TEXT,
    active BOOLEAN DEFAULT TRUE,
    created_at TIMESTAMPTZ DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_drone_category ON drone(category);
CREATE INDEX idx_drone_manufacturer ON drone(manufacturer_id);
CREATE INDEX idx_drone_vendor ON drone(vendor_id);

CREATE TABLE drone_flight (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    drone_id UUID NOT NULL REFERENCES drone(id) ON DELETE CASCADE,
    starttime TIMESTAMPTZ NOT NULL,
    endtime TIMESTAMPTZ NOT NULL,
    duration INTERVAL GENERATED ALWAYS AS (endtime - starttime) STORED,
    start_latitude DOUBLE PRECISION,
    start_longitude DOUBLE PRECISION,
    landing_latitude DOUBLE PRECISION,
    landing_longitude DOUBLE PRECISION,
    start_geom geography(Point, 4326) GENERATED ALWAYS AS (
        CASE WHEN start_latitude IS NOT NULL AND start_longitude IS NOT NULL 
             THEN ST_SetSRID(ST_MakePoint(start_longitude, start_latitude), 4326)::geography 
             ELSE NULL END
    ) STORED,
    landing_geom geography(Point, 4326) GENERATED ALWAYS AS (
        CASE WHEN landing_latitude IS NOT NULL AND landing_longitude IS NOT NULL 
             THEN ST_SetSRID(ST_MakePoint(landing_longitude, landing_latitude), 4326)::geography 
             ELSE NULL END
    ) STORED,
    air_distance DOUBLE PRECISION GENERATED ALWAYS AS (
        CASE WHEN start_latitude IS NOT NULL AND landing_latitude IS NOT NULL 
             THEN ST_Distance(
                 ST_SetSRID(ST_MakePoint(start_longitude, start_latitude), 4326)::geography, 
                 ST_SetSRID(ST_MakePoint(landing_longitude, landing_latitude), 4326)::geography
             )
             ELSE NULL END
    ) STORED,
    max_altitude_meters DOUBLE PRECISION,
    notes TEXT,
    created_at TIMESTAMPTZ DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_drone_flight_drone ON drone_flight(drone_id);
CREATE INDEX idx_drone_flight_start ON drone_flight(starttime DESC);
CREATE INDEX idx_drone_flight_start_geom ON drone_flight USING GIST (start_geom);
CREATE INDEX idx_drone_flight_landing_geom ON drone_flight USING GIST (landing_geom);

-- Gift Management (Native UUIDv7)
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
    accounting_transaction_id UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_gift_human ON gift(human_id);
CREATE INDEX idx_gift_occasion_year ON gift(occasion, occasion_year DESC);
CREATE INDEX idx_gift_status ON gift(status);

CREATE TABLE gift_account_mapping (
    direction gift_direction PRIMARY KEY,
    account_full_name TEXT NOT NULL,
    default_payment_account_full_name TEXT
);

INSERT INTO gift_account_mapping (direction, account_full_name) VALUES
    ('GIVEN', 'Aufwendungen:Geschenke'),
    ('RECEIVED', 'Erträge:Geschenke')
ON CONFLICT (direction) DO NOTHING;

-- Romantic Dates Management (Native UUIDv7)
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



-- Double-Entry Accounting (GnuCash-Inspired, Native UUIDv7)
CREATE TYPE account_type AS ENUM (
    'ASSET',
    'BANK',
    'CASH',
    'CREDIT',
    'LIABILITY',
    'INCOME',
    'EXPENSE',
    'EQUITY'
);

CREATE TYPE reconcile_state AS ENUM (
    'NEW',
    'CLEARED',
    'RECONCILED'
);

CREATE TABLE accounting_book (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    fiscal_year INTEGER NOT NULL UNIQUE,
    name TEXT NOT NULL,
    closed BOOLEAN NOT NULL DEFAULT FALSE,
    closed_at TIMESTAMPTZ,
    notes TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE accounting_account (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    book_id UUID NOT NULL REFERENCES accounting_book(id) ON DELETE RESTRICT,
    parent_id UUID REFERENCES accounting_account(id) ON DELETE RESTRICT,
    account_type account_type NOT NULL,
    name TEXT NOT NULL,
    full_name TEXT NOT NULL,
    code TEXT,
    description TEXT,
    color TEXT,
    notes TEXT,
    currency TEXT NOT NULL DEFAULT 'EUR',
    namespace TEXT NOT NULL DEFAULT 'CURRENCY',
    hidden BOOLEAN NOT NULL DEFAULT FALSE,
    tax_related BOOLEAN NOT NULL DEFAULT FALSE,
    placeholder BOOLEAN NOT NULL DEFAULT FALSE,
    exclude_from_purchases BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX idx_accounting_account_book ON accounting_account(book_id);
CREATE INDEX idx_accounting_account_parent ON accounting_account(parent_id);
CREATE UNIQUE INDEX idx_accounting_account_book_full_name_lower ON accounting_account(book_id, LOWER(full_name));

CREATE TABLE accounting_transaction (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    book_id UUID NOT NULL REFERENCES accounting_book(id) ON DELETE RESTRICT,
    entry_date DATE NOT NULL,
    num TEXT,
    description TEXT NOT NULL,
    notes TEXT,
    currency TEXT NOT NULL DEFAULT 'EUR',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_accounting_transaction_book_date ON accounting_transaction(book_id, entry_date DESC, created_at DESC);

ALTER TABLE car_expense
    ADD CONSTRAINT fk_car_expense_accounting_tx
    FOREIGN KEY (accounting_transaction_id) REFERENCES accounting_transaction(id) ON DELETE SET NULL;
CREATE INDEX idx_car_expense_accounting_tx ON car_expense(accounting_transaction_id);

ALTER TABLE gift
    ADD CONSTRAINT fk_gift_accounting_tx
    FOREIGN KEY (accounting_transaction_id) REFERENCES accounting_transaction(id) ON DELETE SET NULL;
CREATE INDEX idx_gift_accounting_tx ON gift(accounting_transaction_id);

ALTER TABLE refueling
    ADD CONSTRAINT fk_refueling_accounting_tx
    FOREIGN KEY (accounting_transaction_id) REFERENCES accounting_transaction(id) ON DELETE SET NULL;
CREATE INDEX idx_refueling_accounting_tx ON refueling(accounting_transaction_id);

CREATE TABLE refueling_account_mapping (
    mapping_key TEXT PRIMARY KEY,
    account_full_name TEXT NOT NULL,
    default_payment_account_full_name TEXT
);

INSERT INTO refueling_account_mapping (mapping_key, account_full_name, default_payment_account_full_name) VALUES
    ('DEFAULT', 'Aufwendungen:Fahrtkosten:Auto:Benzin', 'Aktiva:Barvermögen:Girokonto')
ON CONFLICT (mapping_key) DO NOTHING;

CREATE TABLE payroll_account_mapping (
    component_key TEXT PRIMARY KEY,
    account_full_name TEXT NOT NULL
);

INSERT INTO payroll_account_mapping (component_key, account_full_name) VALUES
    ('NET_PAY',       'Aktiva:Barvermögen:Girokonto'),
    ('REGULAR_GROSS', 'Erträge:Gehalt:Gehalt'),
    ('SPECIAL_GROSS', 'Erträge:Gehalt:Zulagen'),
    ('LOHNSTEUER',    'Aufwendungen:Steuern:Einkommensteuer'),
    ('SOLI',          'Aufwendungen:Steuern:Solidaritätszuschlag'),
    ('KIRCHENSTEUER', 'Aufwendungen:Steuern:Sonstige'),
    ('KV',            'Aufwendungen:Versicherungen:Krankenversicherung'),
    ('PV',            'Aufwendungen:Steuern:Pflegeversicherung'),
    ('RV',            'Aufwendungen:Steuern:Rentenversicherung'),
    ('AV',            'Aufwendungen:Steuern:Sozialabgaben'),
    ('STUDENT_KV_PV', 'Aufwendungen:Versicherungen:Krankenversicherung')
ON CONFLICT (component_key) DO NOTHING;

CREATE TABLE accounting_split (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    transaction_id UUID NOT NULL REFERENCES accounting_transaction(id) ON DELETE CASCADE,
    account_id UUID NOT NULL REFERENCES accounting_account(id) ON DELETE RESTRICT,
    amount NUMERIC(14, 2) NOT NULL,
    native_amount NUMERIC(14, 2),
    exchange_rate NUMERIC(12, 6) NOT NULL DEFAULT 1.000000,
    memo TEXT,
    reconcile_state reconcile_state NOT NULL DEFAULT 'NEW',
    tax_relevant BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX idx_accounting_split_tx ON accounting_split(transaction_id);
CREATE INDEX idx_accounting_split_account ON accounting_split(account_id);

-- Double-Entry Accounting Templates (Phase 2, Native UUIDv7)
CREATE TABLE accounting_template (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    book_id UUID NOT NULL REFERENCES accounting_book(id) ON DELETE RESTRICT,
    name TEXT NOT NULL,
    default_description TEXT NOT NULL,
    notes TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE UNIQUE INDEX idx_accounting_template_book_name_lower ON accounting_template(book_id, LOWER(name));

ALTER TABLE contract
    ADD CONSTRAINT fk_contract_accounting_template
    FOREIGN KEY (accounting_template_id) REFERENCES accounting_template(id) ON DELETE SET NULL;
CREATE INDEX idx_contract_accounting_template ON contract(accounting_template_id);

CREATE TABLE accounting_template_line (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    template_id UUID NOT NULL REFERENCES accounting_template(id) ON DELETE CASCADE,
    account_id UUID NOT NULL REFERENCES accounting_account(id) ON DELETE RESTRICT,
    line_order INTEGER NOT NULL DEFAULT 0,
    percentage NUMERIC(7, 4),
    fixed_amount NUMERIC(14, 2),
    memo TEXT
);

CREATE INDEX idx_accounting_template_line_tpl ON accounting_template_line(template_id);

-- Double-Entry Accounting Phase 3: Scheduled Transactions, Budgets, Attachments (Native UUIDv7)
CREATE TYPE schedule_frequency AS ENUM (
    'DAILY',
    'WEEKLY',
    'BIWEEKLY',
    'MONTHLY',
    'QUARTERLY',
    'YEARLY'
);

CREATE TABLE accounting_scheduled_tx (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    name TEXT NOT NULL,
    template_id UUID NOT NULL REFERENCES accounting_template(id) ON DELETE CASCADE,
    amount NUMERIC(14, 2),
    frequency schedule_frequency NOT NULL DEFAULT 'MONTHLY',
    next_run_date DATE NOT NULL,
    end_date DATE,
    last_run_date DATE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    auto_post BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE TABLE accounting_bank_import_rule (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    name TEXT NOT NULL,
    pattern TEXT NOT NULL,
    match_type TEXT NOT NULL DEFAULT 'CONTAINS',
    direction TEXT NOT NULL DEFAULT 'ANY',
    target_account_full_name TEXT NOT NULL,
    priority INTEGER NOT NULL DEFAULT 100,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_bank_import_rule_priority ON accounting_bank_import_rule(priority, name);

CREATE TABLE accounting_budget (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    account_id UUID NOT NULL REFERENCES accounting_account(id) ON DELETE CASCADE,
    budget_year INTEGER NOT NULL,
    budget_month INTEGER CHECK (budget_month BETWEEN 1 AND 12),
    target_amount NUMERIC(14, 2) NOT NULL,
    notes TEXT
);

CREATE UNIQUE INDEX idx_accounting_budget_unique ON accounting_budget(account_id, budget_year, COALESCE(budget_month, 0));

CREATE TABLE accounting_attachment (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    transaction_id UUID NOT NULL REFERENCES accounting_transaction(id) ON DELETE CASCADE,
    original_filename TEXT NOT NULL,
    stored_filename TEXT NOT NULL UNIQUE,
    content_type TEXT NOT NULL,
    file_size BIGINT NOT NULL,
    uploaded_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_accounting_attachment_tx ON accounting_attachment(transaction_id);

-- Tax & Payroll Enums, Year-Parameterized Rules, Working Contracts, Salary Periods, Special Payments & Working Sessions
CREATE TYPE employment_type AS ENUM ('REGULAR', 'WERKSTUDENT', 'MINIJOB', 'MIDIJOB');
CREATE TYPE pay_type AS ENUM ('HOURLY', 'MONTHLY_FIXED');
CREATE TYPE special_payment_type AS ENUM ('WEIHNACHTSGELD', 'URLAUBSGELD', 'BONUS', 'OVERTIME_PAYOUT', 'OTHER');
CREATE TYPE health_insurance_type AS ENUM ('GKV', 'PKV', 'NONE');
CREATE TYPE care_insurance_type AS ENUM ('GPV', 'PPV', 'NONE');
CREATE TYPE pension_insurance_type AS ENUM ('GRV', 'MINIJOB_OPT_OUT', 'NONE');

CREATE TABLE tax_year_parameters (
    tax_year INTEGER PRIMARY KEY,
    grundfreibetrag NUMERIC(12, 2) NOT NULL,
    zone2_limit NUMERIC(12, 2) NOT NULL,
    zone3_limit NUMERIC(12, 2) NOT NULL,
    zone4_limit NUMERIC(12, 2) NOT NULL,
    werbungskostenpauschale NUMERIC(10, 2) NOT NULL DEFAULT 1230.00,
    sonderausgabenpauschale NUMERIC(10, 2) NOT NULL DEFAULT 36.00,
    soli_rate_pct NUMERIC(5, 2) NOT NULL DEFAULT 5.50,
    soli_freigrenze_single NUMERIC(12, 2) NOT NULL,
    kist_rate_low_pct NUMERIC(5, 2) NOT NULL DEFAULT 8.00,
    kist_rate_high_pct NUMERIC(5, 2) NOT NULL DEFAULT 9.00,
    minijob_limit_monthly NUMERIC(10, 2) NOT NULL,
    midijob_limit_monthly NUMERIC(10, 2) NOT NULL DEFAULT 2000.00,
    midijob_factor_f NUMERIC(6, 4) NOT NULL DEFAULT 0.6619,
    bbg_kv_pv_monthly NUMERIC(10, 2) NOT NULL,
    bbg_rv_av_monthly NUMERIC(10, 2) NOT NULL,
    rv_total_rate_pct NUMERIC(5, 2) NOT NULL DEFAULT 18.60,
    rv_minijob_employee_rate_pct NUMERIC(5, 2) NOT NULL DEFAULT 3.60,
    av_total_rate_pct NUMERIC(5, 2) NOT NULL DEFAULT 2.60,
    gkv_base_rate_pct NUMERIC(5, 2) NOT NULL DEFAULT 14.60,
    gpv_base_rate_pct NUMERIC(5, 2) NOT NULL DEFAULT 3.60,
    gpv_childless_surcharge_pct NUMERIC(5, 2) NOT NULL DEFAULT 0.60,
    gpv_child_discount_pct NUMERIC(5, 2) NOT NULL DEFAULT 0.25
);

INSERT INTO tax_year_parameters (
    tax_year, grundfreibetrag, zone2_limit, zone3_limit, zone4_limit,
    werbungskostenpauschale, sonderausgabenpauschale, soli_rate_pct, soli_freigrenze_single,
    kist_rate_low_pct, kist_rate_high_pct, minijob_limit_monthly, midijob_limit_monthly, midijob_factor_f,
    bbg_kv_pv_monthly, bbg_rv_av_monthly, rv_total_rate_pct, rv_minijob_employee_rate_pct,
    av_total_rate_pct, gkv_base_rate_pct, gpv_base_rate_pct, gpv_childless_surcharge_pct, gpv_child_discount_pct
) VALUES
    (2025, 12096.00, 17443.00, 68480.00, 277825.00, 1230.00, 36.00, 5.50, 19950.00, 8.00, 9.00, 556.00, 2000.00, 0.6619, 5512.50, 8050.00, 18.60, 3.60, 2.60, 14.60, 3.60, 0.60, 0.25),
    (2026, 12348.00, 17799.00, 69878.00, 277825.00, 1230.00, 36.00, 5.50, 20350.00, 8.00, 9.00, 603.00, 2000.00, 0.6619, 5812.50, 8450.00, 18.60, 3.60, 2.60, 14.60, 3.60, 0.60, 0.25),
    (2027, 12600.00, 18150.00, 71200.00, 277825.00, 1230.00, 36.00, 5.50, 20750.00, 8.00, 9.00, 603.00, 2000.00, 0.6619, 6000.00, 8750.00, 18.60, 3.60, 2.60, 14.60, 3.60, 0.60, 0.25)
ON CONFLICT (tax_year) DO NOTHING;

CREATE TABLE insurance_period (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    provider_name TEXT NOT NULL,
    health_insurance_type health_insurance_type NOT NULL DEFAULT 'GKV',
    gkv_zusatzbeitrag_pct NUMERIC(5, 2) DEFAULT 2.50,
    pkv_monthly_employee NUMERIC(10, 2),
    care_insurance_type care_insurance_type NOT NULL DEFAULT 'GPV',
    ppv_monthly_employee NUMERIC(10, 2),
    self_paid_student_kv_pv_monthly NUMERIC(10, 2),
    valid_from DATE NOT NULL,
    valid_to DATE,
    notes TEXT
);

CREATE UNIQUE INDEX uq_insurance_period_active ON insurance_period ((1)) WHERE valid_to IS NULL;
CREATE INDEX idx_insurance_period_valid_from ON insurance_period (valid_from DESC);

CREATE TABLE working_contract (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    employer_id BIGINT NOT NULL REFERENCES employer(id) ON DELETE RESTRICT,
    title TEXT NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    employment_type employment_type NOT NULL DEFAULT 'REGULAR',
    tax_class SMALLINT NOT NULL DEFAULT 1 CHECK (tax_class BETWEEN 1 AND 6),
    minijob_pauschalsteuer BOOLEAN NOT NULL DEFAULT FALSE,
    church_tax BOOLEAN NOT NULL DEFAULT FALSE,
    federal_state TEXT NOT NULL DEFAULT 'BY',
    children_count SMALLINT NOT NULL DEFAULT 0 CHECK (children_count >= 0),
    childless_over_23 BOOLEAN NOT NULL DEFAULT FALSE,
    pension_insurance_type pension_insurance_type NOT NULL DEFAULT 'GRV',
    weekly_hours NUMERIC(5, 2),
    notes TEXT
);

CREATE TABLE salary_period (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    working_contract_id UUID NOT NULL REFERENCES working_contract(id) ON DELETE CASCADE,
    pay_type pay_type NOT NULL DEFAULT 'HOURLY',
    hourly_rate NUMERIC(10, 2),
    monthly_gross NUMERIC(12, 2),
    valid_from DATE NOT NULL,
    valid_to DATE,
    notes TEXT
);

CREATE UNIQUE INDEX uq_salary_period_active_per_contract ON salary_period (working_contract_id) WHERE valid_to IS NULL;
CREATE INDEX idx_salary_period_contract_valid ON salary_period (working_contract_id, valid_from DESC);

CREATE TABLE special_payment (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    working_contract_id UUID NOT NULL REFERENCES working_contract(id) ON DELETE CASCADE,
    payment_type special_payment_type NOT NULL,
    payment_date DATE NOT NULL,
    gross_amount NUMERIC(12, 2) NOT NULL CHECK (gross_amount >= 0),
    overtime_hours NUMERIC(6, 2),
    einmalbezug BOOLEAN NOT NULL DEFAULT TRUE,
    description TEXT
);

CREATE INDEX idx_special_payment_contract_date ON special_payment (working_contract_id, payment_date DESC);

CREATE TABLE working_session (
    id UUID PRIMARY KEY REFERENCES session(id) ON DELETE CASCADE,
    working_contract_id UUID NOT NULL REFERENCES working_contract(id) ON DELETE RESTRICT,
    salary_period_id UUID NOT NULL REFERENCES salary_period(id) ON DELETE RESTRICT,
    project TEXT,
    task_category TEXT
);

CREATE INDEX idx_working_session_contract ON working_session (working_contract_id);
CREATE INDEX idx_working_session_salary_period ON working_session (salary_period_id);

-- Annual Tax Items, Typed PDF Receipts & Annual Tax Declarations (ADR 045)
CREATE TYPE tax_item_direction AS ENUM ('INCOME', 'EXPENSE');
CREATE TYPE tax_filing_status AS ENUM ('SINGLE', 'MARRIED_JOINT');
CREATE TYPE tax_document_type AS ENUM ('INVOICE', 'PAYSLIP_MONTHLY', 'LOHNSTEUERBESCHEINIGUNG', 'DONATION_RECEIPT', 'INSURANCE_CERTIFICATE', 'BANK_TAX_CERTIFICATE', 'RENTAL_STATEMENT', 'OTHER');
CREATE TYPE document_category AS ENUM ('WARRANTY', 'INSURANCE', 'UNIVERSITY_CERTIFICATE', 'VEHICLE_PAPER', 'MEDICAL_LAB', 'ID_PASSPORT', 'CONTRACT_DOC', 'RECEIPT_INVOICE', 'TAX_RECORD', 'OTHER');
CREATE TYPE lab_result_category AS ENUM ('BLOOD_PANEL', 'VITAMINS_MINERALS', 'HORMONES_THYROID', 'METABOLIC_LIPIDS', 'LIVER_KIDNEY', 'INFLAMMATION', 'DRUG_LEVEL', 'URINE_OTHER');
CREATE TYPE lab_result_flag AS ENUM ('LOW', 'NORMAL', 'HIGH', 'CRITICAL_LOW', 'CRITICAL_HIGH', 'SUBTHERAPEUTIC', 'THERAPEUTIC', 'SUPRATHERAPEUTIC', 'UNKNOWN');
CREATE TYPE drug_level_timing AS ENUM ('NOT_APPLICABLE', 'TROUGH', 'PEAK', 'RANDOM', 'STEADY_STATE');
CREATE TYPE medication_category AS ENUM ('PRESCRIPTION', 'OTC', 'SUPPLEMENT');
CREATE TYPE receipt_draft_status AS ENUM ('QUEUED', 'RUNNING', 'NEEDS_REVIEW', 'BOOKED', 'DISCARDED', 'FAILED');

CREATE TABLE tax_item (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    tax_year INTEGER NOT NULL,
    direction tax_item_direction NOT NULL,
    accounting_split_id UUID UNIQUE REFERENCES accounting_split(id) ON DELETE SET NULL,
    entry_date DATE NOT NULL,
    amount NUMERIC(14, 2) NOT NULL CHECK (amount >= 0),
    deductible_pct NUMERIC(5, 2) NOT NULL DEFAULT 100.00 CHECK (deductible_pct >= 0 AND deductible_pct <= 100),
    anlage_code TEXT NOT NULL DEFAULT 'UNASSIGNED',
    category_code TEXT NOT NULL DEFAULT 'UNCATEGORIZED',
    subcategory_code TEXT NOT NULL DEFAULT 'OTHER',
    description TEXT NOT NULL,
    notes TEXT
);

CREATE INDEX idx_tax_item_year_dir ON tax_item (tax_year DESC, direction, entry_date DESC);

CREATE TABLE tax_document (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    tax_item_id UUID NOT NULL UNIQUE REFERENCES tax_item(id) ON DELETE CASCADE,
    document_type tax_document_type NOT NULL DEFAULT 'INVOICE',
    accounting_attachment_id UUID REFERENCES accounting_attachment(id) ON DELETE SET NULL,
    original_filename TEXT,
    stored_filename TEXT UNIQUE,
    content_type TEXT,
    file_size BIGINT,
    uploaded_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE tax_declaration (
    tax_year INTEGER PRIMARY KEY,
    filing_status tax_filing_status NOT NULL DEFAULT 'SINGLE',
    federal_state TEXT NOT NULL DEFAULT 'BY',
    church_tax BOOLEAN NOT NULL DEFAULT FALSE,
    children_count SMALLINT NOT NULL DEFAULT 0 CHECK (children_count >= 0),
    kindergeld_received NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    lohnsteuer_withheld NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    soli_withheld NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    kist_withheld NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    kap_tax_withheld NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    commuting_days INTEGER NOT NULL DEFAULT 0 CHECK (commuting_days >= 0),
    commuting_km_one_way INTEGER NOT NULL DEFAULT 0 CHECK (commuting_km_one_way >= 0),
    homeoffice_days INTEGER NOT NULL DEFAULT 0 CHECK (homeoffice_days >= 0),
    pension_taxable_pct NUMERIC(5, 2) NOT NULL DEFAULT 84.00,
    private_pension_ertragsanteil_pct NUMERIC(5, 2) NOT NULL DEFAULT 18.00,
    riester_zulage_received NUMERIC(10, 2) NOT NULL DEFAULT 0.00,
    unterhalt_recipient_own_income NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    notes TEXT
);

-- Nextcloud CalDAV Integration (Native UUIDv7, ADR 049)
CREATE TABLE caldav_calendar (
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

CREATE TABLE caldav_event (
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

CREATE INDEX idx_caldav_event_start ON caldav_event(start_time);
CREATE INDEX idx_caldav_event_cal_start ON caldav_event(calendar_id, start_time);

CREATE TABLE caldav_task (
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

CREATE INDEX idx_caldav_task_status_due ON caldav_task(status, due_date);
CREATE INDEX idx_caldav_task_cal ON caldav_task(calendar_id);

-- Learning Plans (Lernpläne) (ADR 052)
CREATE TABLE learning_plan (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    title TEXT NOT NULL,
    course_id BIGINT REFERENCES course(id) ON DELETE SET NULL,
    description TEXT,
    target_date DATE,
    status status_type NOT NULL DEFAULT 'IN_PROGRESS',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_updated TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_learning_plan_course ON learning_plan(course_id);
CREATE INDEX idx_learning_plan_status ON learning_plan(status);

CREATE TABLE learning_plan_topic (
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

CREATE INDEX idx_learning_plan_topic_plan ON learning_plan_topic(learning_plan_id, sort_order);
CREATE INDEX idx_learning_plan_topic_note ON learning_plan_topic(lecture_note_id);

-- Polymorphic Background Job Hierarchy (ADR 053 & ADR 055, mirroring Session InheritanceType.JOINED)
CREATE TABLE job (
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

CREATE INDEX idx_job_status_created ON job(status, created_at);
CREATE INDEX idx_job_queue_status_created ON job(queue_name, status, created_at);
CREATE INDEX idx_job_type_created ON job(job_type, created_at DESC);

CREATE TABLE learning_plan_generation_job (
    id UUID PRIMARY KEY REFERENCES job(id) ON DELETE CASCADE,
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
    lecture_number INTEGER,
    lecture_note_id UUID REFERENCES lecture_note(id) ON DELETE SET NULL,
    existing_plan_id UUID REFERENCES learning_plan(id) ON DELETE SET NULL,
    custom_title TEXT,
    custom_target_date DATE,
    use_ai BOOLEAN NOT NULL DEFAULT TRUE,
    result_plan_id UUID REFERENCES learning_plan(id) ON DELETE SET NULL,
    generation_mode VARCHAR(30),
    source_notes_count INTEGER,
    generated_topic_count INTEGER
);

CREATE INDEX idx_lp_gen_job_course ON learning_plan_generation_job(course_id);

-- Personal Document Vault & Expiry Tracker (Part 4 P3, ADR 007 & ADR 056)
CREATE TABLE vault_document (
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

CREATE INDEX idx_vault_document_category ON vault_document(category);
CREATE INDEX idx_vault_document_expiry ON vault_document(expiry_date) WHERE expiry_date IS NOT NULL;
CREATE INDEX idx_vault_document_sha256 ON vault_document(sha256_hash);

-- Health Hub: Medications, Dosage History, Lab Reports & Drug Levels (TDM), Biometrics & Vaccinations (Part 4 P5, ADR 056)
CREATE TABLE medication (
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

CREATE TABLE medication_dose_change (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    medication_id UUID NOT NULL REFERENCES medication(id) ON DELETE CASCADE,
    effective_date DATE NOT NULL,
    previous_dosage TEXT,
    new_dosage TEXT NOT NULL,
    reason TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_med_dose_change_med ON medication_dose_change(medication_id, effective_date DESC);

CREATE TABLE lab_report (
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

CREATE INDEX idx_lab_report_date ON lab_report(report_date DESC);

CREATE TABLE lab_result (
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

CREATE INDEX idx_lab_result_report ON lab_result(lab_report_id);
CREATE INDEX idx_lab_result_analyte_date ON lab_result(analyte_key, sample_date DESC);
CREATE INDEX idx_lab_result_category ON lab_result(category);

CREATE TABLE health_biometric (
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

CREATE INDEX idx_health_biometric_measured_at ON health_biometric(measured_at DESC);

CREATE TABLE vaccination (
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

CREATE INDEX idx_vaccination_booster ON vaccination(next_booster_date) WHERE next_booster_date IS NOT NULL;

-- Receipt / Invoice Vision-OCR Drafts -> Accounting Pipeline (Part 4 P8, ADR 056)
CREATE TABLE receipt_ocr_draft (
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

CREATE INDEX idx_receipt_ocr_draft_status ON receipt_ocr_draft(status, created_at DESC);

-- Joined OCR Job Subclasses (ADR 055 & ADR 056)
CREATE TABLE vault_tagging_job (
    id UUID PRIMARY KEY REFERENCES job(id) ON DELETE CASCADE,
    vault_document_id UUID NOT NULL REFERENCES vault_document(id) ON DELETE CASCADE,
    use_ai BOOLEAN NOT NULL DEFAULT TRUE,
    extraction_mode VARCHAR(30)
);

CREATE TABLE lab_report_ocr_job (
    id UUID PRIMARY KEY REFERENCES job(id) ON DELETE CASCADE,
    vault_document_id UUID NOT NULL REFERENCES vault_document(id) ON DELETE CASCADE,
    lab_report_id UUID NOT NULL REFERENCES lab_report(id) ON DELETE CASCADE,
    use_ai BOOLEAN NOT NULL DEFAULT TRUE,
    extraction_mode VARCHAR(30),
    extracted_result_count INTEGER
);

CREATE TABLE receipt_ocr_job (
    id UUID PRIMARY KEY REFERENCES job(id) ON DELETE CASCADE,
    vault_document_id UUID NOT NULL REFERENCES vault_document(id) ON DELETE CASCADE,
    receipt_draft_id UUID NOT NULL REFERENCES receipt_ocr_draft(id) ON DELETE CASCADE,
    use_ai BOOLEAN NOT NULL DEFAULT TRUE,
    extraction_mode VARCHAR(30),
    extracted_line_item_count INTEGER
);
