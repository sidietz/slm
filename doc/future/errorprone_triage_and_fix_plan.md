# ErrorProne & Compiler Warnings Triage Plan (`81` Warnings)

Complete audit of all **81 warnings** reported by `:compileJava` (ErrorProne `2.51.0` + NullAway `0.14.3` + `javac`) on `v0.0.5-a`, clustered into 4 action tiers.

| Tier | Count | Share | Status / Recommended Action |
|---|---:|---:|---|
| **1. Critical** | **2** | 2.5% | ✅ Done (`v0.0.5-a`) — 0 `[NullAway]` and 0 `[removal]` warnings remaining |
| **2. Should Fix** | **57** | 70.4% | ✅ Done (`v0.0.5-a`) — 0 `[JavaTimeDefaultTimeZone]`, `[StringCaseLocaleUsage]`, `[EnumOrdinal]`, `[BoxingComparator]` warnings remaining (`79 → 22` warnings) |
| **3. Could Fix** | **15** | 18.5% | ✅ Done (`v0.0.5-a`) — 0 `[UnusedVariable]`, `[IntLongMath]`, `[VariableNameSameAsType]`, `[JavaDurationGetSecondsToToSeconds]`, `[IfChainToSwitch]`, `[StringSplitter]`, `[UnnecessaryParentheses]` warnings remaining (`22 → 7` warnings) |
| **4. Won't Fix (incl. False Positives)** | **7** | 8.6% | ✅ All 7 resolved (`v0.0.5-a`): 5 `[EmptyCatch]` documented + 2 `[JavaUtilDate]` resolved by migrating `Human` to `LocalDate` (`7 → 0` warnings) |
| **Total** | **81** | **100%** | **81 / 81 resolved (`v0.0.5-a`), 0 warnings remaining 🎉** |

---

## 1. Critical (`2` warnings) — ✅ Done (`v0.0.5-a`)

Must be addressed — directly impacts null safety and forward compatibility with the next Spring AI release.

| Rule | Count | Location(s) | Why Critical & Planned Fix |
|---|---:|---|---|
| **`[NullAway]`** | 1 | [`SlmChatService.java:113`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/SlmChatService.java#L113) | Only remaining NullAway warning in the entire repository: `domainChatClients.getOrDefault(..., domainChatClients.get(ChatToolDomain.ALL))` has a `@Nullable` return type in NullAway's model. **Fix:** wrap with `Objects.requireNonNull(...)` (or explicit null check) to achieve **0 NullAway warnings** across the whole codebase. |
| **`[removal]`** | 1 | [`SlmChatService.java:87`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/SlmChatService.java#L87) | `ChatClient.Builder#defaultToolCallbacks(ToolCallback...)` is `@Deprecated(forRemoval = true)` in Spring AI 2.1.0 and will break compilation on upgrade. **Fix:** migrate to the non-deprecated `List<ToolCallback>` / `ToolCallbackProvider` builder overload in Spring AI 2.1.0. |

---

## 2. Should Fix (`57` warnings) — ✅ Done (`v0.0.5-a`)

Genuine correctness, determinism, and observability issues with low-risk, mechanical fixes.

| Rule | Count | Affected Files | Why Should Fix & Planned Fix |
|---|---:|---|---|
| **`[JavaTimeDefaultTimeZone]`** | 22 | `model/`: [`AccountingScheduledTx.java:48`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/AccountingScheduledTx.java#L48), [`Contract.java:90`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Contract.java#L90), [`TaxItem.java:33,45`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/TaxItem.java#L33), [`InsurancePeriod.java:54`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/InsurancePeriod.java#L54), [`WorkingContract.java:38`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/WorkingContract.java#L38), [`SalaryPeriod.java:46`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/SalaryPeriod.java#L46), [`SpecialPayment.java:40`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/SpecialPayment.java#L40)<br>`mcp/`: [`McpWellnessTools.java:139,163`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpWellnessTools.java#L139), [`McpAcademicTools.java:209`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpAcademicTools.java#L209)<br>`controller/`: [`MoodController.java:31`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/MoodController.java#L31), [`AcademicController.java:210`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/AcademicController.java#L210), [`WorkingContractController.java:80,185`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/WorkingContractController.java#L80), [`GratitudeController.java:29`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/GratitudeController.java#L29), [`DiaryEntryController.java:29`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/DiaryEntryController.java#L29), [`CarExpenseController.java:294,306,411,514`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/CarExpenseController.java#L294)<br>`service/`: [`AccountingGnuCashXmlService.java:344`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/AccountingGnuCashXmlService.java#L344) | Bare `LocalDate.now()` uses the JVM default timezone instead of SLM's configured `TimeZoneConfig.getZoneId()` (`Europe/Berlin`). In UTC Docker/CI containers, dates drift by 1 day around midnight (23:00–00:59 UTC). **Fix:** replace all 22 calls with `LocalDate.now(TimeZoneConfig.getZoneId())`. |
| **`[StringCaseLocaleUsage]`** | 30 | `model/`: [`Course.java:229`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Course.java#L229), [`Refueling.java:223,267`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Refueling.java#L223), [`Station.java:157`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Station.java#L157)<br>`util/`: [`TrainLineComparator.java:26,27`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/util/TrainLineComparator.java#L26)<br>`mcp/`: [`McpVehicleTools.java:166,172,177,215,221,265,272`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpVehicleTools.java#L166), [`McpDroneTools.java:36,78`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpDroneTools.java#L36), [`McpAcademicTools.java:151`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpAcademicTools.java#L151), [`McpLifeEventTools.java:95`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpLifeEventTools.java#L95), [`McpMedicalTools.java:81,86,87,88,90`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpMedicalTools.java#L81), [`McpSessionTools.java:182,332`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpSessionTools.java#L182)<br>`controller/`: [`SessionController.java:139,148,228`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/SessionController.java#L139), [`CarExpenseController.java:72`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/CarExpenseController.java#L72), [`StationController.java:86,146`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/StationController.java#L86) | Locale-sensitive `.toUpperCase()` / `.toLowerCase()` breaks enum `valueOf(...)` and ISO country/currency normalization on locales like `tr_TR` (`"i".toUpperCase()` → `"İ"`). **Fix:** pass `Locale.ROOT` across all 30 call sites. |
| **`[EmptyCatch]` (silent invalid input)** | 3 | [`McpVehicleTools.java:167,173,276`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpVehicleTools.java#L167) | Silently drops invalid `fuelType`, `fuelingType`, or `tankentankenId` UUID passed by an LLM without logging. **Fix:** log `log.warn(...)` (and preserve safe fallback behavior so callers aren't unexpectedly broken). |
| **`[EnumOrdinal]` + `[BoxingComparator]`** | 2 | [`CarExpenseAccountingService.java:243`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/CarExpenseAccountingService.java#L243) | `.sorted(Comparator.comparing(m -> m.getExpenseType().ordinal()))` couples deterministic tie-breaking to enum declaration order AND boxes `int`→`Integer`. **Fix:** sort by `.getExpenseType().name()` (clears **both** warnings in one line). |

---

## 3. Could Fix (`15` warnings) — ✅ Done (`v0.0.5-a`)

Low-impact hygiene, dead code removal, and minor Java modernization. Safe and quick to clean up in the same pass if desired.

| Rule | Count | Affected Files | Summary & Planned Fix |
|---|---:|---|---|
| **`[UnusedVariable]`** | 8 | [`McpDroneTools.java:25,28`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpDroneTools.java#L25) (`manufacturerRepository`, `vendorRepository`), [`StationController.java:35`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/StationController.java#L35) (`chargingPointRepository`), [`AcademicController.java:28`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/AcademicController.java#L28) (`log`), [`SessionController.java:33`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/SessionController.java#L33) (`log`), [`CarExpenseController.java:45,576`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/CarExpenseController.java#L45) (`log`, dead `initDiff`), [`HumanController.java:27`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/HumanController.java#L27) (`log`) | Remove unused fields, dead `initDiff` variable, and unnecessary constructor/field injections. |
| **`[IntLongMath]`** | 2 | [`SessionController.java:422`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/SessionController.java#L422), [`BookController.java:142`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/BookController.java#L142) | `long pages = endPageCount - startPageCount;` performs `int` subtraction before widening. **Fix:** `(long) endPageCount - startPageCount`. |
| **`[VariableNameSameAsType]`** | 1 | [`DiaryEntryController.java:35`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/DiaryEntryController.java#L35) | Parameter named `DiaryEntry` shadows its class name. **Fix:** rename parameter to `diaryEntry`. |
| **`[JavaDurationGetSecondsToToSeconds]`** | 1 | [`DurationFormatter.java:14`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/util/DurationFormatter.java#L14) | Replace `duration.getSeconds()` with `duration.toSeconds()`. |
| **`[IfChainToSwitch]`** | 1 | [`LastDoneHabitEntry.java:23`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/LastDoneHabitEntry.java#L23) | Convert `instanceof` chain to Java 21+ pattern `switch (date)`. |
| **`[StringSplitter]`** | 1 | [`AccountingReportService.java:245`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/AccountingReportService.java#L245) | Change `fullName.split(":")` to `fullName.split(":", -1)`. |
| **`[UnnecessaryParentheses]`** | 1 | [`CarExpenseController.java:577`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/CarExpenseController.java#L577) | Change `(costA1 - costB1) / (diffSlope)` to `(costA1 - costB1) / diffSlope`. |

---

## 4. Won't Fix (incl. False Positives) (`7` warnings)

Intentional idioms or out-of-scope legacy entity migrations.

| Rule | Count | Affected Files | Rationale |
|---|---:|---|---|
| **`[EmptyCatch]` (intentional fallback probes)** — ✅ Resolved (`v0.0.5-a`) | 5 | [`StringToOffsetDateTimeConverter.java:29,36,43`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/converter/StringToOffsetDateTimeConverter.java#L29), [`McpWellnessTools.java:103`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpWellnessTools.java#L103), [`TrainLineComparator.java:43`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/util/TrainLineComparator.java#L43) | **False positive / intentional control-flow idiom**: sequential date-format parsing (`OffsetDateTime` → `LocalDateTime` → `LocalDate`, throwing `IllegalArgumentException` if all fail), numeric-ID vs. name probe in `recordHabitCompleted`, and numeric vs. lexicographic fallback in `TrainLineComparator`. *(Note: adding an inline explanatory comment inside each empty catch block satisfies ErrorProne if you prefer a 0-warning build log without changing behavior.)* |
| **`[JavaUtilDate]`** — ✅ Resolved (`v0.0.5-a`, `Human` migrated to `LocalDate`) | 2 | [`McpHumanTools.java:102,103`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpHumanTools.java#L102) | Triggered because `Human.birthday` and `Human.deathDate` are `java.sql.Date` (subclass of `java.util.Date`). Calling `.toString()` on `java.sql.Date` safely outputs `YYYY-MM-DD`. Migrating `Human` to `java.time.LocalDate` touches JPA, `@Formula`, Thymeleaf templates, and multiple tests—belongs in a separate dedicated refactor, not a warning cleanup pass. |

---

## Execution Options

Please let me know which scope you'd like me to execute (or click **Proceed** for Option B):

- **Option A — Critical + Should Fix (`59` warnings fixed → `22` remaining)**: Fixes all real correctness, null-safety, removal, timezone, and locale issues.
- **Option B (Recommended) — Critical + Should Fix + Could Fix (`74` warnings fixed → `7` Won't Fix remaining)**: Clean, low-risk sweep leaving only the 7 Won't Fix / False Positive items.
- **Option C — Zero-Warning Build (`81` → `0` warnings)**: Option B + explanatory comments inside the 5 intentional `EmptyCatch` fallbacks and `@SuppressWarnings("JavaUtilDate")` on the 2 `java.sql.Date#toString()` lines in `McpHumanTools`.
