# Shared Import Workflow Protocol Kernel Implementation Plan

> **Status: Implemented.** User and organisation imports now use the shared protocol kernel and canonical
> `/api/imports/{type}` contract. Domain parsers, evaluators, confirmation appliers, and wizard screens
> remain separate. Unchecked boxes below preserve the approved execution procedure; they are not
> outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the duplicated user and organisation import protocols with one shared backend/frontend kernel and one draft-first `/api/imports/{type}` contract.

**Architecture:** Add a format-neutral protocol package for request identity, ETags, actor-bound session compare-and-replace, confirmation replay, HTTP envelopes, and failure projection. Keep CSV and organisation JSON parsing, evaluation, proposals, application, issues, summaries, and UI in their existing domains; both frontend features consume a shared transport, pending-confirmation store, and transition/reconciliation runner.

**Tech Stack:** Java 25, Spring Boot 4.1.1, Spring MVC/Security/Data JPA, PostgreSQL, React 19, TypeScript 6, Vitest 5, Testing Library.

**Spec:** `docs/superpowers/specs/2026-11-26-shared-import-workflow-protocol-kernel-design.md`

## Global Constraints

- The embedded frontend is the only API client and the application has not been deployed to production.
- Replace the API atomically; do not add `/v2`, deprecated route aliases, dual response shapes, or old-tab compatibility.
- Use exactly `/api/imports/users` and `/api/imports/organisation` as the two import roots.
- Use a draft-first lifecycle and remove direct `POST /api/user-import-previews` creation.
- Keep CSV and JSON parsers, evaluators, proposals, appliers, issue types, summaries, and review UI domain-specific.
- Keep the two confirmation receipt tables and their columns unchanged; no Flyway migration is required.
- Keep `ETag` authoritative in the HTTP header and remove it from serialized domain JSON.
- Require one strong `If-Match` for every existing-resource mutation and return `412 IMPORT_PRECONDITION_FAILED` on mismatch.
- Preserve administrator authorization, CSRF, actor privacy, upload limits, `OrganisationWriteGuard`, transactionality, and privacy-safe logging.
- Add no runtime dependency.

## Review Focus

- Repeated, comma-joined, weak, wildcard, blank, or control-character `If-Match` values must fail before domain service invocation; covered in Task 5 boundary/component tests.
- A receipt committed while confirmation waits for the session monitor must replay exactly and must not mark a replacement preview confirmed; covered in Task 3 coordinator and domain service tests.
- A `422 IMPORT_DRAFT_INVALID` transition response must carry the authoritative draft workflow and matching `ETag` header without crediting preview generation; covered in Tasks 5 and 8.
- Old import routes and direct user-preview creation must be absent after cutover rather than silently forwarded; covered in Tasks 4, 5, and 9.
- Malformed success JSON, a missing `ETag`, or rediscovery that does not prove the exact mutation must be treated as indeterminate/failure and never credited; covered in Tasks 6–8.

---

## Planned File Structure

### Backend shared kernel

- `src/main/java/com/jm/simpleorgchart/importworkflow/CanonicalUuid.java` — lowercase canonical UUID parsing.
- `src/main/java/com/jm/simpleorgchart/importworkflow/ImportIdempotencyKey.java` — shared confirmation key.
- `src/main/java/com/jm/simpleorgchart/importworkflow/StrongEtag.java` — exact strong-validator parsing.
- `src/main/java/com/jm/simpleorgchart/importworkflow/ConfirmationFingerprint.java` — versioned preview/ETag request fingerprint.
- `src/main/java/com/jm/simpleorgchart/importworkflow/ConfirmationReceiptId.java` — shared JPA embeddable key.
- `src/main/java/com/jm/simpleorgchart/importworkflow/ImportConfirmationOutcome.java` — generic applied/replayed result.
- `src/main/java/com/jm/simpleorgchart/importworkflow/StrongEtagDigest.java` — shared SHA-256 framing and ETag encoding helpers.
- `src/main/java/com/jm/simpleorgchart/importworkflow/ImportConfirmationJdbcErrorSuppression.java` — one thread-scoped expected-race filter.
- `src/main/java/com/jm/simpleorgchart/importworkflow/ImportConfirmationConfiguration.java` — one UTC clock and suppression registration.
- `src/main/java/com/jm/simpleorgchart/importworkflow/ImportWorkflowState.java` — protocol state identity.
- `src/main/java/com/jm/simpleorgchart/importworkflow/ImportDraftState.java` — versioned draft marker.
- `src/main/java/com/jm/simpleorgchart/importworkflow/ImportPreviewState.java` — preview marker.
- `src/main/java/com/jm/simpleorgchart/importworkflow/ImportWorkflowStore.java` — synchronized actor-bound compare-and-replace.
- `src/main/java/com/jm/simpleorgchart/importworkflow/ImportPreviewSession.java` — confirmation-facing preview claim port.
- `src/main/java/com/jm/simpleorgchart/importworkflow/ImportType.java` — `USERS`/`ORGANISATION` route and safe-message identity.
- `src/main/java/com/jm/simpleorgchart/importworkflow/ImportProtocolFailure.java` — canonical failure reasons.
- `src/main/java/com/jm/simpleorgchart/importworkflow/ImportProtocolException.java` — typed protocol failure.
- `src/main/java/com/jm/simpleorgchart/importworkflow/ImportConfirmationRequest.java` — validated request passed to domain appliers.
- `src/main/java/com/jm/simpleorgchart/importworkflow/ImportConfirmationPort.java` — receipt, confirmability, apply, and confirmed-copy adapter.
- `src/main/java/com/jm/simpleorgchart/importworkflow/ImportConfirmationAudit.java` — privacy-safe audit adapter.
- `src/main/java/com/jm/simpleorgchart/importworkflow/ImportConfirmationCoordinator.java` — receipt-first replay and race recovery.
- `src/main/java/com/jm/simpleorgchart/importworkflow/ImportWorkflowKind.java` — lowercase JSON discriminator.
- `src/main/java/com/jm/simpleorgchart/importworkflow/ImportWorkflowResponse.java` — generic empty/draft/preview envelope.
- `src/main/java/com/jm/simpleorgchart/importworkflow/ImportApiError.java` — extensible import error envelope.
- `src/main/java/com/jm/simpleorgchart/importworkflow/ImportRequestBoundary.java` — actor, ID, header, multipart, and empty-body checks.
- `src/main/java/com/jm/simpleorgchart/importworkflow/ImportRoute.java` — canonical transition route matcher.
- `src/main/java/com/jm/simpleorgchart/importworkflow/ImportBoundaryFilter.java` — pre-controller body/header confirmation validation.

### Frontend shared kernel

- `frontend/app/features/import-workflow/model.ts` — generic workflow, ETagged resource, and failure types.
- `frontend/app/features/import-workflow/protocol.ts` — JSON/error decoding, workflow transport, ETag attachment, mutation and confirmation classification.
- `frontend/app/features/import-workflow/pending-confirmation.ts` — strict storage factory for the exact durable tuple.
- `frontend/app/features/import-workflow/use-import-workflow-runner.ts` — mounted/generation guards, transition lock, reload, adoption, and proof-based reconciliation.

Domain controllers, services, response factories, models, hooks, and tests remain in `userimport`, `orgimport`, `features/user-import`, and `features/organisation-data` and become adapters over these files.

---

### Task 1: Share Confirmation and Validator Value Types

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/importworkflow/CanonicalUuid.java`
- Create: `src/main/java/com/jm/simpleorgchart/importworkflow/ImportIdempotencyKey.java`
- Create: `src/main/java/com/jm/simpleorgchart/importworkflow/StrongEtag.java`
- Create: `src/main/java/com/jm/simpleorgchart/importworkflow/ConfirmationFingerprint.java`
- Create: `src/main/java/com/jm/simpleorgchart/importworkflow/ConfirmationReceiptId.java`
- Create: `src/main/java/com/jm/simpleorgchart/importworkflow/ImportConfirmationOutcome.java`
- Create: `src/main/java/com/jm/simpleorgchart/importworkflow/StrongEtagDigest.java`
- Create: `src/main/java/com/jm/simpleorgchart/importworkflow/ImportConfirmationJdbcErrorSuppression.java`
- Create: `src/main/java/com/jm/simpleorgchart/importworkflow/ImportConfirmationConfiguration.java`
- Create: `src/test/java/com/jm/simpleorgchart/importworkflow/ImportProtocolValueTests.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationCommand.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationCommand.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationReceipt.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationReceipt.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationReceiptRepository.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationReceiptRepository.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationApplier.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationApplier.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationAudit.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationAudit.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewDraftController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewDraftService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewEtag.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportDraftEtag.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewEtag.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportConfirmationValueTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportConfirmationReceiptRepositoryTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationReceiptRepositoryTests.java`
- Delete after migration: the paired domain `*IdempotencyKey.java`, `*StrongEtag.java`, `*ConfirmationFingerprint.java`, `*ConfirmationReceiptId.java`, `*ConfirmationOutcome.java`, `*ConfirmationJdbcErrorSuppression.java`, and `*ConfirmationConfiguration.java` files.

**Interfaces:**
- Produces: `CanonicalUuid.parse(String, String) -> UUID`.
- Produces: `ImportIdempotencyKey.parse(String) -> ImportIdempotencyKey` with `UUID value()`.
- Produces: `StrongEtag.parse(String) -> StrongEtag` with exact `String value()`.
- Produces: `ConfirmationFingerprint.from(UUID, StrongEtag) -> ConfirmationFingerprint` and defensive `byte[] bytes()`.
- Produces: `ConfirmationReceiptId(UUID actorId, UUID idempotencyKey)` as the unchanged `(actor_id,idempotency_key)` embeddable.
- Produces: `ImportConfirmationOutcome<R>(R result, boolean applied)`.
- Produces: `StrongEtagDigest.sha256()`, `updateUuid(...)`, `updateNullableLong(...)`, `quotedBase64Url(...)`, and `quotedHex(prefix, ...)` without choosing domain ETag inputs.

- [ ] **Step 1: Write the shared value-contract tests**

Pin canonical lower-case UUIDs, every invalid strong-validator family, all ISO control characters, the existing version-one SHA-256 vectors, defensive fingerprint copies, generic outcome null rejection, and JPA receipt-key equality.

```java
assertThat(ImportIdempotencyKey.parse("550e8400-e29b-41d4-a716-446655440000").value())
		.isEqualTo(UUID.fromString("550e8400-e29b-41d4-a716-446655440000"));
assertThatThrownBy(() -> StrongEtag.parse("W/\"tag\""))
		.isInstanceOf(IllegalArgumentException.class);
assertThat(HexFormat.of().formatHex(ConfirmationFingerprint.from(
		previewId, StrongEtag.parse("\"preview-one\"")).bytes()))
		.isEqualTo("903891d2ad48ddeb01db58b8350cf3120574b697c25a7ad026433e08f32041fa");
```

- [ ] **Step 2: Run the focused test and verify it fails**

Run: `./mvnw -Dtest=ImportProtocolValueTests test`

Expected: FAIL because the `importworkflow` value types do not exist.

- [ ] **Step 3: Implement the shared value types and one confirmation configuration**

Use the exact validation and fingerprint bytes already pinned by `UserImportConfirmationValueTests`. Register one conditional UTC `Clock` and one shared JDBC suppression registration; do not change database names or columns.

- [ ] **Step 4: Migrate both confirmation stacks and ETag factories to the shared types**

Change both confirmation commands, entities, repositories, appliers, audits, services, parsing controllers, preview-draft service, ETag factories, and tests to import the shared types. Repository IDs become `ConfirmationReceiptId`; entity result fields and table annotations remain untouched. Use `StrongEtagDigest` only for framing and encoding while preserving each domain ETag's existing input fields and exact output. Delete the paired value/configuration classes only after all references are gone.

- [ ] **Step 5: Run focused persistence and confirmation value tests**

Run: `./mvnw -Dtest='ImportProtocolValueTests,UserImportConfirmationValueTests,UserImportConfirmationReceiptRepositoryTests,OrganisationImportConfirmationReceiptRepositoryTests,UserImportConfirmationApplierTests,OrganisationImportConfirmationApplierTests' test`

Expected: PASS; existing receipt rows still map to the same tables and columns, and both appliers return `ImportConfirmationOutcome<DomainResult>`.

- [ ] **Step 6: Commit**

```bash
git add src/main/java/com/jm/simpleorgchart/importworkflow src/main/java/com/jm/simpleorgchart/userimport src/main/java/com/jm/simpleorgchart/orgimport src/test/java/com/jm/simpleorgchart
git commit -m "refactor: share import confirmation value types"
```

### Task 2: Share Actor-Bound Workflow Session Mechanics

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/importworkflow/ImportWorkflowState.java`
- Create: `src/main/java/com/jm/simpleorgchart/importworkflow/ImportDraftState.java`
- Create: `src/main/java/com/jm/simpleorgchart/importworkflow/ImportPreviewState.java`
- Create: `src/main/java/com/jm/simpleorgchart/importworkflow/ImportPreviewSession.java`
- Create: `src/main/java/com/jm/simpleorgchart/importworkflow/ImportWorkflowStore.java`
- Create: `src/test/java/com/jm/simpleorgchart/importworkflow/ImportWorkflowStoreTests.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/StoredUserImportWorkflow.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/StoredUserImportDraft.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/StoredUserImportPreview.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportWorkflowSession.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/StoredOrganisationImportWorkflow.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/StoredOrganisationImportDraft.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/StoredOrganisationImportPreview.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportWorkflowSession.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportWorkflowSessionTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportWorkflowSessionTests.java`

**Interfaces:**
- Produces: `ImportWorkflowState { UUID id(); UUID actorId(); }`.
- Produces: `ImportDraftState extends ImportWorkflowState { long version(); }`.
- Produces: marker `ImportPreviewState extends ImportWorkflowState`.
- Produces: `ImportWorkflowStore<W extends ImportWorkflowState>` with `current`, `version`, `replace`, `replaceIfUnchanged`, `replaceIfCurrent`, `replaceDraftIfCurrent`, `replacePreviewIfCurrent`, and typed `withCurrentPreview`.
- Produces: `ImportPreviewSession<P extends ImportPreviewState>` with `withCurrentPreview(...)` and `replacePreviewIfCurrent(...)` for Task 3.

- [ ] **Step 1: Write store tests using small fake draft and preview records**

Cover actor-filtered lookup, monotonically increasing opaque version, compare-and-replace by workflow ID, one-winner draft version updates, exact-instance preview replacement, foreign replacement rejection, and holding the preview stable while an operation executes.

```java
assertThat(store.replaceDraftIfCurrent(actor, draft.id(), 0, nextDraft)).isTrue();
assertThat(store.replaceDraftIfCurrent(actor, draft.id(), 0, staleDraft)).isFalse();
assertThat(store.replacePreviewIfCurrent(actor, capturedPreview, replacement)).isTrue();
assertThat(store.replacePreviewIfCurrent(actor, capturedPreview, another)).isFalse();
```

- [ ] **Step 2: Run the focused test and verify it fails**

Run: `./mvnw -Dtest=ImportWorkflowStoreTests test`

Expected: FAIL because the shared store and protocol state interfaces do not exist.

- [ ] **Step 3: Implement the synchronized store and preview-session port**

All mutations validate replacement ownership before changing state and increment the opaque version exactly once. `withCurrentPreview` accepts a `Class<P>` token, checks actor and ID, runs under the monitor, and rejects null operation results.

- [ ] **Step 4: Make domain workflow records implement the marker interfaces and reduce both session beans to typed delegation**

Keep `StoredUserImportWorkflow` and `StoredOrganisationImportWorkflow` sealed. Each domain session owns one `ImportWorkflowStore<Stored...Workflow>` and exposes its existing typed methods plus the common `ImportPreviewSession` contract. Replace user-specific `confirmIfCurrent` with immutable confirmed-preview replacement through `replacePreviewIfCurrent`.

- [ ] **Step 5: Run shared and domain session tests**

Run: `./mvnw -Dtest='ImportWorkflowStoreTests,UserImportWorkflowSessionTests,OrganisationImportWorkflowSessionTests,UserImportDraftServiceTests,OrganisationImportDraftServiceTests' test`

Expected: PASS, including the organisation upload-version race and the user inheritance replacement behavior.

- [ ] **Step 6: Commit**

```bash
git add src/main/java/com/jm/simpleorgchart/importworkflow src/main/java/com/jm/simpleorgchart/userimport src/main/java/com/jm/simpleorgchart/orgimport src/test/java/com/jm/simpleorgchart
git commit -m "refactor: share import workflow session store"
```

### Task 3: Share Confirmation Replay and Race Recovery

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/importworkflow/ImportType.java`
- Create: `src/main/java/com/jm/simpleorgchart/importworkflow/ImportProtocolFailure.java`
- Create: `src/main/java/com/jm/simpleorgchart/importworkflow/ImportProtocolException.java`
- Create: `src/main/java/com/jm/simpleorgchart/importworkflow/ImportConfirmationRequest.java`
- Create: `src/main/java/com/jm/simpleorgchart/importworkflow/ImportConfirmationPort.java`
- Create: `src/main/java/com/jm/simpleorgchart/importworkflow/ImportConfirmationAudit.java`
- Create: `src/main/java/com/jm/simpleorgchart/importworkflow/ImportConfirmationCoordinator.java`
- Create: `src/test/java/com/jm/simpleorgchart/importworkflow/ImportConfirmationCoordinatorTests.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationProtocol.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationProtocol.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationAudit.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationAudit.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportConfirmationServiceTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationServiceTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportConfirmationConcurrencyTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationConcurrencyTests.java`
- Delete after migration: paired protocol-only `*ConfirmationFailedException.java` and `*IdempotencyKeyReusedException.java` classes superseded by the shared failure model. Defer `*AlreadyConfirmedException.java` and `*ConfirmationPreconditionException.java` until Task 5 migrates non-confirmation transition services.

**Interfaces:**
- Consumes: shared identity, outcome, fingerprint, and preview-session interfaces from Tasks 1–2.
- Produces: `ImportConfirmationRequest<P>(UUID actorId, ImportIdempotencyKey idempotencyKey, ConfirmationFingerprint fingerprint, StrongEtag ifMatch, P preview)`.
- Produces: `ImportConfirmationPort<P,RECEIPT,RESULT>` with `findReceipt`, `findReceiptByPreviewAndActor`, `matches`, `receiptResult`, `requireConfirmable`, `apply`, and `confirmedCopy`.
- Produces: `ImportConfirmationCoordinator.confirm(UUID actorId, UUID previewId, ImportIdempotencyKey key, StrongEtag ifMatch) -> RESULT`.

- [ ] **Step 1: Write coordinator tests for the complete algorithm**

Test receipt-first replay before session access, conflicting key reuse, absent/foreign preview, domain confirmability rejection, initial apply and exact-preview confirmed replacement, concurrent applier replay without session marking, receipt committed while waiting, a receipt under a second key producing not-confirmable, and sanitized unexpected failure.

```java
RESULT replayed = coordinator.confirm(actor, previewId, key, etag);
assertThat(replayed).isEqualTo(storedResult);
verifyNoInteractions(session, applier);

verify(session).replacePreviewIfCurrent(actor, capturedPreview, confirmedCopy);
verify(session, never()).replacePreviewIfCurrent(eq(actor), any(), any()); // replay outcome
```

- [ ] **Step 2: Run the focused test and verify it fails**

Run: `./mvnw -Dtest=ImportConfirmationCoordinatorTests test`

Expected: FAIL because the coordinator and protocol failure types do not exist.

- [ ] **Step 3: Implement the coordinator, ports, failure model, and audit contract**

`ImportProtocolFailure` must include `DRAFT_NOT_FOUND`, `PREVIEW_NOT_FOUND`, `WORKFLOW_CHANGED`, `PRECONDITION_FAILED`, `PREVIEW_NOT_CONFIRMABLE`, `IDEMPOTENCY_KEY_REUSED`, `IF_MATCH_REQUIRED`, and `CONFIRMATION_FAILED`. The coordinator uses shared JDBC suppression, audits fixed categories only, and converts only unexpected runtime failures to `CONFIRMATION_FAILED`.

- [ ] **Step 4: Implement thin user and organisation confirmation protocol adapters**

Adapters map their existing receipt repositories, proposal/evaluation confirmability, domain commands/appliers, immutable confirmed copies, and aggregate audit methods to the shared ports. Domain services become constructor wiring plus one coordinator call; they do not retain replay algorithms.

- [ ] **Step 5: Run shared, service, concurrency, restart, and boundary confirmation tests**

Run: `./mvnw -Dtest='ImportConfirmationCoordinatorTests,UserImportConfirmationServiceTests,OrganisationImportConfirmationServiceTests,UserImportConfirmationConcurrencyTests,OrganisationImportConfirmationConcurrencyTests,UserImportConfirmationRestartTests,OrganisationImportConfirmationRestartTests' test`

Expected: PASS; both domains now exercise the same replay/race algorithm while retaining domain transactions and result counts.

- [ ] **Step 6: Commit**

```bash
git add src/main/java/com/jm/simpleorgchart/importworkflow src/main/java/com/jm/simpleorgchart/userimport src/main/java/com/jm/simpleorgchart/orgimport src/test/java/com/jm/simpleorgchart
git commit -m "refactor: share import confirmation coordination"
```

### Task 4: Remove Direct User Preview Creation and Structural Preview State

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewController.java:48-78`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewService.java:20-82`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/StoredUserImportPreview.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewView.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewResponseFactory.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewResponseFactory.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewView.java`
- Modify: `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewApiComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewResponseFactoryTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewDraftServiceTests.java`
- Delete: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewNotRevalidatableException.java`

**Interfaces:**
- Consumes: draft-to-preview evaluation through `UserImportDraftPreviewService`.
- Produces: `StoredUserImportPreview` with non-null `ParsedImportSource source` and primitive non-negative `long capturedOrganisationRevision`.
- Produces: preview JSON without the now-derivable `revalidatable` property in either domain.

- [ ] **Step 1: Rewrite tests around the draft-only invariant**

Assert that `POST /api/user-import-previews` is not mapped, every stored user preview requires source/revision, revalidation always has parsed input, confirmed previews remain blocked by `confirmed`, and both preview response DTOs omit `revalidatable`.

- [ ] **Step 2: Run focused tests and verify they fail**

Run: `./mvnw -Dtest='UserImportPreviewServiceTests,UserImportPreviewApiComponentTests,UserImportPreviewResponseFactoryTests,UserImportPreviewDraftServiceTests,OrganisationImportPreviewResponseFactoryTests' test`

Expected: FAIL while direct creation and nullable structural previews still exist.

- [ ] **Step 3: Remove direct creation and make preview source/revision mandatory**

Delete the controller multipart-create method, parser injection and `create(...)` service method. Simplify `get`, `revalidate`, draft-resume, ETag input, and response construction around the mandatory source/revision invariant. Remove the obsolete exception and handler.

- [ ] **Step 4: Remove `revalidatable` from backend preview responses**

Do not yet change TypeScript; the frontend contract is cut over in Task 6. Update Java factory and component expectations so exact JSON omits both `etag` later (Task 5) and `revalidatable` now.

- [ ] **Step 5: Run user preview and journey-adjacent backend tests**

Run: `./mvnw -Dtest='UserImportDraftPreviewServiceTests,UserImportPreviewServiceTests,UserImportPreviewDraftServiceTests,UserImportPreviewApiComponentTests,UserImportPreviewResponseFactoryTests,OrganisationImportPreviewResponseFactoryTests' test`

Expected: PASS and no backend production reference to `UserImportPreviewNotRevalidatableException` remains.

- [ ] **Step 6: Commit**

```bash
git add src/main/java/com/jm/simpleorgchart/userimport src/main/java/com/jm/simpleorgchart/orgimport src/test/java/com/jm/simpleorgchart
git commit -m "refactor: require draft-first user imports"
```

### Task 5: Cut Both Backends Over to the Canonical HTTP Contract

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/importworkflow/ImportWorkflowKind.java`
- Create: `src/main/java/com/jm/simpleorgchart/importworkflow/ImportWorkflowResponse.java`
- Create: `src/main/java/com/jm/simpleorgchart/importworkflow/ImportApiError.java`
- Create: `src/main/java/com/jm/simpleorgchart/importworkflow/ImportRequestBoundary.java`
- Create: `src/main/java/com/jm/simpleorgchart/importworkflow/ImportRoute.java`
- Create: `src/main/java/com/jm/simpleorgchart/importworkflow/ImportBoundaryFilter.java`
- Create: `src/test/java/com/jm/simpleorgchart/importworkflow/ImportRequestBoundaryTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/importworkflow/ImportHttpContractTests.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportWorkflowController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportDraftController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportDraftPreviewController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewDraftController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportWorkflowController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportDraftController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportDraftPreviewController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewDraftController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportDraftResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportDraftResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewResponse.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java:240-445`
- Modify: `src/main/java/com/jm/simpleorgchart/api/ImportEmptyBodyCsrfTokenRequestHandler.java`
- Modify: `src/main/java/com/jm/simpleorgchart/auth/SecurityConfiguration.java:165-182`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportDraftService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportDraftPreviewService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewDraftService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportDraftService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewService.java`
- Modify: `src/test/java/com/jm/simpleorgchart/userimport/UserImportWorkflowControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/userimport/UserImportDraftControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/userimport/UserImportDraftPreviewControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewDraftControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/userimport/UserImportConfirmationControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/userimport/UserImportDraftApiComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewApiComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/userimport/UserImportConfirmationApiComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportDraftControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportDraftApiComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewApiComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationApiComponentTests.java`
- Delete: `src/main/java/com/jm/simpleorgchart/api/ImportEmptyBodyRoute.java`
- Delete: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationBoundaryFilter.java`
- Delete: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationBoundaryFilter.java`
- Delete: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportRequestBoundary.java`
- Delete: `src/main/java/com/jm/simpleorgchart/userimport/UserImportEmptyBodyRequest.java`
- Delete: `src/main/java/com/jm/simpleorgchart/userimport/UserImportWorkflowResponse.java`
- Delete after service migration: paired domain `*AlreadyConfirmedException.java`, `*ConfirmationPreconditionException.java`, `*DraftChangedException.java`, `*DraftNotFoundException.java`, `*IfMatchRequiredException.java`, `*PreviewChangedException.java`, `*PreviewNotFoundException.java`, and `*PreviewNotConfirmableException.java` protocol wrappers.

**Interfaces:**
- Consumes: shared failure model from Task 3 and domain response factories.
- Produces: `ImportWorkflowResponse<D,P>.empty()`, `.draft(D)`, and `.preview(P)` serialized with lowercase `kind` and only the matching field.
- Produces: `ImportApiError<I,D,P>(status, code, message, path, issues, workflow)` with null extensions omitted and sanitized path.
- Produces: exact routes and status/code matrix from the design.
- Produces: confirmation JSON `{previewId, organisationRevision, summary}` with strict domain summary records.

- [ ] **Step 1: Write shared request-boundary tests**

Test canonical IDs, exact single headers, missing `If-Match`, strong-validator parsing, exact multipart parts, known/unknown-length bodies, multipart parts with zero content length, actor extraction, and all canonical route matches.

- [ ] **Step 2: Write parameterized HTTP contract tests for both import types**

Assert `200 {"kind":"empty"}`, lowercase draft/preview envelopes, `Location`, header-only `ETag`, `304`, `428`, `412`, `404` actor privacy, `422` workflow extension, confirmation request boundaries, and old-route absence.

```java
mockMvc.perform(get("/api/imports/users/workflow").with(localLogin(admin)))
		.andExpect(status().isOk())
		.andExpect(content().json("{\"kind\":\"empty\"}", true));

mockMvc.perform(put("/api/imports/users/drafts/" + draftId)
		.with(localLogin(admin)).with(csrf()).header("If-Match", staleTag))
		.andExpect(status().isPreconditionFailed())
		.andExpect(jsonPath("$.code").value("IMPORT_PRECONDITION_FAILED"));
```

- [ ] **Step 3: Run the new contract tests and verify they fail**

Run: `./mvnw -Dtest='ImportRequestBoundaryTests,ImportHttpContractTests' test`

Expected: FAIL because the canonical routes, envelopes, header policy, and boundary filter do not exist.

- [ ] **Step 4: Implement shared envelopes, route metadata, request boundary, and one filter**

`ImportWorkflowResponse` uses `@JsonInclude(NON_NULL)`. Keep `etag` as an internal response-record accessor annotated `@JsonIgnore` so controllers can set the header without serializing it. The filter validates all empty transitions and confirmation ID/headers before controllers and invokes a type-specific fixed-outcome audit callback supplied by `SecurityConfiguration`.

- [ ] **Step 5: Move both controller families to `/api/imports/{type}`**

Use `/workflow`, `/drafts`, `/previews`, and plural transition collections exactly as specified. Change draft updates to `PUT /drafts/{id}`. Add `If-Match` to user revalidation. Wrap every draft/preview success in `ImportWorkflowResponse`; return `200 empty` for discovery and the authoritative draft workflow on `422`.

- [ ] **Step 6: Normalize confirmation and error responses**

Change draft/preview services to throw `ImportProtocolException` factories instead of domain protocol wrappers, then map shared failures to the canonical status/code table. Wrap both confirmation results into `{previewId, organisationRevision, summary}` without changing stored result records. Error decoding extensions are `issues` and `workflow`; ordinary errors keep both null.

- [ ] **Step 7: Remove old boundary/filter/response classes and update security/CSRF wiring**

The old paths must have no controller mappings. One shared boundary filter follows `AuthorizationFilter`; the CSRF token handler recognizes every canonical empty-body route.

- [ ] **Step 8: Run all backend import API and security tests**

Run: `./mvnw -Dtest='ImportRequestBoundaryTests,ImportHttpContractTests,UserImportDraftApiComponentTests,UserImportPreviewApiComponentTests,UserImportConfirmationApiComponentTests,OrganisationImportDraftApiComponentTests,OrganisationImportPreviewApiComponentTests,OrganisationImportConfirmationApiComponentTests,SecurityComponentTests' test`

Expected: PASS with exact new paths and JSON. Searches for `/api/user-import-` and `/api/organisation-import-` in production Java return no matches.

- [ ] **Step 9: Commit**

```bash
git add src/main/java src/test/java
git commit -m "feat: unify import workflow HTTP APIs"
```

### Task 6: Share Frontend Transport and Pending Confirmation Storage

**Files:**
- Create: `frontend/app/features/import-workflow/model.ts`
- Create: `frontend/app/features/import-workflow/protocol.ts`
- Create: `frontend/app/features/import-workflow/pending-confirmation.ts`
- Create: `frontend/app/features/import-workflow/protocol.test.ts`
- Create: `frontend/app/features/import-workflow/pending-confirmation.test.ts`
- Modify: `frontend/app/features/user-import/model.ts`
- Modify: `frontend/app/features/user-import/api.ts`
- Modify: `frontend/app/features/user-import/api.test.ts`
- Modify: `frontend/app/features/user-import/pending-confirmation.ts`
- Modify: `frontend/app/features/organisation-data/model.ts`
- Modify: `frontend/app/features/organisation-data/api.ts`
- Modify: `frontend/app/features/organisation-data/api.test.ts`
- Modify: `frontend/app/features/organisation-data/pending-confirmation.ts`
- Delete after migration: domain pending-confirmation tests superseded by the shared parameterized contract, retaining only domain storage-key smoke assertions if useful.

**Interfaces:**
- Produces: `ImportWorkflow<D,P> = empty | draft | preview` and `Etagged<T> = T & { etag: string }`.
- Produces: `ImportMutationFailure = anonymous | access-denied | changed | failure | indeterminate`.
- Produces: `decodeImportError(value, status) -> ImportErrorEnvelope | null` using required fields and permitted extensions.
- Produces: `decodeWorkflowResponse(response, decodeDraft, decodePreview) -> Promise<ImportWorkflow<D,P> | null>` that requires one strong header ETag for draft/preview and attaches it locally.
- Produces: `requestImportConfirmation<R>(...) -> Promise<ConfirmImportResult<R>>`.
- Produces: `createPendingConfirmationStore(storageKey)` with `load`, `save`, and `clear`.

- [ ] **Step 1: Write shared protocol tests for both import type roots**

Cover empty/draft/preview decoding, lowercase exact envelope keys, header ETag attachment, missing/weak ETag rejection, required-field error envelopes with extra `issues`/`workflow`, malformed JSON, changed versus indeterminate classification, exact confirmation headers/body absence, result preview-ID agreement, and the new paths.

```ts
expect(await decodeWorkflowResponse(response, decodeDraft, decodePreview)).toEqual({
  kind: "draft", draft: { id: draftId, etag: '"draft"' },
});
expect(init).not.toHaveProperty("body");
expect(init.headers).toMatchObject({ "If-Match": etag, "Idempotency-Key": key });
```

- [ ] **Step 2: Write shared pending-confirmation storage tests**

Parameterize the user and organisation storage keys. Assert exact three-field schema, canonical UUIDs, strong ETag, corruption cleanup, exact round trip, and independent keys.

- [ ] **Step 3: Run the shared frontend tests and verify they fail**

Run: `cd frontend && npm test -- app/features/import-workflow/protocol.test.ts app/features/import-workflow/pending-confirmation.test.ts`

Expected: FAIL because the shared frontend kernel does not exist.

- [ ] **Step 4: Implement generic model, transport, error, confirmation, and storage functions**

Success decoders remain exact. Error decoding checks `status`, non-empty `code`, string `message`, and string `path` but allows documented extensions. Network errors, `5xx`, malformed successes, missing ETags, and mismatched confirmation preview IDs are indeterminate.

- [ ] **Step 5: Migrate both domain models and API modules**

Remove `etag` and `revalidatable` from wire decoder key lists; accept the ETag supplied by `decodeWorkflowResponse` and retain it in local TypeScript models. Move both API modules to `/api/imports/users` and `/api/imports/organisation`; use the same mutation/confirmation classifiers while retaining domain upload/update bodies and issue/summary decoders. Decode the wire `{previewId, organisationRevision, summary}` confirmation shape back into each existing flat local confirmation-result type so summary components and confirmation-result storage do not need a presentation-model rewrite.

- [ ] **Step 6: Replace domain storage implementations with configured shared stores**

Keep the exported domain function names so hook migration can be separate, but each function delegates to `createPendingConfirmationStore` with its existing storage key.

- [ ] **Step 7: Run shared and domain API/model/storage tests**

Run: `cd frontend && npm test -- app/features/import-workflow app/features/user-import/api.test.ts app/features/user-import/model.test.ts app/features/user-import/pending-confirmation.test.ts app/features/organisation-data/api.test.ts app/features/organisation-data/model.test.ts app/features/organisation-data/pending-confirmation.test.ts`

Expected: PASS and production TypeScript contains no old import API paths.

- [ ] **Step 8: Commit**

```bash
git add frontend/app/features/import-workflow frontend/app/features/user-import frontend/app/features/organisation-data
git commit -m "refactor: share import workflow transport"
```

### Task 7: Add the Shared Transition and Reconciliation Runner

**Files:**
- Create: `frontend/app/features/import-workflow/use-import-workflow-runner.ts`
- Create: `frontend/app/features/import-workflow/use-import-workflow-runner.test.tsx`
- Modify: `frontend/app/features/user-import/use-user-import-workflow.ts`
- Modify: `frontend/app/features/user-import/use-user-import-workflow.test.tsx`

**Interfaces:**
- Consumes: `ImportWorkflow<D,P>` and mutation failures from Task 6.
- Produces: `useImportWorkflowRunner<D,P,M,E>(options)` returning `state`, `mutation`, `error`, `current()`, `apply`, `setError`, `reload`, `run`, and `reconcile`.
- `options` supplies `load`, `hasPendingConfirmation`, `toState`, and optional `onAdopt`.
- `run(status, action, settle)` owns transition exclusion, generation, late-result suppression, and final mutation reset.
- `reconcile(result, operation, provesTransition)` always adopts successful rediscovery; it credits only indeterminate outcomes for which `provesTransition` returns true.

- [ ] **Step 1: Write runner tests independent of either domain**

Cover initial discovery, reload, one transition at a time, pending-confirmation blocking, unmount and late-generation suppression, definitive changed adoption without credit, indeterminate proof success, indeterminate proof failure, rediscovery failure, and mutation cleanup.

```ts
expect(await runner.result.current.run("saving", action, settle)).toBe(false);
expect(runner.result.current.state).toEqual(recoveredState); // changed adopted, not credited

expect(await runner.result.current.reconcile(indeterminate, operation,
  (workflow) => workflow.kind === "preview" && workflow.preview.id !== originId)).toBe(true);
```

- [ ] **Step 2: Run the runner tests and verify they fail**

Run: `cd frontend && npm test -- app/features/import-workflow/use-import-workflow-runner.test.tsx`

Expected: FAIL because the shared hook does not exist.

- [ ] **Step 3: Implement the runner with stable callbacks and refs**

Do not expose generation or mounted refs. `current()` returns the last adopted workflow. `run` gives `settle` the captured operation number and refuses work in error state, during another transition, or while confirmation is pending. `reconcile` treats `changed` as definitive failure regardless of recovered shape.

- [ ] **Step 4: Migrate the user-import hook onto the runner**

Keep the public `UseUserImportWorkflowResult` unchanged except for wire-shape-derived fields already removed in Task 6. Retain mapping-save coalescing, save waiters, upload inheritance, review error names, confirmation result, and reconciliation key in the domain hook. Supply exact proof predicates for upload, generation, return-to-draft, and revalidation.

- [ ] **Step 5: Strengthen user hook tests around canonical reconciliation**

Change the prior behavior that could credit a definitive changed response merely because rediscovery succeeded. Add explicit cases for changed return/revalidation adopting state but returning failure, and indeterminate recovery requiring replacement identity.

- [ ] **Step 6: Run runner and user workflow/UI tests**

Run: `cd frontend && npm test -- app/features/import-workflow/use-import-workflow-runner.test.tsx app/features/user-import/use-user-import-workflow.test.tsx app/features/user-import/user-import-page.test.tsx`

Expected: PASS with user mapping saves still coalesced and all transitions using shared generation/reconciliation mechanics.

- [ ] **Step 7: Commit**

```bash
git add frontend/app/features/import-workflow frontend/app/features/user-import
git commit -m "refactor: share user import transition runner"
```

### Task 8: Migrate Organisation Workflow Orchestration to the Runner

**Files:**
- Modify: `frontend/app/features/organisation-data/use-organisation-import-workflow.ts`
- Modify: `frontend/app/features/organisation-data/use-organisation-import-workflow.test.tsx`
- Modify: `frontend/app/features/organisation-data/organisation-data-recovery.test.tsx`
- Modify: `frontend/app/features/organisation-data/confirmation-result.ts`

**Interfaces:**
- Consumes: Task 7 runner without adding organisation-specific branches to it.
- Produces: the existing `UseOrganisationImportWorkflowResult` public contract backed by shared transition mechanics.
- Retains: order-independent exact team-colour decision comparison and organisation confirmation-result persistence as domain functions.

- [ ] **Step 1: Add failing migration-focused tests**

Assert changed resolution/generation/return/revalidation responses adopt recovered server truth but return failure; indeterminate results require the current exact proof predicates; stale revalidation may prove either a replacement draft or replacement preview; confirmation-result cleanup runs through `onAdopt`.

- [ ] **Step 2: Run organisation hook tests and verify the new expectations fail**

Run: `cd frontend && npm test -- app/features/organisation-data/use-organisation-import-workflow.test.tsx app/features/organisation-data/organisation-data-recovery.test.tsx`

Expected: FAIL while the organisation hook still owns its separate `run`, `rediscover`, and `reconcile` implementation.

- [ ] **Step 3: Replace duplicated orchestration with the shared runner**

Keep only domain operations and proof predicates in the hook. Use `onAdopt` to retire in-memory or stored confirmation results when a draft or different preview supersedes the confirmed preview. Do not move `sameDecisions` or confirmation-result serialization into the kernel.

- [ ] **Step 4: Run all organisation workflow and recovery tests**

Run: `cd frontend && npm test -- app/features/import-workflow app/features/organisation-data/use-organisation-import-workflow.test.tsx app/features/organisation-data/organisation-data-recovery.test.tsx app/features/organisation-data/organisation-data-page.test.tsx`

Expected: PASS with no domain-local mounted, generation, or transition refs remaining.

- [ ] **Step 5: Commit**

```bash
git add frontend/app/features/import-workflow frontend/app/features/organisation-data
git commit -m "refactor: share organisation import transition runner"
```

### Task 9: Remove Obsolete Protocol Copies, Record the Decision, and Verify End to End

**Files:**
- Modify: `README.md:380-510`
- Modify: `docs/superpowers/specs/2026-11-06-organisation-json-import-export-design.md`
- Modify: `docs/superpowers/README.md`
- Create: `docs/adr/0012-share-import-workflow-protocol-kernel.md`
- Create: `src/test/java/com/jm/simpleorgchart/userimport/UserImportJourneyTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportJourneyTests.java`

**Interfaces:**
- Consumes: the completed shared backend/frontend contracts.
- Produces: current operational documentation and an ADR stating that protocol machinery is shared while domain engines stay separate.
- Produces: repository-wide absence of old route strings and removed wire fields.

- [ ] **Step 1: Update both backend journeys before documentation**

Cover draft upload/edit, preview generation, return to draft, stale revalidation, confirmation, identical replay after session loss, replacement upload, and the exact canonical envelopes. Include one assertion that every old route returns not found and one that `POST /api/imports/users/previews` is unmapped.

- [ ] **Step 2: Run the journeys and fix only contract integration defects**

Run: `./mvnw -Dtest='UserImportJourneyTests,OrganisationImportJourneyTests' test`

Expected: PASS through the canonical API with unchanged domain outcomes.

- [ ] **Step 3: Verify earlier tasks deleted every obsolete protocol copy and stale contract reference**

Run: `rg -n '/api/(user-import|organisation-import)|\"kind\":\"(DRAFT|PREVIEW)\"|revalidatable|UserImportStrongEtag|OrganisationImportStrongEtag|UserImportIdempotencyKey|OrganisationImportIdempotencyKey' src/main src/test frontend/app README.md`

Expected: no production contract/type matches. Historical design occurrences are retained only when their surrounding current-disposition note clearly marks them as superseded; any other match fails this step and must be assigned back to the task that owns the exact file.

- [ ] **Step 4: Update README, design history, and ADR**

Document the new route table, lowercase workflow envelopes, header-only ETags, status/code table, domain-specific `summary`, proof-based reconciliation, and exact confirmation retry tuple. Add a current-disposition note to the 2026-11-06 design and index this design/plan in `docs/superpowers/README.md`.

- [ ] **Step 5: Run full backend and frontend verification**

Run: `./mvnw test`

Expected: BUILD SUCCESS with all Java, component, database, journey, frontend lint, TypeScript, and Vitest checks passing.

Run: `cd frontend && npm run build`

Expected: React Router production build succeeds.

- [ ] **Step 6: Check the final diff for accidental compatibility code or schema changes**

Run: `git diff --check`

Expected: no whitespace errors.

Run: `git diff -- src/main/resources/db/migration/V1__initialise_db.sql`

Expected: no output; receipt tables are unchanged.

- [ ] **Step 7: Commit**

```bash
git add README.md docs/superpowers docs/adr/0012-share-import-workflow-protocol-kernel.md src/test/java/com/jm/simpleorgchart/userimport/UserImportJourneyTests.java src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportJourneyTests.java frontend
git commit -m "docs: record shared import workflow protocol"
```

---

## Final Review Gate

Before declaring the implementation complete:

- Confirm each design goal maps to a completed task and test.
- Compare public Java and TypeScript names across Tasks 1–8 for type/signature drift.
- Inspect both confirmation paths for receipt lookup before session access and no session marking on replay.
- Inspect both hook migrations for definitive-changed failure and proof-based indeterminate success.
- Verify no shared-kernel file imports CSV mapping, organisation document, team-colour, proposal, or domain review types.
- Run `git status --short` and report any unrelated or uncommitted user changes without modifying them.
