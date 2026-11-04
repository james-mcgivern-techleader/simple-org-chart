# User Import Preview Review API Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Convert saved drafts into immutable previews, expose catalogue/user review data, return previews to resumable drafts, and preserve stale/confirmation safety across the new workflow.

**Architecture:** Evaluate the parsed source already held by a draft and atomically replace it with the existing immutable preview type. Enrich preview projection without changing confirmation's proposal authority, and use compare-and-replace for draft/preview transitions so old IDs and ETags cannot regain eligibility.

**Tech Stack:** Java 25, Spring Boot 4.1.1, Spring MVC/Security/Data JPA, servlet sessions, PostgreSQL 17, JUnit 5, AssertJ, Mockito, MockMvc, Testcontainers, Maven

**Spec:** `docs/superpowers/specs/2026-10-31-manage-users-import-wizard-design.md`

**Plan set:** 3 of 6. Requires plans 1–2. Plans 4–6 consume the complete backend workflow contract produced here.

## Global Constraints

- Draft-to-preview generation uses a fresh coherent organisation snapshot and a new preview UUID/ETag.
- Mapping errors retain the draft; row and whole-organisation errors create an inspectable invalid preview.
- Teams and roles are review-only projections; confirmation still applies the accepted proposal atomically.
- Catalogue counts include otherwise-applicable create/replace rows and exclude skipped or row-invalid rows.
- `overwriteRows` counts users with at least one effective change, not changed fields.
- Invalid, stale, replaced, foreign, or confirmed previews are never newly confirmable.
- Keep the existing confirmation idempotency receipt and strong `If-Match` semantics unchanged.

## Review Focus

- Mapping rejection during generation must leave the exact draft current, covered in Task 1 service/component tests.
- A preview-to-draft race with revalidation/new upload must not overwrite the winner, covered in Task 3 concurrency tests.
- Global-only errors must retain row/catalogue projections while blocking confirmation, covered in Tasks 1–2 tests.
- Catalogue names differing only by case/space must count against the one proposed normalized item, covered in Task 2 factory tests.
- Confirmation after workflow-session refactor must replay receipts after session loss exactly as before, covered in Task 4 confirmation tests.

---

### Task 1: Generate immutable previews from current drafts

**Files:**

- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportDraftPreviewService.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportDraftPreviewResult.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportDraftPreviewController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportWorkflowSession.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportDraftResponseFactory.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportDraftPreviewServiceTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportDraftPreviewControllerTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportDraftApiComponentTests.java`

**Interfaces:**

- Produces: `generate(UUID actorId, UUID draftId, UserImportDraftEtag ifMatch) -> UserImportDraftPreviewResult`.
- Produces: sealed result `Created(UserImportPreviewView)` or `MappingRejected(UserImportDraftView)`; rejection returns updated diagnostics but does not replace/increment the draft.
- Produces: `POST /api/user-import-drafts/{draftId}/previews`, requiring one strong draft `If-Match`, empty body, returning `201` preview or `422` current draft plus mapping diagnostics.

- [ ] **Step 1: Write failing service and endpoint tests**

Cover a valid preview, row-invalid preview, global-invalid preview, incomplete/malformed mapping rejection, fixed administrator mapping, fresh captured revision, stale draft ETag, actor mismatch, concurrent replacement, old draft ID after success, and exact `Location`/ETag/status bodies.

- [ ] **Step 2: Run focused tests and verify red**

Run: `./mvnw -Dtest=UserImportDraftPreviewServiceTests,UserImportDraftPreviewControllerTests,UserImportDraftApiComponentTests test -ntp`

Expected: FAIL because draft generation does not exist.

- [ ] **Step 3: Implement evaluate-then-compare-and-replace generation**

Compile mappings before snapshot-dependent evaluation. Mapping-phase issues return the unchanged draft representation. Once compilation is safe, read one revisioned snapshot, evaluate all rows, build `StoredUserImportPreview`, then replace only the expected draft; a failed compare-and-replace becomes `USER_IMPORT_DRAFT_CHANGED`.

- [ ] **Step 4: Run draft, preview, and pure-engine tests**

Run: `./mvnw -Dtest=UserImportDraftPreviewServiceTests,UserImportDraftPreviewControllerTests,UserImportDraftApiComponentTests,UserImportPreviewServiceTests,UserImportEngineTests test -ntp`

Expected: PASS.

- [ ] **Step 5: Commit draft-to-preview generation**

```bash
git add src/main/java/com/jm/simpleorgchart/userimport \
  src/test/java/com/jm/simpleorgchart/userimport
git commit -m "feat: generate previews from user import drafts"
```

### Task 2: Project catalogue review and administrator totals

**Files:**

- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportCatalogueReviewFactory.java`
- Create: `src/test/java/com/jm/simpleorgchart/userimport/UserImportCatalogueReviewFactoryTests.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewEvaluation.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportEngine.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/StoredUserImportPreview.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewResponseFactory.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewEvaluationTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewResponseFactoryTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewApiComponentTests.java`

**Interfaces:**

- Produces: preview `newTeams[] = { name, colour, referencedRowCount }` and `newJobRoles[] = { name, referencedRowCount }` in deterministic proposed-item order.
- Produces: `summary.proposedAdministratorCount`, computed from the complete resolved proposed organisation before final global policy acceptance so global-invalid previews remain explainable.
- Preserves: existing rows, errors, mappings, staleness, confirmability, and summary fields.

- [ ] **Step 1: Write failing evaluation and projection tests**

Cover new/existing catalogues, normalized duplicate spellings, forward references, skip/error rows excluded, no-op replacements included, row-invalid excluded, whole-state error retaining would-reference counts, white team colour, proposed administrator count for fixed/column modes, deterministic order, and `overwriteRows` meaning affected users.

- [ ] **Step 2: Run evaluation/response tests and verify red**

Run: `./mvnw -Dtest=UserImportPreviewEvaluationTests,UserImportCatalogueReviewFactoryTests,UserImportPreviewResponseFactoryTests,UserImportPreviewApiComponentTests test -ntp`

Expected: FAIL because review entries and administrator total are absent.

- [ ] **Step 3: Retain the resolved organisation summary and project review entries**

Carry only the integer administrator total needed by the UI, not a second proposal or snapshot. Join proposed catalogue normalized references to applicable row values using the engine's canonical resolution data rather than re-normalizing display strings in the controller.

- [ ] **Step 4: Run all preview and confirmation tests**

Run: `./mvnw -Dtest='com.jm.simpleorgchart.userimport.*Tests' test -ntp`

Expected: PASS with confirmation proposal contents unchanged.

- [ ] **Step 5: Commit review projections**

```bash
git add src/main/java/com/jm/simpleorgchart/userimport \
  src/test/java/com/jm/simpleorgchart/userimport
git commit -m "feat: expose user import review details"
```

### Task 3: Return previews to drafts and discover every workflow state

**Files:**

- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewDraftService.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewDraftController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportWorkflowController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportWorkflowResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportDraftService.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewDraftServiceTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewDraftControllerTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewConcurrencyTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportWorkflowControllerTests.java`

**Interfaces:**

- Produces: `POST /api/user-import-previews/{previewId}/drafts`, requiring the preview's strong `If-Match`, returning `201` and a new draft with retained parsed source/settings.
- Changes: workflow discovery returns `{ kind: "PREVIEW", preview: ... }` for unconfirmed or confirmed previews.
- Preserves: corrected `POST /api/user-import-drafts` inheritance from the current preview/draft and its compatible-mapping clearing metadata.

- [ ] **Step 1: Write failing transition/discovery tests**

Cover valid/invalid/stale previews returning to Map, structural non-revalidatable preview rejection, confirmed preview rejection, actor mismatch, stale ETag, concurrent revalidation/new upload winning, abandoned preview ID becoming missing, discovery for empty/draft/invalid/stale/confirmed, and inherited corrected uploads from preview.

- [ ] **Step 2: Run transition tests and verify red**

Run: `./mvnw -Dtest=UserImportPreviewDraftServiceTests,UserImportPreviewDraftControllerTests,UserImportPreviewConcurrencyTests,UserImportWorkflowControllerTests test -ntp`

Expected: FAIL because preview-to-draft and PREVIEW discovery do not exist.

- [ ] **Step 3: Implement compare-and-replace transitions**

Require a retained parsed source; copy immutable source/settings into a version-zero draft with a new UUID. Do not keep the old preview in parallel or allow confirmed previews back to Map.

- [ ] **Step 4: Run workflow concurrency and API tests**

Run: `./mvnw -Dtest=UserImportPreviewDraftServiceTests,UserImportPreviewDraftControllerTests,UserImportPreviewConcurrencyTests,UserImportWorkflowControllerTests,UserImportDraftApiComponentTests test -ntp`

Expected: PASS.

- [ ] **Step 5: Commit preview-to-draft and discovery support**

```bash
git add src/main/java/com/jm/simpleorgchart/userimport \
  src/test/java/com/jm/simpleorgchart/userimport
git commit -m "feat: resume mapping from user import previews"
```

### Task 4: Verify stale regeneration and confirmation through the workflow boundary

**Files:**

- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationBoundaryFilter.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewConcurrencyTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportConfirmationServiceTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportConfirmationConcurrencyTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportConfirmationApiComponentTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportConfirmationBoundaryComponentTests.java`

**Interfaces:**

- Consumes: current workflow session and enriched preview from Tasks 1–3.
- Preserves: `POST /api/user-import-previews/{previewId}/revalidations` creates a new preview with retained settings/source.
- Preserves: `POST /api/user-import-previews/{previewId}/confirmation` strong ETag, idempotency key, empty body, durable receipt replay, and atomic apply contract.

- [ ] **Step 1: Add regression tests across every current workflow kind**

Pin revalidation of stale valid/invalid previews, draft/non-current IDs looking missing, race loss preserving the winner, confirmation of current valid preview, invalid/stale/draft rejection, same-key replay after preview/session loss, different-key reconfirm rejection, and confirmed discovery after success.

- [ ] **Step 2: Run concurrency/confirmation tests and verify any regression**

Run: `./mvnw -Dtest=UserImportPreviewConcurrencyTests,UserImportConfirmationServiceTests,UserImportConfirmationConcurrencyTests,UserImportConfirmationApiComponentTests,UserImportConfirmationBoundaryComponentTests test -ntp`

Expected: FAIL until remaining preview-session assumptions are migrated to workflow-state filtering.

- [ ] **Step 3: Complete workflow-aware stale and confirmation orchestration**

Keep receipt lookup before session-preview lookup. Filter current state to the exact preview ID/actor before calling the transactional applier, and mark confirmed only through preview-specific compare-and-replace.

- [ ] **Step 4: Run backend verification**

Run: `./mvnw test -ntp`

Expected: PASS.

- [ ] **Step 5: Commit backend workflow completion**

```bash
git add src/main/java/com/jm/simpleorgchart/userimport \
  src/test/java/com/jm/simpleorgchart/userimport
git commit -m "feat: complete user import review workflow API"
```
