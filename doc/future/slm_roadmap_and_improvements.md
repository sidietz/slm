# SLM Improvements, Fixes & Feature Roadmap (Post `v0.0.4`)

Updated roadmap reflecting completed `v0.0.4` milestones (Part 1, Part 2A, Part 2B, Phase 2C Learning Plans & Async Job Queue) and organizing upcoming work into **Part 3 (Daily-Driver UX & Insights)**, **Part 4 (Document Vault, Health/Lab PDF-OCR & Receipt Automation)**, **Part 5 (Additional Domain & Power-User Features)**, **Part 6 (AI Chat Evolution)**, **Part 50 (Platform, Mobility & Data Portability)**, and **Part 99 (Long-Term `v1.0.0` Multi-User Cloud App Horizon)**.

---

## Part 1 — Fixes & Technical Debt *(Completed in `v0.0.4`)*

| # | Area | Status | Summary |
|---|------|--------|---------|
| **F1** | **CalDAV `RECURRENCE-ID` Overrides & `ical4j` Cleanup** | ✅ Done (`v0.0.4`) | Implemented `RECURRENCE-ID` single-instance override/cancellation handling and migrated off deprecated `ical4j` date accessors. |
| **F2** | **Sync `SlmChatService` System Prompt & Tool Load** | ✅ Done (`v0.0.4`) | Synchronized system prompt (`WorkingSession` vs. `FreelanceSession`, CalDAV, Finance, Learning Plans) and added `ChatToolDomain` presets in `/chat`. |
| **F3** | **Retire Deprecated `SleepTime` & Deprecate Legacy `/event`** | ✅ Done (`v0.0.4`) | Removed deprecated `SleepTime` stack + `migration_2026-12-25_2.sql`, upgraded `/sleep-chart` to `SleepSession`, and added deprecation banner on `/event`. |
| **F4** | **Global Error Handling (`@ControllerAdvice`)** | ✅ Done (`v0.0.4`) | Added `GlobalExceptionHandler`, `SlmErrorController`, and Bootstrap-styled `error.html` with HTML/JSON content negotiation. |

---

## Part 2 — Cross-Module Integrations & Learning Plans *(Completed in `v0.0.4`)*

| # | Integration / Feature | Status | Summary |
|---|----------------------|--------|---------|
| **I1** | **Refuelings (`/refuelings`) ↔ `/accounting`** | ✅ Done (`v0.0.4`, ADR 050) | Bidirectional refueling-to-accounting linkage, `refueling_account_mapping`, Spritmonitor CSV auto-booking, and MCP tools. |
| **I2** | **Payroll (`/tax` & `/salary`) ↔ `/accounting` & `/tax-items`** | ✅ Done (`v0.0.4`, ADR 050) | One-click balanced multi-split payslip posting (`payroll_account_mapping`), auto `tax_relevant` flagging, and separate `Werkstudent` KV/PV posting. |
| **I3** | **Unified Daily Briefing (`MasterScheduler` + `index.html`)** | ✅ Done (`v0.0.4`, ADR 051) | `DailyBriefingService`, 06:00 AM HTML morning digest (`mail/briefing.html`), **"Today at a Glance"** command strip, and `getDailyBriefing` MCP tool. |
| **I4** | **Unified `/calendar` Overlays + CalDAV Write-Back** | ✅ Done (`v0.0.4`, ADR 051) | Native SLM FullCalendar overlays (Birthdays, Appointments, Exams, Bills), full `VEVENT`/`VTODO` CRUD + drag/drop, 1-click **Track Session**, and safe `slm.caldav.calendar-read-only=true` default. |
| **I5** | **Auto-Post Scheduled Tx & Bank CSV Categorization Rules** | ✅ Done (`v0.0.4`, ADR 050) | Opt-in `auto_post` daily execution at 06:00 AM and priority-ordered `CONTAINS`/`REGEX` Bank CSV merchant rules. |
| **2C** | **Learning Plans (*Lernpläne*) & Async LLM Job Queue** | ✅ Done (`v0.0.4`, ADRs 052–053) | `/learning-plans` hub & topic checklists, hybrid AI + deterministic generation from `LectureNote`s, 15m LLM timeout, single-worker FIFO async job queue (`learning_plan_generation_job`), live polling UI, and 12 MCP tools. |

---

## Part 3 — Core Daily-Driver UX & Insights

| # | Feature | Value Proposition | Effort |
|---|---------|-------------------|--------|
| **E1** | **Global Live Session Timer (Navbar Stopwatch / Pomodoro)** | Persistent active-session indicator in `fragments/layout.html` allowing 1-click start, pause/resume (auto-accumulating `breakDuration`), and stop across Coding, Working, Learning, Reading, and Meditation—turning SLM from a post-hoc logger into a live daily driver. | Medium |
| **E2** | **Global Command Palette (`Ctrl+K`) & Universal Search** | Spotlight-style search modal available on every page: jump to any module, or search across Humans, Books, Courses, Lecture Notes, Learning Plans, Accounting Transactions, Contracts, and CalDAV Events/Tasks from one input. | Medium |
| **E3** | **Life Analytics & Weekly/Monthly Review (`/insights`)** | SLM already captures Mood, Sleep, Sport, Meditation, Focus Time, Habits, and Finances. Build a dedicated review dashboard with habit streak heatmaps, weekly/monthly Four Pillars balance trends, and cross-domain correlations (e.g., *Sleep duration vs. Mood*, *Sport days vs. Net Focused Time*, *Savings Rate vs. Work Hours*). | Medium–Large |

---

## Part 4 — Document Vault, Health/Lab PDF-OCR & Receipt Automation

Cohesive paperless & OCR/LLM document extraction pillar sharing ADR 007 canonical file storage and the ADR 053 async background job queue:

| # | Feature | Value Proposition & SLM Integration | Effort |
|---|---------|-------------------------------------|--------|
| **P3** | **Personal Document Vault & Expiry Tracker (`/documents`)** | Generalize ADR 007 storage beyond accounting/tax PDFs into a unified vault for warranties, insurance policies, university certificates, vehicle papers (TÜV/Kaufvertrag), medical lab PDFs, and IDs/passports—with expiry date alerts in the Daily Briefing, tag/entity linking (`Contract`, `Car`, `Doctor`, `Course`), and optional async OCR/LLM metadata auto-tagging. | Medium |
| **P5** | **Health Biometrics, Vaccinations, Fitness Import & Lab / Drug-Level PDF-OCR (`/health`)** | Extend Medical (`Doctor`, `Appointment`) and Wellness (`SleepSession`, `SportSession`, `Mood`) with:<br>1. **Lab Results & Drug Levels (*Medikamentenspiegel* / TDM) PDF Upload & OCR Extraction**: Upload German/English lab report PDFs (e.g., *Großes Blutbild*, *Laborbefund*, *Medikamentenspiegel*), persist the original PDF safely via ADR 007 storage (linked to `Doctor`/`Appointment`), and run an async PDF-text/OCR + local LLM extraction job (ADR 053 queue) to parse both general biomarkers (Vitamin D, Ferritin, HbA1c, TSH, Cholesterol, etc.) and **therapeutic drug levels** (`analyte`/`drug_name`, `category` such as `BLOOD_PANEL`/`DRUG_LEVEL`, `value`, `unit`, `reference_min`/`reference_max` or therapeutic target window, `trough`/`peak` timing relative to last dose, `flag`, `sample_date`) with a review/confirm UI and longitudinal trend charts correlated against medication dosage changes.<br>2. **Biometrics, Vaccinations & Workouts**: Track weight/body-fat, blood pressure, vaccination log (*Impfpass* with booster reminders in Daily Briefing), medications/supplements & dosage history, and GPX/FIT/Apple Health/Garmin workout import into `SportSession`. | Medium–Large |
| **P8** | **Receipt / Invoice Vision-OCR → Accounting Pipeline** | Upload a photo or PDF receipt (fuel, restaurant, hardware, doctor invoice) into the ADR 053 async job queue: extract merchant, date, line items, VAT, and total via local vision LLM / OCR, auto-match Bank CSV categorization rules, and create a pre-filled draft booking in `/accounting` (or `/refuelings` / `/car-expenses`) with the file already attached. | Medium–Large |

---

## Part 5 — Additional Domain Features & Power-User Extensions

Additional high-value modules and workflows leveraging SLM's existing PostGIS, German Finance/Tax, Academic, Nextcloud, and local-LLM foundation:

| # | Feature | Value Proposition & SLM Integration | Effort |
|---|---------|-------------------------------------|--------|
| **P1** | **Spaced Repetition Flashcards & Active Recall (`/flashcards`)** | Natural companion to Phase 2C Learning Plans: auto-generate Q&A and Cloze flashcards from recorded `LectureNote`s or `LearningPlanTopic`s via the async LLM job queue (ADR 053), schedule reviews using SM-2 / FSRS spaced repetition, surface due card counts in the Daily Briefing (`index.html`), and optionally log review streaks as `LectureSession` / `LearningSession` time. | Medium–Large |
| **P2** | **Investment Portfolio, ETF *Sparpläne* & Net-Worth Tracker (`/investments`)** | Complements `/accounting` (`Aktiva:Investments:*`) and `/tax-declaration` (`Anlage KAP`): track ETF/stock/bond holdings, buy/sell/dividend lots, live or manual price snapshots, XIRR / TTWROR return charts, asset-allocation donuts, and German *Vorabpauschale* & *Teilfreistellung* (30% equity ETF) estimates feeding directly into `Anlage KAP` and Net Worth reports. | Large |
| **P4** | **Goals, OKRs & Life Projects (`/goals`)** | Connect high-level quarterly/annual objectives to live SLM metrics: define measurable targets (e.g., *"Log 500 km sport"*, *"Save €12,000"*, *"Read 20 books"*, *"Master 100% of WS 2026/27 Learning Plans"*) whose progress bars auto-update from `Session`, `Habit`, `Accounting`, `Book`, and `LearningPlan` tables, with milestone check-ins and MCP tools. | Medium |
| **P6** | **Personal CRM Cadence & Relationship Timeline (`/humans` v2)** | Enhance `Human`, `HumanEvent`, `Gift`, and `RomanticDate` with optional per-contact keep-in-touch intervals (e.g., every 30 days for Close Friends/Family), quick interaction logs (call/coffee/message), *"Overdue to reconnect"* nudges in the Daily Briefing, and a unified per-person timeline showing every date, gift, milestone, and note. | Small–Medium |
| **P7** | **Interactive PostGIS Geo-Map & Travel Log (`/map` & `/trips`)** | Leverage SLM's existing PostGIS (`point.geom`), `CarTrip`, `TrainTrip`, `DroneFlight`, `Station`, and `Doctor` tables: render an interactive Leaflet/OpenStreetMap explorer of visited places, train corridors, car routes, and drone flight zones, plus multi-day Trip itineraries bundling transport, lodging expenses (`/accounting`), and diary entries. | Medium–Large |
| **P9** | **Home Inventory, Warranties & Maintenance Reminders (`/inventory`)** | Track durable assets (linked to `/purchases` / Accounting splits above threshold), serial numbers, warranty expiration alerts in the Daily Briefing, replacement/depreciation values, and recurring maintenance schedules (e.g., drone battery cycles, bike service, car TÜV/oil, smoke detector checks). | Small–Medium |
| **P10** | **Public ICS Calendar Feeds & Nextcloud CardDAV Sync** | Complement Nextcloud CalDAV (`/calendar`) with read-only external `.ics` subscriptions (university timetable feeds, German public holidays by *Bundesland*, municipal waste pickup) and optional Nextcloud **CardDAV** contact sync to keep `Human` birthdays, addresses, and phone numbers synchronized automatically. | Medium |

---

## Part 6 — AI Chat Evolution

| # | Feature | Value Proposition | Effort |
|---|---------|-------------------|--------|
| **E4** | **AI Chat (`/chat`) v2 — Persistent Threads, SSE Streaming & Tool-Call Visibility** | Store chat conversations in PostgreSQL (`chat_conversation` / `chat_message`) instead of transient HTTP sessions, stream LLM responses via SSE, and render collapsible tool-invocation badges (e.g. `✓ getNextcloudEvents (4 results)`) so you can verify what the assistant read or mutated. | Medium–Large |

---

## Part 50 — Platform, Mobility & Data Portability *(Deferred Pre-`v1.0.0`)*

| # | Feature | Value Proposition | Effort |
|---|---------|-------------------|--------|
| **E5** | **PWA & Mobile Quick-Capture** | Add `manifest.webmanifest`, service worker for offline-safe shell assets, and a mobile-first Quick-Capture bar/modal (2-tap logging for Mood, Habit check-off, Refueling, Quick Expense, Study Topic progress, or CalDAV Task) so SLM feels like a native mobile app over LAN/Tailscale/VPN. | Medium |
| **E6** | **Automated Backup & Data Portability (`/settings/backup`)** | One-click export of a full PostgreSQL dump or portable JSON/ZIP archive (including `data/accounting-attachments`, `data/tax-documents`, and selfies), restore dry-run validation, and scheduled retention backups via `MasterScheduler`. | Small–Medium |

---

## Part 99 — Long-Term Horizon (`v1.0.0`): Multi-User Cloud App Transformation

> [!IMPORTANT]
> This is a foundational architectural transformation targeted for **`v1.0.0`** (far future), converting SLM from a trusted single-user personal instance into a secure, cloud-hosted multi-tenant application.

| # | Pillar | Architectural Scope & Key Changes | Effort |
|---|--------|-----------------------------------|--------|
| **M1** | **Security Hardening & Secret Externalization** | Replace `.permitAll()` in [`SecurityConfig.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/SecurityConfig.java) with deny-by-default authenticated access; remove hardcoded credentials from `userDetailsService()` and [`application.properties`](file:///home/simon/code/eclipse/slm/src/main/resources/application.properties); externalize all secrets (DB, encryption master key, OAuth signing keys, SMTP) via env/vault; enforce CSRF, secure cookies, strict CORS, and rate limiting. | Large |
| **M2** | **Multi-Tenant Data Model (`user_id` UUIDv7) & Storage Isolation** | Introduce `app_user` (`id UUID PRIMARY KEY DEFAULT uuidv7()`) and add `user_id UUID NOT NULL REFERENCES app_user(id)` + composite indexes across almost all domain entities (keeping statutory reference tables such as `tax_year_parameters` global). Enforce strict tenant isolation via Spring Security principal context + repository/Hibernate `@Filter` (and optionally PostgreSQL Row-Level Security as defense-in-depth). Partition all binary storage (selfies, accounting attachments, tax PDFs) into `<baseDir>/<userId>/...` while preserving ADR 007 canonical path checks. | X-Large |
| **M3** | **User Management, Auth & Per-User Integration Settings** | Full account lifecycle: registration / invite-only onboarding, `Argon2`/`BCrypt` password hashing, optional Passkey (WebAuthn) & OIDC/Social login, email verification & password reset, admin role & user management UI, per-user timezone/locale (replacing static `TimeZoneConfig`), and envelope-encrypted per-user credentials in PostgreSQL for external integrations (Nextcloud CalDAV URL/app-password, LLM endpoint/API key, SMTP/notification preferences). | X-Large |
| **M4** | **OAuth 2.1 MCP Server & Scoped Per-User AI Access** | Replace the single static `slm.mcp.api-key` in [`McpApiKeyAuthFilter.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/security/McpApiKeyAuthFilter.java) with a full **OAuth 2.1 Authorization Server** (Spring Authorization Server) conforming to the MCP Authorization spec (PKCE, `/.well-known/oauth-protected-resource`, Dynamic Client Registration, revocable personal tokens, and fine-grained scopes such as `calendar:read`, `tasks:write`, `finance:read`, `sessions:write`). Bind every `@Tool` invocation and `/chat` session strictly to the authenticated user's `user_id`. | Large |
| **M5** | **Cloud Operations, Multi-User Schedulers & Compliance** | Refactor background jobs (`MasterScheduler`, `CalDavSyncService`, `AccountingScheduledService`, `LearningPlanJobService`) to iterate per-user schedules with per-tenant fault isolation, backoff, and timezone awareness; support horizontal scaling (PostgreSQL/Redis-backed sessions, distributed scheduler locks like ShedLock), Spring Boot Actuator health/metrics probes, structured logging, and GDPR self-service data export & account deletion. | Large |

---

## Suggested Next Bundles (Pre-`v1.0.0`)

1. **Daily Driver Bundle (Part 3: `E1` + `E2` + `E3`)**: Persistent navbar Live Session Timer, `Ctrl+K` Global Command Palette & Universal Search, and cross-domain Life Analytics (`/insights`).
2. **Paperless & Lab-OCR Bundle (Part 4: `P3` + `P5` + `P8`)**: Unified Document Vault + Health/Lab & Drug-Level PDF Upload with Async OCR Extraction + Receipt Vision-OCR → Accounting pipeline.
3. **Study & Goals Bundle (Part 5: `P1` + `P4`)**: Spaced Repetition Flashcards generated from Lecture Notes/Learning Plans + Measurable Life Goals & OKRs.
4. **Wealth & Mobility Bundle (Part 5: `P2` + `P7`)**: Investment Portfolio (`Anlage KAP`) + Interactive PostGIS Geo-Map & Travel Log.
5. **AI Chat Evolution (Part 6: `E4`)**: Persistent PostgreSQL Chat Threads, SSE Streaming & Collapsible Tool-Call Badges.
6. **Mobile & Resilience Bundle (Part 50: `E5` + `E6`)**: PWA Mobile Quick-Capture + Automated Backup & Data Portability.
