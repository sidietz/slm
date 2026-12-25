# Implementation Plan — Part 1: Fixes, Technical Debt (`F1`–`F4`) & `v0.0.4` Release

This plan covers all four near-term polish items from **Part 1** of the roadmap plus bumping the version to **`v0.0.4`**. Each item is cleanly scoped, preserves existing invariants from [`AGENTS.md`](file:///home/simon/code/eclipse/slm/AGENTS.md), and maintains **0 NullAway warnings**.

---

## `F1` — CalDAV `RECURRENCE-ID` Overrides & `ical4j` Deprecation Cleanup

### Problem
1. Real recurring Nextcloud events (such as `Systemplanung und IT-Sicherheit`, `UID: a6ae4a6a-1b85-4ded-a16d-f9e37ecdc407`) include sibling `VEVENT` components with `RECURRENCE-ID` to reschedule, resize, rename, or cancel a single occurrence. [`CalDavIcalService.expandEventOccurrences(...)`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/CalDavIcalService.java#L140-L185) currently expands only the master `VEVENT` and drops all `RECURRENCE-ID` sibling components.
2. [`CalDavIcalService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/CalDavIcalService.java) calls `ical4j`'s deprecated `VEvent.getStartDate()` / `getEndDate(true)` and `VToDo.getStartDate()` / `getDue()` / `getDateCompleted()`, producing the last deprecation note on `./gradlew compileJava`.

### Changes
1. **[`CalDavIcalService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/CalDavIcalService.java)**:
   - Extend `ExpandedOccurrence` record with optional per-instance override fields (keeping a 2-arg convenience constructor):
     ```java
     public record ExpandedOccurrence(
             OffsetDateTime startTime,
             OffsetDateTime endTime,
             @Nullable String summaryOverride,
             @Nullable String descriptionOverride,
             @Nullable String locationOverride,
             @Nullable String statusOverride)
     ```
   - In `expandEventOccurrences(...)`:
     - Partition `cal.getComponents(Component.VEVENT)` into `master` (no `RECURRENCE-ID`) and `overrideEvents` (with `RECURRENCE-ID`).
     - Build a set of overridden master occurrence keys (normalized `Instant` for timed events; `LocalDate` for all-day `VALUE=DATE` events) from each override's `RECURRENCE-ID` property.
     - Expand `master.calculateRecurrenceSet(period)`, skipping any occurrence whose start key matches an override key.
     - For each override `VEVENT`:
       - Skip if `STATUS` is `CANCELLED` (single cancelled instance).
       - Otherwise resolve its `DTSTART` and `DTEND` (falling back to master event's duration if `DTEND`/`DURATION` is omitted).
       - If `[overrideStart, overrideEnd]` overlaps `[windowStart, windowEnd]`, emit an `ExpandedOccurrence` carrying its `summary`, `description`, `location`, and `status` overrides. (This handles occurrences moved *into* or *out of* the requested window as well as resized/renamed instances.)
   - Replace deprecated `ical4j` accessors with `DateTimePropertyAccessor` methods (`getDateTimeStart()`, `getDateTimeEnd()`, `getDateTimeDue()`, `getDateTimeCompleted()`, plus `DURATION` fallback when `DTEND` is absent).
2. **[`CalDavSyncService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/CalDavSyncService.java)**:
   - Update `toEventView(...)` so non-null `summaryOverride` / `descriptionOverride` / `locationOverride` / `statusOverride` from `ExpandedOccurrence` take precedence over the master `CalDavEvent`'s values.
3. **[`CalDavIcalServiceTest.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/service/CalDavIcalServiceTest.java)**:
   - Add unit tests covering:
     - Resized/renamed `RECURRENCE-ID` override (reproducing `Systemplanung und IT-Sicherheit`'s `2026-05-07` `14:15–17:30` override)
     - Moved occurrence (shifted to a different day)
     - Cancelled single instance (`STATUS:CANCELLED`)

---

## `F2` — Sync `SlmChatService` System Prompt & Add Tool-Domain Presets in `/chat`

### Problem
1. [`SlmChatService.buildSystemPrompt()`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/SlmChatService.java#L103-L124) is out of sync with `v0.0.3-rc24`/`rc25`: rule 3 still instructs the LLM to pass `client/employer, project, hourly rate, billable flag, task category` to `logWorkingSession` (those moved to `logFreelanceSession`), and does not guide the LLM on contract-backed `WorkingSession`, Nextcloud CalDAV events/tasks/subtasks, or Accounting/Tax tools.
2. Every `/chat` turn currently sends all **142 MCP tool schemas** to the local LLM (`Qwen4-35B-A3B`), inflating prompt token usage and slowing tool selection.

### Changes
1. **`ChatToolDomain` Enum & Grouped Tool Callbacks**:
   - Define `ChatToolDomain` (in [`SlmChatService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/SlmChatService.java)):
     - `ALL` — All 17 MCP beans (~142 tools, default)
     - `CALENDAR_TASKS` — `McpCalendarTools`, `McpLifeEventTools`, `McpMedicalTools` (~16 tools)
     - `FINANCE_TAX` — `McpAccountingTools`, `McpTaxTools`, `McpSpendTools`, `McpGiftTools`, `McpSessionTools` (~70 tools; includes `getSalarySummary` & `listEmployers`)
     - `SESSIONS_WELLNESS` — `McpSessionTools`, `McpWellnessTools`, `McpActivityTools`, `McpBookTools`, `McpAcademicTools` (~47 tools)
     - `PEOPLE_MOBILITY` — `McpHumanTools`, `McpLifeEventTools`, `McpGiftTools`, `McpDateTools`, `McpMedicalTools`, `McpVehicleTools`, `McpTransitTools`, `McpDroneTools` (~42 tools)
   - In [`McpServerConfig.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpServerConfig.java), expose a `Map<ChatToolDomain, ToolCallback[]>` bean alongside the unchanged `slmMcpToolCallbackProvider` (external `/mcp/**` clients continue seeing all 142 tools).
2. **[`SlmChatService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/SlmChatService.java)**:
   - Update `buildSystemPrompt(ChatToolDomain domain)`:
     - Clearly separate **Working Sessions** (employment contract-backed: `getRecentWorkingSessions` + `listWorkingContracts` + `logWorkingSession`) from **Freelance Sessions** (`getRecentFreelanceSessions` + `listEmployers` + `logFreelanceSession`).
     - Add concise guidance for **Nextcloud CalDAV** (`getNextcloudEvents`, `listNextcloudTasks`, `createNextcloudTask` with optional `parentTaskId`/`parentTaskSummary`, `toggleNextcloudTaskCompleted`) and **Accounting / Finance** (`listAccountingAccounts`, `getAccountingSummary`, `recordLedgerTransfer`, `getSalarySummary`).
   - Update `chat(List<ChatTurn> history, String userMessage, ChatToolDomain domain)` (keeping the 2-arg overload delegating to `ALL` for backward compatibility) to pass `.toolCallbacks(domainCallbacks)` per call, and return active `toolDomain` + `activeToolCount` in `ChatReply`.
3. **[`ChatController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/ChatController.java)** & **[`chat.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/chat.html)**:
   - Accept optional `toolDomain` in `ChatMessageRequest` and persist the selected domain in `HttpSession`.
   - Add a compact **Tool Scope** selector (`<select>` with tool counts, e.g. `All Tools (142)`, `Calendar & Tasks (16)`, `Finance & Tax (70)`, `Sessions & Wellness (47)`, `People & Mobility (42)`) in the `/chat` header bar.
   - Refresh the empty-state description and add CalDAV + Accounting quick-prompt chips (e.g., *"What's on my Nextcloud calendar this week?"*, *"Show my accounting summary"*).
4. **Tests**: Update/add unit tests in `SlmChatServiceTest` / `ChatControllerTest` verifying prompt accuracy (working vs. freelance distinction) and per-domain tool callback counts.

---

## `F3` — Retire Deprecated `SleepTime` Stack (Upgrade Sleep Chart) & Mark Legacy `/event` Deprecated

### Problem
1. `SleepTime`, `SleepTimeRepository`, `SleepTimeController`, and `SleepTimeRestController` have been `@Deprecated(since = "0.0.3-rc9", forRemoval = true)` for 16 releases, generating **28 `[removal]` compiler warnings** on every build. Historical rows were already migrated to `sleep_session` in `migration_2026-10-18_3.sql`, and `POST /sleep-times` has been disabled since `rc9`.
2. [`sessions.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/sessions.html#L456) still links its **Sleep Chart** button to `/sleeptime-bb`, which fetches legacy `/api/sleeptimes` instead of `SleepSession`.
3. [`CalendarEventController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/CalendarEventController.java) (`/event`) is superseded by `/calendar` (Nextcloud CalDAV), though `CalendarEvent` entity/repository is still required by `MasterScheduler`, `EmailService`, and `McpCalendarTools` until Part 2 (`I3`) migrates the daily email digest.

### Changes
1. **Remove Legacy `SleepTime` Java & Template Stack**:
   - Delete:
     - `src/main/java/de/oberamsystems/slm/model/SleepTime.java`
     - `src/main/java/de/oberamsystems/slm/model/SleepTimeRepository.java`
     - `src/main/java/de/oberamsystems/slm/controller/SleepTimeController.java`
     - `src/main/java/de/oberamsystems/slm/controller/SleepTimeRestController.java`
     - `src/main/resources/templates/sleep-times.html`
   - Clean obsolete routes from [`SecurityConfig.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/SecurityConfig.java) while keeping `/sleep-times`, `/sleeptime-bb`, `/sleep-chart`, and `/api/sleep-sessions` permitted.
2. **Upgrade Sleep Chart to `SleepSession` (No Feature Loss!)**:
   - In [`SessionController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/SessionController.java):
     - Add `@GetMapping("/sleep-times")` redirecting `302` to `/sessions?type=SLEEP` (preserving old bookmarks).
     - Add `@GetMapping({"/sleep-chart", "/sleeptime-bb"})` rendering [`sleep-chart.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/sleep-chart.html) (replacing `sleeptime-bb.html`) backed by `SleepSessionRepository` (`findAllByOrderByStartDesc()`).
     - Add `@GetMapping("/api/sleep-sessions")` (`@ResponseBody`) returning JSON sleep session durations/timestamps ordered ascending for the Billboard.js chart.
   - Update the Sleep Chart link in [`sessions.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/sessions.html#L456) to `/sleep-chart`.
3. **Database Schema Synchronization & Clean Drop Migration (`migration_2026-12-25_2.sql`)**:
   - Remove `CREATE TABLE sleeptime(...)` from [`tables.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/tables.sql), [`init.sql`](file:///home/simon/code/eclipse/slm/init.sql), and [`schema-init.sql`](file:///home/simon/code/eclipse/slm/src/test/resources/schema-init.sql).
   - Add transactional [`src/main/resources/migration_2026-12-25_2.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/migration_2026-12-25_2.sql) (`BEGIN; DROP TABLE IF EXISTS sleeptime; COMMIT;`) without re-running data backfill (historical rows were already migrated by `migration_2026-10-18_3.sql`).
4. **Mark Legacy `/event` UI as Deprecated (Non-Breaking)**:
   - Add an informational deprecation banner to [`event.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/event.html) pointing to `/calendar` (Nextcloud CalDAV), while keeping `CalendarEvent`, `CalendarEventRepository`, `MasterScheduler`, `EmailService`, and `McpCalendarTools` working until Part 2 (`I3`).
5. **Test Updates**:
   - Delete obsolete `SleepTimeControllerTest.java`, `SleepTimeRestControllerTest.java`, and `SleepTimeIT.java`.
   - Update `WellnessAndHabitsIT.java` (replace legacy `testSleepTimeWebAndRestFlow` with tests verifying `/sleep-times` redirects to `/sessions?type=SLEEP`, `/sleep-chart` renders, and `/api/sleep-sessions` returns JSON from `SleepSession`).
   - Update `DateTimePrecisionIT.java` (remove `SleepTime` repository/test — DST coverage is already verified on `SleepSession` directly above it in the same class!).

---

## `F4` — Global Error Handling (`@ControllerAdvice` + Styled `error.html`)

### Problem
Unhandled exceptions and 404/403/405 errors currently render Spring Boot's unstyled Whitelabel Error Page, and JSON endpoints (`/api/**`, `/calendar/api/**`, `/chat/message`, `/accounting/api/**`) lack uniform error payloads.

### Changes
1. **[`GlobalExceptionHandler.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/GlobalExceptionHandler.java)** (`@ControllerAdvice`):
   - Handle `ResponseStatusException` (preserve exact HTTP status), `NoResourceFoundException` (404), `IllegalArgumentException` / `MethodArgumentTypeMismatchException` (400), `NoSuchElementException` (404), and fallback `Exception` (500).
   - Log 5xx exceptions at `ERROR` (with full stack trace) and 4xx exceptions at `WARN` (concise message) server-side; never expose raw stack traces in the response.
   - Content negotiation:
     - For JSON/API requests (path starting with `/api/`, `/calendar/api/`, `/accounting/api/`, `/chat/message`, `/chat/reset`, or `Accept` header preferring `application/json` without `text/html`), return `ResponseEntity<Map<String, Object>>` with `{ timestamp, status, error, message, path }`.
     - For HTML requests, return `ModelAndView("error", status)` populated with `statusCode`, `errorTitle`, `errorMessage`, `requestPath`, and `timestamp`.
2. **[`SlmErrorController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/SlmErrorController.java)** (`implements ErrorController`):
   - Handle container-dispatched `/error` requests (e.g., Spring Security 403/401 or servlet-level 404/405) using the same HTML/JSON split.
3. **[`src/main/resources/templates/error.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/error.html)**:
   - Clean Bootstrap 5 error card using `fragments/layout` (`standard-head`, `header`, `footer`) displaying the HTTP status code badge, clear message, path, and buttons to go back or return to Dashboard (`/`).
4. **Tests**:
   - Add unit/MockMvc tests verifying:
     - Browser GET to nonexistent path returns styled `error` view (404)
     - JSON API request (`Accept: application/json`) to failing/missing API route returns structured JSON error payload with matching status code

---

## Version Bump (`v0.0.4`), Documentation & Verification

1. **Version Bump to `v0.0.4`**:
   - [`build.gradle`](file:///home/simon/code/eclipse/slm/build.gradle): `version = '0.0.4'`
   - [`Dockerfile`](file:///home/simon/code/eclipse/slm/Dockerfile): `ARG JAR_FILE=build/libs/slm-0.0.4.jar`
   - [`src/main/resources/application.properties`](file:///home/simon/code/eclipse/slm/src/main/resources/application.properties): `spring.ai.mcp.server.version=0.0.4`
2. **[`CHANGELOG.md`](file:///home/simon/code/eclipse/slm/CHANGELOG.md)**:
   - Add `## [0.0.4] - 2026-12-25` documenting all four Part 1 items (`### Added`, `### Changed`, `### Removed`, `### Fixed`) and update the `[Unreleased]` and `[0.0.4]` GitHub compare links (`v0.0.3-rc25...v0.0.4`).
3. **Verification**:
   - `./gradlew test -x jacocoTestReport` — verify **all** unit & Testcontainers integration tests pass with **0 compilation errors, 0 NullAway warnings, and 0 deprecation/removal warnings**!
   - Verify `migration_2026-12-25_2.sql` syntax and idempotency.

---

Approve this plan and I will implement `F1`–`F4` and bump to `v0.0.4` cleanly!
