# Root-Cause Analysis & Fix Plan — AI Learning Plan Fallback on `localhost:8080`

## Root Cause (Confirmed Empirically)

1. **Exact Failure in [`slm.log`](file:///home/simon/code/eclipse/slm/slm.log)**:
   ```text
   2026-12-25T20:22:23.428+01:00 WARN ... LearningPlanGeneratorService : AI learning plan generation failed for course 'Controlling'; falling back to structured extraction: Request failed
   2026-12-25T20:28:20.783+01:00 WARN ... LearningPlanGeneratorService : AI learning plan generation failed for course 'Software Craftmanship and Clean Code'; falling back to structured extraction: Request failed
   ```
2. **Where `"Request failed"` Comes From**:
   - In `spring-ai-openai:2.1.0` (`SpringAiOpenAiHttpClient.execute`), any `java.io.IOException` from OkHttp is wrapped in `new OpenAIIoException("Request failed", ioException)`.
   - `AbstractOpenAiProperties` sets **`DEFAULT_TIMEOUT = Duration.ofSeconds(60)`** and **`DEFAULT_MAX_RETRIES = 3`** (overriding `openai-java-core`'s native 10-minute default). Neither property was configured in [`application.properties`](file:///home/simon/code/eclipse/slm/src/main/resources/application.properties).
3. **Measured Real-World Latency on `http://192.168.168.55:9931` (`llama.cpp` · `Qwen4-35B-A3B`)**:
   - Endpoint connectivity and URL are healthy (`HTTP 200`, prompt prefill `623.5 tok/s`, generation `34.9 tok/s`).
   - Replaying the exact 4 recorded notes of **`Software Craftmanship and Clean Code`** (`12,090` chars / `3,107` prompt tokens) produced a detailed German JSON learning plan, **but took `121.75 seconds`** (`4.96s` prompt eval + `116.72s` generating `4,075` reasoning + JSON tokens).
   - Because `121.75s > 60s`, OkHttp aborted the request with `SocketTimeoutException: timeout` and triggered the structured fallback.

---

## Fixes (Updated per User Feedback)

### 1. Extend OpenAI Client Timeout to 15 Minutes & Disable Retries
- **[`application.properties`](file:///home/simon/code/eclipse/slm/src/main/resources/application.properties)**:
  ```properties
  spring.ai.openai.timeout=${SLM_LLM_TIMEOUT:15m}
  spring.ai.openai.max-retries=${SLM_LLM_MAX_RETRIES:0}
  ```
  - Verified in `com.openai.core.Timeout.kt`: setting `request` timeout to `15m` automatically configures OkHttp `readTimeout`, `writeTimeout`, and `callTimeout` to **15 minutes (900s)**—giving `Qwen4-35B-A3B` ample time to synthesize comprehensive, full-detail learning plans even for large 8-note courses (`Controlling`, `UAV`) without artificial topic/length caps.
  - Setting `max-retries=0` avoids redundant multi-minute retries if the server actually goes down.
- **[`docker-compose.yml`](file:///home/simon/code/eclipse/slm/docker-compose.yml)**:
  - Expose `SLM_LLM_TIMEOUT=${SLM_LLM_TIMEOUT:-15m}` and `SLM_LLM_MAX_RETRIES=${SLM_LLM_MAX_RETRIES:-0}`.
- **Prompt Preserved Unchanged**: Keep the full unconstrained study-plan prompt in [`LearningPlanGeneratorService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/LearningPlanGeneratorService.java) so the LLM produces rich, complete study plans.

### 2. Surface Root-Cause Diagnostics & UI Loading Feedback
- **[`LearningPlanGeneratorService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/LearningPlanGeneratorService.java)**:
  - Log full root-cause chain (`describeException(ex)`) and exception stack trace in `log.warn(..., ex)`, and log an `INFO` timing line on successful AI synthesis (`Generated N AI learning plan topic(s) for course '...' in X.Xs`).
- **[`LearningPlanController.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/controller/LearningPlanController.java)**:
  - When `useAi == true` and generation falls back to `STRUCTURED_FALLBACK`, append `res.fallbackReason()` to the flash message so the reason is visible directly in the UI.
- **[`course-detail.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/course-detail.html)** & **[`learning-plans.html`](file:///home/simon/code/eclipse/slm/src/main/resources/templates/learning-plans.html)**:
  - Show a spinner (`Generating...`) and disable the submit button while a generation request is in flight.

### 3. Docs & Verification
- Update [`DECISIONS.md`](file:///home/simon/code/eclipse/slm/DECISIONS.md) (ADR 052) and [`CHANGELOG.md`](file:///home/simon/code/eclipse/slm/CHANGELOG.md).
- Verify root-cause exception formatting in [`LearningPlanGeneratorServiceTest.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/service/LearningPlanGeneratorServiceTest.java).
- Run `./gradlew compileJava compileTestJava --rerun-tasks test -x jacocoTestReport` to confirm 0 warnings and 100% passing tests.
