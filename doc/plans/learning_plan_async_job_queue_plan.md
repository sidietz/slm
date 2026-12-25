# Implementation Plan — Asynchronous Learning Plan Generation Job Queue

## Goal
Replace synchronous blocking execution of `POST /learning-plans/generate` (which previously forced the user to wait ~2+ minutes on the modal/page during local LLM synthesis) with a **persistent, asynchronous job queue**:
- Clicking **Generate** immediately dispatches a background job and redirects back within milliseconds.
- **Default concurrency = `1`** (`slm.learning-plan.generation-concurrency=1`): only **one** learning plan is actively processed by the LLM at a time, while additional requests wait in a **FIFO queue** (`QUEUED` → `RUNNING` → `COMPLETED` / `FAILED` / `CANCELLED`).
- Live status updates appear in both `/learning-plans` and `/courses/{id}` without requiring manual refreshes, with direct **"Open Plan →"** links upon completion and **Cancel** buttons for queued jobs.

---

## 1. Configuration Property

- **[`application.properties`](file:///home/simon/code/eclipse/slm/src/main/resources/application.properties)** & **[`docker-compose.yml`](file:///home/simon/code/eclipse/slm/docker-compose.yml)**:
  ```properties
  # Learning Plan Async Generation Worker (Default: 1 active LLM job, FIFO queue)
  slm.learning-plan.generation-concurrency=${SLM_LEARNING_PLAN_CONCURRENCY:1}
  ```
  - Enforced minimum of `1` worker thread; increasing it later allows parallel LLM workers if desired.

---

## 2. Database Schema & Migration (`migration_2026-12-25_5.sql`)

Synchronize [`tables.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/tables.sql), [`init.sql`](file:///home/simon/code/eclipse/slm/init.sql), and [`src/test/resources/schema-init.sql`](file:///home/simon/code/eclipse/slm/src/test/resources/schema-init.sql), and add transactional [`src/main/resources/migration_2026-12-25_5.sql`](file:///home/simon/code/eclipse/slm/src/main/resources/) (`BEGIN;` ... `COMMIT;`):

```sql
CREATE TABLE IF NOT EXISTS learning_plan_generation_job (
    id UUID PRIMARY KEY DEFAULT uuidv7(),
    course_id BIGINT NOT NULL REFERENCES course(id) ON DELETE CASCADE,
    lecture_number INTEGER,
    lecture_note_id UUID REFERENCES lecture_note(id) ON DELETE SET NULL,
    existing_plan_id UUID REFERENCES learning_plan(id) ON DELETE SET NULL,
    custom_title TEXT,
    custom_target_date DATE,
    use_ai BOOLEAN NOT NULL DEFAULT TRUE,
    status VARCHAR(20) NOT NULL DEFAULT 'QUEUED'
        CHECK (status IN ('QUEUED', 'RUNNING', 'COMPLETED', 'FAILED', 'CANCELLED')),
    result_plan_id UUID REFERENCES learning_plan(id) ON DELETE SET NULL,
    generation_mode VARCHAR(30),
    source_notes_count INTEGER,
    generated_topic_count INTEGER,
    message TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    started_at TIMESTAMPTZ,
    finished_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_lp_gen_job_status_created ON learning_plan_generation_job(status, created_at);
CREATE INDEX IF NOT EXISTS idx_lp_gen_job_course ON learning_plan_generation_job(course_id, created_at DESC);
```

### Entities & Repository (`de.oberamsystems.slm.model`)
- **`LearningPlanJobStatus.java`**: Enum `QUEUED`, `RUNNING`, `COMPLETED`, `FAILED`, `CANCELLED` with Bootstrap badge CSS classes, icons, and `isTerminal()`.
- **`LearningPlanGenerationJob.java`**: Mutable JPA `@Entity` (UUIDv7), references `Course`, optional `LectureNote`, optional `existingPlan`, optional `resultPlan`, timestamps, counters, and `message`.
- **`LearningPlanGenerationJobRepository.java`**:
  - `findByStatusInOrderByCreatedAtAsc(Collection<LearningPlanJobStatus> statuses)` (active queue & FIFO order).
  - `findTop15ByOrderByCreatedAtDesc()` (recent history for `/learning-plans`).
  - `findTop10ByCourseIdOrderByCreatedAtDesc(Long courseId)` (course-specific jobs for `/courses/{id}`).
  - Duplicate-active check query for active (`QUEUED`/`RUNNING`) jobs on the same course/lecture target.

---

## 3. Queue Worker, Concurrency Enforcement & DB Connection Hygiene

### `LearningPlanJobService.java` (`de.oberamsystems.slm.service`)
- Manages a dedicated `ThreadPoolExecutor` / `ExecutorService` backed by an unbounded FIFO `LinkedBlockingQueue` with `corePoolSize = maxPoolSize = Math.max(1, generationConcurrency)` (default **`1`**) and thread name prefix `lp-gen-worker-`.
- **`enqueueJob(...)`**:
  1. Validates `Course` exists and has at least one matching recorded `LectureNote` (fails fast with immediate flash message if no notes exist).
  2. Checks for an already active (`QUEUED` or `RUNNING`) job with the exact same `(courseId, lectureNumber, lectureNoteId, existingPlanId)` to prevent accidental double-click duplicates; if found, returns that active job with `alreadyActive = true`.
  3. Persists a new `LearningPlanGenerationJob` with `status = QUEUED`.
  4. Dispatches `jobId` to the worker **strictly after transaction commit** (`TransactionSynchronization.afterCommit`, or immediately when outside a transaction) so the worker thread always reads committed data.
  5. Computes and returns its 1-based `queuePosition`.
- **Worker Execution (`processJob(UUID jobId)`)**:
  1. **Claim (short tx)**: Loads job; if `status != QUEUED` (e.g., cancelled while waiting), skips cleanly. Marks `status = RUNNING`, `startedAt = now`, saves & commits.
  2. **Execute**: Calls `LearningPlanGeneratorService.generateFromLectureNotes(...)` (refactored so the long-running HTTP `ChatModel.call(...)` executes **outside** an open PostgreSQL transaction, avoiding holding a HikariCP connection idle during multi-minute LLM synthesis, while DB reads and final plan/topic persistence run in short transactions).
  3. **Finalize (short tx)**:
     - On success → `status = COMPLETED`, `resultPlan`, `generationMode`, `sourceNotesCount`, `generatedTopicCount`, `message` (including `fallbackReason` if fallback occurred), `finishedAt = now`.
     - On error → `status = FAILED`, `message = describeException(ex)`, `finishedAt = now`.
- **`cancelJob(UUID jobId)`**: Cancels a `QUEUED` job (`status = CANCELLED`, `finishedAt = now`). Rejects cancellation of already-terminal jobs.
- **Startup Recovery (`@EventListener(ApplicationReadyEvent.class)`)**:
  - Marks any orphaned `RUNNING` jobs left over from a previous JVM restart as `FAILED` (`"Interrupted by application restart"`).
  - Re-submits any persisted `QUEUED` jobs in `createdAt ASC` FIFO order.
- **Graceful Shutdown (`@PreDestroy`)**: Cleanly shuts down the executor pool.

---

## 4. Controller, Live Polling API & UI

### [`LearningPlanController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/LearningPlanController.java)
- **`POST /learning-plans/generate`**:
  - Calls `learningPlanJobService.enqueueJob(...)` and **returns immediately** with a redirect (to `/learning-plans` or back to `/courses/{courseId}` via optional `returnTo` param) and flash banner (e.g., *"Queued learning plan generation for 'Software Craftmanship and Clean Code' (#1 in queue)."*).
- **`POST /learning-plans/jobs/{jobId}/cancel`**:
  - Cancels a queued job and redirects back cleanly.
- **`GET /learning-plans/api/jobs`** (`@ResponseBody`):
  - Optional `courseId` query parameter.
  - Returns JSON with `{ activeCount, queuedCount, runningCount, maxConcurrency, jobs: [...] }` where each job includes `id`, `courseId`, `courseTitle`, `lectureNumber`, `status`, `queuePosition`, `elapsedSeconds`, `resultPlanId`, `resultPlanTitle`, `generatedTopicCount`, `generationMode`, `message`.
- **`GET /learning-plans`** & **[`AcademicController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/AcademicController.java) (`GET /courses/{id}`)**:
  - Pass active/recent jobs to the template on initial render.

### Templates ([`learning-plans.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/learning-plans.html), [`course-detail.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/course-detail.html), [`learning-plan-detail.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/learning-plan-detail.html))
- **Generation Queue Panel**:
  - Displays `RUNNING` jobs (animated spinner + live elapsed timer), `QUEUED` jobs (`Queue #1`, `#2`, ... + **Cancel** button), and recent `COMPLETED` (with 1-click **"Open Plan →"** button + mode badge) / `FAILED` (with error detail) jobs.
  - Lightweight JS poller refreshes `/learning-plans/api/jobs` every **3 seconds** whenever any job is `QUEUED` or `RUNNING` (and stops polling automatically once all jobs reach terminal states).
- Remove the blocking `Generating...` indefinite button lock on `course-detail.html` / `learning-plans.html` (now clicking **Generate** submits and returns in < 50 ms!).
- Update `Append from Notes` on [`learning-plan-detail.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/learning-plan-detail.html) to also dispatch asynchronously through the same queue.

---

## 5. MCP Tools & Documentation

- **[`McpAcademicTools.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/mcp/McpAcademicTools.java)**:
  - Add 4 non-blocking job tools:
    1. `enqueueLearningPlanGeneration` (dispatches a job and returns immediately with `jobId`, `status`, `queuePosition`).
    2. `listLearningPlanJobs` (optional `courseId` filter; shows active queue + recent jobs and `maxConcurrency`).
    3. `getLearningPlanJob` (poll status, elapsed time, and `resultPlanId` by `jobId`).
    4. `cancelLearningPlanJob` (cancel a `QUEUED` job by `jobId`).
  - Keep `generateLearningPlanFromLectureNotes` available for synchronous callers (e.g., `useAi=false`), and update [`SlmChatService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/SlmChatService.java) prompt to prefer `enqueueLearningPlanGeneration` for AI generation.
- **[`DECISIONS.md`](file:///home/simon/code/eclipse/slm/DECISIONS.md)** (ADR 053) & **[`CHANGELOG.md`](file:///home/simon/code/eclipse/slm/CHANGELOG.md)**: Document the async single-worker FIFO queue architecture and `migration_2026-12-25_5.sql`.

---

## 6. Verification Plan
- **Unit Test (`LearningPlanJobServiceTest.java`)**:
  - Proves **strict concurrency = 1** using a `CountDownLatch` / `AtomicInteger` active-counter: enqueue 3 jobs concurrently, assert `maxConcurrentObserved == 1` and FIFO completion order (`job1 → job2 → job3`).
  - Proves `cancelJob` prevents a `QUEUED` job from running.
  - Proves duplicate active-job deduplication returns the existing job without enqueuing a duplicate.
- **Integration Test ([`LearningPlanIT.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/LearningPlanIT.java))**:
  - Verifies `POST /learning-plans/generate` returns immediately (`302`), creates a persisted `learning_plan_generation_job`, completes asynchronously in the background worker, exposes live status via `GET /learning-plans/api/jobs`, and works end-to-end via `enqueueLearningPlanGeneration` / `getLearningPlanJob` / `listLearningPlanJobs` / `cancelLearningPlanJob` MCP tools.
- Run `./gradlew compileJava compileTestJava --rerun-tasks test -x jacocoTestReport` and verify 0 new warnings and 100% green tests.
