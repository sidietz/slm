# Implementation Plan — Part 4 (`v0.0.5`): Polymorphic Job Framework, Document Vault, Health / Lab & Drug-Level PDF-OCR & Receipt Automation

This plan implements **Part 4 (`P3`, `P5`, `P8`)** from [`doc/future/slm_roadmap_and_improvements.md`](file:///home/simon/code/eclipse/slm/doc/future/slm_roadmap_and_improvements.md), generalizes SLM's async job queue into an extensible **polymorphic `Job` hierarchy mirroring `Session` (`InheritanceType.JOINED`)**, and bumps SLM from **`v0.0.4`** to **`v0.0.5`**.

All three Part 4 modules—and existing Phase 2C Learning Plan generation—share two reusable architectural foundations:
1. **Extensible Polymorphic `Job` Hierarchy (`job` + `InheritanceType.JOINED`) & `JobHandler<T>` SPI** (extending ADR 053): Just like `Session` (`CodingSession`, `WorkingSession`, `LectureSession`, …), a root `job` table and abstract `Job` entity own common lifecycle fields (`id`, `job_type`, `queue_name`, `status`, `title`, `progress_percent`, `message`, `created_at`, `started_at`, `finished_at`), while domain job subclasses (`LearningPlanGenerationJob`, `VaultTaggingJob`, `LabReportOcrJob`, `ReceiptOcrJob`, and future Part 5/50 jobs like `FlashcardGenerationJob` or `BackupJob`) live in joined subclass tables and plug into `JobExecutionService` via Spring `JobHandler<T>` beans. All LLM/OCR jobs share a single GPU-safe `'LLM'` FIFO lane by default (`slm.jobs.llm-concurrency=1`), so a Learning Plan job and a Lab PDF-OCR job never contend for the local LLM simultaneously.
2. **Unified Document Vault (`vault_document`) & Multi-Tier OCR Engine** (extending ADR 007): Lab PDFs (`P5`) and Receipts (`P8`) are stored directly as categorized vault documents (`${SLM_DOCUMENTS_DIR:./data/documents}`) with canonical path traversal validation and SHA-256 checksums, making every uploaded lab report and receipt automatically searchable and downloadable in `/documents`.

---

## 1. Dependencies, Configuration & Version Bump (`v0.0.5`)

### Dependencies ([`build.gradle`](file:///home/simon/code/eclipse/slm/build.gradle))
- Bump `version = '0.0.5'`.
- Add **`org.apache.pdfbox:pdfbox:3.0.4`** (pure Java, Java 27 compatible, zero native libraries):
  - `PDFTextStripper` for fast, lossless text extraction from digital PDFs (German lab reports from *synlab*, *IMD*, *LADR*, *Bioscientia*, *MVZ Labor*, electronic invoices).
  - `PDFRenderer` to rasterize scanned/image-only PDF pages to PNG (`200 DPI`, capped at `slm.ocr.max-pages=10`) when embedded text is sparse (`< 80` non-whitespace chars/page).

### Version & Runtime Configuration
- [`build.gradle`](file:///home/simon/code/eclipse/slm/build.gradle): `version = '0.0.5'`
- [`application.properties`](file:///home/simon/code/eclipse/slm/src/main/resources/application.properties):
  - `spring.ai.mcp.server.version=0.0.5`
  - `slm.jobs.llm-concurrency=${SLM_JOBS_LLM_CONCURRENCY:${SLM_LEARNING_PLAN_CONCURRENCY:1}}` (shared FIFO worker concurrency for the `'LLM'` queue lane; backward-compatible fallback to `SLM_LEARNING_PLAN_CONCURRENCY`)
  - `slm.jobs.default-concurrency=${SLM_JOBS_DEFAULT_CONCURRENCY:2}` (concurrency for non-LLM `'DEFAULT'` queue lane for future IO/CPU jobs)
  - `slm.documents.dir=${SLM_DOCUMENTS_DIR:./data/documents}`
  - `slm.ocr.vision-enabled=${SLM_OCR_VISION_ENABLED:true}` (sends images/rendered scanned pages as Spring AI `Media` data URIs to the OpenAI-compatible local LLM)
  - `slm.ocr.vision-model=${SLM_OCR_VISION_MODEL:}` (optional model override if a separate VLM is served; defaults to `spring.ai.openai.chat.options.model`)
  - `slm.ocr.tesseract-enabled=${SLM_OCR_TESSERACT_ENABLED:true}` & `slm.ocr.tesseract-cmd=${SLM_OCR_TESSERACT_CMD:tesseract}` (Step 3a optional local `tesseract` CLI fallback for `deu+eng`)
  - `slm.ocr.paddleocr-enabled=${SLM_OCR_PADDLEOCR_ENABLED:true}`, `slm.ocr.paddleocr-cmd=${SLM_OCR_PADDLEOCR_CMD:paddleocr}`, & `slm.ocr.paddleocr-lang=${SLM_OCR_PADDLEOCR_LANG:german}` (Step 3b optional local `paddleocr` CLI fallback, auto-detected on `$PATH`)
  - `slm.ocr.max-pages=${SLM_OCR_MAX_PAGES:10}`
- [`Dockerfile`](file:///home/simon/code/eclipse/slm/Dockerfile): `ARG JAR_FILE=build/libs/slm-0.0.5.jar`
- [`docker-compose.yml`](file:///home/simon/code/eclipse/slm/docker-compose.yml): expose `SLM_JOBS_LLM_CONCURRENCY`, `SLM_DOCUMENTS_DIR`, `SLM_OCR_VISION_ENABLED`, `SLM_OCR_VISION_MODEL`, `SLM_OCR_TESSERACT_ENABLED`, `SLM_OCR_PADDLEOCR_ENABLED`, `SLM_OCR_PADDLEOCR_LANG`.

---

## 2. Database Schema & Transactional Migration (`migration_2026-12-25_7.sql`)

Synchronize across [`enums.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/enums.sql), [`tables.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/tables.sql), [`init.sql`](file:///home/simon/code/eclipse/slm/init.sql), [`schema-init.sql`](file:///home/simon/code/eclipse/slm/src/test/resources/schema-init.sql), and create transactional [`migration_2026-12-25_7.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/) (`BEGIN;` ... `COMMIT;`, idempotent `DO $$ ... $$` enum creation + `IF NOT EXISTS`).

### New PostgreSQL Enums (`enums.sql`)
- `document_category`: `'WARRANTY'`, `'INSURANCE'`, `'UNIVERSITY_CERTIFICATE'`, `'VEHICLE_PAPER'`, `'MEDICAL_LAB'`, `'ID_PASSPORT'`, `'CONTRACT_DOC'`, `'RECEIPT_INVOICE'`, `'TAX_RECORD'`, `'OTHER'`
- `lab_result_category`: `'BLOOD_PANEL'`, `'VITAMINS_MINERALS'`, `'HORMONES_THYROID'`, `'METABOLIC_LIPIDS'`, `'LIVER_KIDNEY'`, `'INFLAMMATION'`, `'DRUG_LEVEL'`, `'URINE_OTHER'`
- `lab_result_flag`: `'LOW'`, `'NORMAL'`, `'HIGH'`, `'CRITICAL_LOW'`, `'CRITICAL_HIGH'`, `'SUBTHERAPEUTIC'`, `'THERAPEUTIC'`, `'SUPRATHERAPEUTIC'`, `'UNKNOWN'`
- `drug_level_timing`: `'NOT_APPLICABLE'`, `'TROUGH'`, `'PEAK'`, `'RANDOM'`, `'STEADY_STATE'`
- `medication_category`: `'PRESCRIPTION'`, `'OTC'`, `'SUPPLEMENT'`
- `receipt_draft_status`: `'QUEUED'`, `'RUNNING'`, `'NEEDS_REVIEW'`, `'BOOKED'`, `'DISCARDED'`, `'FAILED'`

### A. Polymorphic `job` Hierarchy (Mirroring `session` `InheritanceType.JOINED`)

```
                         ┌──────────────────────────────┐
                         │  job  (Root, UUIDv7)         │
                         │  job_type (discriminator)    │
                         │  queue_name, status, title   │
                         │  progress_percent, message   │
                         │  created/started/finished_at │
                         └──────────────┬───────────────┘
          ┌──────────────────┬──────────┴──────────┬──────────────────┐
          ▼                  ▼                     ▼                  ▼
┌───────────────────┐ ┌───────────────┐ ┌──────────────────┐ ┌────────────────┐
│ learning_plan_    │ │ vault_        │ │ lab_report_      │ │ receipt_       │
│ generation_job    │ │ tagging_job   │ │ ocr_job          │ │ ocr_job        │
│ (LEARNING_PLAN)   │ │ (VAULT_TAG)   │ │ (LAB_REPORT_OCR) │ │ (RECEIPT_OCR)  │
└───────────────────┘ └───────────────┘ └──────────────────┘ └────────────────┘
```

1. **Root table `job`**:
   - `id UUID PRIMARY KEY DEFAULT uuidv7()`
   - `job_type VARCHAR(40) NOT NULL` (JPA `@DiscriminatorColumn`: `'LEARNING_PLAN'`, `'VAULT_TAGGING'`, `'LAB_REPORT_OCR'`, `'RECEIPT_OCR'`, extensible to any future job type!)
   - `queue_name VARCHAR(30) NOT NULL DEFAULT 'LLM'` (`'LLM'` for GPU/LLM-backed jobs, `'DEFAULT'` for general background work)
   - `status VARCHAR(20) NOT NULL DEFAULT 'QUEUED' CHECK (status IN ('QUEUED', 'RUNNING', 'COMPLETED', 'FAILED', 'CANCELLED'))`
   - `title TEXT` (human-readable label shown in the unified `/jobs` monitor)
   - `progress_percent SMALLINT CHECK (progress_percent IS NULL OR (progress_percent >= 0 AND progress_percent <= 100))`
   - `message TEXT`
   - `created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP`
   - `started_at TIMESTAMPTZ`
   - `finished_at TIMESTAMPTZ`
   - Indexes: `idx_job_status_created ON job (status, created_at)`, `idx_job_queue_status_created ON job (queue_name, status, created_at)`, `idx_job_type_created ON job (job_type, created_at DESC)`
2. **Joined subclass `learning_plan_generation_job`** (`@DiscriminatorValue("LEARNING_PLAN")`):
   - `id UUID PRIMARY KEY REFERENCES job(id) ON DELETE CASCADE`
   - Domain columns only: `course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE`, `lecture_number INTEGER`, `lecture_note_id UUID REFERENCES lecture_note(id) ON DELETE SET NULL`, `existing_plan_id UUID REFERENCES learning_plan(id) ON DELETE SET NULL`, `custom_title TEXT`, `custom_target_date DATE`, `use_ai BOOLEAN NOT NULL DEFAULT TRUE`, `result_plan_id UUID REFERENCES learning_plan(id) ON DELETE SET NULL`, `generation_mode VARCHAR(30)`, `source_notes_count INTEGER`, `generated_topic_count INTEGER`.
   - **Safe Legacy Migration in `migration_2026-12-25_7.sql`**: Inside `BEGIN; ... COMMIT;`, creates `job`, copies existing rows from `learning_plan_generation_job` into `job` (`job_type = 'LEARNING_PLAN'`, `queue_name = 'LLM'`, preserving `id`, `status`, `message`, `created_at`, `started_at`, `finished_at` with `ON CONFLICT (id) DO NOTHING`), attaches `FOREIGN KEY (id) REFERENCES job(id) ON DELETE CASCADE`, and drops the migrated base columns (`status`, `message`, `created_at`, `started_at`, `finished_at`) from `learning_plan_generation_job` cleanly!
3. **Joined subclass `vault_tagging_job`** (`@DiscriminatorValue("VAULT_TAGGING")`):
   - `id UUID PRIMARY KEY REFERENCES job(id) ON DELETE CASCADE`
   - `vault_document_id UUID NOT NULL REFERENCES vault_document(id) ON DELETE CASCADE`, `use_ai BOOLEAN NOT NULL DEFAULT TRUE`, `extraction_mode VARCHAR(30)` (`PDF_TEXT_AI`, `VISION_LLM`, `TESSERACT_AI`, `PADDLEOCR_AI`, `REGEX_FALLBACK`).
4. **Joined subclass `lab_report_ocr_job`** (`@DiscriminatorValue("LAB_REPORT_OCR")`):
   - `id UUID PRIMARY KEY REFERENCES job(id) ON DELETE CASCADE`
   - `vault_document_id UUID NOT NULL REFERENCES vault_document(id) ON DELETE CASCADE`, `lab_report_id UUID NOT NULL REFERENCES lab_report(id) ON DELETE CASCADE`, `use_ai BOOLEAN NOT NULL DEFAULT TRUE`, `extraction_mode VARCHAR(30)`, `extracted_result_count INTEGER`.
5. **Joined subclass `receipt_ocr_job`** (`@DiscriminatorValue("RECEIPT_OCR")`):
   - `id UUID PRIMARY KEY REFERENCES job(id) ON DELETE CASCADE`
   - `vault_document_id UUID NOT NULL REFERENCES vault_document(id) ON DELETE CASCADE`, `receipt_draft_id UUID NOT NULL REFERENCES receipt_ocr_draft(id) ON DELETE CASCADE`, `use_ai BOOLEAN NOT NULL DEFAULT TRUE`, `extraction_mode VARCHAR(30)`, `extracted_line_item_count INTEGER`.

### B. Document Vault (`P3`), Health / Lab & Drug-Level TDM (`P5`) & Receipt OCR (`P8`) Tables (All UUIDv7)

6. **`vault_document`**:
   - `id UUID PRIMARY KEY DEFAULT uuidv7()`
   - `title TEXT NOT NULL`, `category document_category NOT NULL DEFAULT 'OTHER'`
   - `document_date DATE`, `expiry_date DATE`, `reminder_days_before INTEGER NOT NULL DEFAULT 30`
   - `issuer TEXT`, `tags TEXT`, `notes TEXT`
   - `original_filename TEXT NOT NULL`, `stored_filename TEXT NOT NULL UNIQUE`, `content_type TEXT NOT NULL`, `file_size BIGINT NOT NULL`, `sha256_hash VARCHAR(64)`
   - `extracted_text TEXT` (cached OCR/PDFBox text for fast search)
   - Optional entity links (`ON DELETE SET NULL`): `contract_id BIGINT REFERENCES contract(id)`, `car_id BIGINT REFERENCES car(id)`, `doctor_id BIGINT REFERENCES doctor(id)`, `appointment_id BIGINT REFERENCES appointment(id)`, `course_id BIGINT REFERENCES course(id)`, `human_id BIGINT REFERENCES human(id)`
   - `created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP`, `updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP`
   - Indexes: `idx_vault_document_category`, `idx_vault_document_expiry` (partial `WHERE expiry_date IS NOT NULL`), `idx_vault_document_sha256`
7. **`medication`**:
   - `id UUID PRIMARY KEY DEFAULT uuidv7()`
   - `name TEXT NOT NULL`, `active_ingredient TEXT`, `category medication_category NOT NULL DEFAULT 'PRESCRIPTION'`
   - `dosage TEXT NOT NULL` (e.g., `"100 mg"`), `frequency TEXT` (e.g., `"1-0-1"` / `"daily"`)
   - `start_date DATE NOT NULL`, `end_date DATE` (`NULL` = currently active)
   - `prescribing_doctor_id BIGINT REFERENCES doctor(id) ON DELETE SET NULL`
   - `tdm_target_min NUMERIC(14,4)`, `tdm_target_max NUMERIC(14,4)`, `tdm_unit TEXT` (therapeutic target window for drug-level monitoring)
   - `notes TEXT`, `created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP`
8. **`medication_dose_change`**:
   - `id UUID PRIMARY KEY DEFAULT uuidv7()`
   - `medication_id UUID NOT NULL REFERENCES medication(id) ON DELETE CASCADE`
   - `effective_date DATE NOT NULL`, `previous_dosage TEXT`, `new_dosage TEXT NOT NULL`, `reason TEXT`
   - `created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP`
9. **`lab_report`**:
   - `id UUID PRIMARY KEY DEFAULT uuidv7()`
   - `title TEXT NOT NULL`, `report_date DATE NOT NULL`, `sample_datetime TIMESTAMPTZ`
   - `lab_name TEXT` (e.g., `"synlab"`, `"MVZ Labor"`)
   - `doctor_id BIGINT REFERENCES doctor(id) ON DELETE SET NULL`
   - `appointment_id BIGINT REFERENCES appointment(id) ON DELETE SET NULL`
   - `vault_document_id UUID REFERENCES vault_document(id) ON DELETE SET NULL`
   - `extraction_status TEXT NOT NULL DEFAULT 'MANUAL'` (`MANUAL`, `QUEUED`, `RUNNING`, `NEEDS_REVIEW`, `CONFIRMED`, `FAILED`)
   - `notes TEXT`, `created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP`
10. **`lab_result`**:
    - `id UUID PRIMARY KEY DEFAULT uuidv7()`
    - `lab_report_id UUID NOT NULL REFERENCES lab_report(id) ON DELETE CASCADE`
    - `sample_date DATE NOT NULL`
    - `category lab_result_category NOT NULL DEFAULT 'BLOOD_PANEL'`
    - `analyte_name TEXT NOT NULL`, `analyte_key TEXT NOT NULL` (normalized lowercase slug for longitudinal trend grouping across German/English reports, e.g., `vitamin_d_25oh`, `ferritin`, `hba1c`, `tsh`, `lithium`, `lamotrigine`)
    - `numeric_value NUMERIC(14,4)`, `value_text TEXT` (supports `< 0.5`, `negativ`, etc.)
    - `unit TEXT`
    - `reference_min NUMERIC(14,4)`, `reference_max NUMERIC(14,4)`, `reference_text TEXT`
    - `flag lab_result_flag NOT NULL DEFAULT 'UNKNOWN'`
    - **Drug-Level / TDM columns**:
      - `medication_id UUID REFERENCES medication(id) ON DELETE SET NULL`
      - `dose_timing drug_level_timing NOT NULL DEFAULT 'NOT_APPLICABLE'` (*Talspiegel* = `TROUGH`, *Spitzenspiegel* = `PEAK`, `RANDOM`, `STEADY_STATE`)
      - `hours_since_last_dose NUMERIC(6,2)`
    - `confirmed BOOLEAN NOT NULL DEFAULT TRUE`, `notes TEXT`
    - Indexes: `idx_lab_result_report`, `idx_lab_result_analyte_date (analyte_key, sample_date DESC)`, `idx_lab_result_category`
11. **`health_biometric`**:
    - `id UUID PRIMARY KEY DEFAULT uuidv7()`
    - `measured_at TIMESTAMPTZ NOT NULL`
    - `weight_kg NUMERIC(6,2)`, `body_fat_pct NUMERIC(5,2)`, `systolic_bp SMALLINT`, `diastolic_bp SMALLINT`, `resting_hr SMALLINT`, `blood_glucose_mg_dl NUMERIC(6,1)`, `body_temp_c NUMERIC(4,1)`
    - `notes TEXT`
    - Index: `idx_health_biometric_measured_at ON health_biometric (measured_at DESC)`
12. **`vaccination`**:
    - `id UUID PRIMARY KEY DEFAULT uuidv7()`
    - `vaccine_name TEXT NOT NULL`, `disease_target TEXT`, `dose_number SMALLINT`
    - `administered_date DATE NOT NULL`, `next_booster_date DATE`
    - `batch_number TEXT`
    - `doctor_id BIGINT REFERENCES doctor(id) ON DELETE SET NULL`
    - `vault_document_id UUID REFERENCES vault_document(id) ON DELETE SET NULL`
    - `notes TEXT`
    - Index: `idx_vaccination_booster ON vaccination (next_booster_date) WHERE next_booster_date IS NOT NULL`
13. **`receipt_ocr_draft`**:
    - `id UUID PRIMARY KEY DEFAULT uuidv7()`
    - `vault_document_id UUID NOT NULL REFERENCES vault_document(id) ON DELETE CASCADE`
    - `status receipt_draft_status NOT NULL DEFAULT 'QUEUED'`
    - `merchant_name TEXT`, `receipt_date DATE`, `currency VARCHAR(10) NOT NULL DEFAULT 'EUR'`
    - `total_amount NUMERIC(14,2)`, `vat_amount NUMERIC(14,2)`, `vat_rate_pct NUMERIC(5,2)`
    - `line_items_json TEXT` (JSON array of `{description, quantity, unitPrice, lineTotal}`)
    - `suggested_expense_account TEXT`, `suggested_payment_account TEXT`, `matched_rule_name TEXT`
    - `target_domain TEXT NOT NULL DEFAULT 'ACCOUNTING'` (`ACCOUNTING`, `REFUELING`, `CAR_EXPENSE`)
    - `tax_relevant BOOLEAN NOT NULL DEFAULT FALSE`
    - `booked_transaction_id UUID REFERENCES accounting_transaction(id) ON DELETE SET NULL`
    - `error_message TEXT`, `created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP`

> All entities remain mutable JPA JavaBeans with non-private no-arg constructors (ADR 002 — no Java `record`s for `@Entity`).

---

## 3. Core Architecture & Services

### A. Polymorphic `Job` Engine & `JobHandler<T>` SPI (`de.oberamsystems.slm.service.job`)
1. **`Job.java`** (abstract `@Entity @Table(name = "job") @Inheritance(strategy = InheritanceType.JOINED) @DiscriminatorColumn(name = "job_type")`) + **`JobStatus.java`** (`QUEUED`, `RUNNING`, `COMPLETED`, `FAILED`, `CANCELLED` — replacing `LearningPlanJobStatus` or keeping `LearningPlanJobStatus` as an alias/unified enum) + **`JobRepository.java`** (polymorphic queries across all job types, filtered by `status`, `queueName`, or `TYPE(j)`).
2. **`JobHandler<T extends Job>` SPI**:
   ```java
   public interface JobHandler<T extends Job> {
       Class<T> getJobClass();
       String getJobType();
       JobResult execute(UUID jobId) throws Exception; // runs OUTSIDE any DB transaction!
       default void onFailed(UUID jobId, String errorMessage) {}
   }
   ```
   - Adding a new background job in Part 5 (`FlashcardGenerationJob`) or Part 50 (`BackupExportJob`) requires only: (1) a `@Entity extends Job` subclass, and (2) a `@Component implements JobHandler<...>` bean — zero changes to queue management, startup recovery, cancellation, or `/jobs` monitoring!
3. **`JobExecutionService`**:
   - Automatically registers all `JobHandler<?>` Spring beans by class.
   - Manages named FIFO `ThreadPoolExecutor` pools per `queueName` (`LLM` → `slm.jobs.llm-concurrency` default `1`; `DEFAULT` → `slm.jobs.default-concurrency` default `2`).
   - Provides `enqueue(Job)`, `cancel(UUID)`, `getQueueSnapshot(@Nullable String jobType, @Nullable String queueName)`, `getJobView(UUID)`, `afterCommit` dispatch, and `@EventListener(ApplicationReadyEvent.class)` startup recovery (marks interrupted `RUNNING` jobs `FAILED` + calls `handler.onFailed(...)`, re-enqueues `QUEUED` jobs in FIFO `created_at ASC` order).
   - Computes global per-queue position (`#1 in LLM queue`, `#2 in LLM queue`) so users see accurate wait ordering even across mixed Learning Plan + Lab OCR + Receipt OCR jobs.
4. **Domain Job Handlers**:
   - **`LearningPlanJobHandler`**: delegates to `LearningPlanGeneratorService.generateFromLectureNotes(...)`; [`LearningPlanJobService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/LearningPlanJobService.java) becomes a thin domain facade over `JobExecutionService`, preserving 100% API and test compatibility.
   - **`VaultTaggingJobHandler`**: invokes `DocumentOcrService.extractVaultMetadata(...)` and updates `VaultDocument` metadata & cached `extractedText`.
   - **`LabReportOcrJobHandler`**: invokes `DocumentOcrService.extractLabReport(...)`, inserts draft `LabResult` rows (`confirmed = false`), sets `lab_report.extraction_status = 'NEEDS_REVIEW'` (or `'FAILED'` via `onFailed`).
   - **`ReceiptOcrJobHandler`**: invokes `DocumentOcrService.extractReceipt(...)`, runs `AccountingBankImportRuleService.matchFirst(...)`, populates `ReceiptOcrDraft` (`NEEDS_REVIEW`, or `'FAILED'` via `onFailed`).

### B. Shared Document Storage & Multi-Tier OCR Engine (`de.oberamsystems.slm.service`)
5. **`VaultDocumentStorageService`**:
   - Enforces ADR 007 canonical path check (`targetPath.normalize().toAbsolutePath().startsWith(baseDir)`), UUID-based stored filenames, allowed extensions (`.pdf`, `.jpg`, `.jpeg`, `.png`, `.webp`, `.heic`), and computes `SHA-256` hash on write.
   - Provides `upload(...)`, `loadBytes(VaultDocument)`, `delete(UUID)`, `findExpiringWithinDays(int)`, and entity-filtered listing (sorted by `document_date DESC, created_at DESC` per Rule 8).
6. **`DocumentOcrService`**:
   - **Step 1 (PDF Text)**: Uses Apache PDFBox `Loader.loadPDF(bytes)` + `PDFTextStripper` for `.pdf` files.
   - **Step 2 (Image / Scanned PDF)**: If file is an image or PDF text is sparse (`< 80` chars/page), renders pages via `PDFRenderer` (`200 DPI`, up to `max-pages`) into PNG byte arrays.
   - **Step 3a (Optional Local `tesseract` CLI)**: If `slm.ocr.tesseract-enabled=true` and `tesseract` exists on `$PATH`, runs `tesseract <tmpImg> stdout -l deu+eng` (with safe temp file cleanup and process timeout) to supply OCR text alongside or instead of raw images.
   - **Step 3b (Optional Local `paddleocr` CLI)**: If Step 3a is disabled, unavailable on `$PATH`, or yielded sparse text (`< 40` non-whitespace chars), and `slm.ocr.paddleocr-enabled=true` and `paddleocr` exists on `$PATH`, runs `paddleocr` against the temp PNG (supporting both PaddleOCR v3 `paddleocr ocr -i <tmpImg> --lang <lang>` and v2 `--image_dir <tmpImg> --lang <lang> --use_angle_cls true` CLI flags/output parsing, with safe temp file cleanup and process timeout), recording `PADDLEOCR_AI` in `extraction_mode`. (Users who prefer PaddleOCR first for rotated receipts or multi-column lab tables can set `SLM_OCR_TESSERACT_ENABLED=false`.)
   - **Step 4 (Structured LLM / Vision-LLM Extraction)**: Calls Spring AI `ChatModel` (outside any DB transaction!) with strict JSON schema prompts for:
     - `extractVaultMetadata(bytes, contentType, filename)` → `{title, category, issuer, documentDate, expiryDate, tags}`
     - `extractLabReport(bytes, contentType, filename, activeMedications)` → `{labName, reportDate, sampleDateTime, results: [{analyteName, analyteKey, category, numericValue, valueText, unit, referenceMin, referenceMax, referenceText, flag, doseTiming, hoursSinceLastDose, matchedMedicationName}]}`
     - `extractReceipt(bytes, contentType, filename)` → `{merchantName, receiptDate, currency, totalAmount, vatAmount, vatRatePct, lineItems: [...], suggestedTargetDomain}`
   - **Step 5 (Deterministic Fallback)**: When the LLM is disabled, unreachable, or returns unparseable JSON, runs clean German/English regex parsers (German decimal commas, `DD.MM.YYYY`, lab lines like `Ferritin 45,2 ng/mL (30 - 400)`, receipt totals `Summe`/`Gesamt`/`EUR`/`MwSt`) so the workflow degrades gracefully and is 100% deterministic in unit/integration tests without a live LLM!

### C. Health, Lab & TDM + Workout Import Services (`P5`)
7. **`HealthService`**:
   - **Lab Reports & Results**:
     - `uploadLabReportPdf(file, title, reportDate, doctorId, appointmentId, useAi)` → stores in `VaultDocument` (`MEDICAL_LAB`), creates `LabReport`, enqueues `LabReportOcrJob` via `JobExecutionService`.
     - `confirmLabReport(reportId)` & CRUD on individual `LabResult` rows (manual entry, inline edit after OCR, delete).
     - Automatic flag calculation (`computeFlag(value, refMin, refMax, category)`) distinguishing standard `LOW`/`NORMAL`/`HIGH` vs. TDM `SUBTHERAPEUTIC`/`THERAPEUTIC`/`SUPRATHERAPEUTIC` when `category == DRUG_LEVEL`.
     - Canonical analyte normalization (`normalizeAnalyteKey(...)` mapping aliases like `"25-OH-Vitamin D3"` / `"Vitamin D"` → `vitamin_d_25oh`, `"HbA1c (IFCC)"` → `hba1c`, etc.) for clean longitudinal trend charts.
     - `getAnalyteTrend(analyteKey)` → chronological points + reference/therapeutic band + overlaid `MedicationDoseChange` events for linked medications!
   - **Medications & Dosage History**:
     - CRUD for `Medication`; updating `dosage` automatically appends a `MedicationDoseChange` row (`effectiveDate`, `previousDosage`, `newDosage`, `reason`).
   - **Biometrics & Vaccinations**:
     - CRUD for `HealthBiometric` (sorted `measuredAt DESC`) and `Vaccination` (sorted `administeredDate DESC`), plus `getDueOrUpcomingVaccinations(int daysAhead)` for Daily Briefing alerts.
8. **`WorkoutImportService`**:
   - Pure-Java parsers for:
     - **GPX 1.1 (`.gpx`)** via `javax.xml.stream.XMLStreamReader`: computes elapsed duration, Haversine distance (km), elevation gain (m), and optional heart rate extensions (`gpxtpx:hr`).
     - **Apple Health (`export.xml`)** via streaming StAX `XMLStreamReader` over `<Workout>` elements (`workoutActivityType`, `startDate`, `endDate`, `totalDistance`, `totalEnergyBurned`).
     - **Garmin Connect Activities CSV (`.csv`)**: parses Activity Type, Date, Time/Duration, Distance, Avg HR, Calories.
   - Maps workout activity names to existing `SportType` (or creates on demand), skips duplicates (`starttime` ± 2 minutes & same `SportType`), and creates `SportSession` records preserving ADR 011 (Sport pillar) and ADR 018 (UUIDv7).

### D. Receipt OCR → Accounting Pipeline (`P8`)
9. **`ReceiptOcrService`**:
   - `uploadReceipt(file, targetDomain, useAi)` → stores in `VaultDocument` (`RECEIPT_INVOICE`), creates `ReceiptOcrDraft` (`QUEUED`), enqueues `ReceiptOcrJob` via `JobExecutionService`.
   - Upon OCR completion, runs **`AccountingBankImportRuleService.matchFirst(...)`** against extracted merchant + line-item descriptions to auto-populate `suggestedExpenseAccount` and `matchedRuleName`, and checks `account.isTaxRelated()` to pre-set `taxRelevant`.
   - `bookDraftToAccounting(draftId, bookDate, merchant, expenseAccountId, paymentAccountId, amount, memo, taxRelevant)`:
     - Creates a balanced 2-split `AccountingTransaction` in the fiscal year's `AccountingBook` via `AccountingService`.
     - Copies/attaches the original receipt bytes as an `AccountingAttachment` on the transaction via `AccountingAttachmentStorageService` (so the receipt is immediately viewable in `/accounting` AND `/tax-items` when `taxRelevant=true`!).
     - Marks draft `BOOKED` and links `booked_transaction_id`.
   - Also supports 1-click **Pre-fill Refueling** (`/refuelings`) or **Pre-fill Car Expense** (`/car-expenses`) when the receipt is fuel/auto-related.

---

## 4. Web UI, Controllers & Cross-Module Integrations

### New Controllers & Templates
1. **`JobController`** (`/jobs`, `/jobs/**`) + [`jobs.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/jobs.html):
   - Unified background job monitor showing all polymorphic `Job` subclasses across SLM (filterable by `jobType` and `queueName`), live polling via `GET /jobs/api`, global queue positions, progress/elapsed time, links to result entities (Learning Plan, Lab Report, Vault Document, Receipt Draft), and 1-click `POST /jobs/{id}/cancel` for queued jobs.
2. **`DocumentVaultController`** (`/documents`, `/documents/**`) + [`documents.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/documents.html):
   - Filter bar (category tabs/pills, search text, expiry filter `All / Expiring Soon / Expired`), upload modal (with optional entity link + "Auto-tag via OCR/AI" checkbox), live async job status banner, inline preview/download (`GET /documents/{id}/download`), edit metadata modal, delete button.
3. **`HealthController`** (`/health`, `/health/**`) + [`health.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/health.html):
   - Tabbed hub (`Overview & Trends`, `Lab Results & Drug Levels`, `Medications & TDM`, `Biometrics`, `Vaccinations`, `Workout Import`):
     - **Lab Results & Drug Levels**: Upload Lab PDF modal (links optional `Doctor`/`Appointment`, dispatches async `LabReportOcrJob` with live polling), expandable report cards with inline **Review & Confirm** table (highlighting `DRUG_LEVEL` badges, *Talspiegel/Spitzenspiegel* timing, hours since last dose, and out-of-range/sub-/supratherapeutic color badges), manual result entry, and **Interactive Analyte / Drug-Level Trend Chart** (Billboard.js) with shaded target window & medication dosage change annotations.
     - **Medications & TDM**: Active vs. Past medications, quick **Update Dosage** modal (records `MedicationDoseChange`), therapeutic target window settings.
     - **Biometrics**: Quick log form + Weight/Body-Fat & Blood Pressure/HR Billboard.js trend charts.
     - **Vaccinations (*Impfpass*)**: Log table with green/amber/red booster countdown badges.
     - **Workout Import**: Upload `.gpx` / Garmin `.csv` / Apple Health `.xml` with import summary & duplicate skip count.
   - JSON APIs: `GET /health/api/trends/{analyteKey}`, `GET /health/api/biometrics`.
4. **`ReceiptOcrController`** (`/accounting/receipts`, `/accounting/receipts/**`) + [`accounting-receipts.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/accounting-receipts.html):
   - File upload for receipt photos & PDFs (single or batch upload into the shared `'LLM'` FIFO queue), live polling via `GET /jobs/api?jobType=RECEIPT_OCR`, side-by-side **Receipt Preview + Editable Booking Form** showing matched Bank CSV rule, line items, VAT breakdown, `tax_relevant` checkbox, and 1-click **Book in Accounting** (or route to Refueling / Car Expense).

### Cross-Module Touchpoints
- [`SecurityConfig.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/SecurityConfig.java): permit `/jobs`, `/jobs/**`, `/documents`, `/documents/**`, `/health`, `/health/**` (`/accounting/**` already permitted).
- [`DailyBriefingService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/DailyBriefingService.java), [`index.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/index.html), & [`mail/briefing.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/mail/briefing.html):
  - Surface **Expiring Vault Documents** (within each doc's `reminderDaysBefore`) and **Due/Overdue Vaccination Boosters** (within 30 days) in "Today at a Glance" and the 06:00 AM briefing email.
- [`index.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/index.html), [`finance-management.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/finance-management.html), [`accounting.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/accounting.html), & [`fragments/layout.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/fragments/layout.html):
  - Add **Document Vault (`/documents`)** and **Health & Labs (`/health`)** cards on `index.html`, **Background Jobs (`/jobs`)** link in footer/Ctrl+K, and **Receipt OCR (`/accounting/receipts`)** action button on `accounting.html` and `finance-management.html`.
- [`GlobalSearchService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/GlobalSearchService.java) & [`slm-global.js`](file:///home/simon/code/eclipse/slm/src/main/resources/static/js/slm-global.js):
  - Index `VaultDocument` and `LabReport` / `LabResult` in `Ctrl+K` Universal Search and add `/documents`, `/health`, `/accounting/receipts`, `/jobs` quick routes.

---

## 5. MCP Tools & AI Chat Synchronization (Rule 9)

1. **New [`McpDocumentTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpDocumentTools.java)**:
   - `listVaultDocuments(@Nullable String category, @Nullable Boolean expiringOnly)`
   - `searchVaultDocuments(String query)`
   - `getExpiringDocuments(@Nullable Integer daysAhead)`
   - `listBackgroundJobs(@Nullable String jobType, @Nullable String queueName)`
   - `getBackgroundJobStatus(String jobId)`
   - `cancelBackgroundJob(String jobId)`
   - `listReceiptOcrDrafts(@Nullable String status)`
2. **New [`McpHealthTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpHealthTools.java)**:
   - `listLabReports()`, `getLabReportDetails(String reportId)`
   - `getBiomarkerTrend(String analyteQuery)`
   - `getDrugLevelHistory(@Nullable String medicationName)` (TDM history with timing, therapeutic status & dosage changes)
   - `logBiometric(...)`, `listBiometrics(@Nullable Integer limit)`
   - `listMedications(@Nullable Boolean activeOnly)`, `addMedication(...)`, `updateMedicationDosage(...)`
   - `listVaccinations()`, `logVaccination(...)`, `getDueVaccinations(@Nullable Integer daysAhead)`
3. **Registration & Prompt Sync**:
   - Register both `McpDocumentTools` and `McpHealthTools` in [`McpServerConfig.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpServerConfig.java) (`slmMcpToolCallbackProvider` and `chatToolDomainCallbacks`: `documentTools` in `ALL` & `FINANCE_TAX`; `healthTools` in `ALL`, `SESSIONS_WELLNESS` & `PEOPLE_MOBILITY`).
   - Update [`SlmChatService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/SlmChatService.java) system prompt with guidance for Background Jobs, Document Vault, Health/Lab/Drug-Level queries, and Receipt OCR drafts.

---

## 6. Verification Plan & Living Documentation

### Automated Tests
1. **Unit Tests**:
   - `JobExecutionServiceTest`: polymorphic job enqueue/dispatch via `JobHandler<T>` SPI, shared `'LLM'` single-worker concurrency enforcement (`maxActive <= 1`) across heterogeneous job types, FIFO ordering, and cancellation.
   - `DocumentOcrServiceTest`: digital PDF extraction via PDFBox (synthesized in-memory PDF with `PDDocument`), German lab table & drug-level (*Talspiegel*) regex/JSON parsing, receipt German VAT/total/line-item parsing, PaddleOCR output parser, and `normalizeAnalyteKey` + TDM flag computation.
   - `WorkoutImportServiceTest`: GPX 1.1 Haversine distance/duration/HR parsing, Apple Health XML `<Workout>` parsing, Garmin CSV parsing, and duplicate skipping.
2. **Integration Tests (`*IT.java` extending `AbstractIntegrationTest`)**:
   - Existing `LearningPlanJobIT` & `LearningPlanJobServiceTest`: continue passing 100% on the new polymorphic `Job` hierarchy!
   - `Part4DocumentHealthReceiptIT`:
     - **Polymorphic Job Engine & `/jobs`**: Verify `LearningPlanGenerationJob`, `VaultTaggingJob`, `LabReportOcrJob`, and `ReceiptOcrJob` all persist under root `job`, query cleanly via `GET /jobs/api`, and serialize/cancel via `McpDocumentTools`.
     - **P3**: Upload PDF to `/documents`, verify ADR 007 path traversal defense & SHA-256 storage, expiry alert in `DailyBriefingService`, `Ctrl+K` `/search/api` match, and `McpDocumentTools`.
     - **P5**: Upload synthesized Lab/Drug-Level PDF (`Ferritin` + `Lithium Talspiegel`) → async `LabReportOcrJob` completes (`NEEDS_REVIEW`) → confirm report → verify trend API with overlaid `MedicationDoseChange` → log biometric & vaccination (booster alert in briefing) → import GPX into `SportSession` → verify `McpHealthTools`.
     - **P8**: Upload synthesized receipt PDF → async `ReceiptOcrJob` extracts merchant/total + auto-matches `AccountingBankImportRule` → confirm booking into `AccountingTransaction` with attached `AccountingAttachment` & `tax_relevant` flag → verify zero-balance ledger & `McpDocumentTools`.
3. **Full Build Gate**:
   - `./gradlew compileJava compileTestJava --rerun-tasks test -x jacocoTestReport` → 100% pass, **0 new compiler / NullAway warnings**.

### Documentation Updates
- [`CHANGELOG.md`](file:///home/simon/code/eclipse/slm/CHANGELOG.md): Add `## [0.0.5] - 2026-12-25` covering the Polymorphic Job Framework, `P3`, `P5`, and `P8`.
- [`DECISIONS.md`](file:///home/simon/code/eclipse/slm/DECISIONS.md): Add **ADR 055** (Polymorphic `Job` Hierarchy & `JobHandler` SPI — superseding/extending ADR 053) and **ADR 056** (Unified Document Vault, PDFBox/Tesseract/PaddleOCR/Vision-LLM Pipeline, Health Lab/TDM & Receipt-to-Accounting).
- [`doc/future/slm_roadmap_and_improvements.md`](file:///home/simon/code/eclipse/slm/doc/future/slm_roadmap_and_improvements.md): Mark Part 4 (`P3`, `P5`, `P8`) as `✅ Done (v0.0.5)`.

---

## 7. Open Questions for Refinement (Optional)

Before implementation, please let me know if you want to adjust any of these defaults:
1. **Execution Cadence**: Should I implement all of **Part 4 (`Job` Framework + `P3` + `P5` + `P8` + `v0.0.5`)** in one cohesive pass, or split it into incremental milestones (**4A**: Polymorphic `Job` Framework + Vault + OCR Engine → **4B**: Health/Lab/TDM + Workouts → **4C**: Receipt OCR + `v0.0.5`)?
2. **Workout Import Formats**: Pure-Java **GPX 1.1**, **Garmin Connect CSV**, and **Apple Health `export.xml`** require zero external dependencies. Do you also need binary Garmin **`.fit`** decoding now, or are GPX/CSV/Apple Health XML sufficient?
3. **Local Vision Model**: Should scanned PDFs/receipt photos default to `SLM_LLM_MODEL` (`Qwen4-35B-A3B`) via OpenAI multimodal `image_url`, or do you run a separate vision model (supported via optional `SLM_OCR_VISION_MODEL`), with `tesseract` (Step 3a) and `paddleocr` (Step 3b) CLI fallbacks?
