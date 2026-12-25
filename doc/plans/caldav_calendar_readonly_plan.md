# Implementation Plan — Read-Only Mode for CalDAV Calendar Events (`slm.caldav.calendar-read-only`)

## Goal
Introduce a configuration property **`slm.caldav.calendar-read-only`** (default **`true`**) that restores the previous safe default where **Nextcloud calendar events (`VEVENT`) are read-only**, while **Nextcloud tasks (`VTODO`) remain fully mutable** (create, complete/reopen, edit, reparent, delete). All calendar event create/edit/delete/drag controls in the UI and all server/MCP write paths will honor this flag.

---

## 1. Configuration Property & Environment Variable

- **[`CalDavProperties.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/config/CalDavProperties.java)**:
  - Add field `private boolean calendarReadOnly = true;` with `isCalendarReadOnly()` / `setCalendarReadOnly(boolean)`.
  - Add convenience helper `public boolean isCalendarWritable() { return isConfigured() && !calendarReadOnly; }`.
- **[`application.properties`](file:///home/simon/code/eclipse/slm/src/main/resources/application.properties)**:
  - Add:
    ```properties
    slm.caldav.calendar-read-only=${SLM_CALDAV_CALENDAR_READ_ONLY:true}
    ```
- **[`docker-compose.yml`](file:///home/simon/code/eclipse/slm/docker-compose.yml)**:
  - Expose `- SLM_CALDAV_CALENDAR_READ_ONLY=${SLM_CALDAV_CALENDAR_READ_ONLY:-true}` alongside the other `SLM_CALDAV_*` variables.

---

## 2. Server-Side Write Guards (Defense in Depth)

- **[`CalDavSyncService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/CalDavSyncService.java)**:
  - Add a guard helper `assertCalendarWritable()` called at the start of `createEvent(...)`, `updateEvent(...)`, and `deleteEvent(...)`:
    ```java
    if (properties.isCalendarReadOnly()) {
        throw new IllegalStateException(
                "Nextcloud calendar events are read-only (slm.caldav.calendar-read-only=true).");
    }
    ```
  - **Tasks (`VTODO`) are untouched**: `createTask`, `toggleTaskCompleted`, `updateTask`, and `deleteTask` continue to check only `properties.isConfigured()`.
- **[`CalendarController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/CalendarController.java)**:
  - `viewCalendar(...)`: Expose `caldavCalendarReadOnly` (`properties.isCalendarReadOnly()`) and `caldavCalendarWritable` (`properties.isCalendarWritable()`) to the Thymeleaf model.
  - `getEventsJson(...)`:
    - Set `item.put("editable", properties.isCalendarWritable() && !ev.recurring());`
    - Set `ext.put("editable", properties.isCalendarWritable());`
  - `moveEvent(...)` (`POST /calendar/api/events/{id}/move`):
    - Return **`403 Forbidden`** with `{"status":"ERROR","message":"Nextcloud calendar events are read-only (slm.caldav.calendar-read-only=true)."}` when `properties.isCalendarReadOnly()` is `true`.
  - Form endpoints (`POST /calendar/events`, `/calendar/events/{id}/update`, `/calendar/events/{id}/delete`):
    - Automatically catch the `IllegalStateException` from `CalDavSyncService` and display a clean error flash banner on redirect.

---

## 3. UI Controls in [`calendar.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/calendar.html)

- **Calendar Tab — `+ New Event` Button & Badge**:
  - Bind `th:disabled="${!caldavCalendarWritable or #lists.isEmpty(eventCalendars)}"` with a clear tooltip when read-only (`Calendar events are read-only (slm.caldav.calendar-read-only=true)`).
  - Show a compact `Events Read-Only` lock badge next to the button when `caldavConfigured && caldavCalendarReadOnly`.
- **FullCalendar Drag-and-Drop / Resize**:
  - Pass `caldavCalendarWritable` into the inline script and set `editable: caldavCalendarWritable` on the FullCalendar instance (disabling all drag/resize interactions when read-only).
  - Guard `handleMoveOrResize`, `openCreateEventModal()`, and `openEditEventFromDetail()` on `caldavCalendarWritable`.
- **Event Detail Modal (`#eventDetailModal`) — Edit & Delete Buttons**:
  - For CalDAV events (`source === 'CALDAV'` with an `eventId`):
    - Display the **Edit** (`#evModalEditBtn`) and **Delete** (`#evModalDeleteBtn`) buttons, and set `.disabled = !caldavCalendarWritable` (with a read-only tooltip when disabled) so the buttons are visibly disabled rather than callable when read-only.
    - Prevent form submission on `#evModalDeleteForm` if `!caldavCalendarWritable`.
  - For read-only SLM native overlays (`BIRTHDAY`, `APPOINTMENT`, `EXAM`, `BILL`): keep Edit and Delete hidden (`d-none`) as before, while keeping **Open in SLM** and **Track Session** active.
- **Sync Tab (`TAB 3`)**:
  - Show status pills indicating current permissions (`Events: Read-Only` vs. `Events: Read/Write`, `Tasks: Read/Write`).
- **Tasks Tab (`TAB 2`)**:
  - Unchanged — all task & subtask create, toggle, edit, and delete buttons remain enabled whenever `caldavConfigured` is `true`.

---

## 4. MCP Tools Synchronization

- **[`McpCalendarTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpCalendarTools.java)**:
  - Inject `CalDavProperties` and include `"eventsReadOnly": calDavProperties.isCalendarReadOnly()` in each entry returned by `listCalDavCalendars()` so LLM agents know immediately when calendar writes are disabled.
  - Update `@Tool` descriptions on `createNextcloudEvent`, `updateNextcloudEvent`, and `deleteNextcloudEvent` to state that they require `slm.caldav.calendar-read-only=false` (and fail with `IllegalStateException` otherwise).

---

## 5. Documentation & Verification

- **[`DECISIONS.md`](file:///home/simon/code/eclipse/slm/DECISIONS.md)** & **[`CHANGELOG.md`](file:///home/simon/code/eclipse/slm/CHANGELOG.md)**:
  - Document `slm.caldav.calendar-read-only` (default `true`) in ADR 051 and under `## [0.0.4]`.
- **[`DailyBriefingAndCalendarOverlaysIT.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/DailyBriefingAndCalendarOverlaysIT.java)**:
  - Add a dedicated test verifying the default **`calendarReadOnly = true`** behavior:
    - `GET /calendar` renders the read-only state and disabled `+ New Event` button.
    - `GET /calendar/api/events` returns `editable=false` for CalDAV events.
    - `POST /calendar/api/events/{id}/move` returns `403 Forbidden`.
    - `createEvent`, `updateEvent`, `deleteEvent` (service & MCP tools) throw `IllegalStateException` without calling `CalDavClient`.
    - `createTask`, `updateTask`, `toggleTaskCompleted`, and `deleteTask` **still succeed** while `calendarReadOnly = true`.
  - Update the existing write-back test to explicitly opt in with `calDavProperties.setCalendarReadOnly(false)` (and reset in `@BeforeEach` / test) so both modes are thoroughly verified.
- Run `./gradlew compileJava compileTestJava --rerun-tasks test -x jacocoTestReport` and verify 0 warnings and 100% green tests.
