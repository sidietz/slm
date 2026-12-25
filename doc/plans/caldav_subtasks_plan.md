# Feasibility & Implementation Plan: 1-Level CalDAV Subtasks (`Anrufe` → `Anruf 1`, `Anruf 2`)

## Feasibility Assessment

**Yes — 0- or 1-level subtasks are not only feasible, they require zero database schema changes or migrations.**

### Why This Fits Naturally
1. **Standard Nextcloud / RFC 5545 Representation**:
   - Nextcloud Tasks stores subtasks as standard `VTODO` items in the same task list containing the property `RELATED-TO:<parent-uid>` (where RFC 5545 defaults `RELTYPE` to `PARENT` when omitted, or explicitly sets `RELTYPE=PARENT`).
   - When you create `Anruf 2` and `Anruf 1` with `RELATED-TO:<uid-of-Anrufe>`, Nextcloud Tasks (Web, DAVx⁵, Apple Reminders, Thunderbird) natively displays them as subtasks under `Anrufe`.
2. **Database Column Already Exists**:
   - [`caldav_task`](file:///home/simon/code/eclipse/slm/src/main/resources/migration_2026-12-25.sql#L51) already has `parent_uid TEXT`, and [`CalDavIcalService.parseTask(...)`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/CalDavIcalService.java#L211-L214) already extracts `RELATED-TO` on sync!
3. **0- or 1-Level Depth Constraint Simplifies Everything**:
   - Restricting the hierarchy to **at most 1 level** (top-level tasks + direct subtasks, no recursive nesting) keeps the data model, Thymeleaf rendering, and creation UI fast, predictable, and clean:
     - Top-level tasks (`parentUid == null`) render as parent rows with a subtask progress badge (e.g. `0/2` or `1/2`) and a quick **`+ Subtask`** button.
     - Direct subtasks (`parentUid == parent.uid` within the same calendar) render immediately beneath their parent with clean visual indentation (`└─`).
     - If Nextcloud happens to contain a deeper grandchild (2+ levels) created externally, we flatten it gracefully to level 1 under its root ancestor (or top-level if orphaned) so no task is ever hidden or lost.
     - In SLM's UI, only top-level tasks (`parentUid == null`) can be selected as a parent, enforcing the 0/1-level constraint on creation.

---

## Implementation Plan

### 1. Harden `RELATED-TO` Parsing & Serialization ([`CalDavIcalService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/CalDavIcalService.java))
- **Parsing (`parseTask`)**:
  - Iterate over all `RELATED-TO` properties on a `VTODO` and pick the first whose `RELTYPE` parameter is absent or equals `PARENT` (case-insensitive) — ignoring `SIBLING` or `CHILD` relations if present.
- **Serialization (`buildNewTaskIcal`)**:
  - Add `@Nullable String parentUid` parameter (keeping a backward-compatible overload or updating callers).
  - When `parentUid` is non-blank, add `new RelatedTo(parentUid.trim())` (`RELATED-TO:<parentUid>`) to the generated `VTODO`.
  - Existing `updateTaskCompletionInIcal(...)` already preserves `RELATED-TO` losslessly inside `rawIcal` when toggling completion!

### 2. Grouped Task View Model & Creation Validation ([`CalDavSyncService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/CalDavSyncService.java))
- **New Record `TaskGroup`**:
  ```java
  public record TaskGroup(
      CalDavTask task,
      List<CalDavTask> subtasks,
      int totalSubtasks,
      int completedSubtasks) {
  }
  ```
- **New Method `listTaskGroups(@Nullable UUID calendarId, @Nullable String statusFilter, @Nullable String search)`**:
  - Loads tasks from enabled calendars (filtered by `calendarId` if set), builds a `(calendarId, uid) -> CalDavTask` lookup, and resolves each subtask's level-1 parent (flattening any external 2+ level ancestor chain to its top-level root).
  - Applies `statusFilter` (`OPEN`, `COMPLETED`, `ALL`) and `search`:
    - Under `OPEN`: shows open top-level tasks with their open subtasks nested directly underneath; if an open subtask's parent is already `COMPLETED` (or missing), surfaces that subtask at top-level so it is never hidden.
    - Under `search`: matches either parent or subtask; if only a subtask matches (e.g. searching `"Nord"`), keeps parent `Anrufe` visible as context with the matching subtask underneath.
  - Computes `totalSubtasks` and `completedSubtasks` (across all subtasks of that parent, not just open ones) so the parent badge accurately shows e.g. `1 / 2 done`.
- **Update `createTask(...)`**:
  - Add optional `@Nullable UUID parentTaskId` (or `@Nullable String parentUid`).
  - When `parentTaskId != null`:
    - Loads parent `CalDavTask`, validates it belongs to the same task list (or automatically inherits `parent.getCalendar()`), and enforces the **max 1-level rule** (rejecting if the selected parent itself already has a `parentUid`, or attaching to its root).
    - Sets `task.setParentUid(parent.getUid())`, writes `RELATED-TO:<parentUid>` in `VTODO`, and pushes via CalDAV `PUT`.

### 3. Controller & UI (`/calendar?tab=TASKS`)
- **[`CalendarController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/CalendarController.java)**:
  - Pass `taskGroups` (`List<TaskGroup>`) and `topLevelParentCandidates` (open top-level tasks in enabled task calendars) to `calendar.html`.
  - Update `POST /calendar/tasks` to accept optional `@RequestParam(required = false) @Nullable UUID parentTaskId` and forward it to `syncService.createTask(...)`.
- **[`calendar.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/calendar.html)**:
  - Render each `TaskGroup`:
    - **Parent row** (e.g. `Anrufe`): shows completion toggle, summary, optional subtask progress pill (`0/2` / `1/2`), list badge, priority, due date, and a compact **`+ Subtask`** button (`bi-node-plus`) that opens `#addTaskModal` pre-populated with that parent's Task List and `parentTaskId` (displaying a clear *"Adding subtask under: Anrufe"* banner).
    - **Subtask rows** (e.g. `Anruf 2`, `Anruf 1`): rendered immediately below their parent with subtle light-tinted background, left indentation (`ps-5`), a clean tree connector icon (`bi-arrow-return-right`), independent 1-click completion toggle, priority, and due date (and **no** `+ Subtask` button, enforcing the 1-level limit!).
  - In `#addTaskModal`: add an optional **"Parent Task (optional, 1-level)"** dropdown (auto-filtered to top-level tasks in the selected Task List).

### 4. MCP Tools & Verification (`AGENTS.md` Rule 9)
- **[`McpCalendarTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpCalendarTools.java)**:
  - Extend `createNextcloudTask` with optional `parentTaskId` (UUID) or `parentTaskSummary` (case-insensitive lookup among top-level tasks) so AI Chat can handle *"Add subtask 'Anruf 1' under 'Anrufe'"* directly.
  - Include `parentUid` and `parentSummary` in `listNextcloudTasks` output.
- **Tests**:
  - Extend [`CalDavIcalServiceTest.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/service/CalDavIcalServiceTest.java) to test `RELATED-TO` (`RELTYPE=PARENT` vs. `SIBLING`) parsing and `buildNewTaskIcal(..., parentUid)` serialization.
  - Extend [`CalDavIntegrationIT.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/CalDavIntegrationIT.java) with the exact **`Anrufe` → `Anruf 2` & `Anruf 1`** scenario:
    - Sync parent + subtasks, create a new subtask via `POST /calendar/tasks` with `parentTaskId` (verifying `RELATED-TO:<parentUid>` in the `PUT` payload), verify grouped rendering on `GET /calendar?tab=TASKS`, verify rejecting a level-2 nested subtask, and verify toggling a subtask preserves `RELATED-TO` on Nextcloud.
- **Living Docs**:
  - Update **ADR 049** in [`DECISIONS.md`](file:///home/simon/code/eclipse/slm/DECISIONS.md) and [`CHANGELOG.md`](file:///home/simon/code/eclipse/slm/CHANGELOG.md).
