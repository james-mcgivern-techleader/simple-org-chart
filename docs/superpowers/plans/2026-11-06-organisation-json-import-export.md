# Organisation JSON Import and Export Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **Verification (2026-11-07):** The authenticated export/import journey, 227 organisation tests, and full suite passed (1,376 backend tests and 1,053 frontend tests, plus lint/type-check). The focused Surefire selector used was `-Dtest='com/jm/simpleorgchart/orgimport/*Tests'`; the original dotted wildcard below matched no tests. Production-browser inspection covered local OIDC/setup, entry navigation, heading focus, and Tab-to-file-input. The file-chooser tool stalled; upload/colour/stale/confirmation/download/narrow-layout manual checks remain unverified.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add an administrator-only, versioned JSON export and non-destructive organisation import with explicit team-colour decisions, reviewable previews, and atomic retry-safe confirmation.

**Architecture:** Build a dedicated `orgimport` backend and `organisation-data` frontend alongside the existing CSV workflow. JSON parsing, merge evaluation, workflow state, and confirmation remain organisation-specific; reuse established repository patterns for revisioned snapshots, strong ETags, session isolation, atomic writes, and idempotency without refactoring the CSV feature into a generic framework.

**Tech Stack:** Java 25, Spring Boot 4.1.1, Spring MVC/Security/Data JPA, Jackson 3 via Spring's `JsonMapper`, PostgreSQL 17/Flyway, React 19, TypeScript 6, React Router 7, Material UI 9, JUnit 5/AssertJ/MockMvc/Testcontainers, Vitest/Testing Library.

**Spec:** `docs/superpowers/specs/2026-11-06-organisation-json-import-export-design.md`

## Global Constraints

- Keep JSON import/export in a dedicated `orgimport` backend and `organisation-data` frontend; do not generalise or destabilise CSV import in v1.
- `orgVersion` is integer `1`; top-level arrays are named `teams`, `jobRoles`, and `people`.
- Export/import excludes entity UUIDs, onboarding state, OIDC identity data, setup state, revisions, receipts, tokens, and sessions.
- Import is a non-destructive merge: omitted teams, job roles, and people are never deleted.
- Team and job-role keys are stripped case-insensitive names; people and managers use normalized email addresses.
- Existing-person handling remains one import-wide `ERROR`, `SKIP`, or `REPLACE` policy, defaulting to `ERROR`.
- Every differing existing team colour requires `KEEP_CURRENT` or `USE_IMPORTED`; no implicit default is allowed.
- Colour swatches must always appear with the hex value and textual action; colour cannot be the only signal.
- Reject unknown properties and duplicate JSON keys; accept semantic entry errors into a reviewable invalid preview.
- Enforce 5,000,000 input bytes and at most 1,000 entries in each top-level array; do not accept compressed uploads.
- Apply effective changes in one transaction under `OrganisationWriteGuard`; a no-op does not advance the revision.
- Confirmation requires the accepted strong ETag and actor-scoped canonical UUID idempotency key and remains replayable after session loss.
- Do not add dependencies unless the pinned Spring/Jackson/frontend stack cannot meet a demonstrated requirement.
- Do not log or persist imported names, emails, colours, JSON values, raw document bytes, or complete proposals outside the HTTP session.

## Review Focus

- A duplicate JSON key or unknown nested property must reject upload without replacing the actor's existing usable workflow; covered in Task 1 parser tests and Task 5 component tests.
- Normalization collisions such as `" Engineering "` and `"engineering"`, or case-variant emails, must become stable review issues rather than selecting an arbitrary record; covered in Task 3 evaluator tests.
- A team colour changed after a decision was displayed must invalidate that decision and return stale regeneration to a draft; covered in Task 6 concurrency tests.
- Reimporting an unchanged export must confirm as a no-op without dirtying entities or advancing the organisation revision, while still replaying the receipt; covered in Task 7 component tests.
- Export with a temporarily provisioned user lacking a job role must return only the count, and no identity-link field may appear in any successful export; covered in Task 2 API tests.

---

### Task 1: Strict Versioned JSON Boundary

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationDocumentV1.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportIssueCode.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportIssue.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationJsonParseResult.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationJsonParser.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationJsonParserTests.java`

**Interfaces:**
- Produces: `OrganisationDocumentV1(int orgVersion, List<TeamEntry> teams, List<JobRoleEntry> jobRoles, List<PersonEntry> people)` with nested records matching the spec's exact property names.
- Produces: `sealed interface OrganisationJsonParseResult` with `Accepted(OrganisationDocumentV1 document)` and `Rejected(List<OrganisationImportIssue> issues)`.
- Produces: `OrganisationJsonParseResult OrganisationJsonParser.parse(byte[] source)`.
- Produces: issues with stable `OrganisationImportIssueCode code`, nullable JSON Pointer `String location`, and the code-owned safe message; issue objects never echo source values.

- [ ] **Step 1: Write failing parser contract tests**

Add tests named `parsesVersionOneDocument`, `rejectsMalformedJson`, `rejectsDuplicateObjectKey`, `rejectsUnknownNestedProperty`, `rejectsWrongJsonType`, `rejectsUnsupportedVersion`, `handlesOrRejectsUtf8ByteOrderMarkDeterministically`, `rejectsMoreThanFiveMillionBytes`, and `rejectsMoreThanOneThousandEntriesPerArray`. Assert exact `orgVersion`, field/null preservation, stable codes, and JSON Pointer locations where available.

- [ ] **Step 2: Run the parser tests and verify RED**

Run: `./mvnw -Dtest=OrganisationJsonParserTests test`

Expected: FAIL because the `orgimport` contract and parser do not exist.

- [ ] **Step 3: Implement the bounded structural parser**

Use the Spring-provided Jackson 3 `JsonMapper`; enable strict duplicate detection and fail on unknown properties. Check byte count before parsing, require an object root and exact integer version `1`, and distinguish document-fatal structure/type/version/limit failures from nullable or blank entry values that later semantic validation must review.

- [ ] **Step 4: Add reviewability regression tests**

Add `acceptsStructurallyReadableEntriesWithMissingRequiredValues` and `acceptsStructurallyReadableEntriesWithBlankOrInvalidDomainValues`. Assert parsing returns `Accepted` so Task 3 can attach semantic issues.

- [ ] **Step 5: Run the parser tests and verify GREEN**

Run: `./mvnw -Dtest=OrganisationJsonParserTests test`

Expected: PASS.

- [ ] **Step 6: Commit the JSON boundary**

```bash
git add src/main/java/com/jm/simpleorgchart/orgimport src/test/java/com/jm/simpleorgchart/orgimport/OrganisationJsonParserTests.java
git commit -m "feat: add strict organisation JSON contract"
```

### Task 2: Revisioned Snapshot and Deterministic Export

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationDataSnapshot.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/RevisionedOrganisationDataSnapshot.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationDataSnapshotReader.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationExportDocumentFactory.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationExportService.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationExportController.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationDataAudit.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationExportError.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationExportIncompleteProfilesException.java`
- Modify: `src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationDataSnapshotReaderTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationExportDocumentFactoryTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationExportControllerTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationExportApiComponentTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationDataAuditTests.java`

**Interfaces:**
- Produces: immutable snapshot records `PersonSnapshot`, `TeamSnapshot`, and `JobRoleSnapshot` carrying domain IDs internally, portable values, roles, and onboarding/job-role presence; identity links are absent by construction.
- Produces: `RevisionedOrganisationDataSnapshot OrganisationDataSnapshotReader.read()` and `long currentRevision()` using the existing application-setup snapshot/revision queries.
- Consumes: `OrganisationDocumentV1` from Task 1.
- Produces: `OrganisationDocumentV1 OrganisationExportDocumentFactory.create(OrganisationDataSnapshot snapshot)` sorted by case-insensitive catalogue name and normalized email.
- Produces: `byte[] OrganisationExportService.export()` with pretty JSON and one trailing newline.
- Produces: administrator-only `GET /api/organisation-export` with `application/json; charset=UTF-8`, `Content-Disposition: attachment`, and `Cache-Control: no-store`.
- Produces: `OrganisationDataAudit` methods for privacy-safe export/import event logging using only outcome, stable issue code, duration, and aggregate counts; later tasks add callers without changing this privacy contract.

- [ ] **Step 1: Write failing snapshot and export-mapping tests**

Assert the reader captures one coherent revision and all users/teams/job roles; the factory outputs lowercase colours, explicit nullable person fields, deterministic ordering, `administrator`, and no UUID/onboarding/identity/revision property.

- [ ] **Step 2: Run the focused tests and verify RED**

Run: `./mvnw -Dtest='OrganisationDataSnapshotReaderTests,OrganisationExportDocumentFactoryTests' test`

Expected: FAIL because the snapshot/export types do not exist.

- [ ] **Step 3: Implement the snapshot reader and pure export mapper**

Follow `UserImportSnapshotReader`'s transaction and ordering pattern, but keep the new model free of CSV terminology. Throw `OrganisationExportIncompleteProfilesException(int incompleteCount)` before serialization when any person has no job role.

- [ ] **Step 4: Write failing controller and API tests**

Cover administrator success headers and filename, anonymous `401`, non-admin `403`, incomplete-profile `409 ORGANISATION_EXPORT_INCOMPLETE_PROFILES` with count only, completed-setup enforcement, stable pretty output, aggregate audit output, and the review-focus assertion that an attached `user_identity` never changes or appears in bytes or logs.

- [ ] **Step 5: Implement export serialization, controller, and error mapping**

Use a UTC clock for filename generation (`simple-org-chart-YYYY-MM-DDTHHmmssZ.json`). Add a typed API error body containing `incompleteProfiles` for the `409`; do not list affected people.

- [ ] **Step 6: Run export tests and verify GREEN**

Run: `./mvnw -Dtest='OrganisationDataSnapshotReaderTests,OrganisationExportDocumentFactoryTests,OrganisationExportControllerTests,OrganisationExportApiComponentTests,OrganisationDataAuditTests' test`

Expected: PASS.

- [ ] **Step 7: Commit deterministic export**

```bash
git add src/main/java/com/jm/simpleorgchart/orgimport src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java src/test/java/com/jm/simpleorgchart/orgimport
git commit -m "feat: export portable organisation JSON"
```

### Task 3: Semantic Validation and Catalogue Merge Planning

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationDocumentValidator.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/TeamColourResolution.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/TeamColourConflict.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportReference.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/ProposedOrganisationTeam.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/ProposedOrganisationJobRole.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationCataloguePlan.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationCatalogueMergePlanner.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationDocumentValidatorTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationCatalogueMergePlannerTests.java`

**Interfaces:**
- Consumes: parsed `OrganisationDocumentV1` and `OrganisationDataSnapshot` from Tasks 1-2.
- Produces: `List<OrganisationImportIssue> OrganisationDocumentValidator.validate(OrganisationDocumentV1 document)` for required/blank/length/email/colour/duplicate semantic problems.
- Produces: `TeamColourResolution { KEEP_CURRENT, USE_IMPORTED }`.
- Produces: `OrganisationCataloguePlan OrganisationCatalogueMergePlanner.plan(OrganisationDocumentV1 document, OrganisationDataSnapshot snapshot, Map<String, TeamColourResolution> resolutions)` containing creates, reuses, colour updates, conflicts, and catalogue issues.
- Resolution-map keys are stripped lowercase team names; a saved resolution is accepted only when the conflict's team name, current colour, and imported colour are the same values the draft captured.

- [ ] **Step 1: Write failing semantic-validator tests**

Cover missing required item properties, invalid `#rrggbb`, overlong values, invalid email, normalized duplicate teams/job roles/emails, and the review-focus variants `" Engineering "`/`"engineering"` and case-variant emails. Assert stable issue codes and exact JSON Pointer locations.

- [ ] **Step 2: Run validator tests and verify RED**

Run: `./mvnw -Dtest=OrganisationDocumentValidatorTests test`

Expected: FAIL because semantic validation does not exist.

- [ ] **Step 3: Implement semantic normalization and validation**

Use `Locale.ROOT`, `EmailAddress.of`, current domain length limits, and canonical lowercase colours. Keep validation pure and accumulate all safely discoverable issues instead of stopping at the first bad entry.

- [ ] **Step 4: Write failing catalogue-planner tests**

Cover create/reuse, unused declared catalogues, same-colour no-op, unresolved differing colour, both explicit resolutions, preserved existing spelling, missing referenced team/job role, and a resolution whose captured colour pair changed.

- [ ] **Step 5: Implement catalogue planning**

Represent existing references by UUID and proposed references by normalized portable key. Never generate database IDs in the planner. Invalid entries may contribute issues but cannot contribute creates or conflicts.

- [ ] **Step 6: Run catalogue tests and verify GREEN**

Run: `./mvnw -Dtest='OrganisationDocumentValidatorTests,OrganisationCatalogueMergePlannerTests' test`

Expected: PASS.

- [ ] **Step 7: Commit semantic and catalogue planning**

```bash
git add src/main/java/com/jm/simpleorgchart/orgimport src/test/java/com/jm/simpleorgchart/orgimport
git commit -m "feat: plan organisation catalogue merges"
```

### Task 4: Complete People Merge Engine and Review Projection

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationExistingEmailStrategy.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationPersonAction.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/ProposedOrganisationPerson.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportProposal.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportEvaluation.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportEngine.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportProposalIntegrityValidator.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportReviewFactory.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportEngineTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportProposalIntegrityValidatorTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportReviewFactoryTests.java`

**Interfaces:**
- Produces: `OrganisationExistingEmailStrategy { ERROR, SKIP, REPLACE }`.
- Produces: `OrganisationImportEvaluation OrganisationImportEngine.evaluate(UUID actorId, OrganisationDocumentV1 document, OrganisationExistingEmailStrategy strategy, Map<String, TeamColourResolution> resolutions, RevisionedOrganisationDataSnapshot snapshot)`.
- Accepted evaluation carries an immutable `OrganisationImportProposal`; rejected evaluation carries all stable issues and every safely interpretable catalogue/person review row.
- Proposal explicitly lists new teams, team-colour updates, new job roles, new people, effective person replacements, skipped people, and the complete expected affected state.
- Integrity validator exposes `void validate(OrganisationImportProposal proposal)` and throws a fixed internal exception without source data.

- [ ] **Step 1: Write failing people-merge tests**

Cover new people, imported and existing manager references, `ERROR`/`SKIP`/`REPLACE`, explicit null clearing under replacement, effective no-change replacement, unresolved manager, self-manager, cycle, actor self-demotion, last-administrator removal, and an administrator added by the document.

- [ ] **Step 2: Run engine tests and verify RED**

Run: `./mvnw -Dtest=OrganisationImportEngineTests test`

Expected: FAIL because the engine does not exist.

- [ ] **Step 3: Implement pure full-state evaluation**

Resolve people by normalized email, apply catalogue references from Task 3, build the proposed reporting graph, and compare effective values without mutating entities. Preserve omitted target records in the proposed organisation.

- [ ] **Step 4: Write failing integrity and review tests**

Assert malformed/tampered proposal references, duplicate IDs/keys, missing catalogue links, invalid manager graphs, and count mismatches are rejected. Assert review rows expose JSON index/location, resolved values, action, overwrite fields, and safe issues without echoing raw invalid input in top-level messages.

- [ ] **Step 5: Implement independent proposal integrity validation and review projection**

Do not call the engine from the integrity validator. The confirmation boundary must be able to reject a corrupted session proposal independently.

- [ ] **Step 6: Run engine, integrity, and review tests and verify GREEN**

Run: `./mvnw -Dtest='OrganisationImportEngineTests,OrganisationImportProposalIntegrityValidatorTests,OrganisationImportReviewFactoryTests' test`

Expected: PASS.

- [ ] **Step 7: Commit the pure organisation import engine**

```bash
git add src/main/java/com/jm/simpleorgchart/orgimport src/test/java/com/jm/simpleorgchart/orgimport
git commit -m "feat: evaluate organisation JSON merges"
```

### Task 5: Session Draft, Upload, and Colour-Resolution APIs

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/StoredOrganisationImportWorkflow.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/StoredOrganisationImportDraft.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/StoredOrganisationImportPreview.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportWorkflowSession.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportStrongEtag.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportDraftEtag.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportDraftView.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportDraftResponse.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportDraftResponseFactory.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportDraftService.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportDraftController.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportWorkflowController.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportDraftNotFoundException.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportDraftChangedException.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportIfMatchRequiredException.java`
- Create: `src/main/java/com/jm/simpleorgchart/api/ImportEmptyBodyRoute.java`
- Create: `src/main/java/com/jm/simpleorgchart/api/ImportEmptyBodyCsrfTokenRequestHandler.java`
- Delete: `src/main/java/com/jm/simpleorgchart/userimport/UserImportEmptyBodyRoute.java`
- Delete: `src/main/java/com/jm/simpleorgchart/userimport/UserImportEmptyBodyCsrfTokenRequestHandler.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationBoundaryFilter.java`
- Modify: `src/main/java/com/jm/simpleorgchart/auth/SecurityConfiguration.java`
- Modify: `src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportWorkflowSessionTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportDraftServiceTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportDraftControllerTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportDraftApiComponentTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/api/ImportEmptyBodyCsrfTokenRequestHandlerTests.java`
- Delete: `src/test/java/com/jm/simpleorgchart/userimport/UserImportEmptyBodyCsrfTokenRequestHandlerTests.java`

**Interfaces:**
- Produces: session-scoped sealed workflow values bound to `actorId`, with one current draft or preview independent of `UserImportWorkflowSession`.
- Produces: `OrganisationImportStrongEtag.parse(String)` as the single strict strong-ETag parser used by draft and preview preconditions; weak, wildcard, blank, malformed, and repeated values are invalid.
- Produces: shared `ImportEmptyBodyRoute` metadata for user-import and organisation-import transition/confirmation paths, including workflow owner, fixed invalid-body message, and whether the route is a confirmation. `ImportEmptyBodyCsrfTokenRequestHandler` requires the CSRF header on every registered empty-body route; each confirmation boundary filter handles only its own workflow owner.
- `POST /api/organisation-import-drafts` consumes exactly one `file` and one JSON `settings` part containing `{ "existingEmailStrategy": "ERROR" }`.
- `PUT /api/organisation-import-drafts/{draftId}/resolutions` consumes `{ "existingEmailStrategy": "...", "teamColourDecisions": [{ "teamName": "Engineering", "currentColour": "#2563eb", "importedColour": "#4f46e5", "resolution": "KEEP_CURRENT" }] }` and requires `If-Match`.
- Draft response fields are `id`, `etag`, `existingEmailStrategy`, `capturedOrganisationRevision`, `issues`, `teamColourConflicts`, `teamColourDecisions`, and `resolutionsComplete`.
- Conflict response fields are `teamName`, `currentColour`, and `importedColour`; decisions repeat that tuple plus `resolution` so stale pairs cannot be silently reused.
- `GET /api/organisation-import-workflow` returns `204` or `{ "kind": "DRAFT", "draft": ... }` initially; Task 6 adds preview representation.

- [ ] **Step 1: Write failing session and draft-service tests**

Cover actor isolation, immutable copies, one workflow per actor/session, UUIDv7 IDs, ETag changes after saved settings, late compare-and-replace rejection, structurally fatal upload preserving the prior workflow, semantically invalid upload creating a draft, raw-byte disposal, required explicit resolution for every valid conflict, and audit events that contain counts/codes but no document values.

- [ ] **Step 2: Run service tests and verify RED**

Run: `./mvnw -Dtest='OrganisationImportWorkflowSessionTests,OrganisationImportDraftServiceTests' test`

Expected: FAIL because workflow state and draft services do not exist.

- [ ] **Step 3: Implement session state, draft ETags, and services**

Follow the current user-import compare-and-replace conventions. Compute draft ETags from actor-independent representation data plus draft version; never serialize the parsed source into an ETag or log it.

- [ ] **Step 4: Write failing controller and component tests**

Cover exact multipart parts, administrator-only access, CSRF, 5 MB request boundary, wrong MIME tolerance, anonymous/foreign IDs, canonical UUID parsing, missing/malformed/repeated `If-Match`, unknown decisions, duplicate decisions, colour-pair drift, `304` handling, and the review-focus case where fatal upload does not replace a usable draft.

- [ ] **Step 5: Write the failing shared empty-body CSRF regression tests**

Move the existing handler coverage to the shared API package and assert that all existing user-import routes retain header-only CSRF behavior while organisation draft-preview, preview-draft, revalidation, and confirmation routes receive the same protection. Assert unrelated requests retain the normal SPA handler behavior.

- [ ] **Step 6: Implement draft/workflow controllers, shared empty-body routing, and typed API errors**

Use the same authorization expression and error-envelope conventions as user import. Return `201 Location + ETag` for upload, `200 + ETag` for resolution updates, `404` for missing/foreign/superseded IDs, `409` for changed drafts, `412` only where the accepted precondition no longer represents current organisation state, and `428` for missing `If-Match`. Record upload outcomes, stable issue codes, and aggregate colour-decision counts through `OrganisationDataAudit`.

- [ ] **Step 7: Run all draft and boundary tests and verify GREEN**

Run: `./mvnw -Dtest='OrganisationImportWorkflowSessionTests,OrganisationImportDraftServiceTests,OrganisationImportDraftControllerTests,OrganisationImportDraftApiComponentTests,ImportEmptyBodyCsrfTokenRequestHandlerTests,UserImportConfirmationBoundaryFilterTests' test`

Expected: PASS.

- [ ] **Step 8: Commit resumable organisation-import drafts**

```bash
git add src/main/java/com/jm/simpleorgchart/orgimport src/main/java/com/jm/simpleorgchart/api src/main/java/com/jm/simpleorgchart/auth/SecurityConfiguration.java src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationBoundaryFilter.java src/test/java/com/jm/simpleorgchart/orgimport src/test/java/com/jm/simpleorgchart/api src/test/java/com/jm/simpleorgchart/userimport
git commit -m "feat: add organisation import drafts"
```

### Task 6: Immutable Preview, Review, and Revalidation APIs

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewEtag.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewView.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewResponse.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewResponseFactory.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewService.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportDraftPreviewController.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewController.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewDraftController.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewNotFoundException.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewChangedException.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewNotConfirmableException.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportWorkflowController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewServiceTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewResponseFactoryTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewControllerTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewApiComponentTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewConcurrencyTests.java`

**Interfaces:**
- `POST /api/organisation-import-drafts/{draftId}/previews` requires current draft `If-Match` and an empty body.
- Preview response fields are `id`, `etag`, `valid`, `stale`, `confirmable`, `confirmed`, `revalidatable`, `capturedOrganisationRevision`, `currentOrganisationRevision`, `issues`, `catalogues`, `people`, and `summary`.
- Catalogue review contains `newTeams`, `recolouredTeams` with before/after colours, `reusedTeams`, `newJobRoles`, and `reusedJobRoles`.
- Person rows contain `sourceIndex`, resolved portable fields, `action`, `overwriteFields`, and issues; summary contains exact declared/create/replace/no-change/skip/invalid/new/recoloured/reused counts and proposed administrator count.
- `sourceIndex` is the zero-based JSON array index and matches `/people/{sourceIndex}` issue pointers; the UI labels it as one-based **Person {sourceIndex + 1}**.
- `POST /api/organisation-import-previews/{previewId}/drafts` requires the preview `If-Match`, an empty body, and returns a replacement draft.
- `POST /api/organisation-import-previews/{previewId}/revalidations` requires the preview `If-Match`, an empty body, and returns `{ kind: "DRAFT", draft: ... }` when decisions need attention or `{ kind: "PREVIEW", preview: ... }` otherwise.

- [ ] **Step 1: Write failing preview-service and response tests**

Cover valid and invalid immutable previews, unresolved decisions blocking preview creation with `422` plus current draft, complete semantic issues remaining reviewable, ETag dependence on current revision and confirmed state, confirmability, all summary counts, safe issue projection, and preview-to-draft preservation of document/policy/unchanged decisions.

- [ ] **Step 2: Run focused tests and verify RED**

Run: `./mvnw -Dtest='OrganisationImportPreviewServiceTests,OrganisationImportPreviewResponseFactoryTests' test`

Expected: FAIL because preview services and responses do not exist.

- [ ] **Step 3: Implement immutable preview transitions and response mapping**

Create a new UUIDv7 and atomically supersede the prior workflow on every successful transition. Old IDs must immediately become inaccessible and non-confirmable.

- [ ] **Step 4: Write failing controller and concurrency tests**

Cover authorization, CSRF, exact empty bodies, `If-Match`, `304`, stale GET, invalid non-confirmability, transition races, stale revalidation, privacy-safe stale/regeneration audit logging through `OrganisationDataAudit`, and the review-focus sequence where a current team colour changes after the saved decision: regeneration must return a draft with that decision removed.

- [ ] **Step 5: Implement preview, return-to-draft, and discriminated revalidation controllers**

Preserve decisions only when normalized team name, captured current colour, and imported colour all remain unchanged. A revalidation compare-and-replace failure must not overwrite a later upload or transition.

- [ ] **Step 6: Run preview tests and verify GREEN**

Run: `./mvnw -Dtest='OrganisationImportPreviewServiceTests,OrganisationImportPreviewResponseFactoryTests,OrganisationImportPreviewControllerTests,OrganisationImportPreviewApiComponentTests,OrganisationImportPreviewConcurrencyTests' test`

Expected: PASS.

- [ ] **Step 7: Commit preview and review APIs**

```bash
git add src/main/java/com/jm/simpleorgchart/orgimport src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java src/test/java/com/jm/simpleorgchart/orgimport
git commit -m "feat: preview organisation JSON imports"
```

### Task 7: Atomic Confirmation and Durable Replay

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationReceiptId.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationReceipt.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationReceiptRepository.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportIdempotencyKey.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationFingerprint.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationCommand.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationResult.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationApplier.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationService.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationAudit.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/AppliedOrganisationImportValidator.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationBoundaryFilter.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationPreconditionException.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportIdempotencyKeyReusedException.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportAlreadyConfirmedException.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationFailedException.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/auth/SecurityConfiguration.java`
- Modify: `src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java`
- Modify: `src/main/resources/db/migration/V1__initialise_db.sql`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationReceiptRepositoryTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationApplierTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationServiceTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationApiComponentTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationConcurrencyTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationRestartTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationBoundaryTests.java`

**Interfaces:**
- `POST /api/organisation-import-previews/{previewId}/confirmation` requires an empty body, strong `If-Match`, and canonical UUID `Idempotency-Key`.
- Success response fields are `previewId`, `createdPeople`, `updatedPeople`, `createdTeams`, `recolouredTeams`, `createdJobRoles`, and `organisationRevision`.
- Receipt key is `(actorId, idempotencyKey)`; `previewId` is independently unique; fingerprint version binds preview ID and accepted ETag.
- `OrganisationImportConfirmationResult OrganisationImportConfirmationService.confirm(UUID actorId, UUID previewId, OrganisationImportIdempotencyKey key, OrganisationImportStrongEtag ifMatch)`.
- `AppliedOrganisationImportValidator.validate(OrganisationImportProposal proposal, AppliedReferences references, OrganisationDataSnapshot actual)` independently verifies the persisted affected state and preservation of omitted records.

- [ ] **Step 1: Write failing receipt repository and value tests**

Cover composite uniqueness, preview uniqueness, fingerprint equality, canonical lowercase UUID parsing, malformed/repeated headers, and persisted result reconstruction without source data.

- [ ] **Step 2: Add the dedicated receipt table to the fresh-install baseline**

Add `organisation_import_confirmation_receipt` to `V1__initialise_db.sql` with non-negative count/revision checks, 32-byte fingerprint check, `(actor_id, idempotency_key)` primary key, unique `preview_id`, and `created_at TIMESTAMPTZ`.

- [ ] **Step 3: Implement receipt values/repository and verify repository tests GREEN**

Run: `./mvnw -Dtest=OrganisationImportConfirmationReceiptRepositoryTests test`

Expected: PASS.

- [ ] **Step 4: Write failing applier tests**

Cover create ordering, team recolour, job roles, people without managers then manager assignment, effective replacement only, identity-link preservation, proposal-integrity rejection, applied-state mismatch, injected rollback at every phase, and one revision advancement for a changing transaction.

- [ ] **Step 5: Implement the transactional applier**

Lock `OrganisationWriteGuard` first, recheck revision/ETag/proposal, create catalogues, update colours, create people, flush, apply managers/replacements, project and validate actual state, mark changed once, and save the receipt in the same transaction.

- [ ] **Step 6: Write failing service, API, restart, and concurrency tests**

Cover initial success, duplicate submission, identical replay after session loss/restart, key reuse conflict, preview reuse under a second key, stale revision, changed ETag, missing/foreign/already-confirmed preview, fixed `500` envelope, audit logs with codes/counts only, and boundary rejection before service invocation.

- [ ] **Step 7: Add the review-focus no-op round-trip test**

Export a complete fixture, upload/evaluate it against the same fixture, confirm it, and assert zero effective counts, unchanged entity row versions, unchanged organisation revision, a durable receipt, and identical replay after clearing the session.

- [ ] **Step 8: Implement service, controller confirmation route, audit, boundary filter, and errors**

Place the organisation confirmation boundary filter alongside the existing user-import filter without broadening either route. Reuse the established empty-body CSRF handler where it already applies generically.

- [ ] **Step 9: Run all confirmation tests and verify GREEN**

Run: `./mvnw -Dtest='OrganisationImportConfirmationReceiptRepositoryTests,OrganisationImportConfirmationApplierTests,OrganisationImportConfirmationServiceTests,OrganisationImportConfirmationApiComponentTests,OrganisationImportConfirmationConcurrencyTests,OrganisationImportConfirmationRestartTests,OrganisationImportConfirmationBoundaryTests' test`

Expected: PASS.

- [ ] **Step 10: Commit atomic confirmation**

```bash
git add src/main/java/com/jm/simpleorgchart/orgimport src/main/java/com/jm/simpleorgchart/auth/SecurityConfiguration.java src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java src/main/resources/db/migration/V1__initialise_db.sql src/test/java/com/jm/simpleorgchart/orgimport
git commit -m "feat: confirm organisation imports atomically"
```

### Task 8: Frontend Contract, API Client, and Workflow State

**Files:**
- Create: `frontend/app/features/organisation-data/model.ts`
- Create: `frontend/app/features/organisation-data/model.test.ts`
- Create: `frontend/app/features/organisation-data/api.ts`
- Create: `frontend/app/features/organisation-data/api.test.ts`
- Create: `frontend/app/features/organisation-data/pending-confirmation.ts`
- Create: `frontend/app/features/organisation-data/pending-confirmation.test.ts`
- Create: `frontend/app/features/organisation-data/use-organisation-import-workflow.ts`
- Create: `frontend/app/features/organisation-data/use-organisation-import-workflow.test.tsx`

**Interfaces:**
- Produces exact TypeScript discriminated unions for empty/draft/preview workflow and revalidation's draft-or-preview result.
- Produces strict decoders for all Task 5-7 responses; decoders reject missing/extra-invalid fields, mismatched body/header ETags, bad counts, and unknown enum values.
- Produces API functions `exportOrganisation`, `loadOrganisationImportWorkflow`, `createOrganisationImportDraft`, `updateOrganisationImportResolutions`, `generateOrganisationImportPreview`, `returnOrganisationPreviewToDraft`, `revalidateOrganisationImportPreview`, and `confirmOrganisationImportPreview`.
- Produces `useOrganisationImportWorkflow()` with stale-response suppression and durable `sessionStorage` confirmation tuple `{ previewId, etag, idempotencyKey }`.

- [ ] **Step 1: Write failing decoder and API tests**

Cover every response kind, exact ETag agreement, `204`, upload-fatal issues, changed/stale/not-confirmable/key-reused errors, discriminated revalidation, export Blob/filename handling, and indeterminate `5xx`/network results.

- [ ] **Step 2: Run frontend contract tests and verify RED**

Run: `cd frontend && npm test -- app/features/organisation-data/model.test.ts app/features/organisation-data/api.test.ts`

Expected: FAIL because the frontend feature does not exist.

- [ ] **Step 3: Implement strict frontend models and API functions**

Use the shared authenticated `ApiRequest`; never trust `Content-Disposition` as a filesystem path. Default the download filename safely when the header is missing or invalid.

- [ ] **Step 4: Write failing workflow-hook and pending-confirmation tests**

Cover initial load, actor/session empty state, upload and mutation states, late response suppression, stale regeneration returning either kind, exact idempotency tuple reuse after an indeterminate result, successful cleanup, and unmount safety.

- [ ] **Step 5: Implement pending confirmation and workflow hook**

Match the proven user-import recovery semantics while using independent `organisation-import.*` storage keys so the two workflows can coexist.

- [ ] **Step 6: Run frontend state tests and verify GREEN**

Run: `cd frontend && npm test -- app/features/organisation-data`

Expected: PASS for the model, API, pending-confirmation, and hook tests.

- [ ] **Step 7: Commit the frontend organisation-data client**

```bash
git add frontend/app/features/organisation-data
git commit -m "feat: add organisation import client state"
```

### Task 9: Organisation Data Entry, Upload, and Colour Decisions

**Files:**
- Create: `frontend/app/features/organisation-data/organisation-data-page.tsx`
- Create: `frontend/app/features/organisation-data/organisation-data-page.test.tsx`
- Create: `frontend/app/features/organisation-data/organisation-import-stepper.tsx`
- Create: `frontend/app/features/organisation-data/organisation-import-upload.tsx`
- Create: `frontend/app/features/organisation-data/organisation-import-upload.test.tsx`
- Create: `frontend/app/features/organisation-data/team-colour-resolution-step.tsx`
- Create: `frontend/app/features/organisation-data/team-colour-resolution-step.test.tsx`
- Create: `frontend/app/routes/organisation-data.tsx`
- Modify: `frontend/app/routes.ts`
- Modify: `frontend/app/routes/home.tsx`
- Modify: `frontend/app/routes/home.test.tsx`

**Interfaces:**
- Adds administrator-only `/organisation-data` route and **Organisation data** link in Home's Administration section; no primary-navigation item.
- Entry screen has **Export JSON** and **Choose JSON file** sections with the approved identity-exclusion and non-deletion copy.
- Upload accepts one file and selects `ERROR`/`SKIP`/`REPLACE`, default `ERROR`.
- Colour step renders each conflict with team name, current/imported radio choices, visible swatches, exact hex values, and bulk **Keep all current**/**Use all imported** actions.

- [ ] **Step 1: Write failing route, entry, and export tests**

Assert the Home link is admin-only, route is protected through `AdminOnly`, explanatory copy is present, export starts a download with the API-provided safe filename, and failures are visible without navigation loss.

- [ ] **Step 2: Run entry tests and verify RED**

Run: `cd frontend && npm test -- app/routes/home.test.tsx app/features/organisation-data/organisation-data-page.test.tsx`

Expected: FAIL because the route and page do not exist.

- [ ] **Step 3: Implement route, entry screen, and export action**

Use existing `PageHeader`, admin boundary, responsive `Stack`, alerts, and button conventions. Keep export and import visually separate as approved in the mockup.

- [ ] **Step 4: Write failing upload and colour-resolution tests**

Cover default strategy, one-file selection, replace-current-workflow warning, fatal upload issues, refresh-resumed draft, conditional colour step, no default radio selection, keyboard selection, bulk actions populating every row, continue disabled until complete, and stale save feedback.

- [ ] **Step 5: Add the approved swatch accessibility assertions**

For both current and imported choices assert a visible square uses the normalized colour, while the same label contains the action text and exact hex string. Assert tests do not locate a choice by colour alone.

- [ ] **Step 6: Implement upload, stepper, and team-colour resolution**

Treat browser extension/MIME checks as guidance only; send the selected file and let the server decide. After save, generate the preview only from the returned current draft ETag.

- [ ] **Step 7: Run entry/upload/colour tests and verify GREEN**

Run: `cd frontend && npm test -- app/routes/home.test.tsx app/features/organisation-data`

Expected: PASS for the implemented entry, upload, and colour steps.

- [ ] **Step 8: Commit the administrator entry and conflict UI**

```bash
git add frontend/app/routes.ts frontend/app/routes/home.tsx frontend/app/routes/home.test.tsx frontend/app/routes/organisation-data.tsx frontend/app/features/organisation-data
git commit -m "feat: add organisation data import setup"
```

### Task 10: Catalogue/People Review, Confirmation, and Summary UI

**Files:**
- Create: `frontend/app/features/organisation-data/organisation-catalogue-review.tsx`
- Create: `frontend/app/features/organisation-data/organisation-catalogue-review.test.tsx`
- Create: `frontend/app/features/organisation-data/organisation-people-review.tsx`
- Create: `frontend/app/features/organisation-data/organisation-people-review.test.tsx`
- Create: `frontend/app/features/organisation-data/organisation-import-confirm.tsx`
- Create: `frontend/app/features/organisation-data/organisation-import-confirm.test.tsx`
- Create: `frontend/app/features/organisation-data/organisation-import-summary.tsx`
- Create: `frontend/app/features/organisation-data/organisation-import-summary.test.tsx`
- Create: `frontend/app/features/organisation-data/organisation-import-stale-alert.tsx`
- Modify: `frontend/app/features/organisation-data/organisation-data-page.tsx`
- Modify: `frontend/app/features/organisation-data/organisation-data-page.test.tsx`

**Interfaces:**
- Catalogue review shows new/reused/recoloured teams with swatch+hex before/after and new/reused job roles.
- People review exposes All and Errors-only views with create/replace/no-change/skip/invalid labels, overwrite fields, resolved relationships, and persistent whole-organisation issues.
- Confirm shows all summary counts and enables **Import organisation data** only for current valid confirmable previews.
- Stale alert triggers discriminated regeneration and routes to colour decisions or fresh review accordingly.
- Summary shows committed counts/revision plus preview-derived no-change/skip counts and links to org chart, people, teams, and job roles.

- [ ] **Step 1: Write failing catalogue and people review tests**

Cover conditional catalogue-step omission, every catalogue action, colour before/after labels and swatches, person filters, non-colour status labels, overwrite fields, no inline edits, global issues, replace-JSON action, and change-colour-decisions transition.

- [ ] **Step 2: Run review tests and verify RED**

Run: `cd frontend && npm test -- app/features/organisation-data/organisation-catalogue-review.test.tsx app/features/organisation-data/organisation-people-review.test.tsx`

Expected: FAIL because review components do not exist.

- [ ] **Step 3: Implement catalogue and people review components**

Use semantic tables with reachable rows and existing Material UI responsive patterns. Never make swatch colour or warning colour the only state indicator.

- [ ] **Step 4: Write failing confirm, stale, recovery, and summary tests**

Cover invalid and stale disabled states, complete count/warning copy, duplicate-submit prevention, persisted idempotency tuple, indeterminate retry with the same tuple, replay after workflow loss, regeneration to either draft or preview, confirmed refresh, and import-another reset.

- [ ] **Step 5: Implement confirm, stale routing, recovery, and summary**

Move focus to each new step heading and use appropriate live regions for mutation results. Clamp any session-stored navigation step to the workflow representation returned by the server.

- [ ] **Step 6: Run all organisation-data frontend tests and verify GREEN**

Run: `cd frontend && npm test -- app/features/organisation-data app/routes/home.test.tsx`

Expected: PASS.

- [ ] **Step 7: Commit the complete organisation import UI**

```bash
git add frontend/app/features/organisation-data frontend/app/routes
git commit -m "feat: review and confirm organisation imports"
```

### Task 11: Public Documentation and End-to-End Verification

**Files:**
- Modify: `README.md`
- Modify: `docs/superpowers/README.md`
- Test: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportJourneyTests.java`

**Interfaces:**
- Documents the exact v1 JSON contract, field nullability, bounds, deterministic export, identity exclusions, non-deletion, matching rules, colour decisions, existing-email policy, workflow endpoints, staleness, and retry-safe confirmation.
- Adds the design and implementation plan to the project-history index with plan status `Implemented` only after the full feature is verified.

- [ ] **Step 1: Write the failing full journey component test**

Exercise authenticated admin export, reimport as no-op, a second import with one new/recoloured/replaced item of each relevant type, preview review counts, confirmation, identity-link preservation, resulting revision, and receipt replay.

- [ ] **Step 2: Run the journey test and verify RED if any integration gap remains**

Run: `./mvnw -Dtest=OrganisationImportJourneyTests test`

Expected: PASS only when Tasks 1-10 integrate correctly; otherwise use the first observed contract mismatch to repair the owning task before continuing.

- [ ] **Step 3: Update README and project-history documentation**

Include one canonical JSON example and endpoint table. State plainly that this is portable organisation data, not a database backup, and that OIDC identities must relink on another installation.

- [ ] **Step 4: Run backend/frontend formatting and focused verification**

Run: `./mvnw -Dtest='com.jm.simpleorgchart.orgimport.*' test`

Expected: all organisation import/export backend tests and the Maven-triggered frontend verification pass.

- [ ] **Step 5: Run the full suite**

Run: `./mvnw test`

Expected: BUILD SUCCESS with backend tests, frontend lint, type-check, and Vitest suite passing.

- [ ] **Step 6: Inspect the production frontend manually**

Run the packaged or local workflow and verify keyboard-only upload, swatch+hex colour decisions, stale regeneration, confirmation, download filename/content, and narrow-screen layout. Record any browser/environment not exercised.

- [ ] **Step 7: Check the final diff**

Run: `git diff --check && git status --short`

Expected: no whitespace errors; only intended implementation and documentation files remain.

- [ ] **Step 8: Commit documentation and final integration coverage**

```bash
git add README.md docs/superpowers/README.md src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportJourneyTests.java
git commit -m "docs: document organisation JSON workflow"
```
