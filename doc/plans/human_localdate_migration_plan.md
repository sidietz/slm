# Feasibility Analysis & Implementation Plan — Migrating PostgreSQL `DATE` on `Human` to `java.time.LocalDate`

## 1. Feasibility Assessment — **Yes, 100% Feasible & Low-Risk**

Mapping PostgreSQL `DATE` columns (`human.birthday`, `human.death_date`) directly to `java.time.LocalDate` in Java is not only feasible — it is **already the standard across every other entity in SLM**:

| Layer | Compatibility | Notes |
|---|---|---|
| **Database Schema** | **Zero DDL / migration needed** | PostgreSQL `DATE` (`birthday DATE`, `death_date DATE`) requires no table alteration and no `migration_*.sql`. |
| **PostgreSQL `@Formula` & SQL Functions** | **100% unchanged** | `date_part('year', age(birthday))`, `age(death_date, birthday)`, and `this_years_birthday(birthday)` execute purely in PostgreSQL against the `DATE` columns. [`Author.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Author.java#L21-L26) already uses this exact `LocalDate` + `@Formula("date_part('year', age(birthday))")` pattern. |
| **Hibernate 7.4 + PostgreSQL JDBC 42.7** | **Native support** | Hibernate ORM natively maps SQL `DATE` ↔ `java.time.LocalDate` (already used by all other 101 entities in SLM, e.g., `Author`, `HumanEvent`, `Book`, `TaxItem`, `DiaryEntry`, `Vaccination`). |
| **Spring MVC / `WebDataBinder`** | **Native support** | `@DateTimeFormat(pattern = "yyyy-MM-dd")` binds HTML5 `<input type="date">` form inputs directly to `LocalDate` on `POST /humans`. |
| **Thymeleaf Templates** | **4 lines in 1 file** | [`humans.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/humans.html#L55-L88) is the **only template** left using `#dates.format(...)`; switching those 4 calls to `#temporals.format(...)` matches every other SLM template. |
| **Jackson 3 / MCP Serialization** | **Cleaner & safer** | `LocalDate#toString()` always returns ISO-8601 `YYYY-MM-DD` (avoiding `java.util.Date#toString()` timezone-dependent formatting), and removes the **last 2 ErrorProne warnings** in the entire repository (`2 → 0`). |

### Bonus Bug Uncovered During Audit
In [`Utils.java:54-59`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/utils/Utils.java#L54-L59):
```java
public static String LocalDateTimeToString(LocalDate ldt) {
    if (ldt == null) return "";
    return new SimpleDateFormat(PATTERN).format(ldt); // Throws IllegalArgumentException at runtime!
}
```
`SimpleDateFormat#format(Object)` only accepts `java.util.Date` or `Number` and throws `IllegalArgumentException` when passed a `LocalDate`. Because [`IndexController.java:76`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/IndexController.java#L76) calls `Utils.LocalDateTimeToString(h.getBirthday())`, migrating `Human.birthday` to `LocalDate` exposes and lets us fix this latent bug properly using `DateTimeFormatter.ofPattern("dd.MM.yyyy")` (since a `LocalDate` has no time-of-day component).

---

## 2. Implementation Plan (`5` Main Files + `9` Test Files)

### A. Main Source Changes (`5` files)

| # | File | Planned Change |
|---|---|---|
| 1 | [`Human.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Human.java) | Change `birthday` (`LocalDate`) and `deathDate` (`@Nullable LocalDate`), plus constructor `Human(Long, String, String, LocalDate, HumanCategory)` and getters/setters from `java.util.Date` to `java.time.LocalDate`. Keep `@Column(columnDefinition = "DATE")` and `@DateTimeFormat(pattern = "yyyy-MM-dd")`. |
| 2 | [`HumanController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/HumanController.java#L59-L89) | Use `human.getBirthday()` and `human.getDeathDate()` directly as `LocalDate` in `syncHumanEvents(Human)` (remove `Utils.dateToLocalDate(...)` calls and unused `Utils` import). |
| 3 | [`McpHumanTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpHumanTools.java#L65-L103) | Remove `import java.sql.Date;` and `Date.valueOf(...)`; pass `LocalDate.parse(...)` directly into `new Human(...)` and `setDeathDate(...)`. Lines `102-103` (`h.getBirthday().toString()`, `h.getDeathDate().toString()`) now invoke `LocalDate#toString()`, eliminating the **final 2 `[JavaUtilDate]` warnings**. |
| 4 | [`Utils.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/utils/Utils.java#L47-L75) | Fix `LocalDateTimeToString(LocalDate)` to format with `DateTimeFormatter.ofPattern("dd.MM.yyyy")`. Remove the now-unused `LocalDateTimeToString(Date)` and `dateToLocalDate(Date)` helpers (plus unused `java.util.Date` & `SimpleDateFormat` imports), completely eliminating `java.util.Date` from `src/main/`. |
| 5 | [`humans.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/humans.html#L55-L88) | Replace all 4 `#dates.format(...)` expressions (lines `55, 60, 87, 88`) with `#temporals.format(...)`. |

### B. Test Updates (`9` existing test files + `UtilsTest`)

Update `java.util.Date` / `java.sql.Date` test fixtures passed to `Human` constructors/setters to `LocalDate`:

- [`HumanEventControllerTest.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/controller/HumanEventControllerTest.java#L73) (`LocalDate.now(TimeZoneConfig.getZoneId())`)
- [`IndexControllerTest.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/controller/IndexControllerTest.java#L56) (`LocalDate.now(TimeZoneConfig.getZoneId())`)
- [`AcademicIT.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/AcademicIT.java#L259) (2 sites → `LocalDate.of(...)`)
- [`HumanEventIT.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/HumanEventIT.java#L55) (4 sites → `LocalDate.of(...)`)
- [`GiftIT.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/GiftIT.java#L77) (3 sites → `LocalDate.of(...)`)
- [`RomanticDateIT.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/RomanticDateIT.java#L76) (2 sites → `LocalDate.of(...)`)
- [`DashboardAndManagementIT.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/DashboardAndManagementIT.java#L69) (`LocalDate.now(TimeZoneConfig.getZoneId()).plusDays(5)`)
- [`McpServerIT.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/McpServerIT.java#L129) (`LocalDate.of(1990, 6, 15)`)
- [`SocialAndPeopleIT.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/SocialAndPeopleIT.java#L157) (6 sites → `LocalDate.of(...)`)
- [`UtilsTest.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/utils/UtilsTest.java): Add unit test verifying `Utils.LocalDateTimeToString(LocalDate)`.

### C. Documentation Updates

1. **[`CHANGELOG.md`](file:///home/simon/code/eclipse/slm/CHANGELOG.md)**: Document the `Human` `LocalDate` migration, `Utils.LocalDateTimeToString(LocalDate)` bug fix, and achievement of **0 ErrorProne warnings** under `## [0.0.5-a] - 2026-12-27`.
2. **[`doc/future/errorprone_triage_and_fix_plan.md`](file:///home/simon/code/eclipse/slm/doc/future/errorprone_triage_and_fix_plan.md)**: Mark the final 2 `[JavaUtilDate]` warnings resolved (**`81 / 81` resolved, `0` remaining**).

---

## 3. Verification Plan

1. Run clean recompile and full test suite:
   ```bash
   ./gradlew compileJava compileTestJava --rerun-tasks test -x jacocoTestReport
   ```
2. Verify:
   - `:compileJava` produces **`0` warnings** across the entire codebase (`81 → 0`, with zero `@SuppressWarnings("JavaUtilDate")` or `@SuppressWarnings("EmptyCatch")` needed).
   - Zero occurrences of `java.util.Date` or `java.sql.Date` remain in `src/main/`.
   - All **327 / 327 tests** pass across all **104 test classes** (including `SocialAndPeopleIT`, `HumanEventIT`, `IndexControllerTest`, `DashboardAndManagementIT`, `McpServerIT`, and the new `UtilsTest` case).
