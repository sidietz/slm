# SLM Improvements, Fixes & Feature Roadmap (Post `v0.0.3-rc25`)

Based on an audit of the current codebase (`v0.0.3-rc25`, 47 controllers, 27 services, 17 MCP tool classes / 142 tools), here are prioritized recommendations grouped into **Fixes & Technical Debt**, **Cross-Module Integrations**, **New Feature Extensions**, and the **Long-Term `v1.0.0` Multi-User Cloud App Horizon**.

---

## Part 1 — Fixes & Technical Debt (Quick Wins)

| # | Area | Finding in Current Codebase | Recommended Fix | Effort |
|---|------|-----------------------------|-----------------|--------|
| **F1** | **CalDAV `RECURRENCE-ID` Overrides** | [`CalDavIcalService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/CalDavIcalService.java#L140-L185) expands only the master `VEVENT` and ignores sibling `VEVENT` components carrying `RECURRENCE-ID` (e.g., `Systemplanung und IT-Sicherheit` overrides `2026-05-07` to `14:15–17:30`). Moved/resized single instances of recurring events currently display at their original time/duration. | Collect all `VEVENT`s with `RECURRENCE-ID` in the same `VCALENDAR`, suppress the matching master occurrence, and emit the override's `DTSTART`/`DTEND`/`SUMMARY`/`LOCATION` (unless `STATUS:CANCELLED`). Also migrate off `ical4j`'s deprecated `getStartDate()`/`getEndDate()` to clear the last `compileJava` deprecation note. | Small |
| **F2** | **Sync `SlmChatService` System Prompt & Tool Load** | [`SlmChatService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/SlmChatService.java#L113-L116) still instructs the LLM to pass `client/hourly rate/billable` to `logWorkingSession` (which moved to `FreelanceSession` in `v0.0.3-rc24`), omits CalDAV/Accounting/Tax guidance, and attaches all **142 tools** on every turn (high prompt token cost & tool-selection noise on local LLMs). | Update the system prompt to distinguish `WorkingSession` (contract-backed) vs. `FreelanceSession` and include CalDAV & Finance rules. Add optional tool-domain presets in `/chat` (e.g., *All*, *Calendar & Tasks*, *Finance & Tax*, *Sessions & Wellness*) to shrink tool schemas per turn. | Small–Medium |
| **F3** | **Retire Deprecated `SleepTime` & Legacy `/event`** | [`SleepTime.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/SleepTime.java) / `SleepTimeController` / `SleepTimeRestController` have been `@Deprecated(since = "0.0.3-rc9", forRemoval = true)` for 16 releases (causing 28 compiler removal warnings). Meanwhile [`CalendarEventController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/CalendarEventController.java) (`/event`) duplicates calendar functionality alongside `/calendar`. | Remove the legacy `SleepTime` controller/entity stack (keeping any historical data migrated into `sleep_session`) and unify or retire legacy `/event` into `/calendar`. | Small |
| **F4** | **Global Error Handling (`@ControllerAdvice`)** | Unhandled errors fall back to Spring's default Whitelabel page. | Add a styled `GlobalExceptionHandler` + `error.html` matching SLM's Bootstrap layout (with clean JSON error payloads for `/api/**`). | Small |

---

## Part 2 — Cross-Module Integrations (Closing Remaining Silos)

You recently connected `/contracts`, `/purchases`, `/car-expenses`, and `/gifts` into `/accounting`. These integrations complete the connected-data picture:

| # | Integration | What It Unlocks | Effort |
|---|-------------|-----------------|--------|
| **I1** | **Refuelings (`/refuelings`) ↔ `/accounting`** | Same pattern as Car Expenses & Gifts ([ADR 047](file:///home/simon/code/eclipse/slm/DECISIONS.md#adr-047-bidirectional-car-expenses--accounting-integration-via-fiscal-year-agnostic-category-mappings) / [ADR 048](file:///home/simon/code/eclipse/slm/DECISIONS.md#adr-048-bidirectional-gift-management-gifts--accounting-integration)): add `refueling.accounting_transaction_id` mapped to `Aufwendungen:Fahrtkosten:Auto:Tanken`, an *"Also book in Accounting"* checkbox on new refuelings, 1-click **Book** button, and optional auto-booking during Spritmonitor CSV import. Completes full vehicle TCO inside Accounting. | Small–Medium |
| **I2** | **Payroll (`/tax` & `/salary`) ↔ `/accounting` & `/tax-items`** | One-click **"Book Monthly Payslip in Accounting"** from `/tax` or `/salary`: creates a balanced multi-split transaction (Debit Girokonto Net Pay + Debit Lohnsteuer/Soli/KiSt + Debit KV/PV/RV/AV employee shares ↔ Credit `Erträge:Gehalt:Brutto`), and automatically flags tax-deductible splits for `/tax-items` + `/tax-declaration`. | Medium |
| **I3** | **Unified Daily Briefing ([`MasterScheduler.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/MasterScheduler.java) + [`index.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/index.html))** | Currently `MasterScheduler` (06:00 AM daily) only emails legacy `CalendarEvent` rows, and `index.html` only shows 4 plain alert banners. Upgrade both into a **"Today at a Glance"** command strip + 06:00 AM digest email aggregating: Nextcloud CalDAV events today, due/overdue `VTODO` tasks, birthdays/milestones (next 7 days), upcoming doctor appointments, due `AccountingScheduledTx`, and active habit streaks. | Medium |
| **I4** | **Unified `/calendar` Overlays + Full CalDAV Write-Back** | 1. Add toggleable FullCalendar layers on [`calendar.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/calendar.html) for SLM-native items: **Birthdays & Milestones** (`HumanEvent`), **Medical Appointments** (`Appointment`), **University Exams** (`Exam`), and **Scheduled Accounting Bills** (`AccountingScheduledTx`).<br>2. Add full `VEVENT` create/edit/delete (`PUT`/`DELETE` to Nextcloud) and `VTODO` edit/delete/reparenting (plus drag-and-drop rescheduling in FullCalendar).<br>3. Add a 1-click **"Start Session"** action on any event/task to jump straight into `/lecture-sessions`, `/working-sessions`, or `/coding-sessions`. | Medium–Large |
| **I5** | **Auto-Post Due Scheduled Transactions & Bank CSV Categorization Rules** | [`AccountingScheduledService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/AccountingScheduledService.java) has `getDueSchedules()` / `postDueSchedules()` but no `@Scheduled` job—scheduled bills require manual clicking. Add an opt-in `auto_post` flag processed daily by `MasterScheduler`, plus persistent regex/keyword merchant rules for Bank CSV import (`REWE` → `Lebensmittel`, `DB Vertrieb` → `Bahn`, etc.). | Medium |

---

## Part 3 — New Feature Extensions

| # | Feature | Value Proposition | Effort |
|---|---------|-------------------|--------|
| **E1** | **Global Live Session Timer (Navbar Stopwatch / Pomodoro)** | Persistent active-session indicator in `fragments/layout.html` allowing 1-click start, pause/resume (auto-accumulating `breakDuration`), and stop across Coding, Working, Learning, Reading, and Meditation—turning SLM from a post-hoc logger into a live daily driver. | Medium |
| **E2** | **Global Command Palette (`Ctrl+K`) & Universal Search** | Spotlight-style search modal available on every page: jump to any module, or search across Humans, Books, Courses, Lecture Notes, Accounting Transactions, Contracts, and CalDAV Events/Tasks from one input. | Medium |
| **E3** | **Life Analytics & Weekly/Monthly Review (`/insights`)** | SLM already captures Mood, Sleep, Sport, Meditation, Focus Time, Habits, and Finances. Build a dedicated review dashboard with habit streak heatmaps, weekly/monthly Four Pillars balance trends, and cross-domain correlations (e.g., *Sleep duration vs. Mood*, *Sport days vs. Net Focused Time*, *Savings Rate vs. Work Hours*). | Medium–Large |
| **E4** | **AI Chat (`/chat`) v2 — Persistent Threads, SSE Streaming & Tool-Call Visibility** | Store chat conversations in PostgreSQL (`chat_conversation` / `chat_message`) instead of transient HTTP sessions, stream LLM responses via SSE, and render collapsible tool-invocation badges (e.g. `✓ getNextcloudEvents (4 results)`) so you can verify what the assistant read or mutated. | Medium–Large |
| **E5** | **PWA & Mobile Quick-Capture** | Add `manifest.webmanifest`, mobile-first Quick-Capture bar/modal (2-tap logging for Mood, Habit check-off, Refueling, Quick Expense, or CalDAV Task), and offline-safe shell assets so SLM feels like a native mobile app over LAN/Tailscale/VPN. | Medium |
| **E6** | **Automated Backup & Data Portability (`/settings/backup`)** | One-click export of the full PostgreSQL dump or portable JSON/ZIP archive (including `data/accounting-attachments`, `data/tax-documents`, and selfies) plus scheduled retention backups. | Small–Medium |

---

## Part 4 — Long-Term Horizon (`v1.0.0`): Multi-User Cloud App Transformation

> [!IMPORTANT]
> This is a foundational architectural transformation targeted for **`v1.0.0`** (far future), converting SLM from a trusted single-user personal instance into a secure, cloud-hosted multi-tenant application.

| # | Pillar | Architectural Scope & Key Changes | Effort |
|---|--------|-----------------------------------|--------|
| **M1** | **Security Hardening & Secret Externalization** *(moved from Part 1)* | Replace `.permitAll()` in [`SecurityConfig.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/SecurityConfig.java) with deny-by-default authenticated access; remove hardcoded credentials from `userDetailsService()` and [`application.properties`](file:///home/simon/code/eclipse/slm/src/main/resources/application.properties); externalize all secrets (DB, encryption master key, OAuth signing keys, SMTP) via env/vault; enforce CSRF, secure cookies, strict CORS, and rate limiting. | Large |
| **M2** | **Multi-Tenant Data Model (`user_id` UUIDv7) & Storage Isolation** | Introduce `app_user` (`id UUID PRIMARY KEY DEFAULT uuidv7()`) and add `user_id UUID NOT NULL REFERENCES app_user(id)` + composite indexes across almost all domain entities (keeping statutory reference tables such as `tax_year_parameters` global). Enforce strict tenant isolation via Spring Security principal context + repository/Hibernate `@Filter` (and optionally PostgreSQL Row-Level Security as defense-in-depth). Partition all binary storage (selfies, accounting attachments, tax PDFs) into `<baseDir>/<userId>/...` while preserving ADR 007 canonical path checks. | X-Large |
| **M3** | **User Management, Auth & Per-User Integration Settings** | Full account lifecycle: registration / invite-only onboarding, `Argon2`/`BCrypt` password hashing, optional Passkey (WebAuthn) & OIDC/Social login, email verification & password reset, admin role & user management UI, per-user timezone/locale (replacing static `TimeZoneConfig`), and envelope-encrypted per-user credentials in PostgreSQL for external integrations (Nextcloud CalDAV URL/app-password, LLM endpoint/API key, SMTP/notification preferences). | X-Large |
| **M4** | **OAuth 2.1 MCP Server & Scoped Per-User AI Access** | Replace the single static `slm.mcp.api-key` in [`McpApiKeyAuthFilter.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/security/McpApiKeyAuthFilter.java) with a full **OAuth 2.1 Authorization Server** (Spring Authorization Server) conforming to the MCP Authorization spec (PKCE, `/.well-known/oauth-protected-resource`, Dynamic Client Registration, revocable personal tokens, and fine-grained scopes such as `calendar:read`, `tasks:write`, `finance:read`, `sessions:write`). Bind every `@Tool` invocation and `/chat` session strictly to the authenticated user's `user_id`. | Large |
| **M5** | **Cloud Operations, Multi-User Schedulers & Compliance** | Refactor background jobs (`MasterScheduler`, `CalDavSyncService`, `AccountingScheduledService`) to iterate per-user schedules with per-tenant fault isolation, backoff, and timezone awareness; support horizontal scaling (PostgreSQL/Redis-backed sessions, distributed scheduler locks like ShedLock), Spring Boot Actuator health/metrics probes, structured logging, and GDPR self-service data export & account deletion. | Large |

---

## Suggested Next Bundles (Near-Term, Pre-`v1.0.0`)

1. **Quick Polish Bundle (`F1` + `F2` + `F3`)**: Fix CalDAV `RECURRENCE-ID` overrides, sync `SlmChatService` prompt & tool presets, and clean up deprecated `SleepTime` warnings.
2. **Finance Completion Bundle (`I1` + `I2` + `I5`)**: Refuelings ↔ Accounting, 1-click Payslip → Accounting multi-split booking, and scheduled-transaction auto-posting + Bank CSV auto-categorization rules.
3. **Daily Driver Bundle (`I3` + `E1` + `E2`)**: Unified "Today at a Glance" homepage + 06:00 AM briefing email, persistent navbar Live Session Timer, and `Ctrl+K` Global Command Palette.
4. **Calendar Power-Up (`F1` + `I4`)**: CalDAV `RECURRENCE-ID` overrides, full event/task editing & deletion, and native SLM overlays (birthdays, appointments, exams, due bills) on `/calendar`.

Let me know which near-term item(s) or bundle you'd like to prioritize and I will draft a detailed implementation plan!
