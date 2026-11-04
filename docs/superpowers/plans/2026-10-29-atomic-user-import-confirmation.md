# Atomic User Import Confirmation Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add an administrator confirmation API that applies one current user-import preview atomically and stores a durable actor-scoped idempotency receipt for safe retries.

**Architecture:** Extend immutable session previews with confirmed state, then keep confirmation orchestration separate from one transactional proposal applier. The applier serializes on the existing organisation lock, materializes and verifies the complete proposal, advances the revision once when needed, and commits a minimal PostgreSQL receipt with the organisation changes.

**Tech Stack:** Java 25, Spring Boot 4.1.1, Spring MVC/Security, Spring Data JPA, PostgreSQL, Flyway, JUnit 5, Mockito, AssertJ, Testcontainers

**Spec:** `docs/superpowers/specs/2026-10-29-atomic-user-import-confirmation-design.md`

## Global Constraints

- Complete `docs/superpowers/plans/2026-10-29-session-scoped-import-preview-apis.md` first; this plan modifies and consumes the interfaces produced by that prerequisite.
- Require authenticated `ADMIN` access, ordinary CSRF protection, one strong `If-Match` ETag, and one canonical UUID `Idempotency-Key`.
- Keep the accepted proposal and preview session-scoped; persist only receipt identifiers, fingerprint, counts, resulting revision, and creation time.
- Retain receipts indefinitely and expose no receipt listing or retrieval endpoint.
- Never log actor IDs, preview IDs, idempotency keys, ETags, fingerprints, mappings, row values, proposals, or persistence projections.
- Use the existing organisation singleton lock for every first application; do not add another lock, queue, dependency, or background task.
- Do not rerun CSV parsing, mapping compilation, or preview evaluation during confirmation.
- Add the receipt table to `V1__initialise_db.sql`; local databases created from the previous checksum must be recreated.
- Do not modify or stage the existing unrelated frontend job-role-picker changes.

## Review Focus

- Two concurrent requests that both miss the fast receipt lookup must still apply once and return the same result for the same actor/key/request.
- A no-op confirmation must create a receipt and consume the preview without dirtying users or advancing the organisation revision.
- A committed result must replay after the original session is discarded and the application context is rebuilt against the same database.
- A multi-level forward-manager chain among new users must materialize correctly even though every new user is initially flushed with a null manager.
- Any final-state mismatch, constraint failure, or revision overflow must roll back catalogues, users, relationships, revision, and receipt together.

Post-review boundary hardening preserves these guarantees and records the implemented public behavior: confirmation accepts CSRF only through the `X-XSRF-TOKEN` header, rejects every nonempty body before service invocation (including multipart and unknown-length bodies), and maps unexpected runtime failures to a fixed, sanitized `500 USER_IMPORT_CONFIRMATION_FAILED` envelope without logging request or exception contents. Other endpoints retain their existing SPA CSRF behavior.

---

### Task 1: Add confirmed state to immutable previews

**Files:**

- Modify: `src/main/java/com/jm/simpleorgchart/userimport/StoredUserImportPreview.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewView.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewSession.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewResponseFactory.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewEtag.java`
- Modify: `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewSessionTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewResponseFactoryTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewApiComponentTests.java`

**Interfaces:**

- Extends: `StoredUserImportPreview` with `boolean confirmed` and `withConfirmed() -> StoredUserImportPreview`; every create/revalidation initializes it to `false`.
- Produces: synchronized `UserImportPreviewSession.confirmIfCurrent(UUID actorId, UUID expectedId) -> boolean` that replaces only the exact current unconfirmed preview with its confirmed copy.
- Extends: `UserImportPreviewView` and `UserImportPreviewResponse` with `boolean confirmed`.
- Changes: `confirmable` to `valid && !stale && !confirmed` and includes `confirmed` in the strong preview ETag input.

- [ ] **Step 1: Write the failing confirmed-preview tests**

Add tests named:

- `confirmIfCurrentMarksOnlyTheExpectedActorPreviewConfirmed`;
- `confirmIfCurrentDoesNotOverwriteANewerPreview`;
- `confirmedNoOpPreviewIsNotConfirmableAndHasANewEtag`;
- `createAndRevalidationAlwaysProduceUnconfirmedPreviews`.

Assert the JSON response contains `confirmed`, an unconfirmed preview retains the prerequisite ETag behavior, and changing only `confirmed` changes the ETag while leaving stored rows, issues, proposal, and captured revision equal.

- [ ] **Step 2: Run the focused tests and verify red**

Run: `./mvnw -Dtest=UserImportPreviewSessionTests,UserImportPreviewResponseFactoryTests,UserImportPreviewApiComponentTests test -ntp`

Expected: FAIL because previews do not expose or transition confirmed state.

- [ ] **Step 3: Implement immutable confirmed-state transitions**

Add the exact interfaces above. Keep ETag generation opaque and version its digest input so the extra boolean cannot collide with the prerequisite encoding. Do not mutate an existing stored preview instance.

- [ ] **Step 4: Run preview regressions**

Run: `./mvnw -Dtest='com.jm.simpleorgchart.userimport.*Preview*Tests' test -ntp`

Expected: PASS; existing create/get/revalidation behavior remains unchanged apart from the additive field and confirmability rule.

- [ ] **Step 5: Commit confirmed preview state**

```bash
git add src/main/java/com/jm/simpleorgchart/userimport \
  src/test/java/com/jm/simpleorgchart/userimport
git commit -m "feat: track confirmed user import previews"
```

### Task 2: Persist minimal idempotency receipts and request fingerprints

**Files:**

- Modify: `src/main/resources/db/migration/V1__initialise_db.sql`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportIdempotencyKey.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportStrongEtag.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationFingerprint.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationResult.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationReceiptId.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationReceipt.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationReceiptRepository.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationConfiguration.java`
- Create: `src/test/java/com/jm/simpleorgchart/userimport/UserImportConfirmationValueTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/userimport/UserImportConfirmationReceiptRepositoryTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/setup/ApplicationSetupRepositoryTests.java`

**Interfaces:**

- Produces: `UserImportIdempotencyKey.parse(String) -> UserImportIdempotencyKey` accepting only the lowercase hyphenated canonical spelling returned by `UUID.toString()`.
- Produces: `UserImportStrongEtag.parse(String) -> UserImportStrongEtag` accepting exactly one quoted strong ETag and rejecting weak tags, wildcards, lists, blanks, control characters, and malformed quoting.
- Produces: immutable `UserImportConfirmationFingerprint.from(UUID previewId, UserImportStrongEtag etag)` with defensive `bytes()` and content-based equality/hash code.
- Produces: immutable `UserImportConfirmationResult(UUID previewId, int createdUsers, int updatedUsers, int createdJobRoles, int createdTeams, long organisationRevision)` with non-negative validation.
- Produces: JPA receipt keyed by `UserImportConfirmationReceiptId(UUID actorId, UUID idempotencyKey)`, constructed by `create(UUID actorId, UserImportIdempotencyKey key, UserImportConfirmationFingerprint fingerprint, UserImportConfirmationResult result, Instant createdAt)`, plus `matches(UserImportConfirmationFingerprint)` and `result()`.
- Produces: repository lookups `findById(UserImportConfirmationReceiptId) -> Optional<UserImportConfirmationReceipt>` and `findByPreviewId(UUID previewId) -> Optional<UserImportConfirmationReceipt>`.
- Produces: application `Clock` bean using `Clock.systemUTC()` when no other `Clock` is configured.

- [ ] **Step 1: Write failing value tests with fixed fingerprint vectors**

Pin canonical UUID parsing, all rejected ETag forms, defensive byte-array copies, non-negative result validation, and at least two literal Base64/hex SHA-256 vectors. Assert changing either preview ID or exact ETag changes the versioned length-framed digest.

- [ ] **Step 2: Run value tests and verify red**

Run: `./mvnw -Dtest=UserImportConfirmationValueTests test -ntp`

Expected: FAIL because the confirmation values do not exist.

- [ ] **Step 3: Implement request values and SHA-256 fingerprinting**

Use JDK cryptography only. Encode a fixed version byte followed by four-byte big-endian lengths and UTF-8/canonical UUID bytes; do not concatenate unframed strings or retain the raw ETag in the fingerprint.

- [ ] **Step 4: Write failing PostgreSQL receipt tests**

Add repository tests that assert:

- a receipt round-trips its exact result and UTC `Instant`;
- equal keys under different actors are allowed;
- `(actor_id, idempotency_key)` and `preview_id` uniqueness are enforced;
- negative counts/revisions and fingerprints other than 32 bytes violate named checks;
- deleting a user is not blocked by a receipt actor ID;
- the Flyway schema contains no foreign key from receipt actor or preview IDs.

- [ ] **Step 5: Run receipt tests and verify red**

Run: `./mvnw -Dtest=UserImportConfirmationReceiptRepositoryTests,ApplicationSetupRepositoryTests test -ntp`

Expected: FAIL because the table, entity, and repository do not exist.

- [ ] **Step 6: Add the receipt table, entity, repository, and UTC clock**

Add the spec's columns to `V1__initialise_db.sql`, named non-negative and 32-byte checks, composite primary key, and unique `preview_id`. Map the digest as binary and `created_at` as `Instant`. Do not add actor or preview foreign keys.

- [ ] **Step 7: Run value and receipt tests**

Run: `./mvnw -Dtest=UserImportConfirmationValueTests,UserImportConfirmationReceiptRepositoryTests,ApplicationSetupRepositoryTests test -ntp`

Expected: PASS with a freshly created Testcontainers database.

- [ ] **Step 8: Commit durable receipts**

```bash
git add src/main/resources/db/migration/V1__initialise_db.sql \
  src/main/java/com/jm/simpleorgchart/userimport \
  src/test/java/com/jm/simpleorgchart/userimport \
  src/test/java/com/jm/simpleorgchart/setup/ApplicationSetupRepositoryTests.java
git commit -m "feat: persist user import confirmation receipts"
```

### Task 3: Verify proposal integrity and materialized organisation state

**Files:**

- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportSnapshotProjector.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportSnapshotReader.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/AppliedUserImportReferences.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportProposalIntegrityValidator.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/AppliedUserImportValidator.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/InvalidUserImportProposalException.java`
- Create: `src/test/java/com/jm/simpleorgchart/userimport/UserImportProposalIntegrityValidatorTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/userimport/AppliedUserImportValidatorTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/userimport/UserImportSnapshotReaderTests.java`

**Interfaces:**

- Produces: `UserImportSnapshotProjector.project(List<User>, List<Team>, List<JobRole>) -> UserImportSnapshot` and makes the prerequisite reader delegate entity-to-projection copying to it.
- Produces: immutable `AppliedUserImportReferences(Map<UserImportReference, UUID> users, Map<TeamImportReference, UUID> teams, Map<JobRoleImportReference, UUID> jobRoles)` with defensive copies and required-resolution methods.
- Produces: `UserImportProposalIntegrityValidator.validate(UserImportProposal proposal) -> void`.
- Produces: `AppliedUserImportValidator.validate(UserImportProposal proposal, AppliedUserImportReferences references, UserImportSnapshot actual) -> void`.
- Throws: fixed-message `InvalidUserImportProposalException` without proposal values or identifiers.

- [ ] **Step 1: Write failing pre-write integrity tests**

Cover duplicate complete-organisation references/emails, changed lists inconsistent with `sourceRecord`, missing proposed catalogue entries, unresolved manager/team/job-role references, a reporting cycle, and no administrator. Include one complete valid proposal with retained provisioned users and forward references.

- [ ] **Step 2: Run integrity tests and verify red**

Run: `./mvnw -Dtest=UserImportProposalIntegrityValidatorTests test -ntp`

Expected: FAIL because the validator does not exist.

- [ ] **Step 3: Implement side-effect-free proposal integrity validation**

Validate reference closure and invariants only; do not parse CSV, read repositories, allocate UUIDs, or repeat field normalization. Use iterative graph traversal so organisation depth cannot overflow the Java stack.

- [ ] **Step 4: Write failing applied-state comparison tests**

Translate proposed references through fixed UUID maps and assert exact comparison of user membership, full name, normalized email, manager, team, job role, supplier, roles, and onboarding state. Add one failing test per mismatched field, an unexpected/missing user, a final cycle, and a missing administrator; error messages remain fixed and sanitized.

- [ ] **Step 5: Run applied-state tests and verify red**

Run: `./mvnw -Dtest=AppliedUserImportValidatorTests,UserImportSnapshotReaderTests test -ntp`

Expected: FAIL because the projector, reference map, and applied validator do not exist.

- [ ] **Step 6: Extract snapshot projection and implement final comparison**

Keep `UserImportSnapshotReader.read()` transactional behavior and public contract unchanged. The applied validator compares only organisation-domain fields, not JPA row versions or receipt data.

- [ ] **Step 7: Run all pure import and snapshot tests**

Run: `./mvnw -Dtest='com.jm.simpleorgchart.userimport.*Tests' test -ntp`

Expected: PASS; the existing import engine still produces proposals accepted by both validators.

- [ ] **Step 8: Commit confirmation validators**

```bash
git add src/main/java/com/jm/simpleorgchart/userimport \
  src/test/java/com/jm/simpleorgchart/userimport
git commit -m "feat: validate applied user import proposals"
```

### Task 4: Apply proposals under one organisation transaction

**Files:**

- Modify: `src/main/java/com/jm/simpleorgchart/setup/OrganisationWrite.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/User.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationCommand.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationOutcome.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationApplier.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportAlreadyConfirmedException.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportIdempotencyKeyReusedException.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationPreconditionException.java`
- Create: `src/test/java/com/jm/simpleorgchart/userimport/UserImportConfirmationApplierTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/setup/OrganisationWriteGuardTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserRepositoryTests.java`

**Interfaces:**

- Adds: `OrganisationWrite.currentRevision() -> long`, valid only while bound to its current transaction.
- Adds: `User.hasEffectiveDetails(String fullName, EmailAddress email, UUID managerId, UUID teamId, JobRole jobRole, String supplierName, Set<UserRole> roles) -> boolean` covering every replaceable field without mutation.
- Produces: immutable `UserImportConfirmationCommand(UUID actorId, UserImportIdempotencyKey idempotencyKey, UserImportConfirmationFingerprint fingerprint, UserImportStrongEtag ifMatch, StoredUserImportPreview preview)`.
- Produces: immutable `UserImportConfirmationOutcome(UserImportConfirmationResult result, boolean applied)`.
- Produces: `@Transactional UserImportConfirmationApplier.confirm(UserImportConfirmationCommand command) -> UserImportConfirmationOutcome`.

- [ ] **Step 1: Write failing transaction tests for catalogue and forward-user creation**

Create a valid proposal with two new catalogues, a three-user forward-manager chain, and one changed existing user. Assert proposed references map to generated UUIDs, the manager-free user flush succeeds before links are applied, and the final database fields/counts equal the proposal.

- [ ] **Step 2: Run the applier test and verify red**

Run: `./mvnw -Dtest=UserImportConfirmationApplierTests test -ntp`

Expected: FAIL because the transactional applier does not exist.

- [ ] **Step 3: Implement lock, revision/ETag preconditions, and staged materialization**

Acquire `OrganisationWrite` first. Recheck actor/key and preview receipts under the lock, compare captured and locked revisions, and recompute the expected ETag from the locked revision. Create catalogues, create users with null managers and flush, then apply changed replacements and all changed-user manager links. Use repositories/domain methods directly rather than ordinary mutation services.

- [ ] **Step 4: Write failing no-op and changed-count tests**

Assert an all-skip/identical-replacement proposal creates one receipt with zero counts and unchanged revision; a changed replacement increments `updatedUsers`; an identical replacement is not dirtied and does not increment its row version; all organisation changes together advance the revision exactly once.

- [ ] **Step 5: Implement final projection validation, revision advancement, and receipt insertion**

After a flush, project all users/teams/job roles inside the same transaction and call `AppliedUserImportValidator`. Call `markChanged()` only when created or updated counts are nonzero, then create and flush the receipt using `Instant.now(clock)` and the resulting revision. Return results through the persisted receipt representation.

- [ ] **Step 6: Write failing rollback and replay tests**

Cover stale revision, ETag mismatch, broken proposal, final-state mismatch, named database constraint failure, optimistic-lock failure, revision overflow, receipt insertion failure, same-key/equal-fingerprint replay, same-key/different-fingerprint conflict, and existing `preview_id` under another key. After every failure assert exact pre-call users, catalogues, relationships, revision, and receipt count.

- [ ] **Step 7: Implement fixed workflow exceptions and replay branches**

Equal actor/key/fingerprint returns the stored result with `applied=false`. Different fingerprint throws `UserImportIdempotencyKeyReusedException`; an existing preview receipt under a different key throws `UserImportAlreadyConfirmedException`. Exceptions must carry no request or proposal data.

- [ ] **Step 8: Run applier and organisation regressions**

Run: `./mvnw -Dtest=UserImportConfirmationApplierTests,OrganisationWriteGuardTests,UserRepositoryTests,UserRevisionComponentTests test -ntp`

Expected: PASS; every failure leaves the committed revision and all import tables unchanged.

- [ ] **Step 9: Commit atomic proposal application**

```bash
git add src/main/java/com/jm/simpleorgchart/setup/OrganisationWrite.java \
  src/main/java/com/jm/simpleorgchart/user/User.java \
  src/main/java/com/jm/simpleorgchart/userimport \
  src/test/java/com/jm/simpleorgchart/setup/OrganisationWriteGuardTests.java \
  src/test/java/com/jm/simpleorgchart/user/UserRepositoryTests.java \
  src/test/java/com/jm/simpleorgchart/userimport/UserImportConfirmationApplierTests.java
git commit -m "feat: apply user imports atomically"
```

### Task 5: Orchestrate durable replay and session consumption

**Files:**

- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationService.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewNotConfirmableException.java`
- Create: `src/test/java/com/jm/simpleorgchart/userimport/UserImportConfirmationServiceTests.java`

**Interfaces:**

- Produces: `UserImportConfirmationService.confirm(UUID actorId, UUID previewId, UserImportIdempotencyKey key, UserImportStrongEtag ifMatch) -> UserImportConfirmationResult`.
- Fast path: receipt lookup by actor/key before any session or organisation lookup.
- Initial path: validate the current actor/session preview, call `UserImportConfirmationApplier`, then call `confirmIfCurrent` only when `outcome.applied()` is true.
- Throws: fixed-message not-found, not-confirmable, idempotency-reused, already-confirmed, and precondition exceptions.

- [ ] **Step 1: Write failing service tests for the receipt fast path**

Assert equal fingerprints replay before any interaction with preview session, revision reader, or applier. Assert unequal fingerprints throw `UserImportIdempotencyKeyReusedException` and expose none of the stored preview, ETag, timestamp, or result.

- [ ] **Step 2: Write failing service tests for initial confirmation**

Cover missing/foreign/replaced preview, absent proposal, already-confirmed session state, nonmatching advisory ETag, stale advisory revision, successful apply followed by exact compare-and-confirm, and concurrent session replacement that remains untouched after database success.

- [ ] **Step 3: Run service tests and verify red**

Run: `./mvnw -Dtest=UserImportConfirmationServiceTests test -ntp`

Expected: FAIL because confirmation orchestration and its exceptions do not exist.

- [ ] **Step 4: Implement fast replay and initial orchestration**

Derive the fingerprint before lookup. Treat the service's revision/ETag check as an early rejection only; keep the applier's locked check authoritative. If session confirmation loses a race after commit, return the committed result and leave the newer preview untouched.

- [ ] **Step 5: Run service, session, and applier tests**

Run: `./mvnw -Dtest=UserImportConfirmationServiceTests,UserImportPreviewSessionTests,UserImportConfirmationApplierTests test -ntp`

Expected: PASS; durable replay does not require the original session.

- [ ] **Step 6: Commit confirmation orchestration**

```bash
git add src/main/java/com/jm/simpleorgchart/userimport \
  src/test/java/com/jm/simpleorgchart/userimport
git commit -m "feat: orchestrate idempotent import confirmation"
```

### Task 6: Expose the confirmation HTTP contract

**Files:**

- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationResponse.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportIfMatchRequiredException.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java`
- Create: `src/test/java/com/jm/simpleorgchart/userimport/UserImportConfirmationControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/auth/SecurityComponentTests.java`

**Interfaces:**

- Produces: `POST /api/user-import-previews/{previewId}/confirmation` with no body, required `If-Match`, required `Idempotency-Key`, and `200 OK` response matching the spec.
- Produces error codes: `USER_IMPORT_PREVIEW_NOT_FOUND` (`404`), `USER_IMPORT_PREVIEW_NOT_CONFIRMABLE` (`409`), `IDEMPOTENCY_KEY_REUSED` (`409`), `USER_IMPORT_PREVIEW_PRECONDITION_FAILED` (`412`), and `IF_MATCH_REQUIRED` (`428`).
- Reuses: authenticated actor extraction and method-level administrator authorization from the preview controller.

- [ ] **Step 1: Write failing controller contract tests**

Pin the exact response fields/status/content type and service arguments. Cover missing/blank/malformed/noncanonical keys; missing, weak, wildcard, list, and malformed `If-Match`; malformed preview UUID; unexpected request body; every workflow exception mapping; CSRF; unauthenticated, non-admin, and admin access.

- [ ] **Step 2: Run controller and security tests and verify red**

Run: `./mvnw -Dtest=UserImportConfirmationControllerTests,SecurityComponentTests test -ntp`

Expected: FAIL because the endpoint, DTO, and error mappings do not exist.

- [ ] **Step 3: Implement the endpoint and safe error envelopes**

Parse required headers into Task 2 values at the controller boundary. Use a dedicated missing-`If-Match` exception for `428`; do not let Spring's generic missing-header mapping collapse it to `400`. Reject any nonempty body before service invocation. Return the same result DTO for initial application and replay.

- [ ] **Step 4: Add and test sanitized confirmation logging**

Capture logs for applied, replayed, precondition, conflict, and failure outcomes. Assert only operation, outcome, counts/change flag when successful, and elapsed milliseconds appear; identifiers, headers, digest, and imported fixtures must be absent.

- [ ] **Step 5: Run web and exception-handler regressions**

Run: `./mvnw -Dtest=UserImportConfirmationControllerTests,UserImportPreviewControllerTests,SecurityComponentTests test -ntp`

Expected: PASS with unchanged preview create/get/revalidation contracts apart from additive confirmed state.

- [ ] **Step 6: Commit the confirmation API**

```bash
git add src/main/java/com/jm/simpleorgchart/userimport \
  src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java \
  src/test/java/com/jm/simpleorgchart/userimport \
  src/test/java/com/jm/simpleorgchart/auth/SecurityComponentTests.java
git commit -m "feat: expose user import confirmation API"
```

### Task 7: Prove transaction, concurrency, session-loss, and restart behavior

**Files:**

- Create: `src/test/java/com/jm/simpleorgchart/userimport/UserImportConfirmationApiComponentTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/userimport/UserImportConfirmationConcurrencyTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/userimport/UserImportConfirmationRestartTests.java`

**Interfaces:**

- Exercises the public preview and confirmation APIs against PostgreSQL rather than calling repositories to perform the import.
- Uses bounded latches/barriers and transaction templates for concurrency; never uses arbitrary sleeps.

- [ ] **Step 1: Write the end-to-end atomicity tests**

Create previews through multipart HTTP, confirm them, and assert exact persisted catalogues/users/roles/reporting links, counts, revision, receipt, confirmed preview response, and ETag transition. Add no-op and full rollback cases through the public endpoint.

- [ ] **Step 2: Write the concurrent same-key and different-key tests**

Coordinate both requests after their fast lookup but before lock acquisition. Assert same key yields two equal `200` bodies and one receipt/application; different keys for one preview yield one `200`, one `409`, one receipt, and one revision increment.

- [ ] **Step 3: Write the stale-preview and competing-preview tests**

Mutate the organisation after preview creation and assert `412` with no receipt. Confirm two previews captured at one revision: after the first changing success, the second must fail; after a first no-op success, a distinct still-current preview may confirm at the unchanged revision.

- [ ] **Step 4: Write the session-loss and context-restart replay tests**

After initial success, discard the original `MockHttpSession` and replay as the same actor with a new session. Then close and rebuild the Spring context against the same PostgreSQL container/database and replay again. Both responses must equal the original body and create no additional writes.

- [ ] **Step 5: Run component and concurrency tests**

Run: `./mvnw -Dtest=UserImportConfirmationApiComponentTests,UserImportConfirmationConcurrencyTests,UserImportConfirmationRestartTests test -ntp`

Expected: PASS deterministically; receipt count and organisation revision prove exactly-once application.

- [ ] **Step 6: Commit end-to-end confirmation coverage**

```bash
git add src/test/java/com/jm/simpleorgchart/userimport/UserImportConfirmationApiComponentTests.java \
  src/test/java/com/jm/simpleorgchart/userimport/UserImportConfirmationConcurrencyTests.java \
  src/test/java/com/jm/simpleorgchart/userimport/UserImportConfirmationRestartTests.java
git commit -m "test: verify atomic import confirmation"
```

### Task 8: Document, verify, and review the complete increment

**Files:**

- Modify: `README.md`
- Verify: `docs/superpowers/specs/2026-10-29-atomic-user-import-confirmation-design.md`
- Verify: `docs/superpowers/plans/2026-10-29-atomic-user-import-confirmation.md`

**Interfaces:**

- Documents the endpoint, required headers, canonical UUID key format, replay contract, counts, errors, confirmed preview state, indefinite receipt retention, privacy boundary, and local database recreation.

- [ ] **Step 1: Extend README examples and operational notes**

Add one initial confirmation request, the identical retry after an ambiguous network outcome, the `200` body, key-reuse conflict, stale precondition, and a warning that clients must preserve the same preview ID, ETag, and idempotency key. State that receipts are minimal confirmation metadata, not import history, and currently have no cleanup.

- [ ] **Step 2: Run focused backend verification**

Run: `./mvnw -Dtest='com.jm.simpleorgchart.userimport.*Tests' test -ntp`

Expected: PASS.

- [ ] **Step 3: Run full repository verification**

Run: `./mvnw test -ntp`

Expected: PASS, including frontend verification and all PostgreSQL component/concurrency tests.

- [ ] **Step 4: Check formatting and worktree scope**

Run: `git diff --check`

Expected: no whitespace errors. Inspect `git status --short` and confirm the unrelated pre-existing frontend job-role-picker changes were neither modified nor staged by this work.

- [ ] **Step 5: Commit documentation**

```bash
git add README.md \
  docs/superpowers/specs/2026-10-29-atomic-user-import-confirmation-design.md \
  docs/superpowers/plans/2026-10-29-atomic-user-import-confirmation.md
git commit -m "docs: explain atomic import confirmation"
```

- [ ] **Step 6: Request final code review**

Review against both import specs, concentrating on transaction boundaries, lock/revision ordering, receipt replay before session lookup, privacy-safe errors/logs, no-op behavior, and proof that post-write validation occurs before receipt commit.
