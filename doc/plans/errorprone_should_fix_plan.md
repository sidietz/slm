# Implementation Plan — Should Fix ErrorProne Findings (`57` Warnings)

This plan resolves all **57 Should Fix** findings from [`doc/future/errorprone_triage_and_fix_plan.md`](file:///home/simon/code/eclipse/slm/doc/future/errorprone_triage_and_fix_plan.md), reducing `:compileJava` warnings from **79 → 22** (leaving only the 15 *Could Fix* and 7 *Won't Fix* items).

---

## Batch 1 — `[JavaTimeDefaultTimeZone]` (`22` warnings across `15` files)

Replace every bare `LocalDate.now()` with `LocalDate.now(TimeZoneConfig.getZoneId())` so all dates obey SLM's configured `Europe/Berlin` timezone consistently in UTC Docker/CI environments.

| Layer | File | Line(s) | Planned Change |
|---|---|---|---|
| `model` | [`AccountingScheduledTx.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/AccountingScheduledTx.java#L48) | 48 | `LocalDate.now(TimeZoneConfig.getZoneId())` |
| `model` | [`Contract.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Contract.java#L90) | 90 | `LocalDate.now(TimeZoneConfig.getZoneId())` |
| `model` | [`TaxItem.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/TaxItem.java#L33) | 33, 45 | `LocalDate.now(TimeZoneConfig.getZoneId())` (both `taxYear` and `entryDate`) |
| `model` | [`InsurancePeriod.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/InsurancePeriod.java#L54) | 54 | `LocalDate.now(TimeZoneConfig.getZoneId())` |
| `model` | [`WorkingContract.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/WorkingContract.java#L38) | 38 | `LocalDate.now(TimeZoneConfig.getZoneId())` |
| `model` | [`SalaryPeriod.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/SalaryPeriod.java#L46) | 46 | `LocalDate.now(TimeZoneConfig.getZoneId())` |
| `model` | [`SpecialPayment.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/SpecialPayment.java#L40) | 40 | `LocalDate.now(TimeZoneConfig.getZoneId())` |
| `mcp` | [`McpWellnessTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpWellnessTools.java#L139) | 139, 163 | `LocalDate.now(TimeZoneConfig.getZoneId())` |
| `mcp` | [`McpAcademicTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpAcademicTools.java#L209) | 209 | `LocalDate.now(TimeZoneConfig.getZoneId())` |
| `controller` | [`MoodController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/MoodController.java#L31) | 31 | `LocalDate.now(TimeZoneConfig.getZoneId())` |
| `controller` | [`AcademicController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/AcademicController.java#L210) | 210 | `LocalDate.now(TimeZoneConfig.getZoneId())` |
| `controller` | [`WorkingContractController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/WorkingContractController.java#L80) | 80, 185 | `LocalDate.now(TimeZoneConfig.getZoneId())` |
| `controller` | [`GratitudeController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/GratitudeController.java#L29) | 29 | `LocalDate.now(TimeZoneConfig.getZoneId())` |
| `controller` | [`DiaryEntryController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/DiaryEntryController.java#L29) | 29 | `LocalDate.now(TimeZoneConfig.getZoneId())` |
| `controller` | [`CarExpenseController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/CarExpenseController.java#L294) | 294, 306, 411, 514 | `LocalDate.now(TimeZoneConfig.getZoneId())` |
| `service` | [`AccountingGnuCashXmlService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/AccountingGnuCashXmlService.java#L344) | 344 | `LocalDate.now(TimeZoneConfig.getZoneId())` |

*(Count: 16 files, 22 call sites.)*

---

## Batch 2 — `[StringCaseLocaleUsage]` (`30` warnings across `13` files)

Pass explicit `Locale.ROOT` to every `.toUpperCase()` / `.toLowerCase()` call used for enum parsing, ISO country/currency normalization, tab/type keys, and case-insensitive search.

| Layer | File | Line(s) | Call Sites |
|---|---|---|---|
| `model` | [`Course.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Course.java#L229) | 229 | 1 |
| `model` | [`Refueling.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Refueling.java#L223) | 223, 267 | 2 |
| `model` | [`Station.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/model/Station.java#L157) | 157 | 1 |
| `util` | [`TrainLineComparator.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/util/TrainLineComparator.java#L26) | 26, 27 | 2 |
| `mcp` | [`McpVehicleTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpVehicleTools.java#L166) | 166, 172, 177, 215, 221, 265, 272 | 7 |
| `mcp` | [`McpDroneTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpDroneTools.java#L36) | 36, 78 | 2 |
| `mcp` | [`McpAcademicTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpAcademicTools.java#L151) | 151 | 1 |
| `mcp` | [`McpLifeEventTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpLifeEventTools.java#L95) | 95 | 1 |
| `mcp` | [`McpMedicalTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpMedicalTools.java#L81) | 81, 86, 87, 88, 90 | 5 |
| `mcp` | [`McpSessionTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpSessionTools.java#L182) | 182, 332 | 2 |
| `controller` | [`SessionController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/SessionController.java#L139) | 139, 148, 228 | 3 |
| `controller` | [`CarExpenseController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/CarExpenseController.java#L72) | 72 | 1 |
| `controller` | [`StationController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/StationController.java#L86) | 86, 146 | 2 |

---

## Batch 3 — `[EmptyCatch]` Silent MCP Validation Swallow (`3` warnings)

- [`McpVehicleTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpVehicleTools.java#L167) (lines 167, 173, 276):
  - Add SLF4J `private static final Logger log = LoggerFactory.getLogger(McpVehicleTools.class);`.
  - Log `log.warn(...)` with the invalid `fuelType`, `fuelingType`, or `tankentankenId` value instead of silently swallowing `IllegalArgumentException`, while keeping safe non-throwing fallback behavior so existing callers remain backward-compatible.

---

## Batch 4 — `[EnumOrdinal]` + `[BoxingComparator]` (`2` warnings)

- [`CarExpenseAccountingService.java:243`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/CarExpenseAccountingService.java#L243):
  - Replace `.sorted(Comparator.comparing(m -> m.getExpenseType().ordinal()))` with `.sorted(Comparator.comparing(m -> m.getExpenseType().name()))`.
  - Deterministic tie-breaking is preserved (`MAINTENANCE` remains first alphabetically for `Reparaturen`), eliminates enum declaration-order fragility and `int`→`Integer` boxing, and clears both warnings in a single edit.

---

## Documentation & Verification

- Update [`CHANGELOG.md`](file:///home/simon/code/eclipse/slm/CHANGELOG.md) under `## [0.0.5-a] - 2026-12-27` → `### Fixed`.
- Update [`doc/future/errorprone_triage_and_fix_plan.md`](file:///home/simon/code/eclipse/slm/doc/future/errorprone_triage_and_fix_plan.md) to mark **Critical** and **Should Fix** as completed.
- Run `./gradlew compileJava compileTestJava --rerun-tasks test -x jacocoTestReport`:
  - Verify `:compileJava` drops from **79 → 22 warnings** (`0` `[JavaTimeDefaultTimeZone]`, `0` `[StringCaseLocaleUsage]`, `0` `[EnumOrdinal]`, `0` `[BoxingComparator]`, `0` `[NullAway]`, `0` `[removal]`).
  - Verify all **326 / 326 tests** pass with `0` failures and `0` errors.
