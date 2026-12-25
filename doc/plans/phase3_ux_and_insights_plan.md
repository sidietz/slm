# Part 3 Implementation Plan — Daily-Driver UX & Insights (`E1` + `E2` + `E3`)

## Overview
Part 3 upgrades SLM from a collection of individual modules into a cohesive daily driver by adding two global shell capabilities available on every page (**`E1` Live Session Timer** and **`E2` `Ctrl+K` Command Palette & Universal Search**) plus a cross-domain analytics hub (**`E3` `/insights` Life Analytics & Weekly/Monthly Review**).

Only **one minimal, non-destructive schema addition** is required (`session.paused_at TIMESTAMPTZ` in `migration_2026-12-25_6.sql`) so pause/resume break accumulation persists reliably across page reloads and devices.

---

## `E1` — Global Live Session Timer (Navbar Stopwatch / Pomodoro)

### 1. Schema & Entity Extension (`migration_2026-12-25_6.sql`)
- Add `paused_at TIMESTAMPTZ` (nullable) to the root `session` table across:
  - [`src/main/resources/tables.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/tables.sql)
  - [`init.sql`](file:///home/simon/code/eclipse/slm/init.sql)
  - [`src/test/resources/schema-init.sql`](file:///home/simon/code/eclipse/slm/src/test/resources/schema-init.sql)
  - Transactional [`src/main/resources/migration_2026-12-25_6.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/) (`BEGIN; ALTER TABLE session ADD COLUMN IF NOT EXISTS paused_at TIMESTAMPTZ; COMMIT;`).
- Update [`Session.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Session.java):
  - Add `@Column(name = "paused_at", columnDefinition = "TIMESTAMPTZ") private @Nullable OffsetDateTime pausedAt;`
  - Add helper `isPaused()` (`pausedAt != null && end == null`) and update `isInProgress()` (`end == null` or `"IN_PROGRESS"` / `"PAUSED"`).
  - Ensure `stop(...)` automatically folds any active pause duration (`Duration.between(pausedAt, stopTime)`) into `breakDuration` and clears `pausedAt = null`.

### 2. Timer Service & REST API
- **`SessionTimerService.java`** (`de.oberamsystems.slm.service`):
  - `getActiveTimer()`: Finds the most recent open session (`findFirstByEndIsNullOrderByStartDesc()`), computing live `elapsedNetSeconds`, `breakSeconds`, `paused`, `sessionType`, and display label (e.g., course title, contract name, book title, or comment).
  - `startTimer(StartTimerRequest)`:
    - Rejects if another session timer is already open (preventing overlapping accidental timers, with clear message).
    - Instantiates the appropriate `Session` subclass (`CODING`, `WORKING` auto-resolving active `WorkingContract` + `SalaryPeriod`, `LEARNING`, `LECTURE`, `READING`, `MEDITATION`, `SPORT`, `GAMING`), sets `status = "IN_PROGRESS"`, `start = now` (second precision or minute-truncated consistent with existing convention—keeping second precision for live stopwatch accuracy while `Session.stop` computes exact `breakDuration`!), `end = null`, `breakDuration = Duration.ZERO`.
  - `pauseTimer(UUID sessionId)`: Sets `pausedAt = now`, `status = "PAUSED"`.
  - `resumeTimer(UUID sessionId)`: Adds `Duration.between(pausedAt, now)` to `breakDuration`, sets `pausedAt = null`, `status = "IN_PROGRESS"`.
  - `stopTimer(UUID sessionId, @Nullable Integer focusRating, @Nullable String outcomeSummary, @Nullable String comment)`: Folds any active pause into `breakDuration`, sets `end = now`, `status = "COMPLETED"`, persists, and returns final net/break durations.
  - `getQuickStartOptions()`: Returns lightweight lookup lists for the quick-start popover (active `WorkingContract`s, recent `Course`s, `LearningItem`s, `Book`s, `SportType`s, `Game`s—sorted per Rule 8).
- **`SessionTimerController.java`** (`de.oberamsystems.slm.controller`):
  - `GET /sessions/api/timer/active` → current active timer JSON (`{ active: true/false, ... }`)
  - `GET /sessions/api/timer/options` → quick-start dropdown catalogs
  - `POST /sessions/api/timer/start` → starts new live session
  - `POST /sessions/api/timer/{id}/pause` → pauses active session
  - `POST /sessions/api/timer/{id}/resume` → resumes paused session
  - `POST /sessions/api/timer/{id}/stop` → finishes session with optional rating/comment

### 3. Global UI Widget & Pomodoro Companion
- Add static script `src/main/resources/static/js/slm-global.js` and supporting styles in [`slm.css`](file:///home/simon/code/eclipse/slm/src/main/resources/static/css/slm.css), loaded automatically from [`fragments/layout.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/fragments/layout.html) (plus permit `/js/**` in [`SecurityConfig.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/SecurityConfig.java) and include CSRF `<meta>` tags in `standard-head` / `footer` so all pages have CSRF tokens available for global POST calls).
- **Floating Bottom-Right Timer Pill** (non-intrusive, visible across all pages):
  - **Idle state**: Compact `⏱ Timer` button opening a quick-start popover (select Session Type, optional entity dropdown, optional comment, optional Pomodoro toggle `Off / 25+5 / 50+10`).
  - **Active/Paused state**: Live `HH:MM:SS` ticking net stopwatch, color-coded type badge, **Pause / Resume** button, **Stop** button (expands inline 1–5 star rating + quick comment + confirm), and Pomodoro countdown progress bar when enabled (with gentle visual pulse + optional browser notification when interval completes).

---

## `E2` — Global Command Palette (`Ctrl+K`) & Universal Search

### 1. Universal Search Backend
- **`GlobalSearchService.java`** (`de.oberamsystems.slm.service`):
  - `search(String query, int limitPerCategory)`: Performs case-insensitive search (min 2 chars, capped per category default `5`, ordered deterministically per Rule 8) across **8 live entity domains**:
    1. **Humans** (`Human`: firstname, lastname, nickname → `/humans`)
    2. **Courses** (`Course`: title, code, semester → `/courses/{id}`)
    3. **Lecture Notes** (`LectureNoteRepository.searchNotes(q)` → `/notes/{id}`)
    4. **Learning Plans & Topics** (`LearningPlan` & `LearningPlanTopic` → `/learning-plans/{id}`)
    5. **Books** (`Book`: title, subtitle → `/books`)
    6. **Accounting Transactions** (`AccountingTransaction`: description, num → `/accounting/transactions?q=...`)
    7. **Contracts** (`Contract`: title, contractor name → `/contracts`)
    8. **Nextcloud CalDAV Events & Tasks** (`CalDavEvent` & `CalDavTask`: summary, description → `/calendar` / `/calendar?tab=TASKS&q=...`)
- **`GlobalSearchController.java`** (`de.oberamsystems.slm.controller`):
  - `GET /search/api?q=...&limit=5` (permitted in `SecurityConfig.java`) returning grouped `{ query, totalCount, groups: [{ category, icon, items: [{ title, subtitle, url, badge }] }] }`.

### 2. Command Palette UI (`slm-global.js` + `fragments/layout.html`)
- Add a sleek `🔍 Search (Ctrl+K)` button in the standard header fragment (`fragments/layout.html`) and bind global `Ctrl+K` / `Cmd+K` keyboard shortcut across every page.
- **Built-in Static Module & Action Registry (Instant 0ms Filtering)**:
  - All 30+ SLM hubs & pages (`/sessions`, `/calendar`, `/learning-plans`, `/courses`, `/insights`, `/accounting`, `/tax`, `/salary`, `/tax-declaration`, `/chat`, `/humans`, `/habits`, `/books`, `/cars`, `/refuelings`, `/car-expenses`, `/train-trips`, `/drones`, etc.).
  - Quick commands: *"Start Coding Timer"*, *"Start Working Timer"*, *"Start Meditation Timer"*, *"Open Daily Insights"*, *"Generate Learning Plan"*.
- **Live Debounced Entity Search (`180ms`)**: Merges `/search/api` results below matching navigation items with full keyboard support (`↑`/`↓`, `Enter`, `Esc`).

---

## `E3` — Life Analytics & Weekly/Monthly Review (`/insights`)

### 1. Analytics Service (`LifeInsightsService.java`)
- Supports ranges: `7D` (This/Last 7 Days), `30D` (Default — Last 30 Days), `90D` (Last Quarter), `YTD` (Year to Date), `1Y` (Last 12 Months).
- Strictly preserves **ADR 011 (Four Pillars)** and **ADR 012 (Net Focused Time Purity — Productivity excludes Sleep & Meditation)**.
- Computes:
  1. **KPI Cards + Period-over-Period Deltas**:
     - Net Focused Hours (Productivity) & delta vs. immediately preceding period of equal length
     - Average Sleep Duration & Quality (`SleepSession`)
     - Sport Hours & Workout Count (`SportSession`)
     - Average Mood (`Happiness`, `Impetus`, `Stress` out of 10 from `Mood`)
     - Habit Completion Rate (%) & Top Active Streak (`Habit` / `HabitEntry`)
     - Finance Snapshot: Period Income, Expenses, Net Cashflow, and **Savings Rate %** (via `AccountingReportService`, gracefully degrading to `N/A` if no accounting book exists).
     - Learning Velocity: `LearningPlanTopic` count mastered during the period.
  2. **Four Pillars Balance Time-Series**:
     - Bucketed daily (`7D`), weekly (`30D`/`90D`), or monthly (`YTD`/`1Y`) hours across `Productivity`, `Sport`, `Wellness` (Meditation + Sleep), and `Leisure` (Gaming).
  3. **Habit Consistency Heatmap (12-Week / 84-Day Grid)** + **Per-Habit Leaderboard**:
     - Daily completion ratio across all habits rendered as a GitHub-style color-intensity grid with date/ratio tooltips, plus current streak and period completion rate per habit.
  4. **Cross-Domain Correlations** (transparent sample counts `n`, requiring `n >= 5` aligned days before emitting a correlation card):
     - **Sleep Duration vs. Mood**: Compares average next-day `Happiness` & `Stress` on well-rested days (`≥ 7.5h` sleep) vs. short-sleep days (`< 7.0h`) + Pearson $r$.
     - **Sport Days vs. Net Focused Time & Mood**: Compares average Productivity hours & `Happiness` on active training days vs. rest days.
     - **High-Focus Days vs. Stress**: Compares average `Stress` on heavy focus days (`≥ 4h` net focus) vs. lighter days.
     - **Monthly Work Hours vs. Savings Rate %**: Monthly paired series when accounting transactions exist.

### 2. Controller, Dashboard UI & Navigation
- **`InsightsController.java`**:
  - `GET /insights?range=30D` → renders `insights.html` (permitted in `SecurityConfig.java`).
  - `GET /insights/api/summary?range=30D` → structured JSON payload feeding Billboard.js charts.
- **`insights.html`**:
  - Uses SLM's standard **D3 7.9.0 + Billboard.js 3.16.0** stack (matching `refuelings.html`, `car-expenses.html`, `mood-bb.html`, `sleep-chart.html`).
  - Range selector pills (`7D`, `30D`, `90D`, `YTD`, `1Y`).
  - 6-card KPI summary row with positive/negative delta badges.
  - Four Pillars stacked bar chart + Mood & Sleep dual-axis line chart.
  - 12-week Habit Consistency Heatmap + Streak table.
  - Cross-Domain Correlations cards with human-readable takeaways and sample sizes.
- Add **"Life Insights & Analytics"** link/tile on [`index.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/index.html) and in [`fragments/layout.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/fragments/layout.html) footer.

---

## MCP Tools & Documentation

Following `AGENTS.md` Rule 9 (all optional `@ToolParam` annotated with `@Nullable`, 0 NullAway warnings):
1. **[`McpSessionTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpSessionTools.java)**:
   - Add `getActiveSessionTimer`, `startSessionTimer`, `pauseSessionTimer`, `resumeSessionTimer`, and `stopSessionTimer`.
2. **[`McpActivityTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpActivityTools.java)** (already registered in `McpServerConfig`):
   - Add `universalSearch(query, limitPerCategory)` wrapping `GlobalSearchService`.
3. **[`McpWellnessTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpWellnessTools.java)** (already registered in `McpServerConfig`):
   - Add `getLifeInsights(range)` wrapping `LifeInsightsService`.
4. Update [`SlmChatService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/SlmChatService.java) system prompt with brief guidance for live timers, universal search, and life insights.
5. Add **ADR 054** in [`DECISIONS.md`](file:///home/simon/code/eclipse/slm/DECISIONS.md), update [`CHANGELOG.md`](file:///home/simon/code/eclipse/slm/CHANGELOG.md), and sync the approved roadmap into [`doc/future/slm_roadmap_and_improvements.md`](file:///home/simon/code/eclipse/slm/doc/future/slm_roadmap_and_improvements.md).

---

## Verification Plan
- **Unit Tests (`LifeInsightsServiceTest.java`)**:
  - Verify ADR 012 Net Focused Time purity (Sleep & Meditation excluded from Productivity totals), Four Pillars bucketing, Pearson correlation / bucket comparison math, sparse-data guard (`n < 5`), and habit streak calculation.
- **Integration Test (`Part3UxAndInsightsIT.java`, extending `AbstractIntegrationTest`)**:
  - **`E1`**: Start → Pause → Resume → Stop lifecycle via `/sessions/api/timer/**` AND MCP tools; verify `paused_at` persistence and automatic `break_duration` accumulation; verify single-active-timer guard.
  - **`E2`**: Seed entities across Humans, Courses, Lecture Notes, Learning Plans, Books, Contracts, Accounting, and CalDAV Tasks; verify `/search/api?q=...` and `universalSearch` MCP tool return matching grouped results.
  - **`E3`**: Seed Productivity/Sport/Sleep/Gaming sessions, Moods, Habits/HabitEntries, and Accounting splits; verify `GET /insights`, `GET /insights/api/summary`, and `getLifeInsights` MCP tool render cleanly and compute accurate KPIs, heatmap cells, and correlations.
- Run `./gradlew compileJava compileTestJava --rerun-tasks test -x jacocoTestReport` and verify **0 new compiler/NullAway warnings** and **100% passing tests**.
