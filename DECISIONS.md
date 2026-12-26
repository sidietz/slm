# Architectural Decision Records (ADR)

This document records the architectural and design decisions made for **Simon's Life Manager (SLM)**, capturing context, rationale, trade-offs, and implementation details.

---

## Table of Contents

- [ADR 001: Session Hierarchy, Duration Calculation & Identifier Strategy](#adr-001-session-hierarchy-duration-calculation--identifier-strategy)
- [ADR 002: Rejection of Java Records for JPA Model Entities](#adr-002-rejection-of-java-records-for-jpa-model-entities)
- [ADR 003: Application Version Synchronization via Spring Boot BuildInfo](#adr-003-application-version-synchronization-via-spring-boot-buildinfo)
- [ADR 004: Domain Separation of Employer (Income/Work) and Contractor (Expenses/Contracts)](#adr-004-domain-separation-of-employer-incomework-and-contractor-expensescontracts)
- [ADR 005: PostGIS Spatial Geometry & Automated Route Air Distance Calculation](#adr-005-postgis-spatial-geometry--automated-route-air-distance-calculation)
- [ADR 006: Integration of Healthcare Providers (Doctor) into Spatial Point Architecture](#adr-006-integration-of-healthcare-providers-doctor-into-spatial-point-architecture)
- [ADR 007: Defensive Path Traversal Architecture (CWE-22) & Native Media Preservation for Selfies](#adr-007-defensive-path-traversal-architecture-cwe-22--native-media-preservation-for-selfies)
- [ADR 008: Shared Singleton PostGIS Testcontainers Pattern for Integration Testing](#adr-008-shared-singleton-postgis-testcontainers-pattern-for-integration-testing)
- [ADR 009: Container Cleanup Strategy: Ryuk Watchdog vs. JVM Shutdown Hooks](#adr-009-container-cleanup-strategy-ryuk-watchdog-vs-jvm-shutdown-hooks)
- [ADR 010: Modernization to Jackson 3 BOM Platform (`tools.jackson`)](#adr-010-modernization-to-jackson-3-bom-platform-toolsjackson)
- [ADR 011: Sleep Tracking Unification into Session Architecture & Four Pillars Life Balance Model](#adr-011-sleep-tracking-unification-into-session-architecture--four-pillars-life-balance-model)
- [ADR 012: Decoupling Biological Rest from Net Focused Time & Context-Adaptive KPIs](#adr-012-decoupling-biological-rest-from-net-focused-time--context-adaptive-kpis)
- [ADR 013: Migration to JUnit 6 Testing Platform](#adr-013-migration-to-junit-6-testing-platform)
- [ADR 014: Containerized Production Deployment with PostGIS 18-3.6 & Healthcheck Orchestration](#adr-014-containerized-production-deployment-with-postgis-18-36--healthcheck-orchestration)
- [ADR 015: Unified Life Events, Anniversaries & Memorials Architecture](#adr-015-unified-life-events-anniversaries--memorials-architecture)
- [ADR 016: Spring AI Model Context Protocol (MCP) Server Integration](#adr-016-spring-ai-model-context-protocol-mcp-server-integration)
- [ADR 017: University Lectures, Academic Tracking & Native UUIDv7 Markdown Lecture Notes](#adr-017-university-lectures-academic-tracking--native-uuidv7-markdown-lecture-notes)
- [ADR 018: Migration of Polymorphic Session Hierarchy to Native PostgreSQL 18 UUIDv7](#adr-018-migration-of-polymorphic-session-hierarchy-to-native-postgresql-18-uuidv7)
- [ADR 019: Cross-Table Generated Column Consistency in Sleep Tracking](#adr-019-cross-table-generated-column-consistency-in-sleep-tracking)
- [ADR 020: Full Integration Test Coverage Across WebMVC Controllers](#adr-020-full-integration-test-coverage-across-webmvc-controllers)
- [ADR 021: Universal Active Sessions (Start & Stop Later) across Polymorphic Hierarchy](#adr-021-universal-active-sessions-start--stop-later-across-polymorphic-hierarchy)
- [ADR 022: Vehicle Refuelings, Station Polymorphism, and Spritmonitor CSV Import](#adr-022-vehicle-refuelings-station-polymorphism-and-spritmonitor-csv-import)
- [ADR 023: Contract Lifecycle Semantics, Auto-Extension Modeling, and Non-Negative Days Remaining](#adr-023-contract-lifecycle-semantics-auto-extension-modeling-and-non-negative-days-remaining)
- [ADR 024: Universal Modal-First Input Architecture and In-Place Entity Editing](#adr-024-universal-modal-first-input-architecture-and-in-place-entity-editing)
- [ADR 025: Two-Phase Deprecation of Legacy SleepTime UI in Preparation for Schema Removal](#adr-025-two-phase-deprecation-of-legacy-sleeptime-ui-in-preparation-for-schema-removal)
- [ADR 026: Consistent Session Start Time Initialization & Auto-Populated Stop End Time](#adr-026-consistent-session-start-time-initialization--auto-populated-stop-end-time)
- [ADR 027: Academic Activity Classification, STEM Lab Support & Clean Domain Separation](#adr-027-academic-activity-classification-stem-lab-support--clean-domain-separation)
- [ADR 028: Car-Related Expense Tracking, Spritmonitor Taxonomy, and Lifecycle TCO & Multi-Vehicle Comparison Analytics (€/100km)](#adr-028-car-related-expense-tracking-spritmonitor-taxonomy-and-lifecycle-tco--multi-vehicle-comparison-analytics-100km)
- [ADR 029: Universal PostgreSQL TIMESTAMPTZ Migration & Daylight Saving Time (Europe/Berlin) Integrity](#adr-029-universal-postgresql-timestamptz-migration--daylight-saving-time-europeberlin-integrity)
- [ADR 030: Complete Migration to OffsetDateTime and Dynamic ZoneId Resolution for TIMESTAMPTZ Integration](#adr-030-complete-migration-to-offsetdatetime-and-dynamic-zoneid-resolution-for-timestamptz-integration)

---

## ADR 001: Session Hierarchy, Duration Calculation & Identifier Strategy

### Status
Accepted

### Context
In the early SLM codebase, multiple time-tracking activities existed independently (`LearningSession`, `GamingSession`, `ReadingSession`, `SportSession`, `MeditationSession`). Each duplicated core fields (`start`, `end`, `duration`, `comment`), redundant repository interfaces, copy-pasted controller endpoints, and disjoint templates.

We generalized all time-tracking activities into an extensible polymorphic hierarchy supporting work, study, leisure, sport, wellness, and sleep.

Three major architectural decisions were established:
1. **Inheritance Mapping Strategy** in JPA (`InheritanceType.JOINED` vs `@MappedSuperclass` vs `SINGLE_TABLE`).
2. **Duration Calculation Strategy** (Database-computed generated column vs Application-computed domain logic).
3. **Primary Key Identifier Strategy** (UUIDv7 vs UUIDv4 vs BIGSERIAL).

---

### Decision 1: Inheritance Strategy — Option A (`InheritanceType.JOINED`)

We adopt **`InheritanceType.JOINED`** with a base entity `Session` and dedicated subclass tables.

```mermaid
classDiagram
    class Session {
        <<abstract>>
        +String id
        +LocalDateTime start
        +LocalDateTime end
        +Duration breakDuration
        +Duration duration
        +Duration netDuration
        +String status
        +Integer focusRating
        +String comment
        +String outcomeSummary
    }
    class LearningSession {
        +LearningItem learningItem
        +Integer unitsCompleted
    }
    class GamingSession {
        +Game game
        +Device device
        +String gameMode
    }
    class CodingSession {
        +String project
        +String repository
        +String branch
        +String ticket
        +String language
    }
    class WorkingSession {
        +Employer employer
        +String project
        +Boolean billable
        +BigDecimal hourlyRate
        +String taskCategory
    }
    class ReadingSession {
        +Book book
        +Integer startPageCount
        +Integer endPageCount
        +Float readingSpeed
    }
    class MeditationSession {
    }
    class SportSession {
        +SportType type
    }
    class SleepSession {
        +Boolean isNap
        +Duration deepSleepDuration
        +Duration remSleepDuration
        +Integer awakeCount
    }

    Session <|-- LearningSession
    Session <|-- GamingSession
    Session <|-- CodingSession
    Session <|-- WorkingSession
    Session <|-- ReadingSession
    Session <|-- MeditationSession
    Session <|-- SportSession
    Session <|-- SleepSession
```

#### Rationale & Evaluation
- **Unified Base Table:** All sessions inherit from `Session`, sharing `id`, timestamps, `breakDuration`, `duration`, `netDuration`, status, and focus ratings.
- **Polymorphic Queries:** Allows holistic queries across all life activities (e.g. `SELECT s FROM Session s WHERE s.start BETWEEN :from AND :to`). This makes aggregated dashboards, daily time distributions, and unified timelines straightforward.
- **Normalized Relational Schema:** Each session type maintains its own foreign keys and attributes in separate tables (`reading_session`, `learning_session`, `coding_session`, `sleep_session`, etc.) without polluting the base table with dozens of nullable columns.

---

### Decision 2: Duration Calculation Strategy — Database Generated Columns

We adopt **Database-computed generated columns** for storing and calculating duration.

#### Database Definition (PostgreSQL)
```sql
break_duration INTERVAL NOT NULL DEFAULT '0 seconds',
duration INTERVAL GENERATED ALWAYS AS (endtime - starttime) STORED,
net_duration INTERVAL GENERATED ALWAYS AS (endtime - starttime - break_duration) STORED
```

#### Entity Mapping (JPA / Hibernate)
```java
@Type(PostgreSQLIntervalType.class)
@Column(name = "break_duration", columnDefinition = "interval")
private Duration breakDuration = Duration.ZERO;

@Type(PostgreSQLIntervalType.class)
@Column(name = "duration", columnDefinition = "interval", insertable = false, updatable = false)
@org.hibernate.annotations.Generated(event = {
    org.hibernate.generator.EventType.INSERT, 
    org.hibernate.generator.EventType.UPDATE
})
private Duration duration;

@Type(PostgreSQLIntervalType.class)
@Column(name = "net_duration", columnDefinition = "interval", insertable = false, updatable = false)
@org.hibernate.annotations.Generated(event = {
    org.hibernate.generator.EventType.INSERT, 
    org.hibernate.generator.EventType.UPDATE
})
private Duration netDuration;
```

#### Trade-offs: Database-Only vs. Application-Side

| Strategy | Pros | Cons |
| :--- | :--- | :--- |
| **Strategy 1: Database Generated Columns**<br>*(PostgreSQL `GENERATED ALWAYS AS`)* | • **Single source of truth at storage level:** Guarantees interval consistency regardless of entry point (direct SQL, migrations, batch imports).<br>• **Zero application CPU overhead:** Interval arithmetic is handled by the database engine.<br>• **Consistent with existing schema:** Matches existing tables in SLM (`appointment`, `car_trip`). | • **Hibernate post-insert state:** Without `@Generated(event = ...)`, Hibernate does not automatically populate the column into memory on `INSERT`.<br>• **Dialect specificity:** Requires PostgreSQL `INTERVAL` and generated column support. |
| **Strategy 2: Application-Side Calculation**<br>*(JPA Lifecycle Hooks)* | • Immediate in-memory consistency without re-fetching. | • Integrity risk on direct SQL or external updates unless paired with DB check constraints. |

**Mitigation:** We annotate generated fields with Hibernate's `@Generated(event = {EventType.INSERT, EventType.UPDATE})` and `@Column(insertable = false, updatable = false)` so Hibernate refreshes the column value upon flush/commit.

---

### Decision 3: Type Standards in PostgreSQL Schema

- All variable-length textual fields use PostgreSQL **`TEXT`** rather than arbitrary `VARCHAR(n)`.
- Primary keys for the session hierarchy use PostgreSQL **`TEXT`** (storing UUIDs as canonical 36-character strings), preventing sequence collisions across joined tables and enabling client-side / offline ID generation.

---

### Decision 4: Primary Key Identifier Strategy — Adopting UUIDv7 (RFC 9562)

In `InheritanceType.JOINED`, the root `session` table defines `id TEXT PRIMARY KEY`, and every child table defines:
```sql
id TEXT PRIMARY KEY REFERENCES session(id) ON DELETE CASCADE
```

We adopt **UUIDv7** (RFC 9562) over UUIDv4 and BIGSERIAL:

| Characteristic | BIGSERIAL (Integer) | UUIDv4 (Random) | UUIDv7 (Time-Ordered, RFC 9562) |
| :--- | :--- | :--- | :--- |
| **B-Tree Index Locality** | Optimal (strictly sequential append) | Poor (random writes cause page splits & cache misses) | **Optimal (monotonically increasing time prefix appends sequentially)** |
| **Collision Resistance** | Single sequence | Globally unique | **Globally unique (48-bit timestamp + 74 bits of entropy)** |
| **Distributed / Offline Generation** | No (requires DB roundtrip) | Yes | **Yes (generated client-side without DB roundtrip)** |
| **Sorting** | Numeric | Unordered | **Naturally chronological (`ORDER BY id` == `ORDER BY created_at`)** |

In Java:
```java
@Id
@Column(name = "id", columnDefinition = "TEXT")
private String id;

@PrePersist
public void prePersist() {
    if (this.id == null) {
        this.id = UUID.ofEpochMillis(System.currentTimeMillis()).toString();
    }
}
```

---

## ADR 002: Rejection of Java Records for JPA Model Entities

### Status
Accepted

### Context
Java records provide concise immutable data carriers. An architectural evaluation was conducted to determine if JPA entity classes in `de.oberamsystems.slm.model` should be refactored into Java records.

### Decision
Model entities in `de.oberamsystems.slm.model` must **not** be converted to Java `record`s.

### Rationale
1. **Jakarta Persistence Specification Constraints:** JPA and Hibernate require entity classes to have a non-private no-arg constructor and to be non-final to allow runtime proxy generation (ByteBuddy) for lazy loading, dirty checking, and relationship hydration. Java records are implicitly `final` and cannot declare parameterless constructors; annotating a record with `@Entity` throws `AnnotationException: An entity cannot be a record`.
2. **Polymorphic Class Hierarchies:** Java records implicitly extend `java.lang.Record` and cannot extend classes. The `Session` hierarchy (`CodingSession`, `GamingSession`, `SportSession`, `ReadingSession`, `MeditationSession`, `SleepSession`) relies fundamentally on `@Inheritance(strategy = InheritanceType.JOINED)`.
3. **Web Form Binding:** Spring MVC and Thymeleaf require mutable JavaBean property conventions (`get*` / `set*`) for `@ModelAttribute` binding with `WebDataBinder`.

Java records remain reserved for read-only DTOs, query projections, or immutable `@Embeddable` value objects.

---

## ADR 003: Application Version Synchronization via Spring Boot BuildInfo

### Status
Accepted

### Context
Previously, version strings were duplicated across `build.gradle`, `application.properties`, and hardcoded controller logic, leading to version drift and manual maintenance overhead.

### Decision
Make `build.gradle` the single source of truth for the application version using Spring Boot's `buildInfo()` task and `BuildProperties`.

### Implementation
1. **Gradle Build Info Configuration (`build.gradle`):**
   ```groovy
   springBoot {
       buildInfo()
   }
   ```
   Gradle automatically generates `META-INF/build-info.properties` during `bootBuildInfo`, capturing `build.version`, `build.name`, `build.group`, and `build.time`.
2. **Spring Context Auto-Configuration:**
   Spring Boot automatically registers a `BuildProperties` bean when `build-info.properties` is present.
3. **Controller Access:**
   Injected into controllers (e.g. [`ImprintController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/ImprintController.java)) via `@Autowired(required = false) BuildProperties buildProperties`.
4. **Configuration Cleanup:**
   Removed hardcoded `version=...` from `application.properties`.

---

## ADR 004: Domain Separation of Employer (Income/Work) and Contractor (Expenses/Contracts)

### Status
Accepted

### Context
Previously, `WorkingSession` referenced `Contractor` as `client` via `contractor_id`. However, in the SLM domain:
- `Contractor` models third-party service providers, utilities, telecommunications, and insurers (e.g. *Vodafone*, *Telekom*, *Allianz*, *Netflix*) associated with outgoing recurring expenses and `Contract` entries.
- `WorkingSession` models billable and salaried professional work performed for employers and consulting clients.

### Decision
1. Introduce a dedicated `Employer` (`employer`) entity and table (`employer_id` in `working_session`).
2. Add a dedicated `EmployerController` and view (`/employers`) accessible via the Spend Management dashboard alongside *Vendors* and *Contractors*.
3. Versionize database migrations using date-stamped scripts (`migration_YYYY-MM-DD.sql`).

---

## ADR 005: PostGIS Spatial Geometry & Automated Route Air Distance Calculation

### Status
Accepted (v0.0.2b)

### Context
The `point` table previously stored coordinates as raw `TEXT` strings (often in Degrees-Minutes-Seconds DMS format, e.g. `49°17'04.49"N`, `10°40'53.20"E`). On the `route` table, `air_distance` was manually entered by the user upon route creation. This resulted in manual guesswork, entry errors, and inability to perform spatial queries.

### Decision
1. Enable native **PostGIS 3.6** spatial extensions in PostgreSQL (`CREATE EXTENSION IF NOT EXISTS postgis;`).
2. Store coordinates as standard IEEE double-precision floats (`latitude`, `longitude`) in WGS 84 (`SRID 4326`).
3. Add a computed, stored PostGIS geography column and spatial index:
   ```sql
   geom geography(Point, 4326) GENERATED ALWAYS AS (
       ST_SetSRID(ST_MakePoint(longitude, latitude), 4326)::geography
   ) STORED
   CREATE INDEX IF NOT EXISTS idx_point_geom ON point USING GIST (geom);
   ```
4. Implement database triggers (`trg_route_air_distance`, `trg_point_update_route_air_distance`) using PostGIS geodesic distance calculation:
   ```sql
   ST_Distance(start_geom, end_geom) / 1000.0
   ```
   Air distance is automatically computed in kilometers on insert or update of routes and points, completely eliminating manual entry.

---

## ADR 006: Integration of Healthcare Providers (Doctor) into Spatial Point Architecture

### Status
Accepted (v0.0.2b)

### Context
`Doctor` previously stored arbitrary text addresses and a manual `air_distance REAL` field that had to be manually entered in `doctors.html`. Analysis revealed that these distances represented the geodesic distance from the user's primary residence (`Haus Mama`) to the doctor's practice.

### Decision
1. Unify healthcare provider locations with the spatial `point` architecture by adding `point_id BIGINT REFERENCES point(id)` (practice clinic) and optional `base_point_id BIGINT REFERENCES point(id)` (defaulting to the user's home point with `is_home = TRUE`).
2. Automate doctor air distance calculation using database triggers:
   ```sql
   ST_Distance(origin_geom, practice_geom) / 1000.0
   ```
3. Remove manual distance inputs from the UI while retaining auto-calculated mileage for medical appointment travel duration records.

---

## ADR 007: Defensive Path Traversal Architecture (CWE-22) & Native Media Preservation for Selfies

### Status
Accepted (v0.0.2d)

### Context
The daily selfie upload endpoint (`SelfieController`) allowed users to upload image files. Vulnerability assessment identified risks of directory traversal (CWE-22) via manipulated multipart filenames (e.g., `../../../../etc/passwd`). Furthermore, the form only allowed `.jpg` files, rejecting modern mobile formats like `.heic`.

### Decision
1. Extract file storage and validation into a dedicated, thoroughly tested `SelfieStorageService`.
2. Enforce strict canonical path boundary checks:
   ```java
   Path destination = this.baseDir.resolve(safeFilename).normalize().toAbsolutePath();
   if (!destination.startsWith(this.baseDir)) {
       throw new SecurityException("Directory traversal attempt detected");
   }
   ```
3. Support both `.jpg` (and `.jpeg`) and `.heic` natively without transcoding: raw bytes are preserved exactly on disk.
4. Automatically clean up stale files with different extensions (e.g. replacing `2026-10-18.jpg` when re-uploading `2026-10-18.heic`).

---

## ADR 008: Shared Singleton PostGIS Testcontainers Pattern for Integration Testing

### Status
Accepted (v0.0.2e)

### Context
Unit tests mocked repositories or ran against in-memory schemas, which failed to validate PostgreSQL-specific dialect features, PostGIS spatial triggers, JPA joined inheritance polymorphism, and generated stored columns. Running separate containers per test class caused excessive Docker overhead and slow build times.

### Decision
1. Standardize on Spring Boot Testcontainers with `@ServiceConnection` running the official `postgis/postgis:18-3.6` container image.
2. Implement a **shared singleton container pattern** via an abstract base class:
   ```java
   public abstract class AbstractIntegrationTest {
       @ServiceConnection
       static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgis/postgis:18-3.6")
               .withDatabaseName("slm_test")
               .withUsername("test")
               .withPassword("test")
               .withInitScript("schema-init.sql");
       static {
           postgres.start();
       }
   }
   ```
3. Maintain an authoritative test initialization schema in [`src/test/resources/schema-init.sql`](file:///home/simon/code/eclipse/slm/src/test/resources/schema-init.sql) consolidating enums, tables, PostGIS extensions, and spatial triggers.
4. Configure Gradle's `test` task to execute both unit tests (`*Test.class`) and integration tests (`*IT.class`).

---

## ADR 009: Container Cleanup Strategy: Ryuk Watchdog vs. JVM Shutdown Hooks

### Status
Accepted (v0.0.2e)

### Context
In Testcontainers, **Ryuk** (`testcontainers/ryuk`) runs as an auxiliary watchdog container attached to `/var/run/docker.sock` to terminate test containers when the JVM exits. Architectural evaluation weighed whether to disable Ryuk in favor of JVM shutdown hooks or keep it active.

### Decision
1. **Retain Ryuk active by default** for local developer workflows. JVM shutdown hooks fail to execute if an IDE terminates a test abruptly (`SIGKILL` / red stop button) or on JVM crash, which would leak running PostgreSQL 18 containers and consume host ports.
2. **Support zero-Ryuk execution** via environment property `TESTCONTAINERS_RYUK_DISABLED=true` or `ryuk.disabled=true` for restricted corporate CI/CD or rootless Podman/Kubernetes environments where socket mounting is restricted.

---

## ADR 010: Modernization to Jackson 3 BOM Platform (`tools.jackson`)

### Status
Accepted (v0.0.2f)

### Context
Jackson 2 (`com.fasterxml.jackson`) reached end-of-life for major architectural innovations. Jackson 3 introduced modular namespace changes (`tools.jackson.core`) with improved record support, stricter typing, and higher performance.

### Decision
1. Adopt the official Jackson 3 BOM platform:
   ```groovy
   implementation enforcedPlatform('tools.jackson:jackson-bom:3.2.3')
   implementation 'tools.jackson.core:jackson-databind'
   implementation 'tools.jackson.core:jackson-core'
   ```
2. Bridge annotations using `com.fasterxml.jackson.core:jackson-annotations:2.22` for full compatibility with Spring Boot 4 and existing serialization rules.

---

## ADR 011: Sleep Tracking Unification into Session Architecture & Four Pillars Life Balance Model

### Status
Accepted (v0.0.2f)

### Context
Sleep was tracked through a legacy, standalone `SleepTime` entity (`sleeptime` table) separate from the polymorphic `Session` hierarchy. This prevented unified queries across the 24-hour day and resulted in disconnected reporting.

### Decision
1. Convert `SleepTime` into joined inheritance:
   ```java
   @Entity
   @Table(name = "sleep_session")
   public class SleepSession extends Session
   ```
2. Establish a **Four Pillars Life Balance Model**:
   - **Productivity**: Coding, Working, Learning, Reading sessions.
   - **Sport**: Dedicated physical training, running, and workouts (distinct from wellness).
   - **Wellness**: Biological restoration, meditation, and sleep sessions.
   - **Leisure**: Recreational gaming sessions.
3. Preserve full backward compatibility for legacy endpoints (`/sleep-times`, `/sleeptime-bb`, `/api/sleeptimes`) via transient compatibility getters/setters (`gotobed`, `getup`, `sleeptime`).

---

## ADR 012: Decoupling Biological Rest from Net Focused Time & Context-Adaptive KPIs

### Status
Accepted (v0.0.2f)

### Context
When viewing "All Sessions" (`type=ALL`) on `/sessions`, all logged durations were summed into `totalNetDuration`. Because sleep accounts for 7–8 hours daily (257h+ in sample datasets), "Net Focused Time" was inflated to 280h+, destroying its meaning as a metric for intentional cognitive deep work.

### Decision
1. Strictly decouple Sleep and Meditation from "Net Focused Time" and "Avg Focus Rating" on `/sessions`:
   - When viewing `ALL` or `PRODUCTIVITY`, `totalNetDuration` only aggregates intentional cognitive sessions (`CodingSession`, `WorkingSession`, `LearningSession`, `ReadingSession`).
   - Sleep quality ratings (1–5) and meditation focus are calculated independently from cognitive focus ratings.
2. Introduce context-adaptive KPI titles that dynamically reflect the active category filter:
   - **All / Productivity**: `Net Focused Time` *(Cognitive focus hours)*, `Avg Focus Rating`.
   - **Sport**: `Active Training Time`, `Avg Workout Intensity`.
   - **Wellness / Sleep**: `Rest & Recovery Time` (or `Sleep Duration`), `Awake / Disruptions`, `Avg Sleep Quality`.
   - **Leisure**: `Recreation Time`, `Avg Game Rating`.
3. Provide total logged hours under `Total Life: Xh Ym` so comprehensive time tracking is preserved without distorting cognitive focus metrics.

---

## ADR 013: Migration to JUnit 6 Testing Platform

### Status
Accepted (v0.0.2f)

### Context
JUnit 6 unified versioning across Platform, Jupiter, and Vintage modules with a native Java 17+ baseline.

### Decision
Enforce the unified JUnit 6 BOM platform across all test configurations:
```groovy
dependencyManagement {
    imports {
        mavenBom 'org.junit:junit-bom:6.1.3'
    }
}
dependencies {
    testImplementation enforcedPlatform('org.junit:junit-bom:6.1.3')
}
```
All Jupiter and Platform components resolve cleanly to version `6.1.3` (`junit-jupiter`, `junit-platform-launcher`, `junit-platform-engine`), operating seamlessly with Spring Boot 4 and Testcontainers.

---

## ADR 014: Containerized Production Deployment with PostGIS 18-3.6 & Healthcheck Orchestration

### Status
Accepted (v0.0.2f)

### Context
The default `docker-compose.yml` previously used standard `postgres`, which lacked PostGIS binaries, causing database initialization errors. Furthermore, the application container started before PostgreSQL was ready, causing connection failures.

### Decision
1. Upgrade database container to `postgis/postgis:18-3.6`.
2. Add automated healthcheck testing database readiness:
   ```yaml
   db:
     image: postgis/postgis:18-3.6
     healthcheck:
       test: ["CMD-SHELL", "pg_isready -U simon -d slm"]
       interval: 3s
       timeout: 3s
       retries: 10
   ```
3. Configure application container dependencies:
   ```yaml
   app:
     depends_on:
       db:
         condition: service_healthy
   ```
4. Update [`init.sql`](file:///home/simon/code/eclipse/slm/init.sql) to include PostGIS extensions, modern polymorphic session tables, and spatial distance calculation triggers.
5. Modernize [`Dockerfile`](file:///home/simon/code/eclipse/slm/Dockerfile) runtime base image to `eclipse-temurin:27-jre` matching Java 27.

---

## ADR 015: Unified Life Events, Anniversaries & Memorials Architecture

### Status
Accepted (v0.0.2g)

### Context
Previously, contact date management was limited to a single `birthday: DATE` field on the `Human` entity. In reality, personal relationships encompass a wide spectrum of annual recurring milestones:
1. **Birthdays**: Age milestones for living contacts.
2. **Memorials & Death Dates**: Remembrance days for deceased friends, relatives, and historical figures, calculating years since passing and respecting deceased status.
3. **Wedding & Relationship Anniversaries**: Milestone celebrations (e.g. Silver or Golden Wedding) that link primary and secondary partner contacts.
4. **Career & Custom Anniversaries**: Workplace milestones, graduations, or personal achievements.

### Decision
1. **First-Class `HumanEvent` Entity**:
   Introduce a unified `human_event` table and entity modeling all annual life events with:
   - `human_id` (primary contact) and optional `secondary_human_id` (partner contact for couple celebrations).
   - `event_type` (`BIRTHDAY`, `MEMORIAL`, `WEDDING_ANNIVERSARY`, `RELATIONSHIP_ANNIVERSARY`, `WORK_ANNIVERSARY`, `CUSTOM`).
   - `event_date` (original historic date) and `annual_recurrence`.
2. **Deceased Contact Tracking on `Human`**:
   Extend `human` with `death_date DATE` and formula properties `is_deceased` and `age_at_death` to distinguish active living contacts from remembered ones.
3. **PostgreSQL Helper Functions**:
   Introduce `next_annual_occurrence(date)` and `days_until_annual_occurrence(date)` supporting leap years (February 29 -> February 28 on non-leap years) and rolling over past events to next year with positive day countdowns.
4. **Dedicated Events Hub (`/human-events`) & Dashboard Integration**:
   - Provide an interactive hub with filter pills, countdown badges, and milestone labels.
   - Aggregate top upcoming milestones into the Home Dashboard alert stream.
5. **Seamless Backward Compatibility & Auto-Migration**:
   Automatically migrate existing `human.birthday` values into initial `BIRTHDAY` events in `migration_2026-10-18_5.sql` and keep contact edits synchronized.

---

## ADR 016: Spring AI Model Context Protocol (MCP) Server Integration

### Status
Accepted (v0.0.2h)

### Context
Simon's Life Manager (SLM) serves as the central operational hub for personal tracking, deep work sessions, life balance, habits, medical appointments, and life milestones. Interacting with this data via external AI assistants (e.g. Claude Desktop, Gemini CLI, Cursor, Antigravity IDE) required exposing SLM's domain capabilities through a standardized protocol.

The **Model Context Protocol (MCP)** by Anthropic is the industry standard for connecting AI agents to local/remote tools and data sources. Spring AI provides native MCP server support via `spring-ai-starter-mcp-server-webmvc`.

Key architectural requirements:
1. **Transport Protocol**: Server-Sent Events (SSE) over HTTP to allow concurrent external AI client connectivity while SLM runs as a web service.
2. **Endpoint Standardization**: Rely on standard Spring AI WebMVC default endpoints (`/sse` handshake and `/mcp/message` JSON-RPC message endpoint) rather than custom non-standard paths.
3. **Security Architecture**: Secure all MCP communications against unauthorized local network access using a dedicated API key authentication filter (`X-API-KEY` header, `?apiKey=` query parameter, or `Bearer` token) while bypassing CSRF protection for JSON-RPC operations.
4. **Jackson Compatibility**: Seamlessly interoperate with SLM's Jackson 3 BOM platform (`tools.jackson:jackson-bom:3.2.3`).
5. **Domain Breadth**: Expose a cohesive suite of tools spanning Life Events, Polymorphic Sessions & Four Pillars Balance, Wellness & Habits, and Medical Healthcare Appointments.

### Decision

1. **Spring AI WebMVC Dependency**:
   Integrated `spring-ai-bom:2.0.1` and `spring-ai-starter-mcp-server-webmvc` into [`build.gradle`](file:///home/simon/code/eclipse/slm/build.gradle). This pulls `io.modelcontextprotocol.sdk:mcp-json-jackson3:2.0.0`, natively matching SLM's Jackson 3 architecture.
2. **Default SSE Transport Endpoints**:
   Maintained standard Spring AI default paths:
   - `GET /sse`: Server-Sent Events handshake and event stream.
   - `POST /mcp/message`: Inbound JSON-RPC protocol messages and tool invocation requests.
3. **Dedicated API Key Security Layer**:
   Implemented [`McpApiKeyAuthFilter`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/security/McpApiKeyAuthFilter.java) placed before `UsernamePasswordAuthenticationFilter`:
   - Validates incoming requests to `/mcp/**` and `/sse`.
   - Checks `X-API-KEY` header, `?apiKey=` URL query parameter, or `Authorization: Bearer <key>` against configurable property `slm.mcp.api-key` (default: `slm-mcp-secret-key-2026`).
   - Returns clean HTTP 401 JSON error responses for unauthenticated requests.
   - Configured [`SecurityConfig`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/SecurityConfig.java) with `.ignoringRequestMatchers("/mcp/**", "/sse", "/api/**")` to prevent CSRF interference on state-changing tool executions.
4. **Tool Suite Architecture (`de.oberamsystems.slm.mcp`)**:
   Organized tool callbacks across 4 functional domains using `@Tool`:
   - [`McpLifeEventTools`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpLifeEventTools.java): `getUpcomingEvents`, `getEventsForContact`, `createLifeEvent`.
   - [`McpSessionTools`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpSessionTools.java): `getDailyLifeBalance` (Productivity, Sport, Wellness, Leisure hours), `getRecentSessions`, `logCodingSession`, `logSleepSession`.
   - [`McpWellnessTools`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpWellnessTools.java): `getHabitsStatus`, `recordHabitCompleted`, `logDailyMood`, `logGratitude`.
   - [`McpMedicalTools`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpMedicalTools.java): `getUpcomingAppointments`, `searchDoctors`, `scheduleAppointment`.
   - Configured [`McpServerConfig`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpServerConfig.java) providing a `ToolCallbackProvider` bean with `MethodToolCallbackProvider`.
5. **Live Integration Testing**:
   Created [`McpServerIT`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/McpServerIT.java) extending `AbstractIntegrationTest`:
   - Verifies HTTP 401 rejection on `/sse` and `/mcp/message` without API key.
   - Verifies successful SSE connection with valid `X-API-KEY`.
   - Validates live JSON-RPC `tools/call` invocations against the shared singleton PostGIS Testcontainer.

### Consequences & Trade-offs
- **Benefits**: Any MCP-compliant agent can query and modify SLM schedule, balance, and health state directly via SSE.
- **Security**: Direct API key authentication isolates AI agent interactions from browser session state without requiring form login or session cookies.
- **Constraints**: Standard `/sse` and `/mcp/message` paths must remain unmapped and exempt from CSRF checks.

---

## ADR 017: University Lectures, Academic Tracking & Native UUIDv7 Markdown Lecture Notes

### Status
Accepted (v0.0.2i)

### Context
Simon's Life Manager previously supported open-ended `LearningSession` entries, but lacked dedicated infrastructure for university studies and academic courses:
1. **Curricular Context**: Courses require academic attributes such as semester (e.g. `WS 2026/27`), ECTS credits, assigned lecturers (modeled via [`Human`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Human.java) with `HumanCategory.LECTURER`), default lecture halls/meeting links, syllabi, and exam schedules (`LocalDateTime examDate` with exam locations).
2. **Cognitive Focus Tracking**: Attending a lecture is an intentional cognitive deep work activity. Under the **Four Pillars Life Balance Model** ([ADR 011](DECISIONS.md#adr-011-sleep-tracking-unification-into-session-architecture--four-pillars-life-balance-model)), it belongs to the **Productivity** pillar alongside Coding, Working, Learning, and Reading sessions, and must contribute to **Net Focused Time** ([ADR 012](DECISIONS.md#adr-012-decoupling-biological-rest-from-net-focused-time--context-adaptive-kpis)).
3. **Lecture Notes & Knowledge Retention**: Lecture notes require chronological sequencing per course, rich Markdown formatting, key concepts, executive takeaway summaries, homework tracking, and exam relevance ratings (1–5).
4. **Identifier Architecture**: Notes benefit from time-ordered identifiers for sequential B-tree clustering, distributed generation, and tamper-resistant URL routing. PostgreSQL 18 introduced native `uuidv7()` and Hibernate 7 natively provides `@UuidGenerator(style = Style.VERSION_7)`.

### Decision

1. **First-Class Academic Course Entity (`course` table)**:
   - Modeled via [`Course`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Course.java) with `title`, `code`, `semester`, `ectsCredits` (`NUMERIC(3,1)`), `syllabus`, `defaultRoom`, `meetingLink`, `examDate` (`LocalDateTime` / `TIMESTAMP`), `examLocation`, `grade`, `examPassed`, and `status`.
   - Links to [`Human`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Human.java) lecturer (`category = 'LECTURER'`).
   - Managed via [`AcademicController`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/AcademicController.java) at `/courses` and `/courses/{id}`.

2. **Joined Polymorphic `LectureSession` Entity (`lecture_session` table)**:
   - Extends [`Session`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Session.java) with joined inheritance (`@DiscriminatorValue("LECTURE")`).
   - Links to [`Course`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Course.java) with `lectureNumber`, `topic`, `room`, and standard `start`, `end`, `breakDuration`, `focusRating`, and `comment`.
   - Included under the **Productivity** pillar in `/sessions` filtering, dashboard balance metrics, and Net Focused Time aggregation.

3. **First-Class `LectureNote` with Native UUIDv7 (`lecture_note` table)**:
   - Primary key is native UUIDv7:
     ```sql
     CREATE TABLE lecture_note (
         id UUID PRIMARY KEY DEFAULT uuidv7(),
         course_id BIGINT REFERENCES course(id) ON DELETE CASCADE,
         lecture_session_id TEXT REFERENCES lecture_session(id) ON DELETE SET NULL,
         title TEXT NOT NULL,
         lecture_number INTEGER,
         lecture_date DATE,
         content_markdown TEXT,
         key_concepts TEXT,
         summary TEXT,
         has_homework BOOLEAN DEFAULT FALSE,
         homework_todo TEXT,
         exam_relevance_rating INTEGER,
         created_at TIMESTAMP,
         last_updated TIMESTAMP
     );
     ```
   - In JPA:
     ```java
     @Id
     @GeneratedValue
     @UuidGenerator(style = Style.VERSION_7)
     @Column(name = "id", columnDefinition = "uuid")
     private UUID id;
     ```
   - Features a split-screen Markdown editor with live preview via `marked.js`, snippet insertion toolbar (formulas, code, callouts, tables), key concepts, and exam relevance stars.
   - Global keyword search across Markdown content, titles, and concept tags via `LectureNoteRepository.searchNotes()`.

4. **Spring AI Model Context Protocol (MCP) Expansion**:
   - Implemented [`McpAcademicTools`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpAcademicTools.java) providing `getCourses`, `getCourseDetails`, `logLectureSession`, `saveLectureNote`, and `searchLectureNotes`.
   - Integrated into [`McpServerConfig`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpServerConfig.java) callback provider.
   - Updated [`McpSessionTools`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpSessionTools.java) to factor `LectureSession` into daily Productivity balance.

5. **Schema Synchronization & Migration**:
   - Synchronized baseline schema artifacts: [`tables.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/tables.sql), [`init.sql`](file:///home/simon/code/eclipse/slm/init.sql), and [`schema-init.sql`](file:///home/simon/code/eclipse/slm/src/test/resources/schema-init.sql).
   - Generated non-destructive incremental migration [`migration_2026-10-18_6.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/migration_2026-10-18_6.sql) for upgrading existing local / production databases.

### Consequences & Trade-offs
- **Benefits**: Complete academic lifecycle tracking seamlessly unified with personal life management; instant notes retrieval; Net Focused Time remains an accurate measure of cognitive work; optimal database clustering through UUIDv7.
- **Constraints**: Requires PostgreSQL 18+ for native SQL `uuidv7()` defaults; client-side Markdown rendering requires `marked.js` in views.

---

## ADR 018: Migration of Polymorphic Session Hierarchy to Native PostgreSQL 18 UUIDv7

### Status
Accepted (v0.0.3-rc1)

### Context
Following the implementation of `LectureNote` with native `java.util.UUID` and PostgreSQL 18 `DEFAULT uuidv7()` ([ADR 017](file:///home/simon/code/eclipse/slm/DECISIONS.md#adr-017-university-lectures-academic-tracking--native-uuidv7-markdown-lecture-notes)), an architectural inconsistency existed across the domain model:
- `Session` and all 9 polymorphic joined subclasses (`CodingSession`, `WorkingSession`, `LearningSession`, `ReadingSession`, `GamingSession`, `SportSession`, `MeditationSession`, `SleepSession`, `LectureSession`) stored UUIDv7 identifiers as canonical 36-character `TEXT` strings.
- Foreign keys targeting sessions (such as `lecture_note.lecture_session_id`) were defined as `TEXT REFERENCES lecture_session(id)`.
- Storing UUIDs as `TEXT` imposed a 36-byte storage overhead (compared to 16 bytes for native `uuid`), sub-optimal lexicographical B-tree comparison, and prevented Hibernate 7's direct `@UuidGenerator(style = Style.VERSION_7)` mapping on the root session entity.

### Decision

1. **Native Entity Identifier**:
   - Updated root [`Session`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Session.java) entity to use `java.util.UUID` with Hibernate 7 `@UuidGenerator`:
     ```java
     @Id
     @GeneratedValue
     @UuidGenerator(style = Style.VERSION_7)
     @Column(name = "id", columnDefinition = "uuid")
     private UUID id;
     ```
   - Maintained `@PrePersist` fallback using Java 27 `UUID.ofEpochMillis(System.currentTimeMillis())` to guarantee instant version 7 UUID generation for unit tests executed outside an active persistence context.

2. **Spring Data JPA Repositories**:
   - Migrated all 10 session repositories to `JpaRepository<T, UUID>`:
     - `SessionRepository`, `CodingSessionRepository`, `WorkingSessionRepository`, `LearningSessionRepository`, `ReadingSessionRepository`, `GamingSessionRepository`, `SportSessionRepository`, `MeditationSessionRepository`, `SleepSessionRepository`, `LectureSessionRepository`.
   - Updated [`LectureNoteRepository`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/LectureNoteRepository.java) to define `findByLectureSessionId(UUID lectureSessionId)`.

3. **Web Controllers & Spring AI MCP Server**:
   - Updated [`SessionController`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/SessionController.java) `/sessions/delete/{id}` endpoint to take `@PathVariable UUID id`.
   - Updated [`AcademicController`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/AcademicController.java) `/courses/{courseId}/notes/new` and `/notes` endpoints to bind `@RequestParam(required = false) UUID sessionId`.
   - Thymeleaf templates seamlessly bind and render native `UUID` instances via `UUID.toString()`.
   - MCP session logging tools ([`McpSessionTools`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpSessionTools.java), [`McpAcademicTools`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpAcademicTools.java)) return native UUIDs serialized automatically to JSON.

4. **Authoritative Baseline Schemas & Non-Destructive Migration**:
   - Updated baseline definitions in [`tables.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/tables.sql), [`init.sql`](file:///home/simon/code/eclipse/slm/init.sql), and [`schema-init.sql`](file:///home/simon/code/eclipse/slm/src/test/resources/schema-init.sql) to `id UUID PRIMARY KEY DEFAULT uuidv7()`.
   - Created incremental migration script [`src/main/resources/migration_2026-10-19_1.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/migration_2026-10-19_1.sql) wrapped in an atomic transaction (`BEGIN;` ... `COMMIT;`) to safely drop foreign keys, alter columns with `USING id::uuid`, set default to `uuidv7()`, and restore constraints with full rollback guarantees.

### Consequences & Trade-offs
- **Benefits**:
  - Consistent type safety across the entire application domain.
  - Over 55% reduction in identifier storage size (16 bytes vs 36+ bytes).
  - Faster B-Tree index traversal and cache efficiency in PostgreSQL 18.
  - Native alignment with PostgreSQL 18 `uuidv7()` and Hibernate 7 `@UuidGenerator`.
- **Constraints**:
  - Legacy databases require execution of `migration_2026-10-19_1.sql`. Any custom mock IDs in test databases must conform to standard RFC 9562 UUID format.

---

## ADR 019: Sleep Architecture Tracking, Light Sleep & Cross-Table Duration Invariant Enforcement

### Status
Accepted (v0.0.3-rc1)

### Context
In SLM, restorative wellness practices are tracked under the Wellness pillar (ADR 011). Previously, `SleepSession` only tracked `deep_sleep_duration`, `rem_sleep_duration`, and `awake_count` (with interruptions stored in `session.break_duration`). This left three gaps:
1. **Missing Light Sleep**: Standard sleep cycles consist of Awake, Deep, REM, and Light sleep. Without `light_sleep_duration`, complete sleep architecture could not be represented.
2. **Missing Duration Auto-Calculation**: Users with untracked sleep or wearables reporting only 2 stages had no way to automatically deduce the missing duration without manual arithmetic.
3. **Lack of Sum Consistency & Validation**: No constraint existed to ensure `deep + rem + light + awake` equaled `endtime - starttime`. Users could enter contradictory durations, and the database did not enforce cross-table consistency.

### Decision
1. **Model & Schema Addition**:
   - Added `light_sleep_duration INTERVAL` to `sleep_session` table and `SleepSession.java` entity (mapped with `@Type(PostgreSQLIntervalType.class)`).
2. **Auto-Calculation & Input Validation Rules**:
   - **All 3 stages empty**: Defaults the entire net sleep duration (`endtime - starttime - break_duration`) to Light Sleep (`deep = 0`, `rem = 0`).
   - **Exactly 1 stage missing**: Automatically solves for the missing stage: $\text{missing} = \text{net\_duration} - \sum(\text{entered stages})$.
   - **All 3 stages provided**: Validates that $\text{deep} + \text{rem} + \text{light} + \text{break} = \text{endtime} - \text{starttime}$.
   - **Invalid inputs**: Rejects mismatched or ambiguous combinations with user-facing validation error flash messages (`errorMessage`).
3. **Cross-Table PostgreSQL Database Triggers**:
   - Implemented `trg_check_sleep_session_duration` (`BEFORE INSERT OR UPDATE ON sleep_session`) and `trg_check_session_sleep_duration` (`AFTER UPDATE ON session`) raising a PostgreSQL exception if sleep stages plus awake disruptions do not equal total gross session duration.
   - **Deferred Constraint Trigger for Joined-Table Inheritance Flush Ordering (v0.0.3-rc11)**:
     - In Hibernate joined inheritance, updating an entity flushes the parent table (`session`) before the child table (`sleep_session`). An immediate `AFTER UPDATE` trigger on `session` evaluated `sleep_session` with stale stages before Hibernate had executed `UPDATE sleep_session`.
     - Converted `trg_check_session_sleep_duration` on `session` into a `CONSTRAINT TRIGGER ... AFTER UPDATE ON session DEFERRABLE INITIALLY DEFERRED`. This defers consistency checks until transaction `COMMIT` time when both tables have flushed, while `trg_check_sleep_session_duration` on `sleep_session` enforces immediate validation on child inserts/updates.
4. **Migration & Baselines**:
   - Authored atomic transactional migration `migration_2026-10-19_2.sql` (`BEGIN;` ... `COMMIT;`) backfilling legacy records (`light = duration - break - deep - rem`) and establishing triggers.
   - Authored incremental transactional migration [`migration_2026-10-24_1.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/migration_2026-10-24_1.sql) converting `trg_check_session_sleep_duration` to a deferred constraint trigger.
   - Synchronized `tables.sql`, `init.sql`, and `schema-init.sql`.

### Consequences & Trade-offs
- **Benefits**:
  - Full polysomnographic sleep architecture representation.
  - Frictionless UI experience: users can log simple sleep with 0 stage inputs (auto-defaults to Light Sleep) or enter 2 stages (third auto-calculates).
  - Absolute data integrity guaranteed at the PostgreSQL database level across all entry channels.
  - Deferring `trg_check_session_sleep_duration` until transaction `COMMIT` cleanly aligns database integrity constraints with Hibernate's joined-table entity flush lifecycle without loosening validation.
- **Constraints**:
  - Direct SQL scripts and external integrations must satisfy `deep + rem + light + break = end - start`.

---

## ADR 020: Comprehensive Controller Integration Testing Architecture & Model Alignment

### Status
Accepted (v0.0.3-rc1)

### Context
While isolated unit tests with Mockito verified individual controller methods in isolation, real runtime interactions across Spring Security, CSRF token handling, Spring MVC `DomainClassConverter` parameter binding, Hibernate joined inheritance, PostGIS geodesic distance functions, and Thymeleaf template rendering required live integration verification. Additionally, prior integration tests only covered academic workflows, leaving 31 controllers without automated full-stack verification against PostgreSQL.

### Decision

1. **Singleton Shared Testcontainers Architecture**:
   - Enforced [`AbstractIntegrationTest`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/AbstractIntegrationTest.java) base class across all integration tests (`*IT.java`).
   - Utilizes a shared singleton `postgis/postgis:18-3.6` container managed via Spring Boot `@ServiceConnection` and initialized with `src/test/resources/schema-init.sql`.
   - Enforced class-level `@Transactional` across all test classes to guarantee automatic rollback after every test, preventing database mutation pollution across test classes.

2. **Domain-Cohesive Test Suite Partitioning**:
   - Partitioned the 33 controllers into domain-specific, high-cohesion integration test classes:
     - [`DashboardAndManagementIT`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/DashboardAndManagementIT.java): Index, Imprint, and the 6 domain management hubs.
     - [`SessionHubIT`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/SessionHubIT.java): Unified sessions hub, polymorphic session subclasses, 4 pillars KPI aggregation, and UUIDv7 deletion.
     - [`ActivitiesAndMediaIT`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/ActivitiesAndMediaIT.java): Activities, sports, learning, meditation, games, and books.
     - [`DoctorControllerIT`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/DoctorControllerIT.java): Doctors, specialities, appointments, and PostGIS air distance calculation.
     - [`WellnessAndHabitsIT`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/WellnessAndHabitsIT.java): Habits, daily mood tracking, REST APIs, and sleep times.
     - [`SocialAndPeopleIT`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/SocialAndPeopleIT.java): Human contacts, automated birthday/event synchronization, and calendar event timelines.
     - [`PersonalJournalIT`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/PersonalJournalIT.java): Diary entries with date filtering and gratitude logging.
     - [`FinanceManagementIT`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/FinanceManagementIT.java): Employers, recurring contracts/subscriptions, and purchase logging.
     - [`TransitAndMobilityIT`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/TransitAndMobilityIT.java): GPS Points, Routes with PostGIS geodesic distance, Car trips, TrainLines, TrainStations, and TrainTrips.

3. **Entity Model Alignment**:
   - Fixed [`TrainTrip2`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/TrainTrip2.java) entity associations: aligned `origin` and `destination` fields to [`TrainStation2`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/TrainStation2.java), fixing foreign key violations with `trainstation2(id)`.

4. **Spring Security Route Permissibility**:
   - Hardened [`SecurityConfig.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/SecurityConfig.java) with explicit matchers for `/doctor.html` and `/speciality.html`.

### Consequences & Trade-offs
- **Benefits**:
  - 100% of Spring MVC and REST controllers are covered by automated integration tests executing against a real PostgreSQL 18 + PostGIS database.
  - Runtime errors in template rendering, parameter converters, and database foreign keys are caught before deployment.
  - Sub-35 second test execution across the entire 131-test suite due to singleton Testcontainers container reuse.
- **Constraints**:
  - Tests must include `.with(csrf())` on state-mutating requests (`POST`, `PUT`, `DELETE`).
  - Class-level `@Transactional` must be maintained on all integration tests modifying database state.

---

## ADR 021: Universal Active Sessions (Start & Stop Later) across Polymorphic Hierarchy

### Status
Accepted (v0.0.3-rc2)

### Context
In SLM, time tracking across all Four Pillars (Productivity, Sport, Wellness, Leisure) previously required both a start datetime and an end datetime upon creation. In practice, users begin activities (e.g. client work, coding sessions, reading, gym workouts, meditation, sleep) without knowing in advance when they will finish. This created artificial friction and prevented real-time session tracking.

### Decision

1. **Nullable End Time & Generated Columns Compatibility**:
   - In PostgreSQL 18, `session.endtime` is nullable, and the stored generated columns (`duration`, `net_duration`) evaluate to `NULL` when `endtime IS NULL` without raising database constraint violations.
   - Initialized session records created without an end datetime with `status = 'IN_PROGRESS'`.
   - Added domain methods `isInProgress()` and `stop(LocalDateTime, Duration, Integer, String, String)` directly on root [`Session`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Session.java).

2. **Polymorphic Stop Endpoint**:
   - Implemented a unified `POST /sessions/{id}/stop` endpoint in [`SessionController`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/SessionController.java) accepting optional `end` datetime (defaulting to current time), `breakMinutes`, `focusRating` (1-5), `outcomeSummary`, and reflection `comment`.
   - When stopping a `SleepSession`, automatically calculates missing sleep stages (`lightSleepDuration = netDuration - deep - rem`) to strictly preserve the cross-table database triggers established in ADR 019.

3. **Active Session Banner & Real-Time Client Ticker**:
   - Added an **Active Session Hero Banner** in [`sessions.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/sessions.html) that appears dynamically whenever active ongoing sessions exist.
   - Displayed elapsed time using client-side JavaScript ticking every second (`00:00:00`), along with 1-click **Quick Stop** and modal **Finish with Review** actions.
   - Enhanced the sessions table with `IN_PROGRESS` badges, live timers, and inline stop action buttons.

4. **Relaxation of Input Validation**:
   - Removed `required` attributes from the `end` datetime inputs across [`sessions.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/sessions.html), [`working-sessions.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/working-sessions.html), and [`coding-sessions.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/coding-sessions.html).
   - Safeguarded [`IndexController`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/IndexController.java) against null end datetimes when displaying recent activities.

5. **Spring AI MCP Server Tools**:
   - Added `getActiveSessions`, `startSession`, and `stopSession` to [`McpSessionTools`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpSessionTools.java).

### Consequences & Trade-offs
- **Benefits**:
  - Completely frictionless session tracking: users can start an activity with one click and finish whenever done.
  - Zero schema migration required: existing `tables.sql`, `init.sql`, and `schema-init.sql` already support nullable `endtime` and `status = 'IN_PROGRESS'`.
  - Polymorphic design ensures any new session subclass automatically inherits start/stop capabilities.
- **Constraints**:
  - Aggregated KPIs (e.g. Net Focused Time) only tally completed sessions (or sessions with non-null durations), safely ignoring ongoing sessions until stopped.

---

## ADR 022: Vehicle Refuelings, Station Polymorphism, and Spritmonitor CSV Import

### Status
Accepted (v0.0.3-rc4)

### Context
SLM tracks vehicles ([`Car`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Car.java)) and vehicle journeys ([`CarTrip`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/CarTrip.java)). However, tracking operational fuel economy, costs per liter, total expenditure, odometer logs, and migrating long-term historical records from [Spritmonitor](https://www.spritmonitor.de/) previously required manual work outside the system.

Furthermore, fuel and energy infrastructure requires modeling both traditional combustion gas stations (with external price telemetry IDs such as TankenTanken / TankerKönig UUIDs) and EV charging stations (with individual charging point stalls, rated kW capacity, and distinct European plug standards).

### Decision

1. **Station Polymorphic Hierarchy (`InheritanceType.JOINED`) with PostgreSQL 18 `uuidv7()`**:
   - Implemented base [`Station`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Station.java) using native UUIDv7 primary keys (`DEFAULT uuidv7()`), spatial geometry links ([`Point`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Point.java)), and address metadata.
   - Subclass [`GasStation`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/GasStation.java) adds an optional `tankentanken_id UUID UNIQUE` for external fuel price API integration.
   - Subclass [`ChargingStation`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/ChargingStation.java) models EV charging infrastructure with 1:N [`ChargingPoint`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/ChargingPoint.java) stalls holding `max_power_kw NUMERIC(6, 1)` and [`PlugType`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/PlugType.java) (`CCS_TYPE2`, `TYPE_2`, `CHADEMO`, `TESLA`, `TYPE_1`, `GBT`, `OTHER`, `UNKNOWN`).

2. **Vehicle Refueling Entity with Automatic Metrics Calculation**:
   - Created [`Refueling`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Refueling.java) linked to [`Car`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Car.java) and optionally to [`GasStation`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/GasStation.java) (`ON DELETE SET NULL`).
   - Domain method `autoCalculateMetrics()` automatically derives missing `costPerLiter = totalCost / liters` and calculates consumption `(liters / tripDistance) * 100`.
   - Telemetry from vehicle on-board computers is recorded (`board_computer_consumption`, `board_computer_quantity`, `board_computer_speed`).
   - Strictly enforces ISO 3166-1 alpha-2 for country codes (`country VARCHAR(2)`) and ISO 4217 for currency (`currency VARCHAR(3)`).

3. **Spritmonitor CSV Parser (`SpritmonitorCsvService`)**:
   - Parses Spritmonitor exported CSV files (e.g. [`1676970_fuelings.csv`](file:///home/simon/code/eclipse/slm/1676970_fuelings.csv)) featuring semicolon delimiters, quotes, and German decimal commas.
   - Preserves vehicle scope: CSV imports are tied directly to an existing vehicle selected in the UI without altering the `car` table schema.
   - Auto-normalizes legacy country indicators (e.g. `"D"` $\rightarrow$ `"DE"`).
   - Automatically provisions missing gas stations in the database to prevent manual duplicate entry.

4. **Interactive Billboard.js Time-Series Analytics & Management UI**:
   - Built [`refuelings.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/refuelings.html) with vehicle filter pills, KPI overview cards (Total Spent, Total Volume, Avg €/L, Avg L/100km), and an interactive Billboard.js chart powered by `GET /api/refuelings`.
   - The chart dynamically switches between **Consumption (`L/100km`)**, **Trip Distance (`km`)**, and **Fuel Price (`€/L`)** without page reloads.
   - Built [`stations.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/stations.html) with dual tabs for gas stations and EV charging hubs.

5. **Spring AI Model Context Protocol (MCP) Server Integration**:
   - Implemented [`McpVehicleTools`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpVehicleTools.java) registered in [`McpServerConfig`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpServerConfig.java), exposing `getRefuelings`, `logRefueling`, `getStations`, and `createStation`.

### Consequences & Trade-offs
- **Benefits**:
  - Full end-to-end support for tracking vehicle efficiency, expenditures, and station telemetry.
  - Seamless migration of existing Spritmonitor historical logs without manual entry.
  - EV readiness with dedicated charging station and plug type models.
  - 100% test coverage verified with unit and Testcontainers integration tests.
- **Constraints**:
  - Deleting a station cleanly sets `station_id = NULL` on historical refuelings to preserve financial and consumption history.

---

## ADR 023: Contract Lifecycle Semantics, Auto-Extension Modeling, and Non-Negative Days Remaining

### Status
Accepted

### Context
In [`Contract.java`](src/main/java/de/oberamsystems/slm/model/Contract.java), `daysRemaining` was previously calculated via `@Formula(value = "extract(day FROM end_date - now())")`. When a contract's initial minimum commitment period (`end_date`) passed without cancellation, `daysRemaining` turned negative (e.g. `-240 d`), rendering as an alarming red danger badge in [`contracts.html`](src/main/resources/templates/contracts.html).

In modern consumer and commercial law (notably German BGB § 309 Nr. 9 b), contracts with a minimum commitment period (*Mindestvertragslaufzeit*) that are not explicitly cancelled automatically extend (indefinitely with a 1-month rolling notice period, or periodic renewal). Displaying negative days for active, auto-extended subscriptions was semantically incorrect and visually misleading. Furthermore, the label "End Date" conflated the initial commitment period with actual contract termination.

### Decision
1. **Rephrasing "End Date" to "Initial End Date" (`initial_end_date`)**:
   - Renamed column `end_date` to `initial_end_date` across baseline schemas ([`tables.sql`](src/main/resources/tables.sql), [`init.sql`](init.sql), [`schema-init.sql`](src/test/resources/schema-init.sql)) and in the entity model.
   - Provided backward-compatible `getEndDate()` and `setEndDate()` getter/setter aliases in [`Contract.java`](src/main/java/de/oberamsystems/slm/model/Contract.java).

2. **Explicit Auto-Extension & Cancellation Domain Model**:
   - Added `auto_extension BOOL NOT NULL DEFAULT TRUE` and `auto_extension_months INT NOT NULL DEFAULT 1`.
   - Added cancellation tracking fields `is_canceled BOOL NOT NULL DEFAULT FALSE`, `cancellation_date DATE`, and `termination_date DATE`.

3. **Guaranteed Non-Negative Days Remaining & Status Classification**:
   - Replaced naive date subtraction with a CASE-based `@Formula`:
     - If contract is inactive: returns `0`.
     - If canceled and `termination_date` exists: returns positive countdown `GREATEST(0, termination_date - CURRENT_DATE)`.
     - If active within initial term: returns positive countdown `initial_end_date - CURRENT_DATE`.
     - If active past initial term with auto-extension: returns `NULL` (signaling indefinite/rolling continuation; never negative).
   - Added `ContractStatus` enum (`ACTIVE_INITIAL_TERM`, `ACTIVE_AUTO_EXTENDED`, `CANCELED_PENDING`, `TERMINATED`) and domain helper `getCalculatedStatus()`.

4. **UI Modernization ([`contracts.html`](src/main/resources/templates/contracts.html))**:
   - Table displays "Initial End Date".
   - Remaining column renders distinct status badges:
     - `Auto-Extended` badge for rolling contracts (no negative days).
     - Countdown badge (`X d`) for initial term contracts.
     - Canceled warning badge (`X d left`) for contracts pending termination.
     - `—` for terminated contracts.
   - Form controls include auto-extension toggle, extension period, and cancellation fields.

5. **Schema Synchronization & Transactional Migration**:
   - Authored transactional incremental migration [`src/main/resources/migration_2026-10-20.sql`](src/main/resources/migration_2026-10-20.sql) enclosed in `BEGIN; ... COMMIT;`.

### Consequences & Trade-offs
- **Benefits**:
  - Eliminates misleading negative day counts and false-positive danger badges.
  - Correctly represents German consumer contract law (BGB § 309 Nr. 9 b) and standard rolling subscriptions.
  - Maintains complete backwards compatibility for existing queries, controllers, and tests.
- **Constraints**:
  - Hibernate `@Formula` fields are evaluated on database fetch/refresh, requiring `entityManager.refresh(...)` when asserting formula results in JPA test transactions.

---

## ADR 024: Universal Modal-First Input Architecture and In-Place Entity Editing

### Status
Accepted

### Context
In earlier versions of Simon's Life Manager (SLM), user interface interactions for entity creation and modification were fragmented across disparate paradigms:
1. **Asymmetric 2-Column Split Views**: Many catalog and reference views (e.g. `contractors.html`, `employers.html`, `vendors.html`, `authors.html`, `publishers.html`, `studios.html`, `manufacturers.html`, `habits.html`, `activity-types.html`, `sport-types.html`) squeezed an inline form on the left (`col-md-5`) and a table on the right (`col-md-7`), causing table horizontal overflow, text clipping, and cramped layout on non-wide viewports.
2. **Top-Heavy Form Cards**: Views like `books.html`, `games.html`, `devices.html`, `activities.html`, `sports.html`, `learning-items.html`, `diary.html`, `gratitudes.html`, `moods.html`, `purchases.html`, `doctors.html`, `humans.html`, `cars.html`, `routes.html`, `points.html`, and `train-trips.html` rendered a large static form card above the data table, pushing the main data grid well below the fold.
3. **Lack of In-Place Editing**: In most entity views, rows could only be deleted or inspected; updating an entry required re-creation or was unsupported in the UI.
4. **Dedicated Termination Actions**: Certain business domain entities like contracts required distinct action flows: editing contract properties (amount, contractor, initial end date) must remain distinct from terminating the contract (setting canceled flag and calculating termination date).

### Decision
We established a project-wide **Modal-First Input Architecture** that unifies all entity listing and management views across SLM:

1. **Full-Width Table Real Estate (`col-12`)**:
   - All legacy 2-column split views and top-heavy form cards have been removed from the page flow.
   - Every entity view now showcases a full-width (`col-12`), responsive data table maximizing readability, column alignment, and horizontal information density.
   - Action buttons (e.g., `+ Add <Entity>`) are placed prominently in the header or table card controls.

2. **Dual-Purpose Bootstrap 5 Modals (Create & Edit)**:
   - Each view defines a single modal dialog serving both entity creation and in-place entity modification without full-page reloads.
   - Each modal form includes a hidden identifier input (`<input type="hidden" th:field="*{id}" id="<entity>Id" />`).
   - Tables feature a dedicated `Actions` column with an `[ Edit ]` button on every entity row.
   - Row edit buttons carry entity attributes via HTML5 `data-*` attributes (`th:data-id`, `th:data-name`, `th:data-*`).

3. **Client-Side Modal Population & Reset**:
   - Vanilla JavaScript listens to Bootstrap's `show.bs.modal` and `hidden.bs.modal` lifecycle events.
   - When opened via `[ Edit ]` (`event.relatedTarget` has `data-id`), the script updates the modal title (`Edit <Entity>`), updates the submit button label (`Update <Entity>`), and populates form fields instantly from `data-*` attributes without making AJAX round-trips.
   - When opened via `[ Add <Entity> ]`, the script resets the form, clears the hidden ID, and sets the modal title to `Add <Entity>`.

4. **Entity Model Mutability & Spring WebDataBinder Integration (ADR 002 Compliance)**:
   - Added explicit `public void setId(Long id)` (or `setId(long id)` / `setId(UUID id)`) methods across all mutable JavaBean entities (`Book`, `Author`, `Press`, `Game`, `Publisher`, `Studio`, `Device`, `Manufacturer`, `Habit`, `HabitEntry`, `Activity`, `ActivityType`, `SportType`, `DiaryEntry`, `Gratitude`, `Mood`).
   - When an edit form submits with a non-empty `id`, Spring MVC binds the ID to the `@ModelAttribute`, allowing JPA repositories to cleanly execute an SQL `UPDATE` instead of an `INSERT`.
   - In `HabitController.submitLastDoneHabitEntries`, explicitly ensured `entry.setId(null)` to preserve distinct creation of new habit completion logs when selected by habit ID.

5. **Dedicated Contract Termination Workflow**:
   - In `contracts.html` and `ContractController.java`, provided a dedicated `[ Terminate ]` button and `POST /contracts/{id}/terminate` endpoint alongside `[ Edit ]`, ensuring contract termination logic operates safely and independently from property modifications.

### Consequences & Trade-offs
- **Benefits**:
  - Consistent, modern, and uncluttered UX across all 25+ entity domains.
  - Zero full-page reload lag during edit dialog invocation.
  - Vastly improved mobile and tablet responsiveness with full-width tables.
  - Eliminates duplicate edit templates and ad-hoc controllers.
- **Constraints**:
  - Complex entity models with relational dropdowns require passing referenced entity IDs (e.g., `author.id`, `press.id`, `category.id`) through `data-*` attributes to ensure `<select>` elements select the correct option on modal opening.

---

## ADR 025: Deprecation and Disabling of Legacy SleepTime UI Prior to Schema Removal

### Status
Accepted (v0.0.3-rc9)

### Context
With the introduction of the polymorphic session hierarchy ([ADR 011](DECISIONS.md#adr-011-sleep-tracking-unification-into-session-architecture--four-pillars-life-balance-model), [ADR 018](DECISIONS.md#adr-018-migration-of-polymorphic-session-hierarchy-to-native-postgresql-18-uuidv7)), sleep tracking was unified under `SleepSession extends Session` (`sleep_session` table) featuring sleep stages (Deep, REM, Light sleep), disruptions, quality ratings, and sleep efficiency metrics.

However, the legacy `SleepTime` UI (`/sleep-times`, `sleep-times.html`) remained active and linked from `activity-management.html`. This created dual-writing risks where new entries could be inserted into the legacy `sleeptime` table without modern session attributes, and prevented dropping the legacy table.

### Decision
In preparation for removing the `sleeptime` table and model in a future major release:
1. **Activity Management Navigation**: Re-routed the primary sleep card in [`activity-management.html`](src/main/resources/templates/activity-management.html) from `/sleep-times` to `/sessions?type=SLEEP`.
2. **Read-Only Archive View with Disabled Controls**:
   - Converted [`sleep-times.html`](src/main/resources/templates/sleep-times.html) to a read-only archive view.
   - Retained the creation form card with inputs and submit button explicitly `disabled`.
   - Added a high-visibility deprecation alert banner with a call-to-action button to the Sleep Sessions Hub.
3. **Controller Interception**:
   - In [`SleepTimeController.java`](src/main/java/de/oberamsystems/slm/controller/SleepTimeController.java), intercepted `POST /sleep-times`, blocking database persistence and redirecting with flash error message to guide users to `/sessions?type=SLEEP`.
4. **Deprecation Lifecycle Annotations**:
   - Annotated [`SleepTime.java`](src/main/java/de/oberamsystems/slm/model/SleepTime.java), [`SleepTimeRepository.java`](src/main/java/de/oberamsystems/slm/model/SleepTimeRepository.java), [`SleepTimeController.java`](src/main/java/de/oberamsystems/slm/controller/SleepTimeController.java), and [`SleepTimeRestController.java`](src/main/java/de/oberamsystems/slm/controller/SleepTimeRestController.java) with `@Deprecated(since = "0.0.3-rc9", forRemoval = true)`.
5. **Schema Preservation**: Kept database table `sleeptime` and JPA entities completely intact for zero data loss until the future major release cleanup.

### Consequences & Trade-offs
- **Benefits**: Eliminates data fragmentation and ensures all new sleep logs leverage sleep stages and Four Pillars balance metrics, while preserving historical records in read-only mode.
- **Constraints**: Legacy `sleeptime` table and Java classes remain in the repository until Phase 2 removal in a future major version.

---

## ADR 026: Consistent Session Start Time Initialization & Auto-Populated Stop End Time

### Status
Accepted (v0.0.3-rc9)

### Context
In SLM, users log cognitive, sport, wellness, and leisure activities through the polymorphic `Session` hierarchy either directly upon completion or by starting an active session (`IN_PROGRESS`, `end == null`) to stop later ([ADR 011](DECISIONS.md#adr-011-sleep-tracking-unification-into-session-architecture--four-pillars-life-balance-model), [ADR 018](DECISIONS.md#adr-018-migration-of-polymorphic-session-hierarchy-to-native-postgresql-18-uuidv7)).

Previously, start and stop time initialization suffered from discrepancies:
1. Blank session models (`new CodingSession()`, etc.) had `start == null`, leaving the `<input type="datetime-local" name="start">` empty when opening "+ Log Session" in the Unified Sessions Hub ([`sessions.html`](src/main/resources/templates/sessions.html)).
2. Standalone sub-hub endpoints hardcoded arbitrary past offsets (e.g. `viewCodingSessions` defaulted to `now().minusHours(1)`, `viewWorkingSessions` defaulted to `now().minusHours(2)`).
3. When stopping an ongoing session via the finish modal (`#stopSessionModal`), the end time input was left blank with a hint "Leave blank to stamp with current time", requiring users to either leave it empty or manually enter the current time.

### Decision
1. **Entity-Level Default Initialization**:
   - Initialized `private LocalDateTime start = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES);` in [`Session.java`](src/main/java/de/oberamsystems/slm/model/Session.java). All instantiated subclasses (`CodingSession`, `WorkingSession`, `LearningSession`, `GamingSession`, `ReadingSession`, `MeditationSession`, `SportSession`, `SleepSession`, `LectureSession`) consistently inherit current-time initialization for form bindings and programmatic creation.
2. **Controller Alignment**:
   - In [`SessionController.java`](src/main/java/de/oberamsystems/slm/controller/SessionController.java), replaced past hour offsets in `viewCodingSessions` and `viewWorkingSessions` with `LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES)` and `end = null`.
   - Reinforced defensive fallback in `initializeSessionStatus`: `if (session.getStart() == null) session.setStart(LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES));`.
3. **Frontend Client-Side Pre-Filling**:
   - In [`sessions.html`](src/main/resources/templates/sessions.html), added a standard ISO datetime helper `formatLocalDateTime(date)` (`YYYY-MM-DDTHH:mm`).
   - On `#newSessionModal` `show.bs.modal`, when in create mode (`!id`), dynamically populated `input[name="start"]` with the fresh local client time across all 9 session forms and cleared `input[name="end"]`.
   - On `#stopSessionModal` `show.bs.modal` and in `setStopModalTarget(btn)`, auto-populated `#stopModalEndTime` with `formatLocalDateTime(new Date())`, updating the helper hint to clarify that the current time is pre-filled and can be fine-tuned if stopping retroactively.

### Consequences & Trade-offs
- **Benefits**:
  - Consistent user experience: opening any session creation form or stopping an active session immediately shows the current time truncated to minutes.
  - Zero cognitive friction: stopping an active session visually confirms the exact stop timestamp before submission while still allowing adjustments.
  - Full backward compatibility: Quick Stop forms submitting with null/empty `end` continue to default to `now().truncatedTo(ChronoUnit.MINUTES)`.
- **Constraints**:
  - Hibernate entity hydration immediately overwrites the field default with database column values, so persisted records are never altered.

---

## ADR 027: Academic Activity Classification, STEM Lab Support & Clean Domain Separation

### Status
Accepted (v0.0.3-rc9)

### Context
In university modules and structured educational courses, academic workloads encompass far more than passive lecture attendance. Students prepare via flipped classroom readings, complete laboratory practicals (critical in STEM disciplines like chemistry and computer engineering), solve homework problem sets, work on group term projects, and deliver oral presentations. Furthermore, lifelong learners enroll in structured adult education (massive open online courses / MOOCs on Coursera/edX or German Volkshochschule / VHS courses).

Previously:
1. `LectureSession` was strictly modeled around passive lecture listening with sequential `lectureNumber`, without categorizing whether time was spent in a lecture, lab, homework, or preparation.
2. We evaluated two architectural directions for unifying course activities with the existing `LearningItem` / `LearningSession` domain:
   - **Approach A (Intertwined Foreign Keys)**: Adding `course_id` to `learning_item` and connecting `learning_session` directly to courses.
   - **Approach B (Clean Domain Separation)**: Preserving `LearningItem` + `LearningSession` purely for self-paced, casual, or gamified skill learning (e.g. Duolingo, LeetCode, standalone vocabulary drill), while extending `Course` + `LectureSession` to model all structured, multi-session course curricula across academic universities and lifelong learning (using dedicated semester designations like `"OTHER"`, `"MOOC"`, `"VHS"`).

### Decision
We adopted **Approach B: Clean Domain Separation**:
1. **Academic Activity Type Enum (`academic_activity_type`)**:
   - Created PostgreSQL enum `academic_activity_type` with 7 values:
     - `LECTURE`: Traditional synchronous or recorded lecture.
     - `PREPARATION`: Pre-lecture reading, flipped classroom preparation, reviewing syllabus material.
     - `LEARNING`: Self-directed study, post-lecture recap, exam revision for course topics.
     - `HOMEWORK`: Problem sets, tutorial assignments, exercise sheets.
     - `LAB`: Hands-on laboratory experiments, chemistry lab practicals, hardware/software lab benches.
     - `PROJECT`: Group or individual term project work, coding milestones.
     - `PRESENTATION`: Delivering talks, seminar defenses, poster presentations.
   - Mapped in Java via [`LectureActivityType.java`](src/main/java/de/oberamsystems/slm/model/LectureActivityType.java) with human-readable labels, Bootstrap Icons, and contextual badge styles.
2. **Entity Enhancement & Backward Compatibility**:
   - Extended [`LectureSession.java`](src/main/java/de/oberamsystems/slm/model/LectureSession.java) with `activityType = LectureActivityType.LECTURE`.
   - Added column `activity_type academic_activity_type NOT NULL DEFAULT 'LECTURE'` with index `idx_lecture_session_activity_type` in [`migration_2026-10-23_1.sql`](src/main/resources/migration_2026-10-23_1.sql) and synchronized baseline schemas ([`tables.sql`](src/main/resources/tables.sql), [`init.sql`](init.sql), [`src/test/resources/schema-init.sql`](src/test/resources/schema-init.sql)).
3. **ECTS Workload Progress Analytics**:
   - In [`Course.java`](src/main/java/de/oberamsystems/slm/model/Course.java), added `getTargetWorkloadHours()` ($ECTS \times 30\text{h}$) and `isNonAcademicCourse()`.
   - In [`AcademicController.java`](src/main/java/de/oberamsystems/slm/controller/AcademicController.java), computed total net duration, progress percentage against target workload, and breakdown of time and counts per activity type.
4. **Direct Course Activity Logging & UI Filtering**:
   - Added `POST /courses/{courseId}/sessions` endpoint to log any activity directly from the course detail view.
   - In [`course-detail.html`](src/main/resources/templates/course-detail.html), integrated an ECTS Workload Progress card, activity breakdown badges, instant client-side activity filter pills, and `#logSessionModal`.
   - In [`sessions.html`](src/main/resources/templates/sessions.html), added activity type selection to `#form-lecture` and activity badges with icons to the table row rendering.
5. **Lifelong & Non-Academic Course Support**:
   - Supported courses without fixed academic semesters or ECTS (e.g. MOOCs on Coursera/edX or Volkshochschulkurse) using semester tags `"OTHER"`, `"MOOC"`, `"VHS"`, gracefully categorized at the bottom of descending semester views via [`SemesterComparator.java`](src/main/java/de/oberamsystems/slm/util/SemesterComparator.java).
6. **MCP Tooling**:
   - Extended `McpAcademicTools.logLectureSession` with optional `activityType` parameter.

### Consequences & Trade-offs
- **Benefits**:
  - High fidelity tracking for university degrees, flipped classroom models, and laboratory STEM disciplines.
  - Zero schema pollution: `learning_item` and `lecture_session` maintain clean domain invariants without sparse nullable foreign keys.
  - Complete ECTS progress tracking gives students immediate visibility into remaining semester effort.
- **Constraints**:
  - Unstructured/self-paced apps (e.g. Duolingo) remain logged under `LearningItem` / `LearningSession` and do not appear in course workload totals.

---

## ADR 028: Car-Related Expense Tracking, Spritmonitor Taxonomy, and Lifecycle TCO & Multi-Vehicle Comparison Analytics (€/100km)

### Status
Accepted (v0.0.3-rc10)

### Context
Vehicle tracking in SLM previously captured refueling events (`Refueling`) and vehicle specifications (`Car`), but suffered from several limitations:
1. Non-fuel operating expenses (insurance, taxes, maintenance, inspections, repairs, tolls, parking, charging base fees, etc.) could not be tracked.
2. Vehicles lacked forward-looking lifecycle parameters (`targetSellDate` and `residualValue`), making real-world Total Cost of Ownership (TCO) and €/100km calculation impossible.
3. Users could not perform head-to-head comparisons between vehicles (e.g. ICE vs. EV) across ownership horizons with interactive annual mileage adjustments.

### Decision
1. **Spritmonitor.de Expense Taxonomy (`car_expense_type`)**:
   - Implemented all 23 official Spritmonitor.de categories as a PostgreSQL enum `car_expense_type` and Java enum `CarExpenseType` using clean, idiomatic English identifiers:
     `MAINTENANCE`, `REPAIR`, `TIRE_CHANGE`, `OIL_CHANGE`, `INSURANCE`, `TAX`, `INSPECTION`, `TUNING`, `ACCESSORIES`, `PURCHASE_PRICE`, `OTHER`, `CARE`, `LEASING_RATE`, `REGISTRATION`, `FINANCING_RATE`, `REFUND`, `FINE`, `PARKING_FEE`, `TOLL`, `SPARE_PARTS`, `CHARGING_BASE_FEE`, `DIGITAL_SERVICES`, `GHG_QUOTA`.
   - Categories `REFUND` (16, Erstattung) and `GHG_QUOTA` (23, THG-Prämie) are modeled with `isCredit() = true`, allowing positive amount inputs while automatically reducing net TCO in financial calculations.
2. **Database Schema & Migration**:
   - Added `target_sell_date DATE` and `residual_value NUMERIC(10, 2)` to `car`.
   - Created table `car_expense` with native UUIDv7 primary key, foreign key to `car`, `expense_type`, `expense_date`, `odometer`, `amount`, `title`, and `note`.
   - Synchronized baseline schemas (`tables.sql`, `enums.sql`, `init.sql`, `schema-init.sql`) and authored transactional migration `migration_2026-10-23_2.sql`.
3. **Triple-Tab Vehicle Expenses Hub (`/car-expenses`)**:
   - **Tab 1 (Expenses Log)**: Complete expense history with vehicle filter, category badges, "+ Add Expense" modal, and deletion.
   - **Tab 2 (Expense Analytics & €/100km)**: Computes realized and projected TCO ($\text{Depreciation} + \text{Fuel} + \text{Operating Expenses} - \text{Credits}$), price per 100 km (€/100km), component breakdowns, Billboard.js donut chart ("TCO torus"), and an inline form to adjust lifecycle parameters directly. Fixed initial render dimensions by hooking into Bootstrap `shown.bs.tab` events with explicit SVG bounding constraints.
   - **Tab 3 (Vehicle Comparison)**: Enables side-by-side multi-year cost trajectory comparison between two vehicles (Car A vs Car B) via a Billboard.js line chart ($X = \text{Years } 1..10, Y = \text{Total Cost } €$). Integrates an interactive annual mileage slider styled with **noUiSlider** (default 10,000 km) that dynamically recalculates trajectories on the client in real-time. Detects break-even year when curves intersect.
   - **Decoupled Fuel & Energy Economics**:
     - Fuel type (`ELECTRIC`, `DIESEL`, `SUPER_E10`, etc.) is inferred **strictly from recorded refuelings** (`refueling.getFuelType()`), never guessed by car or model names.
     - Decouples unit economics: $\text{Fuel Cost per km} = \frac{\text{Weighted Avg Consumption}}{100} \times \text{Weighted Avg Price per Unit}$ ($€/L$ or $€/kWh$, $L/100km$ or $kWh/100km$).
     - Renders a dedicated side-by-side fuel efficiency comparison card dynamically syncing annual fuel spend to the distance slider.
4. **Security & MCP Integration**:
   - Whitelisted `/car-expenses` and `/car-expenses/**` in `SecurityConfig`.
   - Added MCP tools in `McpVehicleTools`: `getCarExpenses`, `logCarExpense`, and `updateVehicleLifecycleParameters`.

### Consequences & Trade-offs
- **Benefits**:
  - Full transparency over total mobility costs and realistic cost per kilometer.
  - Accurately captures dramatic operational cost differences between electric vehicles and combustion engines.
  - Interactive comparison tool enables data-driven vehicle acquisition decisions (e.g. evaluating whether lower running costs of an EV offset a higher purchase price).
  - Native integration with standard Spritmonitor categories ensures future CSV import compatibility.
- **Constraints**:
  - Requires estimating `residualValue` and `targetSellDate` for prospective vehicles to yield accurate projected trajectories.

---

## ADR 029: Universal PostgreSQL TIMESTAMPTZ Migration & Daylight Saving Time (Europe/Berlin) Integrity

### Status
Accepted (v0.0.3-rc12)

### Context
SLM previously used unqualified SQL `TIMESTAMP` (`timestamp without time zone`) across 16 tables and 25 date-time columns. Unqualified timestamps present critical architectural flaws in temporal arithmetic, cross-system integrations, and seasonal transitions:
1. **Daylight Saving Time (DST) Distortion**: In `Europe/Berlin` (CET/CEST), clocks spring forward 1 hour in March (02:00 -> 03:00) and fall back 1 hour in October (03:00 -> 02:00). Unqualified `TIMESTAMP` differences (`endtime - starttime`) perform purely arithmetic wall-clock subtraction, ignoring DST jumps. A sleep or work session spanning the spring transition from 23:00 to 07:00 was incorrectly computed as 8 hours instead of the physical 7 hours, while the fall transition was computed as 8 hours instead of 9 hours.
2. **PostgreSQL Generated Columns**: Columns such as `duration`, `net_duration`, `travel_duration`, `complete_duration`, and `sleeptime` are computed at the database level using `GENERATED ALWAYS AS (endtime - starttime) STORED`. With `TIMESTAMP`, generated intervals reflected distorted naive differences.
3. **Hibernate & Multi-Tier Timezone Ambiguity**: Without explicit timezone binding, JDBC drivers interpret timestamps according to host OS timezone, creating drift across Docker containers, developer environments, and remote databases.

### Decision
1. **Universal Migration to `TIMESTAMPTZ`**:
   - Migrated all 16 tables and 25 date-time columns to `TIMESTAMPTZ` (`TIMESTAMP WITH TIME ZONE`) in [`tables.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/tables.sql), [`init.sql`](file:///home/simon/code/eclipse/slm/init.sql), and [`schema-init.sql`](file:///home/simon/code/eclipse/slm/src/test/resources/schema-init.sql).
   - Tables affected: `session`, `appointment`, `calendar`, `train_trip`, `train_trip2`, `activity`, `sleeptime`, `car_trip`, `learning_item`, `habit_entry`, `course`, `lecture_note`, `refueling`, `station`, `charging_point`, and `car_expense`.
   - Updated trigger functions (e.g. `check_sleep_session_duration()`) to declare `TIMESTAMPTZ` local variables.
2. **Daylight Saving Time & Europe/Berlin Default**:
   - Enforced `Europe/Berlin` as authoritative application and database default time zone:
     - Spring configuration: `spring.jpa.properties.hibernate.jdbc.time_zone=Europe/Berlin` in `application.properties`.
     - Application initialization: `TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"))` in `SlmApplication.java`.
     - Container environments: `TZ=Europe/Berlin` and `PGTZ=Europe/Berlin` on both `app` and `db` services in `docker-compose.yml`.
3. **Atomic Transactional Migration Script (`migration_2026-10-24_2.sql`)**:
   - Wrapped in atomic `BEGIN; ... COMMIT;`.
   - Safely handles PostgreSQL's restriction on altering column types used in generated column expressions by dropping dependent generated columns (`duration`, `net_duration`, `travel_duration`, `complete_duration`, `sleeptime`), altering all timestamp columns using `USING col AT TIME ZONE 'Europe/Berlin'`, and restoring generated columns.
4. **Entity Model & Java Compatibility**:
   - Maintained `LocalDateTime` on Java entity models while adding `@Column(columnDefinition = "TIMESTAMPTZ")` annotations.
   - Retaining `LocalDateTime` guarantees zero friction with HTML5 `<input type="datetime-local">`, Spring MVC `@DateTimeFormat`, and Thymeleaf forms while Hibernate's `hibernate.jdbc.time_zone` delegates timezone normalization to PostgreSQL.
5. **End-to-End Precision Verification**:
   - Created comprehensive integration test suite [`DateTimePrecisionIT.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/DateTimePrecisionIT.java) verifying:
     - Spring DST cutover (+1h clock jump) yields exact physical 7h duration for an overnight session.
     - Fall DST cutover (-1h clock jump) yields exact physical 9h duration for an overnight session.
     - Generated column durations on `session`, `sleeptime`, and `appointment` reflect UTC-based physical duration.
     - Exact wall-clock `LocalDateTime` preservation upon round-trip persistence and cache eviction.

### Consequences & Trade-offs
- **Benefits**:
  - Physically accurate time and duration calculations guaranteed at the database level across all DST switches.
  - Consistent timezone handling across host, Docker, JVM, and database layers.
  - Zero disruption to existing web controllers and UI templates.
- **Constraints**:
  - Legacy PostgreSQL databases must apply `migration_2026-10-24_2.sql` inside a transaction.

---

## ADR 030: Complete Migration to OffsetDateTime and Dynamic ZoneId Resolution for TIMESTAMPTZ Integration

### Status
Accepted (v0.0.3-rc14)

### Context
In [ADR 029](#adr-029-universal-postgresql-timestamptz-migration--daylight-saving-time-europeberlin-integrity), the database schema was fully migrated from unqualified `TIMESTAMP` to `TIMESTAMPTZ` (`TIMESTAMP WITH TIME ZONE`). However, the Java domain model initially retained `java.time.LocalDateTime`. This hybrid state introduced several technical and architectural challenges:
1. **Type Impedance Mismatch & DTO Projection Failures**:
   - PostgreSQL `TIMESTAMPTZ` is specified in JDBC 4.2 to map natively to `java.time.OffsetDateTime` (or `java.time.Instant`), not `LocalDateTime`.
   - Native SQL queries, window functions, and Hibernate 7 `NativeQueryConstructorTransformer` projected database timestamps as JDBC `Instant` / `OffsetDateTime`, triggering runtime `ClassCastException` (`Cannot cast java.time.Instant to java.time.LocalDateTime`, as encountered on `/last-done-habit-entries`).
2. **Physical Time & DST Calculation Precision**:
   - `LocalDateTime` calculates pure wall-clock differences, ignoring daylight saving transitions. In `Europe/Berlin`, calculating `Duration.between` over the spring clock jump resulted in an inexact 8h instead of the physical 7h.
   - During the fall cutover (03:00 -> 02:00), `LocalDateTime` cannot distinguish whether an event took place in `+02:00` or `+01:00`.
3. **API & Spring AI MCP Timezone Ambiguity**:
   - Exposing `LocalDateTime` over REST APIs or Spring AI Model Context Protocol (MCP) tools transmitted naive ISO strings (e.g. `2026-10-24T14:30:00`), leaving consumers and LLM agents to speculate on the active timezone offset.
4. **Hardcoded Timezone Literal Anti-Pattern**:
   - Hardcoding `"Europe/Berlin"` string literals in business logic violated maintainability and configurable deployment principles.

### Decision
We adopt **Option A: Full Domain Migration to `OffsetDateTime` paired with dynamic `ZoneId` resolution via `TimeZoneConfig`**:

1. **Comprehensive Model & Repository Migration**:
   - Migrated all timestamp fields across all 16 domain entities and DTOs from `LocalDateTime` to `java.time.OffsetDateTime`:
     - [`Session.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Session.java) (`start`, `end`, `stop()`)
     - [`Appointment.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Appointment.java) (`departure`, `arrival`, `start`, `end`, `arrivalHome`)
     - [`CalendarEvent.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/CalendarEvent.java) (`start`, `end`)
     - [`TrainTrip.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/TrainTrip.java), [`TrainTrip2.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/TrainTrip2.java) (`departure`, `arrival`)
     - [`Activity.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Activity.java) (`start`, `end`)
     - [`SleepTime.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/SleepTime.java), [`SleepSession.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/SleepSession.java) (`start`, `end`)
     - [`CarTrip.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/CarTrip.java) (`departure`, `arrival`)
     - [`LearningItem.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/LearningItem.java) (`lastPracticed`)
     - [`HabitEntry.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/HabitEntry.java), [`LastDoneHabitEntry.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/LastDoneHabitEntry.java) (`lastDone`)
     - [`Course.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Course.java) (`examDate`), [`LectureNote.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/LectureNote.java) (`noteDate`)
     - [`Refueling.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Refueling.java), [`Station.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Station.java), [`ChargingPoint.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/ChargingPoint.java) (`refuelingDate`, `firstUsed`, `lastUsed`)
     - [`CarExpense.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/CarExpense.java) (`expenseDate`)
   - Updated all repository query methods, derived queries, and `@Param` parameters across [`SessionRepository.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/SessionRepository.java), [`CalendarEventRepository.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/CalendarEventRepository.java), [`CourseRepository.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/CourseRepository.java), [`TrainTripRepository.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/TrainTripRepository.java), [`TrainTrip2Repository.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/TrainTrip2Repository.java), [`ActivityRepository.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/ActivityRepository.java), [`AppointmentRepository.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/AppointmentRepository.java), [`SportSessionRepository.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/SportSessionRepository.java), [`SleepTimeRepository.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/SleepTimeRepository.java), [`SleepSessionRepository.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/SleepSessionRepository.java), and [`MeditationSessionRepository.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/MeditationSessionRepository.java).
   - Maintained `LocalDate` on pure dates without time components (`Human.birthday`, `Contract.startDate`, `Contract.endDate`, `Car.purchaseDate`, `Car.targetSellDate`).

2. **HTML5 `<input type="datetime-local">` Transparent Converter Layer**:
   - HTML5 datetime-local inputs submit strings in `yyyy-MM-dd'T'HH:mm` format without timezone offsets.
   - Implemented bidirectional Spring MVC converters:
     - [`StringToOffsetDateTimeConverter.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/converter/StringToOffsetDateTimeConverter.java): Parses standard ISO-8601 offset strings directly, and falls back to parsing local datetime strings by resolving the active application offset via `TimeZoneConfig.getZoneId()`.
     - [`OffsetDateTimeToStringConverter.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/converter/OffsetDateTimeToStringConverter.java): Formats `OffsetDateTime` into `yyyy-MM-dd'T'HH:mm` in the configured timezone for pre-populating HTML5 datetime-local form inputs.
     - Registered in [`ConverterConfig.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/ConverterConfig.java) without redundant `@Component` annotations to prevent `BeanDefinitionOverrideException`.

3. **Dynamic Timezone Resolution without Hardcoded Literals**:
   - Centralized timezone binding in [`TimeZoneConfig.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/config/TimeZoneConfig.java) reading `@Value("${spring.jpa.properties.hibernate.jdbc.time_zone:Europe/Berlin}")`.
   - All `now()` invocations across controllers, services, schedulers, and tests strictly utilize `OffsetDateTime.now(TimeZoneConfig.getZoneId())`.
   - Zero hardcoded `"Europe/Berlin"` strings exist in business logic.

4. **Spring AI Model Context Protocol (MCP) & REST Alignment**:
   - Updated all MCP tools across [`McpAcademicTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpAcademicTools.java), [`McpMedicalTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpMedicalTools.java), [`McpSessionTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpSessionTools.java), [`McpVehicleTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpVehicleTools.java), and [`McpWellnessTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpWellnessTools.java) to accept and return `OffsetDateTime`.
   - Produces unambiguous ISO-8601 strings with offsets (e.g. `2026-10-24T14:30:00+02:00`), ensuring LLM clients and third-party integrations interpret exact physical moments without locale guesswork.

5. **Utilities & Serialization**:
   - Modernized [`Utils.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/utils/Utils.java) with `OffsetDateTimeToString(OffsetDateTime)` and an overloaded `LocalDateTimeToString(OffsetDateTime)` bridge.
   - Updated [`SpritmonitorCsvService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/SpritmonitorCsvService.java) to parse German date strings directly to `OffsetDateTime` via `TimeZoneConfig.getZoneId()`.

### Consequences & Trade-offs
- **Benefits**:
  - **100% JDBC 4.2 & Hibernate Specification Harmony**: Native SQL queries and projection transformers seamlessly map timestamps without custom object casting or reflection hacks.
  - **Physical Duration Accuracy**: `Duration.between` calculates exact epoch seconds, guaranteeing accurate sleep, work, and exercise metrics across seasonal clock changes.
  - **Full Temporal Order Preservation**: Disambiguates timestamps occurring during the ambiguous 02:00-03:00 fall fallback hour.
  - **API Standardization**: Clean ISO-8601 output across MCP tools and REST endpoints.
- **Constraints**:
  - HTML5 datetime-local form inputs do not supply timezone offsets; the application must consistently supply the configured `ZoneId` through global converters.

---

## ADR 031: UAV / Drone & Flight Tracking with PostGIS Geodesics and OffsetDateTime Interval Duration

### Status
Accepted (v0.0.3-rc15)

### Context
SLM tracks mobility and transit assets including cars, refuelings, train journeys, and routes. Personal aviation and Unmanned Aerial Vehicles (UAVs / drones) were unrepresented:
1. **EU UAS Regulation Compliance**: EU Regulations 2019/945 and 2019/947 classify open-category drones into five standardized classes (`C0`, `C1`, `C2`, `C3`, `C4`) based on maximum takeoff mass (MTOM) and operational constraints. The system needed structured categorization, weight in grams, purchase tracking, and operator e-ID management.
2. **Flight Telemetry & Geodesics**: Drone flights require precise temporal tracking (`start` and `end` with timezone semantics), exact physical duration, takeoff and landing coordinates (WGS84 lat/lon), max altitude, and straight-line air distance.
3. **Hardware Provenance**: UAVs involve both manufacturers (e.g. DJI, Autel) and vendors (point of sale / retailer), requiring explicit relational tracking.

### Decision
1. **Native UUIDv7 & Domain Modeling**:
   - Implemented [`Drone`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Drone.java) with `id UUID PRIMARY KEY DEFAULT uuidv7()`, `name`, `modelName`, `category` (`drone_category` enum: `C0`, `C1`, `C2`, `C3`, `C4`), `weightGrams`, `buyDate` (`LocalDate`), `serialNumber`, `uasOperatorId`, `purchasePrice`, and `Manufacturer` and `Vendor` relationships.
   - Implemented [`DroneFlight`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/DroneFlight.java) with `id UUID PRIMARY KEY DEFAULT uuidv7()`, `starttime` and `endtime` as `OffsetDateTime` (`TIMESTAMPTZ`), and text notes.
2. **Database-Computed Interval Duration & PostGIS Geodesics**:
   - `duration INTERVAL GENERATED ALWAYS AS (endtime - starttime) STORED` mapped with Hibernate's `PostgreSQLIntervalType`.
   - PostGIS geography points `start_geom` and `landing_geom` (`geography(Point, 4326)`) generated automatically from `latitude` and `longitude` with GIST spatial indices.
   - Straight-line air distance generated directly in the database:
     `air_distance DOUBLE PRECISION GENERATED ALWAYS AS (CASE WHEN start_latitude IS NOT NULL AND landing_latitude IS NOT NULL THEN ST_Distance(start_geom, landing_geom) ELSE NULL END) STORED`.
3. **Web UI & Spring AI Automation**:
   - Built dedicated views [`drones.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/drones.html) and [`drone-flights.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/drone-flights.html) with Leaflet interactive coordinate maps and HTML5 `<input type="datetime-local">` form binding.
   - Exposed Spring AI MCP tools in [`McpDroneTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpDroneTools.java) (`listDrones`, `registerDrone`, `logDroneFlight`, `listDroneFlights`).

### Consequences & Trade-offs
- **Benefits**:
  - Exact geodesic flight distances computed transparently by PostGIS on ellipsoidal coordinates (WGS84).
  - High performance via native UUIDv7 sequential B-tree indexing.
  - Full EU UAS regulatory alignment across class categories.
- **Constraints**:
  - PostGIS spatial extension must be active (guaranteed by standard SLM baseline).

---

## ADR 032: Global JPA AttributeConverter for PostgreSQL TIMESTAMPTZ to Local OffsetDateTime Projection

### Status
Accepted (v0.0.3-rc16)

### Context
Following the full domain migration to `java.time.OffsetDateTime` (ADR 030) and the seasonal Daylight Saving Time (DST) transition in Europe/Berlin on Sunday, October 25, 2026 (03:00 CEST -> 02:00 CET), timestamps displayed across read-only UI views (sessions, activities, appointments, car trips) appeared off by exactly 1 hour (showing `13:00` instead of `14:00`).

The root cause stemmed from how PostgreSQL and PostgreSQL JDBC handle `TIMESTAMPTZ`:
1. **PostgreSQL UTC Normalization**: Unlike Oracle, PostgreSQL does not store the original timezone offset or region name in `TIMESTAMPTZ` columns; it normalizes all timestamps to UTC microseconds on write (`14:00+01:00` -> `13:00:00 UTC`).
2. **PostgreSQL JDBC & Hibernate Retrieval**: When Hibernate loads an entity with an `OffsetDateTime` field mapped to `TIMESTAMPTZ`, `pgjdbc` (`ResultSet.getObject(col, OffsetDateTime.class)`) returns an `OffsetDateTime` representing the UTC instant with offset `Z` (`+00:00`) (e.g. `2026-10-26T13:00Z`).
3. **Thymeleaf & View Formatting**: Read-only views, table cells, and cards use `${#temporals.format(s.start, 'HH:mm')}`, which formats the raw `OffsetDateTime` without timezone conversion. In winter (CET = UTC+1), raw UTC is 1 hour behind local wall-clock time (`14:00 CET = 13:00 UTC`), resulting in an apparent 1-hour time lag.
4. While HTML form inputs were already protected by [`OffsetDateTimeToStringConverter.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/converter/OffsetDateTimeToStringConverter.java), entity getters, Thymeleaf `#temporals.format`, and [`Utils.OffsetDateTimeToString`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/utils/Utils.java) operated directly on raw UTC entity fields.

### Decision
We implement a **Global JPA AttributeConverter paired with defensive utility formatting**:

1. **Global JPA Attribute Converter (`autoApply = true`)**:
   - Created [`OffsetDateTimeAttributeConverter.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/converter/OffsetDateTimeAttributeConverter.java) implementing `jakarta.persistence.AttributeConverter<OffsetDateTime, OffsetDateTime>` marked with `@Converter(autoApply = true)`.
   - **`convertToDatabaseColumn`**: Passes the `OffsetDateTime` to JDBC for storage as PostgreSQL UTC `TIMESTAMPTZ`.
   - **`convertToEntityAttribute`**: Automatically projects the database's UTC `OffsetDateTime` to the configured application timezone using:
     ```java
     dbData.atZoneSameInstant(TimeZoneConfig.getZoneId()).toOffsetDateTime()
     ```
   - Automatically applies to all `OffsetDateTime` entity attributes across all 16 domain entities without modifying database schemas or template files.
   - Because `ZoneId.of("Europe/Berlin")` incorporates complete historical and future DST transitions, timestamps recorded in summer receive `+02:00` with the summer hour, and timestamps in winter receive `+01:00` with the winter hour.

2. **Defensive Utility Formatting**:
   - Updated [`Utils.OffsetDateTimeToString(OffsetDateTime odt)`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/utils/Utils.java) to apply `odt.atZoneSameInstant(TimeZoneConfig.getZoneId())` defensively before formatting, ensuring unmanaged UTC instances are projected to local time.

3. **Integration Test Verification**:
   - Enhanced [`DateTimePrecisionIT.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/DateTimePrecisionIT.java) with explicit assertions verifying that wall-clock local hours (23:00, 07:00, 14:00) and seasonal offsets (`+01:00` CET vs `+02:00` CEST) are preserved across PostgreSQL round-trips for both spring and fall DST transitions.
   - Added unit test coverage in [`UtilsTest.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/utils/UtilsTest.java) verifying UTC instant projection.

### Consequences & Trade-offs
- **Benefits**:
  - **Zero Template Modifications**: Fixes all 50+ Thymeleaf templates and UI views instantly without editing HTML files.
  - **Entity Model Purity**: Entity getters (`s.getStart()`) in Java memory always carry the correct local seasonal offset (`+01:00` in winter, `+02:00` in summer).
  - **Database & Trigger Invariant**: Preserves standard PostgreSQL `TIMESTAMPTZ` UTC storage and native database duration interval triggers `(endtime - starttime)`.
  - **Dynamic Configuration**: Fully respects `TimeZoneConfig.getZoneId()` dynamically bound to `spring.jpa.properties.hibernate.jdbc.time_zone` with zero hardcoded literals.
- **Constraints**:
  - Direct native SQL queries bypassing JPA entity mapping (e.g. raw `Object[]` results) must continue to use explicit constructor conversion (as in `LastDoneHabitEntry`).

## ADR 033: Universal Null-Safety Architecture via JSpecify (@NullMarked, @Nullable) and Uber NullAway Static Enforcement

### Status
Accepted (v0.0.3-rc16)

### Context
Prior to this architectural migration, the codebase lacked a unified nullability contract. In standard Java, all object references are nullable by default, which frequently hid potential `NullPointerException` (NPE) bugs, unsafe map retrievals (e.g., auto-unboxing `null` values into primitives or durations), and inconsistent entity lifecycle assumptions (e.g., whether JPA entity IDs or optional foreign keys could be passed as `null` to repository finders or setters).

Furthermore, while some parts of the framework utilized Spring's `@Nullable`, there was no static analysis tooling in the compiler toolchain to enforce null safety at build time.

### Decision
We introduce a comprehensive, static compile-time null-safety architecture based on **JSpecify** and **Uber NullAway**:

1. **JSpecify as the Standard Annotation Platform (`org.jspecify:jspecify:1.0.0`)**:
   - Adopted JSpecify (`org.jspecify.annotations.Nullable`, `@org.jspecify.annotations.NullMarked`) as the single authoritative nullability specification across the entire codebase, superseding Spring's or other third-party annotations.
   - Configured `@NullMarked` at the root package level in [`package-info.java`](src/main/java/de/oberamsystems/slm/package-info.java) (`package de.oberamsystems.slm;`). This establishes **non-null by default** semantics across all classes, methods, return values, parameters, and fields within the application.

2. **Explicit Nullability on Domain Entities & Accessors**:
   - All auto-generated surrogate keys (`@Nullable Long id`, `@Nullable UUID id`) and optional domain attributes (e.g. `end` timestamp on active sessions, `calculatedConsumption`, `notes`, optional relations) are explicitly marked with `@Nullable`.
   - All corresponding getters, setters, and constructors across all 40+ domain entities are updated to accept and return `@Nullable` types where appropriate.

3. **Compiler Integration with Uber NullAway (`0.14.3`)**:
   - Added `com.uber.nullaway:nullaway:0.14.3` annotation processor and ErrorProne `2.51.0` compiler options in [`build.gradle`](build.gradle):
     ```groovy
     options.errorprone {
       check("NullAway", CheckSeverity.WARN)
       option("NullAway:AnnotatedPackages", "de.oberamsystems")
       option("NullAway:AcknowledgeRestrictiveAnnotations", "true")
       option("NullAway:CustomNullableAnnotations", "org.jspecify.annotations.Nullable")
     }
     ```
   - Targeted ErrorProne specifically to production compilation (`compileJava`) while disabling it on test suites (`compileTestJava`) to permit intentional assertion testing of `null` and boundary conditions.

4. **Defensive Logic & Actual Bug Remediation**:
   - Remediated actual NPE bugs discovered by static analysis:
     - Map lookup null safety in [`AcademicController.java`](src/main/java/de/oberamsystems/slm/controller/AcademicController.java) (`getOrDefault(type, Duration.ZERO)`) and [`CarExpenseController.java`](src/main/java/de/oberamsystems/slm/controller/CarExpenseController.java) (`getOrDefault(exp.getExpenseType(), BigDecimal.ZERO)`).
     - Guarded `startLongitude` and `landingLongitude` null checks in [`DroneFlight.java`](src/main/java/de/oberamsystems/slm/model/DroneFlight.java#L184) prior to coordinate unboxing.
     - Safe String-to-OffsetDateTime parsing and fallback resolution across all Spring AI MCP tools ([`McpDroneTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpDroneTools.java), [`McpMedicalTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpMedicalTools.java), [`McpSessionTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpSessionTools.java), [`McpVehicleTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpVehicleTools.java), [`McpWellnessTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpWellnessTools.java)).

### Consequences & Trade-offs
- **Benefits**:
  - **Zero NullAway Warnings**: The entire production codebase compiles cleanly with 0 NullAway warnings.
  - **Compile-Time NPE Elimination**: Any attempt to dereference a potentially null expression or pass `null` into a non-null contract is immediately flagged by the compiler before runtime.
  - **Industry Standard**: Conforms to the official JSpecify standard endorsed by Java ecosystem leaders.
- **Constraints**:
  - Developers and AI agents must annotate any new optional entity fields or method parameters with `@Nullable`, as `@NullMarked` assumes non-null by default throughout `de.oberamsystems.slm`.

## ADR 034: Modal Train Trip Line Association, Inlined Reactive Station Filtering & Post-Redirect-Get Lifecycle

### Status
Accepted (v0.0.3-rc17)

### Context
When logging rail journeys (`TrainTrip2`) via the modal interface on `/train-trips`:
1. **Form-Binding Disconnect & Validation Failure**:
   - The modal line dropdown used `name="lineId"`, whereas `TrainTrip2` binds to `private TrainLine line;` without a scalar `lineId` setter.
   - When submitted, `tt.getLine()` was left `null`. Furthermore, retrieving the line via `lineRepo.getReferenceById(effectiveLineId)` outside a transaction produced an uninitialized proxy that failed validation checks (`"Train line is required."`).
   - Saving an update for an existing trip (`id > 0`) called `repo.save(tt)` on a detached transient model, risking data loss or issues with generated PostgreSQL `interval` duration columns.
   - The controller returned the view `"train-trips"` directly on POST rather than redirecting, breaking the Post-Redirect-Get (PRG) pattern.
2. **Unfiltered Station Selection**:
   - The origin and destination station dropdowns showed all global stations in the database rather than only stations belonging to the selected train line (`line_station`).
   - Changing the train line did not dynamically update or filter the available station options.

### Decision
1. **Inlined Reactive Station Dictionary (`lineStationsMap`)**:
   - In [`TrainTripController2.java`](src/main/java/de/oberamsystems/slm/controller/TrainTripController2.java), assemble a `Map<String, List<Map<String, Object>>>` where keys are line IDs and values are station dictionaries (`id`, `ds100`, `name`), sorted alphabetically by station name (`name ASC`, following `AGENTS.md` Rule 8.4).
   - In [`train-trips.html`](src/main/resources/templates/train-trips.html), safely inline this dictionary using Thymeleaf JavaScript inlining (`const lineStationsMap = /*[[${lineStationsMap}]]*/ {};`).
   - On line selection change or modal opening, `updateStationDropdowns(lineId, originId, destId)` dynamically updates the origin and destination `<select>` elements instantly with zero network round trips and no layout flicker.
2. **Robust Multi-Parameter Binding & Entity Resolution**:
   - Updated the form input to `name="line"` and configured `submitTrainTrips` to resolve the line and stations defensively via `lineRepo.findById(effectiveLineId)` and `stationRepo.findById(...)`.
3. **Managed Entity Update Pattern**:
   - When updating an existing trip (`id > 0 && repo.existsById(id)`), the controller loads the managed persistent entity, updates its attributes, and saves it. For new trips, `id` is cleared and saved cleanly.
4. **Post-Redirect-Get (PRG) Pattern**:
   - On successful save, the controller redirects to `"redirect:/train-trips"`, preventing double-submission warnings and aligning with the rest of the application.

### Consequences & Trade-offs
- **Benefits**:
  - Instantaneous client-side filtering without network lag or asynchronous spinners.
  - Strict domain integrity: users can only select origin and destination stations that belong to the chosen train line.
  - Reliable persistence: train trips are saved with their line, origin, and destination properly associated.
  - Clean PRG browser lifecycle.
- **Constraints**:
  - When associating new stations with a line in `/train-stations`, the line-station relationship in `line_station` must be established so the station appears in the filtered dropdown for that line.

## ADR 035: Gift Management Architecture (UUIDv7, Native PostgreSQL Enums, Modal-First Budget Tracking & MCP Tools)

### Status
Accepted (v0.0.3-rc19)

### Context
SLM already tracks personal contacts (`Human`), recurring milestones (`HumanEvent`), and retail vendors (`Vendor`), but lacked a dedicated module to plan, budget, and track gifts across recurring occasions such as Christmas, birthdays, and anniversaries—as well as logging gifts received from contacts.

### Decision
1. **Domain Model & Native PostgreSQL Enums**:
   - Added [`Gift.java`](src/main/java/de/oberamsystems/slm/model/Gift.java) (`gift` table) as a mutable JavaBean entity (ADR 002) with native PostgreSQL 18 UUIDv7 primary keys (`DEFAULT uuidv7()` / `@UuidGenerator(style = Style.VERSION_7)`) and JSpecify `@Nullable` annotations.
   - Introduced three PostgreSQL ENUMs (`gift_direction`, `gift_occasion`, `gift_status`) capturing bidirectional tracking (`GIVEN` / `RECEIVED`), 13 standard occasions (`CHRISTMAS`, `BIRTHDAY`, `ANNIVERSARY`, etc.), and an 8-stage lifecycle (`IDEA` → `PLANNED` → `ORDERED` → `BOUGHT` → `WRAPPED` → `GIVEN`, plus `RECEIVED` and `CANCELLED`).
   - Linked `Gift` to `Human` (required recipient/giver), optional `HumanEvent` (linked birthday/anniversary milestone), and optional `Vendor`.
2. **Modal-First UI, KPI Strip & One-Click Status Progression**:
   - Implemented [`GiftController.java`](src/main/java/de/oberamsystems/slm/controller/GiftController.java) and [`gifts.html`](src/main/resources/templates/gifts.html) following ADR 024 (dual-purpose Add/Edit modal with PRG redirects), multi-dimensional filtering (direction, occasion, year, status, contact), real-time Spend vs. Budget KPIs, and one-click status advancement (`POST /gifts/{id}/status`) that auto-fills `purchaseDate` upon reaching `BOUGHT`.
   - Integrated navigation cards and per-contact deep links (`/gifts?humanId={id}`) into [`human-management.html`](src/main/resources/templates/human-management.html) and [`humans.html`](src/main/resources/templates/humans.html).
3. **MCP Tooling & Transactional Migration**:
   - Exposed `getGifts`, `createGift`, and `updateGiftStatus` via [`McpGiftTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpGiftTools.java) registered in [`McpServerConfig.java`](src/main/java/de/oberamsystems/slm/mcp/McpServerConfig.java).
   - Synchronized all baseline schemas (`enums.sql`, `tables.sql`, `init.sql`, `schema-init.sql`) and authored transactional migration [`migration_2026-12-02.sql`](src/main/resources/migration_2026-12-02.sql).

### Consequences & Trade-offs
- **Benefits**:
  - End-to-end seasonal gift planning (e.g. "Christmas 2026") with budget vs. spend visibility and zero duplicate-entry risk via PRG.
  - Seamless integration with existing Contacts, Life Events, Vendors, and Spring AI MCP tools.
- **Constraints**:
  - Existing production/local databases must apply `migration_2026-12-02.sql` prior to accessing `/gifts`.

## ADR 036: Romantic Dates Management Architecture (UUIDv7, Significance Level vs. Rating, Generated Interval Duration & MCP Tools)

### Status
Accepted (v0.0.3-rc21)

### Context
Under Human Management, SLM already tracks contacts (`Human`), recurring milestones (`HumanEvent`), gifts (`Gift`), and photo memories (`Selfie`), but lacked a dedicated module to plan date ideas, log romantic outings with contacts, and distinguish how significant a date was (e.g. a casual first coffee vs. a milestone weekend trip) from how well it went.

### Decision
1. **Domain Model & Native PostgreSQL Enums**:
   - Added [`RomanticDate.java`](src/main/java/de/oberamsystems/slm/model/RomanticDate.java) (`romantic_date` table) as a mutable JavaBean entity (ADR 002) with native PostgreSQL 18 UUIDv7 primary keys, `TIMESTAMPTZ` start/end timestamps, and a PostgreSQL `GENERATED ALWAYS AS (endtime - starttime) STORED` interval `duration`.
   - Separated `significance` (`significance`, 1–5 significance scale) from `rating` (`rating`, 1–5 quality/outcome scale).
   - Added PostgreSQL enums `date_category` (23 alphabetically sorted categories with `OTHER` last, including `PICNIC`, `SAUNA`, `WELLNESS`, `ZOO`, etc.) and `date_status` (`IDEA`, `PLANNED`, `COMPLETED`, `CANCELLED`).
   - Linked `RomanticDate` to `Human` (required) and optional spatial `Point`.
2. **Modal-First UI, KPI Strip & Navigation**:
   - Built [`RomanticDateController.java`](src/main/java/de/oberamsystems/slm/controller/RomanticDateController.java) and [`dates.html`](src/main/resources/templates/dates.html) with dual-purpose Add/Edit modal, multi-filter bar (contact, category, status, year), KPI summary (total dates, planned/ideas, average rating, total time & spend), and one-click status advancement.
   - Integrated navigation into [`human-management.html`](src/main/resources/templates/human-management.html), [`humans.html`](src/main/resources/templates/humans.html), and [`SecurityConfig.java`](src/main/java/de/oberamsystems/slm/SecurityConfig.java).
3. **MCP Tooling & Transactional Migration**:
   - Registered [`McpDateTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpDateTools.java) (`getDates`, `createDate`, `updateDateStatus`) in [`McpServerConfig.java`](src/main/java/de/oberamsystems/slm/mcp/McpServerConfig.java).
   - Synchronized all baseline schemas (`enums.sql`, `tables.sql`, `init.sql`, `schema-init.sql`) and authored transactional migration [`migration_2026-12-08.sql`](src/main/resources/migration_2026-12-08.sql).

### Consequences & Trade-offs
- **Benefits**:
  - Clear semantic separation between date significance (`significance`) and date outcome (`rating`).
  - Automatic duration calculation in PostgreSQL and seamless linking with Contacts and saved Map Points.
- **Constraints**:
  - Existing production/local databases must apply `migration_2026-12-08.sql` prior to accessing `/dates`.




## ADR 037: In-App AI Chat Interface with Configurable OpenAI-Compatible LLM & SLM MCP Tool Integration

### Status
Accepted (v0.0.3-rc21)

### Context
SLM already exposes 36+ Spring AI MCP tools across sessions, life events, wellness, medical, academics, vehicles, gifts, and dates via [`McpServerConfig.java`](src/main/java/de/oberamsystems/slm/mcp/McpServerConfig.java) for external MCP clients. However, users could not invoke these tools directly from the SLM web UI using natural language (e.g., *"record a working session from 8.15 am to 4.45 pm"*), nor did `McpSessionTools` provide dedicated `WorkingSession` read/write tools capable of inferring unchanged billing metadata (`employer`, `project`, `hourlyRate`, `billable`, `taskCategory`) from the most recently recorded working session.

### Decision
1. **Configurable OpenAI-Compatible Client**:
   - Added `org.springframework.ai:spring-ai-starter-model-openai` (managed by Spring AI BOM `2.1.0`) to [`build.gradle`](build.gradle).
   - Configured property- and environment-overridable defaults in [`application.properties`](src/main/resources/application.properties) and [`docker-compose.yml`](docker-compose.yml): `spring.ai.openai.base-url` (`http://192.168.168.55:9931`), `spring.ai.openai.chat.options.model` (`Qwen4-35B-A3B`), `slm.chat.context-window-tokens` (`100000`), and `spring.ai.openai.embedding.enabled=false`.
2. **Direct Reuse of SLM MCP Tools & WorkingSession Inheritance**:
   - Wired [`SlmChatService.java`](src/main/java/de/oberamsystems/slm/service/SlmChatService.java) (`ChatClient`) directly to `slmMcpToolCallbackProvider` so all 39 registered SLM MCP tools are available in-app with zero duplication.
   - Extended [`McpSessionTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpSessionTools.java) with `getRecentWorkingSessions`, `listEmployers`, and `logWorkingSession` (default `inheritFromLast=true`), automatically carrying forward omitted `employer`, `project`, `hourlyRate`, `billable`, and `taskCategory` from the most recent `WorkingSession`.
   - Injected current local date/time/weekday and timezone (`TimeZoneConfig.getZoneId()`) into the dynamic system prompt and bounded per-session history to `contextWindowTokens - systemPromptReserveTokens`.
3. **Web UI & Navigation Integration**:
   - Added [`ChatController.java`](src/main/java/de/oberamsystems/slm/controller/ChatController.java) (`/chat`, `POST /chat/message`, `POST /chat/reset`) and [`chat.html`](src/main/resources/templates/chat.html) with CSRF protection, XSS-safe Markdown rendering, quick-prompt chips, and context-window usage display.
   - Added an **AI Chat** button to the left of **Sessions Hub** in [`index.html`](src/main/resources/templates/index.html) and between the **Back** and **Home** buttons in [`fragments/layout.html`](src/main/resources/templates/fragments/layout.html).

### Consequences & Trade-offs
- **Benefits**:
  - Natural-language data entry and querying directly inside SLM using a private, self-hosted OpenAI-compatible LLM.
  - Deterministic working-session metadata inheritance both via LLM tool-calling (`getRecentWorkingSessions`) and server-side fallback (`logWorkingSession`).
  - Automated tests mock `ChatModel` (`@MockitoBean`) so CI and Testcontainers remain completely offline-safe.
- **Constraints**:
  - Conversation history is stored in the HTTP session (ephemeral across server restarts) and bounded by a character-based token estimate within the configured context window.

## ADR 038: Direct Point-to-Point Car Trips with PostGIS Geodesic Distance (Removal of `Route`)

### Status
Accepted (v0.0.3-rc22)

### Context
`CarTrip` previously depended on an intermediate `Route` entity (`route_id`) plus a boolean `is_way_back` direction flag, which predated PostGIS integration in SLM. Now that `Point` stores WGS84 `geography(Point, 4326)` geometries with GIST indexing, maintaining a separate `route` catalog exclusively for `car_trip` added unnecessary indirection and duplicated start/end point selection.

### Decision
1. **Direct Point Foreign Keys & PostGIS Trigger-Maintained Distance (Option A)**:
   - Replaced `route_id` and `is_way_back` on `car_trip` with `start_point_id BIGINT NOT NULL REFERENCES point(id)`, `end_point_id BIGINT NOT NULL REFERENCES point(id)`, and `distance DOUBLE PRECISION` (in km).
   - Because PostgreSQL forbids cross-table subqueries inside `GENERATED ALWAYS AS (...) STORED` expressions, `car_trip.distance` is maintained automatically via PostGIS triggers:
     - `calculate_car_trip_distance()` (`BEFORE INSERT OR UPDATE OF start_point_id, end_point_id ON car_trip`) computing `ROUND((ST_Distance(start_geom, end_geom) / 1000.0)::numeric, 2)`.
     - `update_car_trips_on_point_change()` (`AFTER UPDATE OF latitude, longitude ON point`) keeping distances synchronized whenever a `Point`'s coordinates change.
   - Mapped `CarTrip.distance` in JPA as `@Column(name = "distance", insertable = false, updatable = false)` with `@Generated(event = { EventType.INSERT, EventType.UPDATE })`.
2. **Zero-Data-Loss Transactional Migration & Full `Route` Removal**:
   - Authored [`migration_2026-12-12.sql`](src/main/resources/migration_2026-12-12.sql) (`BEGIN;` ... `COMMIT;`) backfilling `start_point_id` and `end_point_id` from `route` while honoring `is_way_back` (swapping start/end for return trips), computing `distance` via PostGIS, and then dropping `route_id`, `is_way_back`, legacy route triggers, and `route`.
   - Removed `Route.java`, `RouteRepository.java`, `/routes` endpoints, `routes.html`, `/routes` nav links, and `McpVehicleTools.listRoutes`, and updated `car-trips.html`, `RouteController.java`, `McpVehicleTools.getCarTrips`/`logCarTrip`, and baseline schemas (`tables.sql`, `init.sql`, `schema-init.sql`).

### Consequences & Trade-offs
- **Benefits**:
  - Eliminates the redundant `Route` entity and `is_way_back` toggle while preserving normalized `Point` foreign keys and automatic PostGIS geodesic distance calculation.
  - Simplifies both the `/car-trips` UI (with a quick Swap Points button) and MCP tool workflows (`listPoints` → `logCarTrip`).
- **Constraints**:
  - Legacy databases must execute [`migration_2026-12-12.sql`](src/main/resources/migration_2026-12-12.sql) before deploying `v0.0.3-rc21+`.

## ADR 039: Double-Entry Accounting Module with GnuCash CSV Compatibility (`parent_id` + `full_name` Hierarchy)

### Status
Accepted (v0.0.3-rc23)

### Context
SLM's Spend Management previously offered simple single-entry `Purchase` and `Contract` lists without double-entry balance guarantees, hierarchical account trees, asset/liability tracking, or multi-split transactions (such as German BAföG payouts splitting 50% into `INCOME` `Erträge:BAFöG` and 50% into `LIABILITY` `Fremdkapital:Kredite:BAFöG`). Users also needed lossless import/export compatibility with GnuCash account trees (`MYKR.csv` and `GCCA.csv`).

### Decision
1. **Normalized Adjacency List + Materialized GnuCash Path (Over `ltree`)**:
   - Evaluated PostgreSQL's `ltree` extension and rejected it because `ltree` forbids spaces, slashes, and colons in labels (breaking real accounts such as `Girokonto comdirect`, `Musik/Kino`, and umlauts like `Barvermögen` / `BAFöG`), requires custom Hibernate `UserType` mappings, and is unnecessary for personal Charts of Accounts (~100–300 nodes).
   - Modeled [`AccountingAccount.java`](src/main/java/de/oberamsystems/slm/model/AccountingAccount.java) (`accounting_account`) with `parent_id UUID REFERENCES accounting_account(id) ON DELETE RESTRICT`, `full_name TEXT NOT NULL UNIQUE` (with case-insensitive unique index `LOWER(full_name)`), `account_type` enum (`ASSET`, `BANK`, `CASH`, `CREDIT`, `LIABILITY`, `INCOME`, `EXPENSE`, `EQUITY`), and GnuCash metadata (`code`, `description`, `color`, `notes`, `currency`, `namespace`, `hidden`, `tax_related`, `placeholder`).
2. **Strict Multi-Split Double-Entry Ledger**:
   - Added [`AccountingTransaction.java`](src/main/java/de/oberamsystems/slm/model/AccountingTransaction.java) (`accounting_transaction`) and [`AccountingSplit.java`](src/main/java/de/oberamsystems/slm/model/AccountingSplit.java) (`accounting_split`) with native UUIDv7 PKs and `NUMERIC(14, 2)` signed amounts (`+` Debit / `-` Credit).
   - [`AccountingService.java`](src/main/java/de/oberamsystems/slm/service/AccountingService.java) enforces `SUM(splits) == 0.00`, blocks posting to `placeholder = true` accounts, and computes recursive subtree rollups, Net Worth, Assets, Liabilities, and monthly cash flow in `< 1 ms`.
3. **GnuCash CSV Round-Trip, UI & MCP Tools**:
   - Implemented [`AccountingCsvService.java`](src/main/java/de/oberamsystems/slm/service/AccountingCsvService.java) supporting German & English 12-column GnuCash CSVs (`MYKR.csv` and bundled `GCCA.csv`), RFC 4180 quoting, and case-insensitive `full_name` upsert.
   - Added the **Accounting** tile on [`spend-management.html`](src/main/resources/templates/spend-management.html), [`AccountingController.java`](src/main/java/de/oberamsystems/slm/controller/AccountingController.java), [`accounting.html`](src/main/resources/templates/accounting.html) (Chart of Accounts tree + first-class multi-split modal with live imbalance readout), and [`accounting-register.html`](src/main/resources/templates/accounting-register.html).
   - Registered [`McpAccountingTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpAccountingTools.java) (`listAccountingAccounts`, `getAccountingSummary`, `listLedgerTransactions`, `recordLedgerTransfer`, `recordMultiSplitTransaction`) in [`McpServerConfig.java`](src/main/java/de/oberamsystems/slm/mcp/McpServerConfig.java).
   - Legacy `Purchase` and `Contract` tables remain untouched (no migration).

### Consequences & Trade-offs
- **Benefits**:
  - Mathematically balanced double-entry accounting with first-class support for 3+ split entries (BAföG 50/50 grant+loan, gross-to-net salary) and full-path disambiguation for duplicate short names.
  - Lossless round-trip compatibility with GnuCash CSV account trees.
- **Constraints**:
  - Existing databases must apply [`migration_2026-12-13.sql`](src/main/resources/migration_2026-12-13.sql) before accessing `/accounting`.

## ADR 040: Double-Entry Accounting Phase 2 — Multi-Split Templates, Financial Reports, Reconciliation, Bank CSV Import & Cross-Ledger Search

### Status
Accepted (v0.0.3-rc23)

### Context
With the core double-entry ledger and GnuCash account tree CSV round-trip established in ADR 039, daily personal finance workflows still needed one-click reusable multi-split presets (especially for BAföG 50/50 grant+loan payouts), visual Balance Sheet & Income Statement analytics, bank statement reconciliation, transaction CSV import/export, and cross-account search with quick-entry autocomplete.

### Decision
1. **Reusable Multi-Split Templates (`accounting_template`, `accounting_template_line`)**:
   - Added [`AccountingTemplate.java`](src/main/java/de/oberamsystems/slm/model/AccountingTemplate.java), [`AccountingTemplateLine.java`](src/main/java/de/oberamsystems/slm/model/AccountingTemplateLine.java), and [`AccountingTemplateService.java`](src/main/java/de/oberamsystems/slm/service/AccountingTemplateService.java) supporting both percentage-based (with automatic `±0.01` rounding remainder absorption on the final split to guarantee exact `0.00` balance) and fixed-amount templates, plus a one-click **BAföG 50/50 Payout** preset.
2. **Financial Reports (`/accounting/reports`)**:
   - Implemented [`AccountingReportService.java`](src/main/java/de/oberamsystems/slm/service/AccountingReportService.java) and [`accounting-reports.html`](src/main/resources/templates/accounting-reports.html) providing period-scoped Balance Sheet (Assets vs. Liabilities vs. Net Worth), Income Statement (Income, Expenses, Net Savings, Savings Rate %), Expense Category Doughnut Chart, and a trailing 12-month Cash Flow & Net Worth Chart.js trend.
3. **Split Reconciliation, Bank CSV Import/Export & Cross-Ledger Search**:
   - Added clickable `N`/`C`/`R` split state cycling and a Statement Reconciliation bar (`Target − Cleared`) with one-click finalization on [`accounting-register.html`](src/main/resources/templates/accounting-register.html).
   - Added [`AccountingTransactionCsvService.java`](src/main/java/de/oberamsystems/slm/service/AccountingTransactionCsvService.java) and [`accounting-import.html`](src/main/resources/templates/accounting-import.html) for GnuCash multiline transaction CSV export and 2-step bank CSV import (auto-detecting `;`/`,`, German/ISO dates, German/US decimals, duplicate flagging, and historical counter-account suggestions).
   - Added subtree-aware [`accounting-ledger.html`](src/main/resources/templates/accounting-ledger.html) (`/accounting/ledger`) and JSON autocomplete (`/accounting/api/suggestions`).
4. **MCP Tool Synchronization**:
   - Extended [`McpAccountingTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpAccountingTools.java) with `listAccountingTemplates`, `applyAccountingTemplate`, `getFinancialReport`, `searchLedgerTransactions`, and `updateSplitReconcileState`.
   - Synchronized baseline schemas (`tables.sql`, `init.sql`, `schema-init.sql`) and authored transactional migration [`migration_2026-12-13_2.sql`](src/main/resources/migration_2026-12-13_2.sql).

### Consequences & Trade-offs
- **Benefits**:
  - One-click BAföG 50/50 booking, statement reconciliation, bank CSV ingestion with duplicate protection, and visual financial analytics directly inside SLM.
- **Constraints**:
  - Existing databases must apply [`migration_2026-12-13_2.sql`](src/main/resources/migration_2026-12-13_2.sql) before using multi-split templates.

---

## ADR 041: Double-Entry Accounting Phase 3 — Full GnuCash XML Import, Strict Import Guards, Scheduled Recurrence, Budgets, Receipt Attachments, Multi-Currency & Year-End Closing

### Status
Accepted (v0.0.3-rc23)

### Context
To enable seamless migration from existing GnuCash books (`.gnucash` / `.xml`) without accidental overwrites, and to round out personal finance automation, Phase 3 delivers full GnuCash XML import with empty-ledger guards, recurring scheduled transactions, monthly/yearly budgeting, ADR 007-compliant receipt attachments, multi-currency split tracking, and fiscal year-end closing entries.

### Decision
1. **Full GnuCash XML Book Import (`.gnucash` / `.xml`) & Strict Import Guards**:
   - Implemented [`AccountingGnuCashXmlService.java`](src/main/java/de/oberamsystems/slm/service/AccountingGnuCashXmlService.java) with transparent gzip detection (`0x1F 0x8B`), XXE-hardened DOM parsing, topological account import (skipping `ROOT`), rational fraction (`numerator/denominator`) parsing, reconcile state mapping (`n`/`c`/`y`), and strict scoping to direct children of `<gnc:book>` so `<gnc:template-transactions>` are excluded.
   - Enforced both UI-disabled states and server-side guards in [`AccountingController.java`](src/main/java/de/oberamsystems/slm/controller/AccountingController.java) and [`AccountingGnuCashXmlService.java`](src/main/java/de/oberamsystems/slm/service/AccountingGnuCashXmlService.java): GnuCash Accounts CSV import and GCCA seed are permitted only when `accountCount == 0`; full GnuCash XML import is permitted only when `accountCount == 0 && transactionCount == 0`.
2. **Scheduled / Recurring Transactions (`/accounting/scheduled`)**:
   - Added `schedule_frequency` enum (`DAILY`, `WEEKLY`, `BIWEEKLY`, `MONTHLY`, `QUARTERLY`, `YEARLY`), [`AccountingScheduledTx.java`](src/main/java/de/oberamsystems/slm/model/AccountingScheduledTx.java), [`AccountingScheduledService.java`](src/main/java/de/oberamsystems/slm/service/AccountingScheduledService.java), [`accounting-scheduled.html`](src/main/resources/templates/accounting-scheduled.html), and a due-reminder banner with one-click **Post All Due** on [`accounting.html`](src/main/resources/templates/accounting.html).
3. **Monthly & Yearly Budgeting (`/accounting/budgets`)**:
   - Added [`AccountingBudget.java`](src/main/java/de/oberamsystems/slm/model/AccountingBudget.java), [`AccountingBudgetService.java`](src/main/java/de/oberamsystems/slm/service/AccountingBudgetService.java), and [`accounting-budgets.html`](src/main/resources/templates/accounting-budgets.html) comparing budgeted targets against rolled-up actual period balances, with one-click "Copy Previous Month".
4. **Receipt Attachments (ADR 007), Multi-Currency & Year-End Closing (`/accounting/year-end-close`)**:
   - Added [`AccountingAttachment.java`](src/main/java/de/oberamsystems/slm/model/AccountingAttachment.java) and [`AccountingAttachmentStorageService.java`](src/main/java/de/oberamsystems/slm/service/AccountingAttachmentStorageService.java) enforcing canonical path boundary checks (`targetPath.normalize().toAbsolutePath().startsWith(baseDir)`) and storing original bytes for `.pdf`, `.jpg`, `.jpeg`, `.png`, `.webp`, `.heic`.
   - Extended [`AccountingSplit.java`](src/main/java/de/oberamsystems/slm/model/AccountingSplit.java) with `native_amount` and `exchange_rate` so base `amount` remains in EUR and `SUM(amount) == 0.00` always holds.
   - Added [`AccountingYearEndService.java`](src/main/java/de/oberamsystems/slm/service/AccountingYearEndService.java) and [`accounting-year-end.html`](src/main/resources/templates/accounting-year-end.html) to preview and post a balanced `YYYY-12-31` closing entry zeroing `INCOME`/`EXPENSE` into `EQUITY`.
5. **MCP Tools & Schema Synchronization**:
   - Extended [`McpAccountingTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpAccountingTools.java) with `listScheduledTransactions`, `postDueScheduledTransactions`, `listBudgets`, `setBudget`, and `previewYearEndClose`.
   - Synchronized `enums.sql`, `tables.sql`, `init.sql`, `schema-init.sql`, and created transactional migration [`migration_2026-12-13_3.sql`](src/main/resources/migration_2026-12-13_3.sql).

### Consequences & Trade-offs
- **Benefits**:
  - One-click migration of full GnuCash books (106 accounts and 519 transactions verified against `gnucash.gnucash`) with zero risk of overwriting populated ledgers.
  - Complete personal accounting workflow covering recurrence, budgeting, receipt archiving, foreign currencies, and annual closing.
- **Constraints**:
  - Existing databases must apply [`migration_2026-12-13_3.sql`](src/main/resources/migration_2026-12-13_3.sql) before using Phase 3 accounting features.

---

## ADR 042: Double-Entry Accounting Phase 4 — Year-Wise Fiscal Books & Automatic Annual Rollover

### Status
Accepted (v0.0.3-rc23)

### Context
Personal double-entry accounting in German / GnuCash workflows commonly isolates each calendar fiscal year into its own book (`2025`, `2026`, `2027`), locking past years as read-only archives and starting each new year with a clean Chart of Accounts and carried-forward Balance Sheet opening balances (`Anfangsbestand`).

### Decision
1. **Fiscal Year Book Container (`accounting_book`)**:
   - Added [`AccountingBook.java`](src/main/java/de/oberamsystems/slm/model/AccountingBook.java) (`accounting_book` with native UUIDv7, unique `fiscal_year`, `closed`, `closed_at`, `notes`) and scoped `accounting_account`, `accounting_transaction`, and `accounting_template` via `book_id UUID NOT NULL REFERENCES accounting_book(id) ON DELETE RESTRICT`.
   - Scoped uniqueness per book (`(book_id, LOWER(full_name))` on accounts, `(book_id, LOWER(name))` on templates) and dropped global uniqueness on `accounting_scheduled_tx.name`.
   - Authored non-destructive transactional migration [`migration_2026-12-13_4.sql`](src/main/resources/migration_2026-12-13_4.sql) (`BEGIN;` ... `COMMIT;`) that automatically backfills existing accounts, transactions, and templates into an inferred fiscal year book before enforcing `NOT NULL`.
2. **Atomic "Close Year `Y` & Open Year `Y+1`" Rollover (`AccountingBookService`)**:
   - Implemented [`AccountingBookService.java`](src/main/java/de/oberamsystems/slm/service/AccountingBookService.java) with `previewRollover(sourceYear)` and atomic `closeAndOpenNextYear(sourceYear, openingEquityAccountId, postClosingEntry)`:
     - Optionally posts a balanced `Y-12-31` closing entry (`CLOSE-Y`) in Year `Y`.
     - Locks Year `Y` (`closed = true`), blocking all mutating service calls (`assertOpen(...)`) while providing an explicit `reopenBook(fiscalYear)` safety valve.
     - Creates Year `Y+1`, topologically clones the complete Chart of Accounts (preserving hierarchy, codes, types, currencies, placeholders, and notes), clones all multi-split templates and active schedules (advancing `nextRunDate` into `Y+1`), and posts a balanced `(Y+1)-01-01` **`Anfangsbestand` opening transaction** carrying forward every non-zero Balance Sheet account's ending balance against `Anfangsbestand` while `INCOME` and `EXPENSE` accounts start cleanly at `0.00`.
3. **Fiscal Year Switcher, Per-Book Import Guards & MCP Tools**:
   - Extracted [`fragments/accounting-nav.html`](src/main/resources/templates/fragments/accounting-nav.html) with a session-persisted **Fiscal Year Selector** (`?year=YYYY`) and read-only archive banner across all accounting views, and upgraded [`accounting-year-end.html`](src/main/resources/templates/accounting-year-end.html) into the **Fiscal Years & Rollover** wizard.
   - Scoped Phase 3's empty-ledger CSV/GCCA/XML import guards to the active book (`countByBookId`), enabling historical `.gnucash` imports into separate empty year books.
   - Extended [`McpAccountingTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpAccountingTools.java) with `listFiscalYears`, `previewFiscalYearRollover`, and `closeAndOpenNextFiscalYear`.

### Consequences & Trade-offs
- **Benefits**:
  - Clean annual separation with immutable archived years, instant one-click rollover preserving exact opening balances (`Anfangsbestand`) and BAföG 50/50 templates/schedules, and historical multi-year browsing.
- **Constraints**:
  - Existing databases must apply [`migration_2026-12-13_4.sql`](src/main/resources/migration_2026-12-13_4.sql) before using Phase 4 year-wise books.

---

## ADR 043: German Payroll Tax & Social Insurance Module (`/tax`), `WorkingContract` / `SalaryPeriod` / `SpecialPayment`, and `FreelanceSession` vs. `WorkingSession` Split

### Status
Accepted (v0.0.3-rc24)

### Context
SLM previously modeled all paid work under a single `WorkingSession` entity with ad-hoc per-session `hourly_rate` and `billable` flags — suitable for freelance consulting, but insufficient for German employment contracts requiring wage history (`SalaryPeriod`), multi-contract support (e.g. main job + Minijob), special payments (`Weihnachtsgeld`, `Urlaubsgeld`, overtime payouts), and statutory German Brutto-Netto payroll & social insurance deductions (`Lohnsteuer`, `Solidaritätszuschlag`, `Kirchensteuer`, `RV`, `AV`, `KV`, `PV`, `Werkstudentenprivileg`, `Minijob`, and `Midijob` sliding scale).

### Decision
1. **Employment vs. Freelance Session Separation**:
   - Renamed legacy `working_session` → `freelance_session` ([`FreelanceSession.java`](src/main/java/de/oberamsystems/slm/model/FreelanceSession.java), discriminator `FREELANCE`, `/freelance-sessions`) preserving all freelance billing logic.
   - Introduced contract-backed [`WorkingSession.java`](src/main/java/de/oberamsystems/slm/model/WorkingSession.java) (`working_session`, discriminator `WORKING`, `/working-sessions`) referencing `working_contract_id` and a **frozen `salary_period_id`** automatically resolved for `session.start.toLocalDate()` so future wage raises never mutate historical sessions.
   - Both `FreelanceSession` and `WorkingSession` remain in the **Productivity** pillar (ADR 011 / ADR 012); `/salary` reports Employment earnings exclusively.
2. **Contract, Wage History & Special Payments Schema**:
   - Added [`WorkingContract.java`](src/main/java/de/oberamsystems/slm/model/WorkingContract.java) (`employment_type` enum `REGULAR`/`WERKSTUDENT`/`MINIJOB`/`MIDIJOB` without a redundant boolean, `tax_class` 1–6, `federal_state`, `church_tax`, `children_count`, `childless_over_23`, `health_insurance_type` `GKV`/`PKV`/`NONE`, `care_insurance_type` `GPV`/`PPV`/`NONE`, `pension_insurance_type` `GRV`/`MINIJOB_OPT_OUT`/`NONE`, and optional `self_paid_student_kv_pv_monthly`).
   - Added [`SalaryPeriod.java`](src/main/java/de/oberamsystems/slm/model/SalaryPeriod.java) (`HOURLY` / `MONTHLY_FIXED`) with partial unique index `uq_salary_period_active_per_contract (working_contract_id) WHERE valid_to IS NULL` enforcing at most one active period per contract.
   - Added [`SpecialPayment.java`](src/main/java/de/oberamsystems/slm/model/SpecialPayment.java) (`WEIHNACHTSGELD`, `URLAUBSGELD`, `BONUS`, `OVERTIME_PAYOUT`, `OTHER`) with `einmalbezug` distinguishing `§ 39b Abs. 3 EStG` one-time payments from regular monthly overtime payouts.
3. **Hybrid DB-Backed `tax_year_parameters` + Pure Java Payroll Engine**:
   - Stored year-specific German statutory constants (2025, 2026, 2027 `Grundfreibetrag`, `§ 32a EStG` zone limits, `Minijob`/`Midijob` thresholds, `BBG` for KV/PV & RV/AV, SV rates) in PostgreSQL `tax_year_parameters` ([`TaxYearParameters.java`](src/main/java/de/oberamsystems/slm/model/TaxYearParameters.java)) so future years can be added or updated via `/tax` or MCP without redeploying, while keeping calculation formulas in [`PayrollTaxService.java`](src/main/java/de/oberamsystems/slm/service/PayrollTaxService.java).
4. **MCP Tool Synchronization & Transactional Migration**:
   - Added [`McpTaxTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpTaxTools.java) (`listWorkingContracts`, `createWorkingContract`, `addSalaryPeriod`, `logSpecialPayment`, `getPayrollTaxSummary`, `listTaxYearParameters`) registered in [`McpServerConfig.java`](src/main/java/de/oberamsystems/slm/mcp/McpServerConfig.java), and updated [`McpSessionTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpSessionTools.java) with `logFreelanceSession`/`getRecentFreelanceSessions` and contract-backed `logWorkingSession`/`getRecentWorkingSessions`.
   - Synchronized `enums.sql`, `tables.sql`, `init.sql`, `schema-init.sql`, and authored transactional migration [`migration_2026-12-21.sql`](src/main/resources/migration_2026-12-21.sql).

### Consequences & Trade-offs
- **Benefits**: Accurate German Brutto-Netto payroll calculations across multiple concurrent contracts, immutable historical wage tracking, overtime/Weihnachtsgeld support, and zero-redeploy annual parameter updates.
- **Constraints**: Existing databases must execute [`migration_2026-12-21.sql`](src/main/resources/migration_2026-12-21.sql) before deploying `v0.0.3-rc24`.

---

## ADR 044: Person-Level Time-Versioned Health & Care Insurance (`insurance_period`) Split from `working_contract`

### Status
Accepted (v0.0.3-rc24)

### Context
In Germany, health and long-term care insurance (GKV/PKV & GPV/PPV) belong to the **person** rather than an individual employment contract. Storing `health_insurance_type`, `gkv_zusatzbeitrag_pct`, `pkv_monthly_employee`, `care_insurance_type`, `ppv_monthly_employee`, and `self_paid_student_kv_pv_monthly` directly on `working_contract` forced duplication across concurrent contracts, risked double-counting self-paid student KV/PV across a Werkstudent + Minijob setup, and prevented tracking annual `Zusatzbeitrag` updates or Krankenkasse switches (e.g. AOK → TK) without corrupting historical payroll calculations.

### Decision
1. **Extracted `insurance_period` Table & Service**:
   - Added [`InsurancePeriod.java`](src/main/java/de/oberamsystems/slm/model/InsurancePeriod.java), [`InsurancePeriodRepository.java`](src/main/java/de/oberamsystems/slm/model/InsurancePeriodRepository.java), and [`InsurancePeriodService.java`](src/main/java/de/oberamsystems/slm/service/InsurancePeriodService.java) with `provider_name`, GKV/PKV & GPV/PPV configuration, `self_paid_student_kv_pv_monthly`, `valid_from`, `valid_to`, and partial unique index `uq_insurance_period_active ON insurance_period ((1)) WHERE valid_to IS NULL`.
   - Removed the 6 duplicated KV/PV columns from `working_contract` (retaining workplace- and contract-specific fields such as `employment_type`, `tax_class`, `federal_state`, and `pension_insurance_type`).
2. **Date-Resolved Payroll & Multi-Contract Deduplication**:
   - Updated [`PayrollTaxService.java`](src/main/java/de/oberamsystems/slm/service/PayrollTaxService.java) to resolve the `InsurancePeriod` active for each `YearMonth` and deduplicate person-level `selfPaidStudentKvPv` across concurrent contracts by month.
   - Added **Health & Care Insurance History (GKV / PKV)** UI in [`working-contracts.html`](src/main/resources/templates/working-contracts.html), `listInsurancePeriods`/`addInsurancePeriod` in [`McpTaxTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpTaxTools.java), and transactional migration [`migration_2026-12-22.sql`](src/main/resources/migration_2026-12-22.sql).

### Consequences & Trade-offs
- **Benefits**: Exact historical payroll accuracy across Krankenkasse switches (AOK ↔ TK ↔ PKV) and annual `Zusatzbeitrag` hikes with zero contract duplication.
- **Constraints**: Existing databases that already applied `migration_2026-12-21.sql` must apply [`migration_2026-12-22.sql`](src/main/resources/migration_2026-12-22.sql).

---

## ADR 045: Tax-Relevant Accounting Splits (`/tax-items`), Typed PDF Receipts & Modular Annual Tax Declaration SPI (`/tax-declaration`)

### Status
Accepted (v0.0.3-rc24)

### Context
Beyond monthly Brutto-Netto payroll calculations (ADR 043 & ADR 044), users needed to flag tax-relevant income and expenses directly in the double-entry Accounting module, organize them year-wise with 2-level German ELSTER categories/subcategories, attach typed PDF receipts (invoices, monthly payslips, annual *elektronische Lohnsteuerbescheinigung*, donation receipts), and run a modular annual German income tax calculation (*Einkommensteuererklärung*) where additional *Anlagen* can be plugged in without rewriting the core engine.

### Decision
1. **Split-Level Tax Marking & Year-Wise `/tax-items` Hub**:
   - Added `tax_relevant BOOLEAN NOT NULL DEFAULT FALSE` to `accounting_split` (auto-marked when posting to accounts with `tax_related = true`, and toggleable via checkbox in [`accounting-register.html`](src/main/resources/templates/accounting-register.html)).
   - Added [`TaxItem.java`](src/main/java/de/oberamsystems/slm/model/TaxItem.java) (UUIDv7, `tax_year`, `direction` `INCOME`/`EXPENSE`, optional `accounting_split_id`, `deductible_pct`, 2-level category/subcategory mapped via [`TaxCategoryCatalog.java`](src/main/java/de/oberamsystems/slm/util/TaxCategoryCatalog.java)) supporting both synced Accounting splits and standalone manual entries.
   - Added [`TaxDocument.java`](src/main/java/de/oberamsystems/slm/model/TaxDocument.java) and [`TaxDocumentStorageService.java`](src/main/java/de/oberamsystems/slm/service/TaxDocumentStorageService.java) (1 typed PDF per `TaxItem` with ADR 007 canonical path boundary check, plus optional linking to an existing `AccountingAttachment`).
2. **Modular `TaxAnlageCalculator` SPI (`/tax-declaration`)**:
   - Defined [`TaxAnlageCalculator.java`](src/main/java/de/oberamsystems/slm/service/tax/TaxAnlageCalculator.java) as a Spring-discovered plug-in interface orchestrated by [`AnnualTaxDeclarationService.java`](src/main/java/de/oberamsystems/slm/service/AnnualTaxDeclarationService.java) (supporting both `SINGLE` *Einzelveranlagung* and `MARRIED_JOINT` *Splittingtarif*, plus 1-click import from `PayrollTaxService`).
   - **Phase 1 Plug-ins**: [`AnlageNCalculator.java`](src/main/java/de/oberamsystems/slm/service/tax/AnlageNCalculator.java) (*Arbeitnehmer-Pauschbetrag*, *Pendlerpauschale*, *Homeoffice-Pauschale*), [`SonderausgabenCalculator.java`](src/main/java/de/oberamsystems/slm/service/tax/SonderausgabenCalculator.java) (*§ 10b* donations, *§ 34g* political party 50% direct tax credit, church tax), [`AnlageVorsorgeaufwandCalculator.java`](src/main/java/de/oberamsystems/slm/service/tax/AnlageVorsorgeaufwandCalculator.java) (RV, Basis-KV/PV, capped sonstige Vorsorge), and [`AnlageKapCalculator.java`](src/main/java/de/oberamsystems/slm/service/tax/AnlageKapCalculator.java) (*Sparer-Pauschbetrag* + *Günstigerprüfung*).
   - **Phase 2 Plug-ins**: Added drop-in beans [`AnlageRCalculator.java`](src/main/java/de/oberamsystems/slm/service/tax/AnlageRCalculator.java) (distinguishing `GESETZLICHE_RENTE` & `BASISRENTE_RUERUP` *Besteuerungsanteil* vs. `PRIVATE_RENTE` *Ertragsanteil*), [`AnlageVCalculator.java`](src/main/java/de/oberamsystems/slm/service/tax/AnlageVCalculator.java) (rental profit & vertical loss offset), [`AnlageAvCalculator.java`](src/main/java/de/oberamsystems/slm/service/tax/AnlageAvCalculator.java) (*Riester* § 10a *Günstigerprüfung*), [`AnlageKindCalculator.java`](src/main/java/de/oberamsystems/slm/service/tax/AnlageKindCalculator.java) (*Kinderfreibetrag* vs. *Kindergeld* *Günstigerprüfung* + 80% childcare & 30% tuition), [`AnlageUnterhaltCalculator.java`](src/main/java/de/oberamsystems/slm/service/tax/AnlageUnterhaltCalculator.java) (§ 33a Abs. 1 EStG), and [`AnlageAgbCalculator.java`](src/main/java/de/oberamsystems/slm/service/tax/AnlageAgbCalculator.java) (3-tier staged *zumutbare Belastung* § 33 Abs. 3 EStG), with [`migration_2026-12-22_3.sql`](src/main/resources/migration_2026-12-22_3.sql).
3. **Schema Sync & MCP Tools**:
   - Synchronized `enums.sql`, `tables.sql`, `init.sql`, `schema-init.sql`, and created transactional migrations [`migration_2026-12-22_2.sql`](src/main/resources/migration_2026-12-22_2.sql) and [`migration_2026-12-22_3.sql`](src/main/resources/migration_2026-12-22_3.sql).
   - Extended [`McpTaxTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpTaxTools.java) with `listTaxItems`, `markSplitTaxRelevant`, `categorizeTaxItem`, `createManualTaxItem`, and `calculateAnnualTaxDeclaration`.

### Consequences & Trade-offs
- **Benefits**: Seamless Accounting-to-Tax workflow with ADR 007 receipt archiving and an extensible plug-in architecture for German ELSTER *Anlagen*.
- **Constraints**: Existing databases must apply [`migration_2026-12-22_2.sql`](src/main/resources/migration_2026-12-22_2.sql).

---

## ADR 046: Integrating `/contracts` with Accounting Split Templates & `/purchases` with Threshold-Filtered Accounting Expenses

### Status
Accepted (v0.0.3-rc24)

### Context
Following the introduction of double-entry accounting (`/accounting`, ADRs 039–042), the legacy `/contracts` and `/purchases` modules remained isolated from the accounting ledger. Users had to double-enter recurring contract payments and notable purchases manually, and terminating a contract did not stop its recurring scheduled accounting transaction.

### Decision
1. **Contracts ↔ `AccountingTemplate` Linkage & Automation**:
   - Added nullable FK `contract.accounting_template_id UUID REFERENCES accounting_template(id) ON DELETE SET NULL` (with index `idx_contract_accounting_template`), synchronized across [`tables.sql`](src/main/resources/tables.sql), [`init.sql`](init.sql), [`schema-init.sql`](src/test/resources/schema-init.sql), and transactional migration [`migration_2026-12-24.sql`](src/main/resources/migration_2026-12-24.sql).
   - Kept `Contract.fee` editable (for monthly commitment KPIs and percentage-based templates) with an optional UI prefill helper from `AccountingTemplate.getFixedTotalAmount()`.
   - Added 1-click booking (`POST /contracts/{id}/book`) invoking `AccountingTemplateService.applyTemplate(...)`, and updated `POST /contracts/{id}/terminate` to automatically deactivate any active `AccountingScheduledTx` referencing that contract's linked template.
   - Updated [`AccountingBookService.closeAndOpenNextYear(...)`](src/main/java/de/oberamsystems/slm/service/AccountingBookService.java) to automatically re-link active `Contract`s from the closed fiscal year's template to the newly cloned `AccountingTemplate` in year `Y+1` (exposing `contractsRelinked` on `RolloverResult`).
2. **Purchases ↔ Accounting `EXPENSE` Splits (Configurable Threshold)**:
   - Updated [`PurchaseController.java`](src/main/java/de/oberamsystems/slm/controller/PurchaseController.java) and [`purchases.html`](src/main/resources/templates/purchases.html) to query positive `AccountType.EXPENSE` splits (`s.amount >= :minAmount`, excluding `CLOSE-%` closing entries) via [`AccountingSplitRepository.findExpenseSplitsAboveThreshold(...)`](src/main/java/de/oberamsystems/slm/model/AccountingSplitRepository.java), defaulting to `100.00 €` and the active fiscal year, with optional `"All Years"` and expense-account filters.
   - Added persistent `accounting_account.exclude_from_purchases BOOLEAN NOT NULL DEFAULT FALSE` (synchronized across baseline schemas and [`migration_2026-12-24_2.sql`](src/main/resources/migration_2026-12-24_2.sql), pre-excluding `Aufwendungen:Sonstiges:Abschreibungen` and `Aufwendungen:Fahrtkosten:Auto:Wertverlust`, preserved on fiscal-year rollover in `AccountingBookService.cloneAccounts(...)`), managed via an **Excluded Accounts** modal (`POST /purchases/excluded-accounts` with cross-year sync) and an optional **Show excluded** toggle on `/purchases`.
   - Preserved historical `purchase` records in a separate read-only **Legacy Purchases** tab so no legacy data is lost while routing new purchase bookings to `/accounting`.
3. **MCP Co-Maintenance**:
   - Extended [`McpSpendTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpSpendTools.java) with `accountingTemplateId`/`accountingTemplateName` on `listContracts` & `createContract`, plus new `bookContract`, `listLargeExpenses` (respecting `excludeFromPurchases`), and `setAccountExcludedFromPurchases` tools.

### Consequences & Trade-offs
- **Benefits**: Eliminates double entry between `/contracts`, `/purchases`, and `/accounting`; prevents forgotten recurring bookings after contract termination; filters out non-cash depreciation accounts from `/purchases`; preserves both contract-template links and excluded-account flags across annual fiscal rollovers.
- **Constraints**: Existing databases must apply [`migration_2026-12-24.sql`](src/main/resources/migration_2026-12-24.sql) and [`migration_2026-12-24_2.sql`](src/main/resources/migration_2026-12-24_2.sql) before deploying.

---

## ADR 047: Bidirectional `/car-expenses` ↔ `/accounting` Integration via Fiscal-Year-Agnostic Category Mappings

### Status
Accepted (v0.0.3-rc24)

### Context
Vehicle expenses in `/car-expenses` track domain-specific metadata (vehicle assignment, 23 Spritmonitor categories, odometer readings for TCO & `€/100km` analytics) that does not live on `AccountingSplit`, while `/accounting` holds the authoritative double-entry ledger. Without integration, users had to manually double-enter car insurance, TÜV, repairs, and taxes in both modules.

### Decision
1. **Fiscal-Year-Agnostic Mapping Table (`car_expense_account_mapping`)**:
   - Added [`CarExpenseAccountMapping.java`](src/main/java/de/oberamsystems/slm/model/CarExpenseAccountMapping.java) mapping `CarExpenseType` (`PK`) to hierarchical `account_full_name` (and optional `default_payment_account_full_name`), rather than a fiscal-year-specific `accounting_account.id`. This ensures mappings work automatically across all fiscal years (`AccountingBook`) and survive annual rollovers without migration.
   - Pre-seeded German GCCA-aligned defaults including `INSURANCE` → `Aufwendungen:Fahrtkosten:Auto:Versicherungen`, `INSPECTION` → `Aufwendungen:Fahrtkosten:Auto:TÜV` (also added to [`GCCA.csv`](src/main/resources/accounting/GCCA.csv) for fresh installs), `MAINTENANCE`/`REPAIR`/`TIRE_CHANGE`/`OIL_CHANGE`/`SPARE_PARTS` → `Aufwendungen:Fahrtkosten:Auto:Reparaturen`, `PARKING_FEE` → `Aufwendungen:Fahrtkosten:Auto:Parkgebühren`, and `TAX` → `Aufwendungen:Fahrtkosten:Auto:Abgaben`, without inserting `accounting_account` rows during migration so [`migration_2026-12-24_3.sql`](src/main/resources/migration_2026-12-24_3.sql) runs cleanly regardless of whether an account book is loaded.
2. **1:1 Ledger Linkage (`car_expense.accounting_transaction_id`) & Bidirectional Workflows**:
   - Added nullable FK `car_expense.accounting_transaction_id UUID REFERENCES accounting_transaction(id) ON DELETE SET NULL` and [`CarExpenseAccountingService.java`](src/main/java/de/oberamsystems/slm/service/CarExpenseAccountingService.java).
   - **Car Expenses → Accounting**: Optional *"Also book in Accounting"* toggle when creating a `CarExpense` and 1-click **Book** button on unlinked rows (`POST /car-expenses/{id}/book`), automatically reversing Debit/Credit signs for `isCredit()` categories (`REFUND`, `GHG_QUOTA`).
   - **Accounting → Car Expenses**: **Import from Accounting** modal (`POST /car-expenses/import-from-accounting`) surfacing unlinked `AccountingSplit`s on mapped car accounts so they can be assigned to a vehicle (+ optional odometer) for TCO analytics without duplicate ledger entries.
   - Deleting a `CarExpense` preserves the linked `AccountingTransaction` to protect accounting audit integrity.
3. **MCP Co-Maintenance**:
   - Extended [`McpVehicleTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpVehicleTools.java) with `listCarExpenseAccountMappings`, `setCarExpenseAccountMapping`, `accountingTransactionId` on `getCarExpenses`, and optional `bookInAccounting` / `paymentAccountFullName` on `logCarExpense`.

### Consequences & Trade-offs
- **Benefits**: Eliminates double entry for vehicle operating costs while keeping granular Spritmonitor TCO & `€/100km` analytics intact.
- **Constraints**: Existing databases must apply [`migration_2026-12-24_3.sql`](src/main/resources/migration_2026-12-24_3.sql) before deploying.

---

## ADR 048: Bidirectional Gift Management (`/gifts`) ↔ `/accounting` Integration

### Status
Accepted (v0.0.3-rc24)

### Context
Gift tracking in `/gifts` captures contact associations, occasions, budgets, and status pipelines (`IDEA` → `BOUGHT` → `GIVEN`), while `/accounting` tracks actual gift expenses (`Aufwendungen:Geschenke`) and received cash gifts (`Erträge:Geschenke`). Without integration, bought gifts had to be booked manually in both modules.

### Decision
1. **Fiscal-Year-Agnostic Mapping Table (`gift_account_mapping`)**:
   - Added [`GiftAccountMapping.java`](src/main/java/de/oberamsystems/slm/model/GiftAccountMapping.java) mapping `GiftDirection` (`GIVEN`, `RECEIVED`) to hierarchical `account_full_name` (pre-seeded with `GIVEN` → `Aufwendungen:Geschenke` and `RECEIVED` → `Erträge:Geschenke`) and optional `default_payment_account_full_name`, without inserting into `accounting_account` during migration.
2. **1:1 Ledger Linkage (`gift.accounting_transaction_id`) & Bidirectional Workflows**:
   - Added nullable FK `gift.accounting_transaction_id UUID REFERENCES accounting_transaction(id) ON DELETE SET NULL` across baseline schemas and transactional [`migration_2026-12-24_4.sql`](src/main/resources/migration_2026-12-24_4.sql).
   - Built [`GiftAccountingService.java`](src/main/java/de/oberamsystems/slm/service/GiftAccountingService.java) and updated [`GiftController.java`](src/main/java/de/oberamsystems/slm/controller/GiftController.java) & [`gifts.html`](src/main/resources/templates/gifts.html) with an **Account Mapping** modal, *"Also book in Accounting"* toggle + 1-click **Book** button, **Import from Accounting** modal for unlinked gift splits, and safe deletion preserving linked `AccountingTransaction`s.
3. **MCP Co-Maintenance**:
   - Extended [`McpGiftTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpGiftTools.java) with `bookGiftInAccounting`, `listGiftAccountMappings`, `setGiftAccountMapping`, and `accountingTransactionId` on gift DTOs.

### Consequences & Trade-offs
- **Benefits**: Eliminates double entry for gifts while keeping contact/occasion/budget tracking intact across all fiscal years.
- **Constraints**: Existing databases must apply [`migration_2026-12-24_4.sql`](src/main/resources/migration_2026-12-24_4.sql) before deploying.

---

## ADR 049: Nextcloud CalDAV Integration (`/calendar`) with Local PostgreSQL Cache, `RRULE` Expansion & Two-Way `VTODO` Tasks

### Status
Accepted (v0.0.3-rc25)

### Context
Users managing schedules and to-dos in Nextcloud needed visibility into their CalDAV calendars (`VEVENT`) and task lists (`VTODO`) directly inside SLM and via SLM's AI Chat / MCP tools, without storing Nextcloud credentials in PostgreSQL or incurring live network latency on every page view.

### Decision
1. **Env/Property Configuration & Automatic `PROPFIND` Discovery**:
   - Added [`CalDavProperties.java`](src/main/java/de/oberamsystems/slm/config/CalDavProperties.java) configured via `SLM_CALDAV_*` environment variables / [`application.properties`](src/main/resources/application.properties) + [`docker-compose.yml`](docker-compose.yml) (no credentials persisted in PostgreSQL).
   - Built [`CalDavClient.java`](src/main/java/de/oberamsystems/slm/service/CalDavClient.java) using Java 27's built-in `HttpClient` and XXE-hardened XML parsing (`PROPFIND` Depth: 1 discovery, `REPORT` `calendar-query`, and `PUT` with `If-None-Match` / `If-Match`).
2. **Local PostgreSQL Cache & Incremental `CTag`/`ETag` Sync**:
   - Added `caldav_calendar`, `caldav_event`, and `caldav_task` (UUIDv7) across `tables.sql`, `init.sql`, `schema-init.sql`, and transactional [`migration_2026-12-25.sql`](src/main/resources/migration_2026-12-25.sql).
   - Added `org.mnode.ical4j:ical4j:4.1.1` and [`CalDavIcalService.java`](src/main/java/de/oberamsystems/slm/service/CalDavIcalService.java) for RFC 5545 parsing, `RRULE` / `EXDATE` occurrence expansion, and lossless `VTODO` mutation preserving Nextcloud properties (`RELATED-TO`, `VALARM`, `X-*`).
   - Built [`CalDavSyncService.java`](src/main/java/de/oberamsystems/slm/service/CalDavSyncService.java) with `@Scheduled` background sync (15 min default), manual sync, read-only `VEVENT` pull, two-way `VTODO` creation & completion toggle pushed immediately via CalDAV `PUT`, and 0/1-level subtask grouping (`TaskGroup`) via RFC 5545 `RELATED-TO` (`RELTYPE=PARENT`) without requiring deeper recursion.
3. **Dedicated `/calendar` Hub & MCP Tools**:
   - Added [`CalendarController.java`](src/main/java/de/oberamsystems/slm/controller/CalendarController.java) and [`calendar.html`](src/main/resources/templates/calendar.html) (FullCalendar Month/Week/List + 7-day Agenda, `VTODO` Tasks tab with 1-level grouped subtasks, subtask progress badges, and `+ Subtask` creation, plus Calendars & Sync tab) linked on [`index.html`](src/main/resources/templates/index.html).
   - Extended [`McpCalendarTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpCalendarTools.java) with `listCalDavCalendars`, `getNextcloudEvents`, `listNextcloudTasks`, `createNextcloudTask` (supporting `parentTaskId`/`parentTaskSummary`), `toggleNextcloudTaskCompleted`, and `syncCalDavNow`.

### Consequences & Trade-offs
- **Benefits**: Sub-second `/calendar` loading, instant AI Chat access to Nextcloud schedules & tasks, lossless task write-back, and automatic discovery of new Nextcloud calendars.
- **Constraints**: Existing databases must apply [`migration_2026-12-25.sql`](src/main/resources/migration_2026-12-25.sql). Calendar event write-back (`VEVENT` `PUT`/`DELETE`) is deferred to a future phase.

---

## ADR 050: Finance & Bookkeeping Automation (Refueling & Payroll ↔ Accounting, Auto-Post Schedules & Bank CSV Rules)

### Status
Accepted (v0.0.4)

### Context
Following the integration of `/contracts`, `/purchases`, `/car-expenses`, and `/gifts` into Double-Entry Accounting (ADRs 046–048), three recurring bookkeeping workflows still required manual double entry:
1. Vehicle refuelings logged in `/refuelings` (or imported from Spritmonitor CSV) were disconnected from `Aufwendungen:Fahrtkosten:Auto:Benzin`.
2. Monthly German Brutto-Netto payroll calculations in `/tax` had to be manually re-typed as multi-split journal entries and flagged for `/tax-items`.
3. Due recurring schedules (`accounting_scheduled_tx`) only posted on manual click, and Bank CSV import relied solely on exact historical descriptions rather than merchant rules.

### Decision
1. **Refuelings ↔ Accounting (`I1`)**:
   - Added `refueling.accounting_transaction_id` (`ON DELETE SET NULL`) and fiscal-year-agnostic `refueling_account_mapping` (pre-seeded `DEFAULT` → `Aufwendungen:Fahrtkosten:Auto:Benzin` / `Aktiva:Barvermögen:Girokonto`, with optional per-`FuelType` overrides) across `tables.sql`, `init.sql`, `schema-init.sql`, and transactional [`migration_2026-12-25_3.sql`](src/main/resources/migration_2026-12-25_3.sql).
   - Built [`RefuelingAccountingService.java`](src/main/java/de/oberamsystems/slm/service/RefuelingAccountingService.java), updated [`RefuelingController.java`](src/main/java/de/oberamsystems/slm/controller/RefuelingController.java) & [`refuelings.html`](src/main/resources/templates/refuelings.html) (Account Mapping modal, Import from Accounting modal, 1-click Book / Booked badge, *"Also book in Accounting"* checkbox on both create and Spritmonitor CSV import), and added 3 MCP tools to [`McpVehicleTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpVehicleTools.java).
2. **Payroll ↔ Accounting & `/tax-items` (`I2`)**:
   - Added `payroll_account_mapping` pre-seeded with exact `GCCA.csv` paths for all 11 payroll components (`NET_PAY`, `REGULAR_GROSS`, `SPECIAL_GROSS`, `LOHNSTEUER`, `SOLI`, `KIRCHENSTEUER`, `KV`, `PV`, `RV`, `AV`, `STUDENT_KV_PV`).
   - Built [`PayrollAccountingService.java`](src/main/java/de/oberamsystems/slm/service/PayrollAccountingService.java) posting balanced multi-split payslips (`num = PAYROLL-YYYY-MM-<shortContractId>` duplicate guard), automatically flagging gross/tax/SV splits with `taxRelevant = true` for `/tax-items`, and posting `Werkstudent` `selfPaidStudentKvPv` as a separate 2-split transaction (`*-STUKV`). Added UI modals on [`tax.html`](src/main/resources/templates/tax.html) / [`TaxController.java`](src/main/java/de/oberamsystems/slm/controller/TaxController.java) and 3 MCP tools to [`McpTaxTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpTaxTools.java).
3. **Auto-Post Scheduled Transactions & Bank CSV Categorization Rules (`I5`)**:
   - Added `accounting_scheduled_tx.auto_post` (preserved across fiscal-year rollover in [`AccountingBookService.java`](src/main/java/de/oberamsystems/slm/service/AccountingBookService.java)) and `AccountingScheduledService.postDueAutoSchedules()` invoked daily at 06:00 AM by [`MasterScheduler.java`](src/main/java/de/oberamsystems/slm/MasterScheduler.java).
   - Added `accounting_bank_import_rule` (`CONTAINS`/`REGEX`, `ANY`/`EXPENSE`/`INCOME`, priority-ordered) and [`AccountingBankImportRuleService.java`](src/main/java/de/oberamsystems/slm/service/AccountingBankImportRuleService.java) evaluated first in [`AccountingTransactionCsvService.java`](src/main/java/de/oberamsystems/slm/service/AccountingTransactionCsvService.java), manageable on [`accounting-import.html`](src/main/resources/templates/accounting-import.html) and via 3 new MCP tools in [`McpAccountingTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpAccountingTools.java).

### Consequences & Trade-offs
- **Benefits**: Eliminates manual double entry for fuel, monthly payslips, recurring bills, and recurring bank merchants while keeping `/tax-items` and vehicle TCO automatically synchronized.
- **Constraints**: Existing databases must apply [`migration_2026-12-25_3.sql`](src/main/resources/migration_2026-12-25_3.sql) before deploying.

---

## ADR 051: Unified Daily Briefing (`DailyBriefingService`), SLM Native `/calendar` Overlays & Full CalDAV Write-Back

### Status
Accepted (v0.0.4)

### Context
1. [`MasterScheduler.java`](src/main/java/de/oberamsystems/slm/MasterScheduler.java) previously emailed only legacy local `CalendarEvent` rows at 06:00 AM, and [`index.html`](src/main/resources/templates/index.html) lacked a consolidated daily overview of Nextcloud schedules, due tasks, milestones, medical appointments, exams, due bills, and pending habits.
2. [`CalendarController.java`](src/main/java/de/oberamsystems/slm/controller/CalendarController.java) (`/calendar`) displayed Nextcloud CalDAV events read-only and lacked visibility into SLM-native calendar items (birthdays, doctor appointments, university exams, and scheduled accounting bills), as well as event creation/editing/deletion, drag-and-drop rescheduling, and task editing/deletion.

### Decision
1. **Unified Daily Briefing (`I3`)**:
   - Built [`DailyBriefingService.java`](src/main/java/de/oberamsystems/slm/service/DailyBriefingService.java) aggregating today's Nextcloud CalDAV + legacy events, overdue & due-today `CalDavTask`s, 7-day `HumanEvent` milestones, 7-day medical `Appointment`s, 14-day `Course` exams, due/auto-posted `AccountingScheduledTx` bills, and uncompleted daily `Habit`s.
   - Added [`mail/briefing.html`](src/main/resources/templates/mail/briefing.html) and `EmailService.sendDailyBriefingEmail(...)`, wired into [`MasterScheduler.java`](src/main/java/de/oberamsystems/slm/MasterScheduler.java) (preserving legacy `sendHtmlEmail` fallback), and rendered a compact 4-card **"Today at a Glance"** command strip on [`index.html`](src/main/resources/templates/index.html).
2. **SLM Native Overlays & Full CalDAV Write-Back (`I4`)**:
   - Extended `/calendar/api/events` in [`CalendarController.java`](src/main/java/de/oberamsystems/slm/controller/CalendarController.java) with toggleable overlays (`includeBirthdays`, `includeAppointments`, `includeExams`, `includeBills`) color-coded distinctly and linked directly to their SLM hubs.
   - Added HTTP `DELETE` (`deleteCalendarObject`) to [`CalDavClient.java`](src/main/java/de/oberamsystems/slm/service/CalDavClient.java), lossless `VEVENT` create/update and `VTODO` detail/reparenting mutations to [`CalDavIcalService.java`](src/main/java/de/oberamsystems/slm/service/CalDavIcalService.java), and `createEvent`/`updateEvent`/`deleteEvent`/`updateTask`/`deleteTask` to [`CalDavSyncService.java`](src/main/java/de/oberamsystems/slm/service/CalDavSyncService.java) (enforcing the 0/1-level subtask invariant).
   - Upgraded [`calendar.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/calendar.html) with overlay toggle pills, Create/Edit/Delete modals for events & tasks, FullCalendar drag-and-drop/resize (`POST /calendar/api/events/{id}/move` for non-recurring Nextcloud events), and 1-click **"Track Session"** links pre-filling `#newSessionModal` on [`sessions.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/sessions.html).
   - Added opt-in calendar write protection via `slm.caldav.calendar-read-only` (`SLM_CALDAV_CALENDAR_READ_ONLY`, **default `true`**) in [`CalDavProperties.java`](src/main/java/de/oberamsystems/slm/config/CalDavProperties.java) so Nextcloud `VEVENT` calendars remain read-only by default (disabling UI create/edit/delete/drag controls and rejecting `VEVENT` mutations across REST, service, and MCP layers) while keeping `VTODO` tasks fully mutable.
   - Extended [`McpCalendarTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpCalendarTools.java) with `getDailyBriefing`, `createNextcloudEvent`, `updateNextcloudEvent`, `deleteNextcloudEvent`, `updateNextcloudTask`, and `deleteNextcloudTask`.

### Consequences & Trade-offs
- **Benefits**: Zero schema migrations; turns `/` into an actionable morning dashboard and `/calendar` into a unified calendar/task hub with native SLM overlays, safe read-only calendar defaults, and direct session tracking.
- **Constraints**: Calendar `VEVENT` mutations require explicitly setting `slm.caldav.calendar-read-only=false` (`SLM_CALDAV_CALENDAR_READ_ONLY=false`). Drag-and-drop rescheduling is intentionally restricted to non-recurring CalDAV events (recurring series require explicit modal editing to avoid unintended `RRULE` overrides).

---

## ADR 052: Learning Plans (*Lernpläne*) & Hybrid AI/Structured Generation from Lecture Notes

### Status
Accepted (v0.0.4)

### Context
SLM tracked university [`Course`](src/main/java/de/oberamsystems/slm/model/Course.java) entities, [`LectureSession`](src/main/java/de/oberamsystems/slm/model/LectureSession.java) study logs, and Markdown [`LectureNote`](src/main/java/de/oberamsystems/slm/model/LectureNote.java) records, but lacked a dedicated *Lernplan* (Learning Plan) structure to break down exam subject matter into prioritized, trackable topics—and lacked an automated way (including via MCP) to synthesize a learning plan directly from recorded lecture notes.

### Decision
1. **Schema & Mutable Entities (`migration_2026-12-25_4.sql`)**:
   - Added UUIDv7 tables `learning_plan` (optionally linked to `course(id) ON DELETE SET NULL` to support both university courses and standalone self-study plans, reusing `status_type`) and `learning_plan_topic` (`CHECK`-constrained `VARCHAR(20)` status `TODO`/`IN_PROGRESS`/`REVIEW`/`MASTERED`, `priority 1..5`, `estimated_minutes`, `target_date`, `sort_order`, Markdown `details`, and traceability FK `lecture_note_id REFERENCES lecture_note(id) ON DELETE SET NULL`) across `tables.sql`, `init.sql`, `schema-init.sql`, and transactional [`migration_2026-12-25_4.sql`](src/main/resources/migration_2026-12-25_4.sql).
2. **Hybrid Generation Engine (`LearningPlanGeneratorService`)**:
   - Supports generating a learning plan for an entire `Course` or filtering to a single lecture (`lectureNumber` or `lectureNoteId`), as well as appending topics into an `existingPlanId`.
   - Uses Spring AI's configured `ChatModel` (`useAi = true`, with `spring.ai.openai.timeout=15m` and `spring.ai.openai.max-retries=0` configured for local reasoning LLMs like `Qwen4-35B-A3B`) to synthesize structured JSON study topics in the notes' language, automatically falling back to deterministic Markdown heading (`##`/`###`) + key-concept + homework extraction whenever the LLM is unavailable, disabled (`useAi = false`), or returns invalid JSON.
   - Automatically distributes per-topic `target_date` pacing across the remaining days before the plan/exam target date.
3. **Web Hub & MCP Tools**:
   - Built [`LearningPlanController.java`](src/main/java/de/oberamsystems/slm/controller/LearningPlanController.java), [`learning-plans.html`](src/main/resources/templates/learning-plans.html), and [`learning-plan-detail.html`](src/main/resources/templates/learning-plan-detail.html) (1-click status cycle, reordering, Markdown details rendering, source-note chips, and **Track Study Session** pre-fill), plus a **Learning Plans** card & 1-click **Generate** button in [`course-detail.html`](src/main/resources/templates/course-detail.html).
   - Extended [`McpAcademicTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpAcademicTools.java) with `generateLearningPlanFromLectureNotes`, `listLearningPlans`, `getLearningPlan`, `createLearningPlan`, `addLearningPlanTopic`, `updateLearningPlanTopicStatus`, `deleteLearningPlan`, and `getLectureNote`.

### Consequences & Trade-offs
- **Benefits**: Turns recorded lecture notes into an actionable, paced exam study checklist with full traceability back to source notes, works both offline (deterministic extraction) and with local/remote LLMs, and supports standalone non-university learning plans.
- **Constraints**: Existing databases must apply [`migration_2026-12-25_4.sql`](src/main/resources/migration_2026-12-25_4.sql) before deploying.

---

## ADR 053: Asynchronous Learning Plan Generation Job Queue (Single Active LLM Worker & FIFO Queue)

### Status
Accepted (v0.0.4)

### Context
Synthesizing a full-detail *Lernplan* from multiple lecture notes using a local reasoning LLM (`Qwen4-35B-A3B`) legitimately takes ~2+ minutes. Running `POST /learning-plans/generate` synchronously blocked the browser modal and HTTP request thread for the entire duration, and concurrent clicks could overload the local GPU/LLM server.

### Decision
1. **Persistent Job Queue Schema (`migration_2026-12-25_5.sql`)**:
   - Added UUIDv7 table `learning_plan_generation_job` (`QUEUED`, `RUNNING`, `COMPLETED`, `FAILED`, `CANCELLED`) across `tables.sql`, `init.sql`, `schema-init.sql`, and transactional [`migration_2026-12-25_5.sql`](src/main/resources/migration_2026-12-25_5.sql) alongside [`LearningPlanGenerationJob.java`](src/main/java/de/oberamsystems/slm/model/LearningPlanGenerationJob.java) and [`LearningPlanJobStatus.java`](src/main/java/de/oberamsystems/slm/model/LearningPlanJobStatus.java).
2. **Configurable Single-Worker FIFO Executor (`LearningPlanJobService`)**:
   - Added `slm.learning-plan.generation-concurrency` (`SLM_LEARNING_PLAN_CONCURRENCY`, **default `1`**) backed by a dedicated fixed-size FIFO `ThreadPoolExecutor` (`LinkedBlockingQueue`), ensuring at most 1 learning plan is actively generated by the LLM while additional jobs wait in FIFO order.
   - Dispatches jobs strictly `afterCommit()`, deduplicates identical active targets (`courseId`, `lectureNumber`, `lectureNoteId`, `existingPlanId`), supports cancelling `QUEUED` jobs, recovers pending jobs on startup (marking interrupted `RUNNING` jobs `FAILED` and re-queuing `QUEUED` jobs), and executes the LLM HTTP call outside an open DB transaction in [`LearningPlanGeneratorService.java`](src/main/java/de/oberamsystems/slm/service/LearningPlanGeneratorService.java) to keep HikariCP connections free.
3. **Instant UI Dispatch, Live Polling & MCP Tools**:
   - Updated `POST /learning-plans/generate` to enqueue and redirect immediately; added `POST /learning-plans/jobs/{jobId}/cancel` and `GET /learning-plans/api/jobs` polled every 3 seconds by [`learning-plans.html`](src/main/resources/templates/learning-plans.html) and [`course-detail.html`](src/main/resources/templates/course-detail.html) while active jobs exist.
   - Added `enqueueLearningPlanGeneration`, `listLearningPlanJobs`, `getLearningPlanJob`, and `cancelLearningPlanJob` to [`McpAcademicTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpAcademicTools.java).

### Consequences & Trade-offs
- **Benefits**: Sub-50 ms UI response on **Generate**, zero GPU contention from parallel LLM calls by default, live progress visibility with direct **Open Plan →** links, and durable queue state across browser refreshes/restarts.
- **Constraints**: Existing databases must apply [`migration_2026-12-25_5.sql`](src/main/resources/migration_2026-12-25_5.sql) before deploying.

---

## ADR 054: Global Live Session Timer (`paused_at`), `Ctrl+K` Universal Search & Cross-Domain Life Insights (`/insights`)

### Status
Accepted (v0.0.4)

### Context
SLM's modules operated primarily as post-hoc loggers without a cross-page live stopwatch, quick keyboard navigation/search, or a unified cross-domain analytics view synthesizing Productivity, Sport, Sleep, Mood, Habits, Learning Plans, and Finances.

### Decision
1. **Reload-Proof Live Session Timer (`E1`, `migration_2026-12-25_6.sql`)**:
   - Added nullable `session.paused_at TIMESTAMPTZ` across `tables.sql`, `init.sql`, `schema-init.sql`, and transactional [`migration_2026-12-25_6.sql`](src/main/resources/migration_2026-12-25_6.sql). Pausing persists `paused_at` (`status = 'PAUSED'`); resuming or stopping folds `Duration.between(paused_at, now)` automatically into `break_duration`.
   - Built [`SessionTimerService.java`](src/main/java/de/oberamsystems/slm/service/SessionTimerService.java), [`SessionTimerController.java`](src/main/java/de/oberamsystems/slm/controller/SessionTimerController.java) (`/sessions/api/timer/**`), and a floating global timer/Pomodoro dock in [`slm-global.js`](src/main/resources/static/js/slm-global.js) injected across pages via [`fragments/layout.html`](src/main/resources/templates/fragments/layout.html).
2. **Global Command Palette (`Ctrl+K`) & Universal Search (`E2`)**:
   - Built [`GlobalSearchService.java`](src/main/java/de/oberamsystems/slm/service/GlobalSearchService.java) & [`GlobalSearchController.java`](src/main/java/de/oberamsystems/slm/controller/GlobalSearchController.java) (`GET /search/api`) searching 8 live SLM domains (Humans, Courses, Lecture Notes, Learning Plans & Topics, Books, Contracts, Accounting Transactions, CalDAV Events & Tasks), paired with a keyboard-navigable `Ctrl+K`/`Cmd+K` palette and 30+ static routes/actions in [`slm-global.js`](src/main/resources/static/js/slm-global.js).
3. **Life Analytics & Weekly/Monthly Review (`E3`, `/insights`)**:
   - Built [`LifeInsightsService.java`](src/main/java/de/oberamsystems/slm/service/LifeInsightsService.java), [`InsightsController.java`](src/main/java/de/oberamsystems/slm/controller/InsightsController.java), and [`insights.html`](src/main/resources/templates/insights.html) (D3 + Billboard.js) preserving ADR 011 (Four Pillars) and ADR 012 (Net Focused Time purity), computing period-over-period KPIs, Four Pillars balance trends, 12-week habit consistency heatmap + streaks, optional savings rate, and sample-guarded (`n >= 5`) cross-domain correlations.
4. **MCP Tools**:
   - Added `getActiveSessionTimer`, `startSessionTimer`, `pauseSessionTimer`, `resumeSessionTimer`, `stopSessionTimer` to [`McpSessionTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpSessionTools.java), `universalSearch` to [`McpActivityTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpActivityTools.java), and `getLifeInsights` to [`McpWellnessTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpWellnessTools.java).

### Consequences & Trade-offs
- **Benefits**: Turns SLM into a live daily driver with instant `Ctrl+K` navigation, reload-proof pause/resume break tracking across every page, and transparent cross-domain analytics.
- **Constraints**: Existing databases must apply [`migration_2026-12-25_6.sql`](src/main/resources/migration_2026-12-25_6.sql) before deploying.

---

## ADR 055: Extensible Polymorphic `Job` Hierarchy (`InheritanceType.JOINED`) & `JobHandler` SPI

### Status
Accepted (v0.0.5 — generalizes ADR 053)

### Context
ADR 053 introduced a standalone `learning_plan_generation_job` table and executor specifically for Learning Plans. With Part 4 adding three new asynchronous OCR/LLM workflows (Vault Auto-Tagging, Lab/Drug-Level PDF-OCR, Receipt Vision-OCR) and Part 5/50 planning additional long-running jobs (Flashcard generation, automated backups), duplicating job tables and executors would fragment queue monitoring and allow concurrent LLM jobs across domains to contend for the local GPU.

### Decision
1. **Polymorphic Root Entity (`job` + `InheritanceType.JOINED`)**:
   - Mirroring [`Session.java`](src/main/java/de/oberamsystems/slm/model/Session.java) (ADR 001/018), introduced root table `job` (`UUIDv7`, `@DiscriminatorColumn(name = "job_type")`) owning common lifecycle columns (`job_type`, `queue_name`, `status`, `title`, `progress_percent`, `message`, `created_at`, `started_at`, `finished_at`) and abstract entity [`Job.java`](src/main/java/de/oberamsystems/slm/model/Job.java) with [`JobStatus.java`](src/main/java/de/oberamsystems/slm/model/JobStatus.java).
   - Migrated `learning_plan_generation_job` (`LEARNING_PLAN`) cleanly to extend `Job` in [`migration_2026-12-25_7.sql`](src/main/resources/migration_2026-12-25_7.sql) without data loss, alongside new joined subclasses `vault_tagging_job` (`VAULT_TAGGING`), `lab_report_ocr_job` (`LAB_REPORT_OCR`), and `receipt_ocr_job` (`RECEIPT_OCR`).
2. **Plugin SPI & Shared GPU-Safe Queue Lanes (`JobHandler<T>` + `JobExecutionService`)**:
   - Introduced [`JobHandler.java`](src/main/java/de/oberamsystems/slm/service/job/JobHandler.java) and [`JobExecutionService.java`](src/main/java/de/oberamsystems/slm/service/job/JobExecutionService.java) managing named FIFO `ThreadPoolExecutor` lanes (`LLM` defaulting to `slm.jobs.llm-concurrency=1`; `DEFAULT` defaulting to `2`), unified startup recovery, `afterCommit` dispatch, cancellation, and `/jobs` monitoring ([`JobController.java`](src/main/java/de/oberamsystems/slm/controller/JobController.java)).

### Consequences & Trade-offs
- **Benefits**: Adding any future background job requires only a `Job` subclass and a Spring `JobHandler<T>` bean; all LLM/OCR jobs share one GPU-safe FIFO lane and a single `/jobs` monitor.
- **Constraints**: Existing databases must apply [`migration_2026-12-25_7.sql`](src/main/resources/migration_2026-12-25_7.sql).

---

## ADR 056: Personal Document Vault, Multi-Tier PDFBox/Tesseract/PaddleOCR/Vision-LLM Engine, Health Lab/TDM & Receipt OCR Pipeline

### Status
Accepted (v0.0.5)

### Context
Users needed a unified paperless archive with expiry reminders (`P3`), clinical lab & therapeutic drug-level (*Medikamentenspiegel* / TDM) PDF-OCR tracking alongside biometrics, vaccinations, and workout imports (`P5`), and receipt/invoice OCR feeding double-entry Accounting (`P8`).

### Decision
1. **Unified ADR 007 Document Vault (`vault_document`)**:
   - Stored all uploaded vault files, lab PDFs, and receipts in `${SLM_DOCUMENTS_DIR:./data/documents}` via [`VaultDocumentStorageService.java`](src/main/java/de/oberamsystems/slm/service/VaultDocumentStorageService.java) with canonical path traversal defense, SHA-256 checksums, expiry alerts in [`DailyBriefingService.java`](src/main/java/de/oberamsystems/slm/service/DailyBriefingService.java), and full-text search in [`GlobalSearchService.java`](src/main/java/de/oberamsystems/slm/service/GlobalSearchService.java).
2. **Resilient 5-Step Pure-Java + Optional CLI OCR Pipeline (`DocumentOcrService`)**:
   - Step 1: Digital PDF text via Apache PDFBox `3.0.4` (`PDFTextStripper`).
   - Step 2: 200 DPI PNG rasterization (`PDFRenderer`) for scanned PDFs.
   - Step 3a / 3b: Auto-detected optional local `tesseract` (`deu+eng`) and `paddleocr` (v3 & v2 CLI output parsing, `german`) fallbacks on `$PATH`.
   - Step 4: Transaction-free Spring AI `ChatModel` JSON extraction (supporting optional multimodal Vision `Media` via `SLM_OCR_VISION_MODEL`).
   - Step 5: Deterministic German/English regex fallback ensuring graceful degradation and LLM-free testability.
3. **Health Hub, Lab/TDM & Pure-Java Workout Import (`/health`)**:
   - Modeled `medication`, `medication_dose_change`, `lab_report`, `lab_result` (with TDM `DRUG_LEVEL`, `TROUGH`/`PEAK` timing, `hours_since_last_dose`, and `SUBTHERAPEUTIC`/`THERAPEUTIC`/`SUPRATHERAPEUTIC` flags), `health_biometric`, and `vaccination`, plus pure-Java GPX 1.1, Garmin CSV, and Apple Health XML parsers in [`WorkoutImportService.java`](src/main/java/de/oberamsystems/slm/service/WorkoutImportService.java).
4. **Receipt OCR → Accounting (`/accounting/receipts`)**:
   - Modeled `receipt_ocr_draft`, auto-matched merchant rules via [`AccountingBankImportRuleService.java`](src/main/java/de/oberamsystems/slm/service/AccountingBankImportRuleService.java), and wired 1-click booking into [`AccountingService.java`](src/main/java/de/oberamsystems/slm/service/AccountingService.java) with automatic receipt attachment via [`AccountingAttachmentStorageService.java`](src/main/java/de/oberamsystems/slm/service/AccountingAttachmentStorageService.java).
5. **MCP Parity**:
   - Added [`McpDocumentTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpDocumentTools.java) and [`McpHealthTools.java`](src/main/java/de/oberamsystems/slm/mcp/McpHealthTools.java) registered in [`McpServerConfig.java`](src/main/java/de/oberamsystems/slm/mcp/McpServerConfig.java).

### Consequences & Trade-offs
- **Benefits**: Zero native-library crash risk (pure-Java PDFBox + StAX), automatic use of host `tesseract`/`paddleocr`/Vision-LLM when installed, and seamless integration across Vault, Health, Accounting, Daily Briefing, and `Ctrl+K` search.
- **Constraints**: Binary `.fit` workout decoding remains optional future work; existing databases must run [`migration_2026-12-25_7.sql`](src/main/resources/migration_2026-12-25_7.sql).
