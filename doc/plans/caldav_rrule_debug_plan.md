# CalDAV RRULE Expansion Error: Root-Cause Analysis & Fix Plan

## 1. Root Cause Analysis

### Failing Events Identified
Running the exact `CalDavIcalService.expandEventOccurrences(...)` logic against all 51 recurring `caldav_event` rows in the local `slm-mig` database reproduces the **exact 2 failures** seen in `slm.log`:

1. `Systemplanung und IT-Sicherheit` (`UID: a6ae4a6a-1b85-4ded-a16d-f9e37ecdc407`, `RRULE: FREQ=WEEKLY;WKST=MO;UNTIL=20260708T121500Z;BYDAY=TH`)
2. `Systemplanung und IT-Sicherheit` (`UID: 73378a3b-91cd-482c-8b63-4e046eb28168`, `RRULE: FREQ=WEEKLY;WKST=MO;UNTIL=20260708T094500Z;BYDAY=TH`)

Both events (created by `DAVx5/4.5.12-ose ical4j/4.2.5`) contain an RFC 5545 folded `EXDATE` content line exceeding 75 octets:

```ics
EXDATE;TZID=Europe/Berlin:20260514T141500,20260625T141500,20260618T141500,2
 0260423T141500
```

### Why `ical4j` Fails with `Text '2' could not be parsed at index 0`

```mermaid
flowchart LR
    A["Nextcloud CalDAV REPORT<br/>(XML with &lt;c:calendar-data&gt;)"] --> B["Java DocumentBuilder<br/>(XML 1.0 §2.11 normalizes<br/>CRLF → LF)"]
    B --> C["caldav_event.raw_ical<br/>(695/695 events LF-only,<br/>8 have folded lines)"]
    C --> D["ical4j UnfoldingReader<br/>(strict mode only unfolds<br/>CRLF + SPACE/TAB)"]
    D --> E["EXDATE truncated to '...,2'<br/>DateList.getDates() throws<br/>DateTimeParseException"]
```

1. **XML 1.0 §2.11 End-of-Line Normalization**: Nextcloud sends iCalendar payloads inside `<c:calendar-data>` XML elements. Every compliant XML parser (including Java's `DocumentBuilder` in [`CalDavClient.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/CalDavClient.java)) **must** normalize `\r\n` (CRLF) to `\n` (LF) inside element text.
   - Verified in `slm-mig`: **695 / 695** `caldav_event` rows have `0` `\r` characters (`has_cr = 0`), and **8** events contain RFC 5545 folded lines (`\n ` / `\n\t`).
2. **Strict Unfolding in `ical4j 4.1.1`**: [`CalDavIcalService.buildCalendar(...)`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/CalDavIcalService.java#L335-L338) calls `new CalendarBuilder().build(new StringReader(rawIcal))` with default strict unfolding (and no `ical4j.properties`). `UnfoldingReader` in strict mode only unfolds `\r\n ` / `\r\n\t`, **not** `\n ` / `\n\t`.
3. **Truncated `EXDATE` Token**: Because `\n 0260423T141500` is not unfolded onto the previous line, `EXDATE` ends with `,2`. When `master.calculateRecurrenceSet(period)` evaluates `DateListProperty.getDates()` → `CalendarDateFormat.parse("2")`, it throws:
   ```
   java.time.format.DateTimeParseException: Text '2' could not be parsed at index 0
   ```
4. **Hidden Secondary Impact**: The other **6** folded events in `caldav_event` were not throwing exceptions, but folded text properties (`DESCRIPTION`, `SUMMARY`, `LOCATION`, etc.) were silently truncated at the fold boundary.

> [!NOTE]
> Verified against all 51 recurring events in `slm-mig`: normalizing line endings to CRLF or enabling relaxed `UnfoldingReader` reduces failures from **2 → 0** immediately.

---

## 2. Proposed Changes (Defense in Depth)

No database schema changes or migrations are required.

### 1. [`CalDavIcalService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/CalDavIcalService.java)
- Update `buildCalendar(String rawIcal)` to:
  1. Normalize line endings to RFC 5545 CRLF (`\r\n` / `\r` → `\n` → `\r\n`).
  2. Parse via `builder.build(new UnfoldingReader(new StringReader(normalized), true))` (using `CalendarBuilder#build(UnfoldingReader)` directly with `relaxed = true` so both CRLF and LF folds are always unfolded without double-wrapping).
  - Because this runs on every read/expansion, all **695 existing cached `raw_ical` rows** work immediately without requiring a database migration or manual re-sync.
- Improve diagnostic logging in `expandEventOccurrences(...)` to include the event `UID` and `SUMMARY` in the warning message and log the full exception stack trace at `DEBUG` level.

### 2. [`CalDavClient.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/CalDavClient.java)
- In `parseCalendarObjects(String xmlBody)`, restore RFC 5545 CRLF line endings (`\r\n`) on the extracted `<c:calendar-data>` text right after XML DOM parsing so newly synced `raw_ical` values persisted in PostgreSQL (and reused for `PUT` updates) remain valid RFC 5545 iCalendar payloads.

### 3. [`src/main/resources/ical4j.properties`](file:///home/simon/code/eclipse/slm/src/main/resources/ical4j.properties) (New)
- Add:
  ```properties
  ical4j.unfolding.relaxed=true
  ```
- Ensures relaxed unfolding globally across any `ical4j` call site and silences the `INFO net.fortuna.ical4j.util.Configurator -- ical4j.properties not found.` startup log line.

### 4. Unit Tests ([`CalDavIcalServiceTest.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/service/CalDavIcalServiceTest.java))
- Add a regression test reproducing the exact LF-only folded `EXDATE` (`...,2\n 0260423T141500`) and a folded `DESCRIPTION`:
  - Assert `expandEventOccurrences(...)` succeeds without error and excludes the unfolded `2026-04-23` occurrence.
  - Assert `parseEvent(...)` preserves the full unfolded `DESCRIPTION`.
- Add a unit test for `CalDavClient.parseCalendarObjects(...)` verifying `<c:calendar-data>` extracted from XML has CRLF (`\r\n`) line endings restored.

### 5. Documentation ([`CHANGELOG.md`](file:///home/simon/code/eclipse/slm/CHANGELOG.md))
- Document the fix under `## [0.0.3-rc24]` → `### Fixed`.

---

## 3. Verification Plan
1. Run `./gradlew test --tests "*CalDav*" -x jacocoTestReport` (verify 0 NullAway warnings and all CalDAV unit + integration tests pass).
2. Clean up temporary scratch reproducer script (`ReproRrule.java`) if no longer needed (leaving `runtime/` untouched / untracked).
