# Implementation Plan — Phase 2B: Unified Daily Briefing & Calendar Power-Up (`I3`, `I4`)

This plan details the exact services, controllers, templates, MCP tools, documentation, and tests for **Phase 2B** from [`doc/tmp/part2_cross_module_integrations_plan.md`](file:///home/simon/code/eclipse/slm/doc/tmp/part2_cross_module_integrations_plan.md).

> [!NOTE]
> **Zero database schema migrations required.** All Phase 2B features operate on existing PostgreSQL tables (`caldav_calendar`, `caldav_event`, `caldav_task`, `human_event`, `appointment`, `course`, `accounting_scheduled_tx`, `habit`, `habit_entry`, `calendar_event`).

---

## 1. `I3` — Unified Daily Briefing ([`MasterScheduler.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/MasterScheduler.java) + [`index.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/index.html))

### Backend Service (`DailyBriefingService.java`)
New `@Service` in `de.oberamsystems.slm.service` aggregating a single structured `DailyBriefing` record for any target `LocalDate`:

```java
public record DailyBriefing(
        LocalDate date,
        List<CalendarEventView> todayCalDavEvents,
        List<CalendarEvent> todayLegacyEvents,
        List<CalDavTask> overdueTasks,
        List<CalDavTask> dueTodayTasks,
        List<HumanEvent> upcomingMilestones,      // next 7 days
        List<Appointment> upcomingAppointments,   // next 7 days
        List<Course> upcomingExams,               // next 14 days
        List<AccountingScheduledTx> dueBills,     // active due <= today in active book
        int autoPostedBillsCount,                 // populated when run from MasterScheduler
        List<Habit> habitsPendingToday,           // habits with no HabitEntry today
        int totalHabitCount)
```

- **Data sources** (obeying AGENTS.md Rule 8 deterministic ordering):
  1. **Today's Nextcloud Events**: `CalDavSyncService.getExpandedEvents(startOfDay, endOfDay, null)` (chronological ASC) + legacy `CalendarEventRepository.findByStartBetween(startOfDay, endOfDay)` for backward compatibility.
  2. **Overdue & Due-Today Tasks**: open `CalDavTask`s from enabled calendars split into `overdueTasks` (`dueDate < startOfDay`) and `dueTodayTasks` (`dueDate` within today), ordered by due date ASC then priority ASC.
  3. **Upcoming Milestones & Birthdays (7d)**: `HumanEventRepository.findUpcomingEventsWithinDays(7)` (ordered by `daysUntilNext ASC`).
  4. **Upcoming Medical Appointments (7d)**: `AppointmentRepository.findByStartBetween(startOfDay, startOfDay.plusDays(7), Sort.by("start").ascending())`.
  5. **Upcoming University Exams (14d)**: `CourseRepository.findByExamDateBetweenOrderByExamDateAsc(startOfDay, startOfDay.plusDays(14))`.
  6. **Due Scheduled Accounting Bills**: `AccountingScheduledService.getDueSchedules(today)` (gracefully wrapped in `try/catch` if no accounting book exists yet).
  7. **Habits Pending Today**: add `Set<Long> findHabitIdsCompletedBetween(OffsetDateTime from, OffsetDateTime to)` to [`HabitEntryRepository.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/HabitEntryRepository.java); compare against `HabitRepository.findAll(Sort.by("name").ascending())` to list habits not yet logged today.
- Helper `boolean hasActionableItems()` returning `true` when there is at least one event, due/overdue task, milestone, appointment, exam, due bill, or auto-posted bill (so morning emails aren't sent on completely empty days).

### Upgraded 06:00 AM Morning Digest (`EmailService` + `MasterScheduler`)
- **[`src/main/resources/templates/mail/briefing.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/mail/briefing.html)** (New):
  - Clean inline-styled HTML email with conditional sections for Today's Schedule (Nextcloud + legacy events), Overdue & Due Tasks, Upcoming Birthdays/Milestones & Appointments, Upcoming Exams, Finance (auto-posted & due bills), and Pending Habits.
- **[`EmailService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mail/EmailService.java)**:
  - Add `sendDailyBriefingEmail(String subject, DailyBriefing briefing)` rendering `mail/briefing.html` (logging errors via SLF4J instead of `printStackTrace`).
  - Keep existing `sendHtmlEmail(String subject, List<CalendarEvent> events)` intact so existing `EmailServiceTest` / `MasterSchedulerTest` continue passing.
- **[`MasterScheduler.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/MasterScheduler.java)**:
  - Inject `@Autowired(required = false) @Nullable DailyBriefingService dailyBriefingService`.
  - At 06:00 AM daily:
    1. Run `accountingScheduledService.postDueAutoSchedules()` and capture `autoPostedCount`.
    2. If `dailyBriefingService != null`, build `DailyBriefing` for today (passing `autoPostedCount`); if `briefing.hasActionableItems()`, send `[SLM] 📅 Daily Briefing — <E, dd.MM.yyyy>` via `mailer.sendDailyBriefingEmail(...)`.
    3. Fallback to legacy `repo.findByStartBetween(...)` + `sendNrMail(...)` when `dailyBriefingService == null` (preserves standalone unit test compatibility in `MasterSchedulerTest`).

### Upgraded Homepage "Today at a Glance" Strip ([`IndexController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/IndexController.java) + [`index.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/index.html))
- Inject `DailyBriefingService` into `IndexController` and add `briefing` to the model.
- In [`index.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/index.html), add a compact, scannable **4-card "Today at a Glance"** command strip right above the Management Modules grid (keeping existing spotlight banner & module tiles intact):
  1. **Today's Schedule**: count + next 3 CalDAV events (time & title) → link to `/calendar`.
  2. **Tasks Due & Overdue**: overdue badge (red if > 0) + due-today count + top 3 task titles → link to `/calendar?tab=TASKS`.
  3. **Milestones, Doctors & Exams**: upcoming 7d birthdays/milestones, appointments, and 14d exams → links to `/human-events`, `/appointments`, `/courses`.
  4. **Finance & Habits**: due scheduled bills badge → `/accounting/scheduled` + habits done/pending today (`X / Y done`) → `/last-done-habit-entries`.

---

## 2. `I4` — Unified `/calendar` Overlays + Full CalDAV Write-Back

### A. Toggleable SLM Native Overlays on `/calendar`
- Extend `GET /calendar/api/events` in [`CalendarController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/CalendarController.java) with optional boolean query parameters (default `true`):
  - `includeBirthdays`: projects `HumanEvent` next occurrences falling inside `[from, to]` as all-day events (`#ec4899` pink, `source: "BIRTHDAY"`, `linkUrl: "/human-events"`, non-editable in FullCalendar).
  - `includeAppointments`: queries `AppointmentRepository.findByStartBetween(from, to, ...)` (`#0d9488` teal, `source: "APPOINTMENT"`, `linkUrl: "/appointments"`, includes doctor name & speciality).
  - `includeExams`: queries `CourseRepository.findByExamDateBetweenOrderByExamDateAsc(from, to)` (`#0284c7` sky blue, `source: "EXAM"`, `linkUrl: "/courses/{id}"`, includes course code & exam location).
  - `includeBills`: projects active `AccountingScheduledTx` dates inside `[from, to]` by stepping `frequency.advance(...)` up to `min(endDate, to)` (bounded to max 60 projections per schedule for safety; `#d97706` amber, all-day, `source: "BILL"`, `linkUrl: "/accounting/scheduled"`, includes amount & auto-post status).
- Add a clean **SLM Overlays** toggle-pill row in [`calendar.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/calendar.html) (`Birthdays`, `Appointments`, `Exams`, `Scheduled Bills`) that dynamically updates FullCalendar's feed parameters and calls `calendar.refetchEvents()`.
- Every event JSON object includes `extendedProps.source` (`"CALDAV"`, `"BIRTHDAY"`, `"APPOINTMENT"`, `"EXAM"`, `"BILL"`), `extendedProps.eventId` (UUID for CalDAV events), `extendedProps.editable` (`true` only for non-recurring `CALDAV` events when `caldavConfigured`), and `extendedProps.linkUrl`.

### B. Full CalDAV Write-Back (`VEVENT` & `VTODO`)
1. **[`CalDavClient.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/CalDavClient.java)**:
   - Add `int deleteCalendarObject(String objectHref, @Nullable String ifMatchEtag)` sending HTTP `DELETE` (with `If-Match` when ETag provided, retrying without `If-Match` on `412`, treating `404` as idempotently deleted).
2. **[`CalDavIcalService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/CalDavIcalService.java)**:
   - `buildNewEventIcal(String uid, String summary, @Nullable String description, @Nullable String location, OffsetDateTime startTime, OffsetDateTime endTime, boolean allDay)`: generates RFC 5545 `VCALENDAR` + `VEVENT` (`VALUE=DATE` `DtStart`/`DtEnd` for all-day, zoned `Europe/Berlin` `ZonedDateTime` for timed events).
   - `updateEventInIcal(@Nullable String existingRawIcal, String fallbackUid, String summary, @Nullable String description, @Nullable String location, OffsetDateTime startTime, OffsetDateTime endTime, boolean allDay)`: losslessly updates the master `VEVENT` in-place (preserving `VALARM`, `CATEGORIES`, `X-*`).
   - `updateTaskDetailsInIcal(@Nullable String existingRawIcal, String fallbackUid, String summary, @Nullable String description, @Nullable LocalDate dueDate, int priority, @Nullable String parentUid)`: losslessly updates `VTODO` summary, description, due date, priority, and `RELATED-TO` (`RELTYPE=PARENT`) while preserving completion status, `VALARM`, and `X-*` properties.
3. **[`CalDavSyncService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/CalDavSyncService.java)**:
   - `createEvent(UUID calendarId, String summary, @Nullable String description, @Nullable String location, OffsetDateTime startTime, OffsetDateTime endTime, boolean allDay)`: `PUT` (`If-None-Match: *`) to Nextcloud + persist `CalDavEvent` + invalidate calendar `ctag`.
   - `updateEvent(UUID eventId, String summary, @Nullable String description, @Nullable String location, OffsetDateTime startTime, OffsetDateTime endTime, boolean allDay)`: `PUT` (with ETag + 412 fallback) + update cached `CalDavEvent` + invalidate `ctag`.
   - `deleteEvent(UUID eventId)`: `DELETE` on Nextcloud + delete `CalDavEvent` + invalidate `ctag`.
   - `updateTask(UUID taskId, String summary, @Nullable String description, @Nullable LocalDate dueDate, int priority, @Nullable UUID parentTaskId)`: enforces 0/1-level subtask invariant (cannot reparent a task under itself, under another subtask, or reparent a task that already has children under a parent!), pushes lossless `PUT`, updates `CalDavTask`.
   - `deleteTask(UUID taskId)`: `DELETE` on Nextcloud + delete `CalDavTask` (any child subtasks become top-level gracefully on reload/sync) + invalidate `ctag`.

### C. Controller Endpoints, Interactive UI & 1-Click "Start Session" Synergy
- **[`CalendarController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/CalendarController.java)**:
  - `POST /calendar/events`: create new Nextcloud `VEVENT`.
  - `POST /calendar/events/{id}/update`: edit existing Nextcloud `VEVENT`.
  - `POST /calendar/events/{id}/delete`: delete Nextcloud `VEVENT`.
  - `POST /calendar/api/events/{id}/move` (`@ResponseBody`): handles FullCalendar drag-and-drop / resize for non-recurring CalDAV events, returning `{ status: "OK" }` or HTTP 400/500 `{ status: "ERROR", message: "..." }` so FullCalendar calls `info.revert()` cleanly on failure.
  - `POST /calendar/tasks/{id}/update`: edit existing Nextcloud `VTODO` (summary, description, due date, priority, parent task).
  - `POST /calendar/tasks/{id}/delete`: delete Nextcloud `VTODO`.
  - Also pass `eventCalendars` (`enabledCalendars` supporting `VEVENT`) into `calendar.html`.
- **[`calendar.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/calendar.html)**:
  - Add CSRF `<meta name="_csrf">` / `<meta name="_csrf_header">` tags for `POST /calendar/api/events/{id}/move`.
  - Add **+ New Event** button beside calendar pills + **Create / Edit Event Modal** (calendar selector, summary, all-day toggle, start/end datetime or date inputs, location, description).
  - Upgrade **Event Detail Modal**:
    - For `CALDAV` events: show **Edit** and **Delete** buttons (when `caldavConfigured`) + **Track Session** dropdown (`Coding`, `Working`, `Learning`, `Lecture` linking to `/sessions?prefillType=...&prefillComment=<title>`).
    - For SLM native overlays (`BIRTHDAY`, `APPOINTMENT`, `EXAM`, `BILL`): show source badge + **"Open in SLM →"** button pointing to `linkUrl`.
  - Enable FullCalendar `editable: caldavConfigured` with `eventDrop` & `eventResize` callbacks calling `POST /calendar/api/events/{id}/move` (per-event `editable` flag ensures overlays and recurring events stay locked against accidental dragging).
  - In **Tasks** tab: add **Edit** (pencil icon opening unified Add/Edit Task modal pre-filled with current values & parent) and **Delete** (trash icon) + **Track Session** shortcut on tasks & subtasks!
- **1-Click "Start Session" Pre-fill ([`SessionController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/SessionController.java) + [`sessions.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/sessions.html))**:
  - Support optional `@RequestParam(required = false) @Nullable String prefillComment` on `GET /sessions` so clicking **Track Session** from `/calendar` opens `/sessions?type=<TYPE>&prefillComment=<Title>` and automatically pre-populates the quick-start session comment/title field!

### D. MCP Tools ([`McpCalendarTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpCalendarTools.java))
Add 6 new `@Tool` methods (all optional params `@Nullable`, 0 NullAway warnings):
- `getDailyBriefing(@Nullable String dateStr)`: returns today's (or specified date's) unified `DailyBriefing` summary for AI Chat!
- `createNextcloudEvent(String summary, String startStr, String endStr, @Nullable Boolean allDay, @Nullable String calendarName, @Nullable String location, @Nullable String description)`
- `updateNextcloudEvent(String eventId, String summary, String startStr, String endStr, @Nullable Boolean allDay, @Nullable String location, @Nullable String description)`
- `deleteNextcloudEvent(String eventId)`
- `updateNextcloudTask(String taskId, String summary, @Nullable String description, @Nullable String dueDateStr, @Nullable Integer priority, @Nullable String parentTaskId)`
- `deleteNextcloudTask(String taskId)`

---

## 3. Documentation & Verification

1. **[`DECISIONS.md`](file:///home/simon/code/eclipse/slm/DECISIONS.md)**: Add **ADR 051: Unified Daily Briefing (`DailyBriefingService`), SLM Native `/calendar` Overlays & Full CalDAV Write-Back**.
2. **[`CHANGELOG.md`](file:///home/simon/code/eclipse/slm/CHANGELOG.md)**: Document Phase 2B additions (`I3` + `I4`) under the active version header (or bump to `v0.0.5` if desired).
3. **Tests**:
   - [`CalDavIcalServiceTest.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/service/CalDavIcalServiceTest.java): unit tests for `buildNewEventIcal` (timed & all-day), lossless `updateEventInIcal` (preserving `VALARM`/`X-*`), and lossless `updateTaskDetailsInIcal` (including reparenting & clearing `RELATED-TO`).
   - `DailyBriefingAndCalendarOverlaysIT.java` (or extended [`CalDavIntegrationIT.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/CalDavIntegrationIT.java)):
     - `DailyBriefingService` aggregation across CalDAV events, overdue/due tasks, 7d milestones, appointments, 14d exams, due bills, and pending habits + `GET /` rendering the "Today at a Glance" command strip + `mail/briefing.html` Thymeleaf rendering test.
     - `/calendar/api/events` returning native overlays (`BIRTHDAY`, `APPOINTMENT`, `EXAM`, `BILL`) with toggle flags (`includeBirthdays=false`, etc.).
     - CalDAV `createEvent` / `updateEvent` / `deleteEvent` / `updateTask` (including 1-level subtask invariant guard) / `deleteTask` with mocked `CalDavClient` + MCP tools (`getDailyBriefing`, `createNextcloudEvent`, `updateNextcloudEvent`, `deleteNextcloudEvent`, `updateNextcloudTask`, `deleteNextcloudTask`).
   - Full regression run: `./gradlew compileJava compileTestJava --rerun-tasks test -x jacocoTestReport` (0 errors, 0 NullAway warnings, 100% tests passing).

---

Approve this plan and I will implement Phase 2B (`I3` + `I4`) end-to-end!
