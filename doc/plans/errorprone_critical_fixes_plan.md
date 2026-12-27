# Implementation Plan — Critical ErrorProne & Compiler Findings (`2` Warnings)

This plan resolves the **2 Critical findings** from [`errorprone_triage_and_fix_plan.md`](file:///home/simon/.gemini/antigravity/brain/91cabee8-a6af-4f8d-9129-90c119c66f24/errorprone_triage_and_fix_plan.md), both located in [`SlmChatService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/SlmChatService.java).

---

## 1. Finding C1 — `[removal]` Deprecated Spring AI API (`SlmChatService.java:87`)

### Problem
```java
clients.put(domain, ChatClient.builder(chatModel)
        .defaultToolCallbacks(effective)
        .build());
```
In Spring AI `2.1.0`, all `ChatClient.Builder#defaultToolCallbacks(...)` overloads are annotated `@Deprecated(since = "2.0.0", forRemoval = true)` and will break compilation on the next Spring AI upgrade.

### Verified Replacement (Spring AI `2.1.0`)
Bytecode inspection of `org.springframework.ai.chat.client.DefaultChatClientBuilder` (`spring-ai-client-chat-2.1.0.jar`) confirms that `defaultToolCallbacks(ToolCallback...)` and `defaultTools(Object...)` emit **identical bytecode** (both delegate directly to `this.defaultRequest.tools(Object[])`):
```java
clients.put(domain, ChatClient.builder(chatModel)
        .defaultTools((Object[]) effective)
        .build());
```
*(Casting `effective` to `(Object[])` passes the `ToolCallback[]` elements directly as varargs, matching the exact runtime behavior of `defaultToolCallbacks(effective)`.)*

---

## 2. Finding C2 — `[NullAway]` Nullable Dereference (`SlmChatService.java:113`)

### Problem
```java
ChatClient client = domainChatClients.getOrDefault(effectiveDomain, domainChatClients.get(ChatToolDomain.ALL));
@Nullable String assistantContent = client.prompt()
```
NullAway models `Map#get` and `Map#getOrDefault` with a nullable fallback as `@Nullable`, making line 113 the **only remaining NullAway warning** across the entire repository.

### Planned Fix
1. Store a strictly non-null `private final ChatClient defaultChatClient;` in [`SlmChatService.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/SlmChatService.java), initialized in the constructor directly from `ChatClient.builder(chatModel).defaultTools((Object[]) allCallbacks).build()` (and reused for `ChatToolDomain.ALL` when no custom override is passed).
2. Resolve the client safely in `chat(...)`:
   ```java
   ChatClient client = domainChatClients.get(effectiveDomain);
   if (client == null) {
       client = defaultChatClient;
   }
   ```
   This guarantees compile-time non-nullability for NullAway with zero runtime overhead.

---

## 3. Documentation & Verification

- **Changelog**: Add a concise bullet under `## [0.0.5-a] - 2026-12-27` → `### Fixed` in [`CHANGELOG.md`](file:///home/simon/code/eclipse/slm/CHANGELOG.md).
- **Unit & Integration Verification**:
  - Run `./gradlew compileJava compileTestJava --rerun-tasks test -x jacocoTestReport` (covering [`SlmChatServiceTest.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/service/SlmChatServiceTest.java), [`ChatIT.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/ChatIT.java), and the full 326-test suite).
  - Verify `:compileJava` drops from **81 → 79 warnings**, with **0 `[NullAway]` warnings** and **0 `[removal]` warnings** across the entire codebase.
