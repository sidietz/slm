# Implementation Plan: Nextcloud CalDAV Integration (`/calendar`)

## Confirmed Scope & Decisions

Based on your refinement answers, this plan adds a Nextcloud CalDAV integration to SLM:

1. **Sync Direction (Phase 1)**:
   - **Calendar Events (`VEVENT`)**: Read-only pull from Nextcloud (including recurring `RRULE` expansion & `EXDATE` handling).
   - **Tasks (`VTODO`)**: Two-way sync — view, filter, **create new tasks**, and **toggle completed/open** directly in SLM, pushed immediately to Nextcloud via CalDAV `PUT` with lossless raw-iCal preservation.
2. **Configuration & Discovery**:
   - Server URL, username, and Nextcloud App Password configured via [`application.properties`](file:///home/simon/code/eclipse/slm/src/main/resources/application.properties) / environment variables (`SLM_CALDAV_*`, also wired in [`docker-compose.yml`](file:///home/simon/code/eclipse/slm/docker-compose.yml)) — no credentials stored in PostgreSQL.
   - Automatic **`PROPFIND`** discovery of all Nextcloud calendars and task lists, each individually toggleable (`enabled`) in the UI.
3. **Local PostgreSQL Cache & Incremental Sync**:
   - Cached in `caldav_calendar`, `caldav_event`, and `caldav_task` tables, synced periodically via `@Scheduled` (default every 15 minutes) plus a manual **"Sync Now"** button using CalDAV `CTag` / `ETag` change detection.
   - Makes `/calendar` instant and exposes Nextcloud events & tasks directly to **AI Chat / MCP**.
4. **Dedicated `/calendar` Hub**:
   - Accessible from the Home dashboard ([`index.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/index.html)) with three tabs: **Calendar & Agenda** (Month/Week/List via FullCalendar), **Tasks (`VTODO`)**, and **Calendars & Sync**.

---

## 1. Dependencies & Configuration

### Dependency ([`build.gradle`](file:///home/simon/code/eclipse/slm/build.gradle))
- Add **`org.mnode.ical4j:ical4j:4.1.1`** for RFC 5545 iCalendar parsing, `VTIMEZONE` resolution, `RRULE` / `EXDATE` recurrence expansion, and lossless `VTODO` serialization.
- Use Java 27's built-in `java.net.http.HttpClient` + `javax.xml.parsers.DocumentBuilder` for CalDAV (`PROPFIND`, `REPORT`, `GET`, `PUT`, `DELETE`) — no heavy third-party WebDAV client library required.

### Configuration (`CalDavProperties.java`, [`application.properties`](file:///home/simon/code/eclipse/slm/src/main/resources/application.properties), [`docker-compose.yml`](file:///home/simon/code/eclipse/slm/docker-compose.yml))
```properties
# Nextcloud CalDAV Integration (ADR 049)
slm.caldav.enabled=${SLM_CALDAV_ENABLED:false}
slm.caldav.base-url=${SLM_CALDAV_BASE_URL:}
slm.caldav.username=${SLM_CALDAV_USERNAME:}
slm.caldav.password=${SLM_CALDAV_PASSWORD:}
slm.caldav.sync-interval-ms=${SLM_CALDAV_SYNC_INTERVAL_MS:900000}
```
- `base-url` accepts either the Nextcloud calendar home URL (`https://cloud.example.com/remote.php/dav/calendars/<user>/`) or root Nextcloud URL (normalized automatically to `/remote.php/dav/calendars/<username>/` if only host is supplied).
- Credentials are never logged or persisted in the database.

---

## 2. Database Schema & Transactional Migration (`migration_2026-12-25.sql`)

### Tables (UUIDv7)
1. **`caldav_calendar`**:
   - `id UUID PRIMARY KEY DEFAULT uuidv7()`
   - `href TEXT NOT NULL UNIQUE`
   - `display_name TEXT NOT NULL`
   - `color TEXT`
   - `ctag TEXT`
   - `supports_events BOOLEAN NOT NULL DEFAULT TRUE`
   - `supports_tasks BOOLEAN NOT NULL DEFAULT FALSE`
   - `enabled BOOLEAN NOT NULL DEFAULT TRUE`
   - `last_synced_at TIMESTAMPTZ`
   - `last_sync_error TEXT`
2. **`caldav_event`**:
   - `id UUID PRIMARY KEY DEFAULT uuidv7()`
   - `calendar_id UUID NOT NULL REFERENCES caldav_calendar(id) ON DELETE CASCADE`
   - `uid TEXT NOT NULL`
   - `href TEXT NOT NULL`
   - `etag TEXT`
   - `summary TEXT NOT NULL`
   - `description TEXT`
   - `location TEXT`
   - `start_time TIMESTAMPTZ NOT NULL`
   - `end_time TIMESTAMPTZ NOT NULL`
   - `all_day BOOLEAN NOT NULL DEFAULT FALSE`
   - `rrule TEXT`
   - `status TEXT`
   - `categories TEXT`
   - `raw_ical TEXT`
   - `updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP`
   - `UNIQUE (calendar_id, href)` + `idx_caldav_event_start` & `idx_caldav_event_cal_start`
3. **`caldav_task`**:
   - `id UUID PRIMARY KEY DEFAULT uuidv7()`
   - `calendar_id UUID NOT NULL REFERENCES caldav_calendar(id) ON DELETE CASCADE`
   - `uid TEXT NOT NULL`
   - `href TEXT NOT NULL`
   - `etag TEXT`
   - `summary TEXT NOT NULL`
   - `description TEXT`
   - `status TEXT NOT NULL DEFAULT 'NEEDS-ACTION'` (`NEEDS-ACTION`, `IN-PROCESS`, `COMPLETED`, `CANCELLED`)
   - `priority SMALLINT NOT NULL DEFAULT 0` (RFC 5545 `0`–`9`)
   - `percent_complete SMALLINT NOT NULL DEFAULT 0`
   - `due_date TIMESTAMPTZ`
   - `start_date TIMESTAMPTZ`
   - `completed_at TIMESTAMPTZ`
   - `categories TEXT`
   - `parent_uid TEXT` (Nextcloud Tasks subtasks via `RELATED-TO`)
   - `raw_ical TEXT` (preserved for lossless `PUT` write-back)
   - `updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP`
   - `UNIQUE (calendar_id, href)` + `idx_caldav_task_status_due` & `idx_caldav_task_cal`

### Schema Synchronization (`AGENTS.md` Rules 5 & 6)
- Synchronize [`src/main/resources/tables.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/tables.sql), [`init.sql`](file:///home/simon/code/eclipse/slm/init.sql), and [`src/test/resources/schema-init.sql`](file:///home/simon/code/eclipse/slm/src/test/resources/schema-init.sql).
- Create idempotent transactional [`src/main/resources/migration_2026-12-25.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/migration_2026-12-25.sql) (`BEGIN;` ... `COMMIT;`).

---

## 3. Backend Services & Sync Engine

### Entities & Repositories (`de.oberamsystems.slm.model`)
- Mutable JavaBean `@Entity` classes (ADR 002): `CalDavCalendar`, `CalDavEvent`, `CalDavTask`.
- Repositories: `CalDavCalendarRepository`, `CalDavEventRepository`, `CalDavTaskRepository`.

### Services (`de.oberamsystems.slm.service`)
1. **`CalDavClient.java`** (WebDAV / CalDAV HTTP transport):
   - `discoverCalendars()`: sends `PROPFIND` (`Depth: 1`) for `displayname`, `getctag`, `calendar-color`, `supported-calendar-component-set`, `resourcetype` (with XXE-safe XML parsing: `disallow-doctype-decl = true`).
   - `fetchCalendarObjects(String calendarHref, String componentType)`: sends CalDAV `REPORT` (`calendar-query` for `VEVENT` or `VTODO`) returning `(href, etag, rawIcal)` records.
   - `putCalendarObject(String objectHref, String icalBody, @Nullable String ifMatchEtag, boolean createOnly)`: executes HTTP `PUT` (`Content-Type: text/calendar; charset=utf-8`, `If-None-Match: *` on create, `If-Match` on update) and returns the server's new `ETag`.
2. **`CalDavIcalService.java`** (RFC 5545 parsing, `RRULE` expansion, lossless `VTODO` serialization):
   - Parses `VEVENT` (handling timed, all-day `DATE`, `TZID`, UTC `Z`, `DURATION` fallback when `DTEND` is omitted, `RRULE`, `CATEGORIES`, `LOCATION`, `STATUS`).
   - Expands recurring `VEVENT`s (`rrule != null`) across a requested `[from, to]` window (respecting `EXDATE` from `raw_ical` and `TimeZoneConfig.getZoneId()`).
   - Parses `VTODO` (`SUMMARY`, `DESCRIPTION`, `STATUS`, `PRIORITY`, `PERCENT-COMPLETE`, `DUE`, `DTSTART`, `COMPLETED`, `CATEGORIES`, `RELATED-TO`).
   - Builds RFC 5545 `VTODO` for newly created tasks and losslessly updates `STATUS` / `PERCENT-COMPLETE` / `COMPLETED` / `DTSTAMP` / `LAST-MODIFIED` inside existing `raw_ical` on toggle so Nextcloud metadata (`VALARM`, `RELATED-TO`, custom `X-*` properties) is preserved.
3. **`CalDavSyncService.java`** (Orchestrator + Scheduler):
   - `@Scheduled(fixedDelayString = "${slm.caldav.sync-interval-ms:900000}", initialDelay = 30000)` runs automatically only when `caldavProperties.isConfigured()`.
   - `syncAll(boolean forceFull)`:
     1. Discovers calendars via `PROPFIND`, upserts `caldav_calendar` (preserving user's `enabled` toggle).
     2. For each `enabled` calendar: skips if `!forceFull && ctagUnchanged`, otherwise fetches `VEVENT` and/or `VTODO` items, upserts changed `ETag`s, prunes remotely deleted `href`s, and updates `ctag` + `last_synced_at` (recording any per-calendar error cleanly without aborting other calendars).
   - `createTask(UUID calendarId, String summary, @Nullable String description, @Nullable LocalDate dueDate, int priority)`: pushes via CalDAV `PUT` and persists local `CalDavTask`.
   - `toggleTaskCompleted(UUID taskId)`: updates `raw_ical` & status, pushes via CalDAV `PUT` (retrying once on `412` if ETag changed), and saves locally.
   - `getExpandedEvents(OffsetDateTime from, OffsetDateTime to, @Nullable UUID calendarId)`: combines non-recurring events in range with expanded instances of recurring events from enabled calendars.

---

## 4. Web Controller, Security & UI (`/calendar`)

### [`CalendarController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/CalendarController.java) & [`SecurityConfig.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/SecurityConfig.java)
- Permit `/calendar`, `/calendar/**` in `SecurityConfig.java`.
- Endpoints:
  - `GET /calendar`: renders [`calendar.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/calendar.html) with tabs (`CALENDAR`, `TASKS`, `SYNC`), KPI cards (Upcoming Events 7d, Open Tasks, Overdue Tasks, Enabled Calendars), filtered tasks, and discovered calendars.
  - `GET /calendar/api/events`: JSON feed (`start`, `end`, optional `calendarId`) for FullCalendar with per-calendar colors and expanded `RRULE` instances.
  - `POST /calendar/sync`: triggers manual sync (`force=true` option) with flash summary (calendars, events, tasks synced).
  - `POST /calendar/calendars/{id}/toggle`: toggles a discovered calendar's `enabled` flag.
  - `POST /calendar/tasks`: creates a new `VTODO` task in the selected task-capable Nextcloud calendar and pushes via CalDAV `PUT`.
  - `POST /calendar/tasks/{id}/toggle`: 1-click toggle Completed ↔ Needs Action pushed to Nextcloud.

### [`calendar.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/calendar.html) & [`index.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/index.html)
- Add a **Calendar & Tasks** card (or quick button) on [`index.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/index.html) linking to `/calendar`.
- **Tab 1 — Calendar & Agenda**: FullCalendar (`dayGridMonth`, `timeGridWeek`, `listWeek` views) + color-coded calendar filter pills + event detail modal (title, time, location, description, calendar badge, recurrence badge).
- **Tab 2 — Tasks (`VTODO`)**: Filter bar (Task List, Open/Completed/All, Priority, Search), clean task rows with 1-click completion checkbox, overdue red badge, priority pill, due date, subtask indicator, and **Add Task** modal.
- **Tab 3 — Calendars & Sync**: Connection status banner (with copyable `SLM_CALDAV_*` config hint when not yet configured), **Sync Now** & **Force Full Sync** buttons, and discovered calendar table with enable/disable switches and last-sync timestamps.

---

## 5. MCP Tools (`AGENTS.md` Rule 9)

Extend [`McpCalendarTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpCalendarTools.java) (already registered in `McpServerConfig.java`):
- `listCalDavCalendars`: lists discovered Nextcloud calendars/task lists (`id`, `displayName`, `supportsEvents`, `supportsTasks`, `enabled`, `lastSyncedAt`).
- `getNextcloudEvents(daysAhead, calendarName, limit)`: returns upcoming Nextcloud events (with `RRULE` expansion, sorted chronologically ascending for upcoming agenda).
- `listNextcloudTasks(openOnly, calendarName, search, limit)`: returns Nextcloud `VTODO` tasks (default `openOnly = true`, sorted by due date ascending with nulls last).
- `createNextcloudTask(summary, calendarId, calendarName, dueDateStr, priority, description)`: creates a new task on Nextcloud and caches it locally.
- `toggleNextcloudTaskCompleted(taskId)`: toggles completion status and pushes to Nextcloud.
- `syncCalDavNow(forceFull)`: triggers an immediate CalDAV sync.

---

## 6. Verification & Documentation

- **Unit Tests (`CalDavIcalServiceTest.java`)**:
  - `VEVENT` timed, all-day, `TZID=Europe/Berlin`, `RRULE` weekly/monthly expansion, and `EXDATE` exclusion.
  - `VTODO` parsing, creation serialization, and lossless `COMPLETED` ↔ `NEEDS-ACTION` round-trip preserving Nextcloud `RELATED-TO` / `VALARM` / `X-*` properties.
- **Integration Test (`CalDavIntegrationIT.java`, `@Transactional` extending `AbstractIntegrationTest`)**:
  - Spins up an in-process JDK `HttpServer` mocking Nextcloud SabreDAV (`PROPFIND` discovery, `REPORT` returning `VEVENT` + recurring `VEVENT` + `VTODO`, `PUT` create task, `PUT` toggle completed, `CTag` skip-on-unchanged, and pruning deleted items).
  - Exercises `/calendar`, `/calendar/api/events`, `POST /calendar/sync`, `POST /calendar/tasks`, `POST /calendar/tasks/{id}/toggle`, and `McpCalendarTools`.
- **Living Docs**:
  - Add **ADR 049** in [`DECISIONS.md`](file:///home/simon/code/eclipse/slm/DECISIONS.md) and update [`CHANGELOG.md`](file:///home/simon/code/eclipse/slm/CHANGELOG.md).
