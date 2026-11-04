# User Import Draft Workflow Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add one actor-bound, session-scoped import draft that parses a CSV once, exposes authoritative source/mapping samples, saves incomplete settings, and survives refresh before preview generation.

**Architecture:** Generalise the current preview session into a sealed draft-or-preview workflow while keeping preview and confirmation behaviour intact. A draft stores only the parsed source and bounded settings, uses versioned strong ETags for edits, and delegates mapping sample rendering to extracted production compiler/renderer primitives.

**Tech Stack:** Java 25, Spring Boot 4.1.1, Spring MVC/Security, servlet `@SessionScope`, Apache Commons CSV 1.14.1, JUnit 5, AssertJ, Mockito, MockMvc, Maven

**Spec:** `docs/superpowers/specs/2026-10-31-manage-users-import-wizard-design.md`

**Plan set:** 2 of 6. Requires `2026-11-01-user-import-fixed-administrator-mapping.md`. Plan 3 consumes the workflow/session and draft API contracts produced here.

## Global Constraints

- Store parsed cells and bounded settings only; never store raw bytes, `MultipartFile`, requests, JPA entities, or mutable collections.
- Keep at most one workflow value per ordinary HTTP session and require the authenticated actor UUID to match.
- Draft upload defaults settings to blank mappings and `ExistingEmailStrategy.ERROR`.
- Header mode exposes `{Header}` insertion tokens; data mode exposes one-based `#{n}` tokens.
- Return at most five sample rows while retaining all parsed rows for later evaluation.
- Draft edits require one matching strong `If-Match`; stale tabs may not overwrite newer workflow state.
- Existing preview create/get/revalidate/confirm endpoints and receipt semantics must remain green during the refactor.

## Review Focus

- A failed replacement upload must leave the previous draft/preview current, covered in Task 3 service tests.
- Session actor changes must not reveal draft metadata or samples, covered in Tasks 1 and 4 isolation tests.
- A stale draft ETag must not overwrite newer settings, covered in Tasks 1 and 4 concurrency tests.
- Malformed/incomplete mapping text must produce sanitized diagnostics without throwing or losing the draft, covered in Task 2 previewer tests.
- Sample rendering must use production normalization and length rules rather than a second grammar, covered in Task 2 equivalence tests.

---

### Task 1: Generalise the session to draft-or-preview workflow state

**Files:**

- Create: `src/main/java/com/jm/simpleorgchart/userimport/StoredUserImportWorkflow.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/StoredUserImportDraft.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportDraftSettings.java`
- Rename: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewSession.java` to `UserImportWorkflowSession.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/StoredUserImportPreview.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationService.java`
- Test: rename `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewSessionTests.java` to `UserImportWorkflowSessionTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewServiceTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportConfirmationServiceTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportConfirmationConcurrencyTests.java`

**Interfaces:**

- Produces: sealed `StoredUserImportWorkflow` permitting `StoredUserImportDraft` and `StoredUserImportPreview`, each exposing `UUID id()` and `UUID actorId()`.
- Produces: immutable `UserImportDraftSettings(UserImportMappings mappings, ExistingEmailStrategy existingEmailStrategy)` with `blank()` returning all-null mappings and `ERROR`.
- Produces: immutable `StoredUserImportDraft(UUID id, UUID actorId, ParsedImportSource source, UserImportDraftSettings settings, long version)` with defensive values and non-negative version.
- Produces: session methods `Optional<StoredUserImportWorkflow> current(UUID actorId)`, `void replace(StoredUserImportWorkflow)`, `boolean replaceIfCurrent(UUID actorId, UUID expectedId, StoredUserImportWorkflow replacement)`, and existing `confirmIfCurrent` restricted to previews.

- [ ] **Step 1: Write failing workflow-state and compatibility tests**

Test draft/preview storage, actor isolation, replacement by expected ID, draft version values, preview confirmation, a draft being non-confirmable, and all existing preview/confirmation service scenarios after changing their dependency type.

- [ ] **Step 2: Run session, preview, and confirmation tests and verify red**

Run: `./mvnw -Dtest=UserImportWorkflowSessionTests,UserImportPreviewServiceTests,UserImportConfirmationServiceTests,UserImportConfirmationConcurrencyTests test -ntp`

Expected: FAIL because the sealed workflow and generalised session do not exist.

- [ ] **Step 3: Implement the sealed state and migrate consumers**

Keep synchronized compare-and-replace semantics. `UserImportPreviewService` must filter/cast only a current preview; confirmation receipt lookup order remains unchanged and a current draft is indistinguishable from a missing preview.

- [ ] **Step 4: Run all import tests**

Run: `./mvnw -Dtest='com.jm.simpleorgchart.userimport.*Tests' test -ntp`

Expected: PASS with existing HTTP behaviour unchanged.

- [ ] **Step 5: Commit the session-state refactor**

```bash
git add src/main/java/com/jm/simpleorgchart/userimport \
  src/test/java/com/jm/simpleorgchart/userimport
git commit -m "refactor: generalise user import session state"
```

### Task 2: Define draft ETags, source metadata, and authoritative mapping samples

**Files:**

- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportDraftEtag.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportDraftView.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportDraftResponse.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportDraftResponseFactory.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportDraftMappingPreviewer.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportDraftMappingPreview.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/ImportTemplateCompiler.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/TemplateRenderResult.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportDraftEtagTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportDraftMappingPreviewerTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportDraftResponseFactoryTests.java`

**Interfaces:**

- Produces: `UserImportDraftEtag.from(StoredUserImportDraft) -> String` and `parse(String) -> UserImportDraftEtag`, binding draft UUID and version in one strong quoted value.
- Produces: ordered response columns `{ position, header, token, samples[] }`, where `token` is `{Header}` or `#{n}` and samples contain at most five source cells.
- Produces: `UserImportDraftMappingPreviewer.preview(ParsedImportSource, UserImportDraftSettings) -> UserImportDraftMappingPreview` with per-field rendered `samples[]` and structured mapping issues.
- Produces: response fields `id`, `etag`, `firstRow`, `parsedRowCount`, `columns`, `settings`, `mappingSamples`, and `mappingErrors`.

- [ ] **Step 1: Write failing ETag, metadata, and mapping-equivalence tests**

Pin ETag changes by version/ID, invalid/weak/multiple ETags, headed and positional tokens, five-row truncation, literal-plus-token rendering, optional unmapped fields, fixed administrator samples, malformed references, overlong rendered values, and immutable response collections. Compare sample output with `UserImportEngine` row values for the same mappings.

- [ ] **Step 2: Run focused tests and verify red**

Run: `./mvnw -Dtest=UserImportDraftEtagTests,UserImportDraftMappingPreviewerTests,UserImportDraftResponseFactoryTests test -ntp`

Expected: FAIL because draft view/response and previewer types do not exist.

- [ ] **Step 3: Extract reusable single-field compilation/rendering and build responses**

Refactor production compiler/renderer internals rather than copying grammar into the previewer. Partial draft fields are evaluated independently; absence is reported only for required destinations and never prevents valid sibling samples from returning.

- [ ] **Step 4: Run compiler, draft, and pure-engine tests**

Run: `./mvnw -Dtest=ImportTemplateCompilerTests,ImportRowProcessorTests,UserImportDraftEtagTests,UserImportDraftMappingPreviewerTests,UserImportDraftResponseFactoryTests,UserImportEngineTests test -ntp`

Expected: PASS with engine output unchanged.

- [ ] **Step 5: Commit draft representation and samples**

```bash
git add src/main/java/com/jm/simpleorgchart/userimport \
  src/test/java/com/jm/simpleorgchart/userimport
git commit -m "feat: describe user import drafts"
```

### Task 3: Create, retrieve, and update session drafts

**Files:**

- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportDraftService.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportDraftNotFoundException.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportDraftChangedException.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportDraftSettingsRequest.java`
- Create: `src/test/java/com/jm/simpleorgchart/userimport/UserImportDraftServiceTests.java`
- Modify: `src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java`

**Interfaces:**

- Produces: `create(UUID actorId, byte[] csvBytes, FirstRow firstRow, Optional<UUID> inheritFrom) -> UserImportDraftView`.
- Produces: `get(UUID actorId, UUID draftId) -> UserImportDraftView`.
- Produces: `updateSettings(UUID actorId, UUID draftId, UserImportDraftEtag ifMatch, UserImportDraftSettings settings) -> UserImportDraftView`.
- Produces: structured parse rejection result/exception carrying sanitized `List<UserImportIssue>` while leaving the prior workflow untouched.
- Adds API codes `USER_IMPORT_DRAFT_NOT_FOUND`, `USER_IMPORT_DRAFT_CHANGED`, and `USER_IMPORT_DRAFT_INVALID` with non-disclosing messages.

- [ ] **Step 1: Write failing service lifecycle tests**

Cover blank defaults, raw-byte absence, successful replacement, failed parse preserving prior state, inheritance from the current draft/preview only, compatible/incompatible mapping preservation, policy preservation, version increment, stale ETag, actor mismatch, and source/setting defensive copies.

- [ ] **Step 2: Run service tests and verify red**

Run: `./mvnw -Dtest=UserImportDraftServiceTests test -ntp`

Expected: FAIL because the service and draft exceptions do not exist.

- [ ] **Step 3: Implement draft orchestration**

Parse before replacing session state. Preserve a named mapping only when every referenced header still exists; preserve a positional mapping only when every referenced position is in range. Preserve fixed administrator values. Mark cleared destination fields in the draft view for one explanatory response.

- [ ] **Step 4: Run draft and existing preview service tests**

Run: `./mvnw -Dtest=UserImportDraftServiceTests,UserImportPreviewServiceTests,UserImportConfirmationServiceTests test -ntp`

Expected: PASS.

- [ ] **Step 5: Commit draft orchestration**

```bash
git add src/main/java/com/jm/simpleorgchart/userimport/UserImportDraftService.java \
  src/main/java/com/jm/simpleorgchart/userimport/UserImportDraftNotFoundException.java \
  src/main/java/com/jm/simpleorgchart/userimport/UserImportDraftChangedException.java \
  src/main/java/com/jm/simpleorgchart/userimport/UserImportDraftSettingsRequest.java \
  src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java \
  src/test/java/com/jm/simpleorgchart/userimport/UserImportDraftServiceTests.java
git commit -m "feat: manage session user import drafts"
```

### Task 4: Expose draft and workflow discovery APIs

**Files:**

- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportDraftController.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportWorkflowController.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportWorkflowResponse.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportDraftControllerTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportDraftApiComponentTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportWorkflowControllerTests.java`

**Interfaces:**

- Produces: `POST /api/user-import-drafts` with exact multipart parts `file` and JSON `settings={firstRow}`, optional current-workflow inheritance ID inside settings, returning `201`, `Location`, ETag, and draft body.
- Produces: `GET /api/user-import-drafts/{draftId}` with conditional ETag support.
- Produces: `PUT /api/user-import-drafts/{draftId}/settings` requiring one strong `If-Match`, returning `200`, new ETag, samples, and diagnostics.
- Produces: `GET /api/user-import-workflow`, returning `204` when empty and `{ kind: "DRAFT", draft: ... }` for a draft. Plan 3 adds PREVIEW.

- [ ] **Step 1: Write failing MVC and component tests**

Cover administrator authorization, CSRF, exact multipart parts, header/data files, the existing exact
5,000,000-byte and 1,000-data-row limits, structural `422`, blank defaults, conditional GET, settings
update, weak/missing/stale ETag, session/actor privacy, discovery empty/draft responses, samples containing
authenticated personal data only, and a failed replacement leaving discovery unchanged.

- [ ] **Step 2: Run draft API tests and verify red**

Run: `./mvnw -Dtest=UserImportDraftControllerTests,UserImportDraftApiComponentTests,UserImportWorkflowControllerTests test -ntp`

Expected: FAIL because controllers and workflow response do not exist.

- [ ] **Step 3: Implement controllers and exact boundary validation**

Reuse the current multipart exact-part approach and local actor extraction. Keep fixed safe envelopes in `ApiExceptionHandler`; never serialize library/parser exceptions.

- [ ] **Step 4: Run all import controller/component tests**

Run: `./mvnw -Dtest='com.jm.simpleorgchart.userimport.*ControllerTests,com.jm.simpleorgchart.userimport.*ApiComponentTests' test -ntp`

Expected: PASS.

- [ ] **Step 5: Commit the draft APIs**

```bash
git add src/main/java/com/jm/simpleorgchart/userimport \
  src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java \
  src/test/java/com/jm/simpleorgchart/userimport
git commit -m "feat: expose user import draft APIs"
```
