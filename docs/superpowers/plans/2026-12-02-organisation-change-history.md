# Organisation Change History Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add an administrator-only semantic event ledger for every post-setup organisation revision, with durable history, replay, strict serial undo/redo ranges, retained photos, and side-by-side date comparison.

**Architecture:** Keep PostgreSQL relational tables as the live source of truth and persist versioned semantic events in the same transaction as each organisation revision. A revision-0 completed-setup baseline and periodic/pre-import checkpoints seed deterministic read-side replay; synchronous cursor and receipt projections enforce the global undo/redo stack without introducing a broker or eventual consistency.

**Tech Stack:** Java 25, Spring Boot 4.1.1, Spring Framework 7 transactions, Spring MVC/Security/Data JPA/JDBC, Jackson 3, PostgreSQL 17, Flyway, JUnit 5/AssertJ/MockMvc/Testcontainers, React 19, TypeScript 6, React Router 7, Material UI 9, AntV G6 5, Vitest/Testing Library, generated OpenAPI contracts

**Spec:** `docs/superpowers/specs/2026-12-01-organisation-change-history-design.md`

## Global Constraints

- Edit the consolidated `V1__initialise_db.sql`; there is no production migration, backfill, compatibility mode, or synthetic pre-feature history.
- Initial provisioning and setup keep `organisation_revision=0`; the first transition to `COMPLETE` writes one immutable revision-0 baseline and the first ordinary change becomes revision 1.
- Relational tables remain the live source of truth. Do not event-source current writes in this plan.
- Every effective post-baseline revision must commit exactly one immutable change set and one or more ordered, versioned semantic events in the same PostgreSQL transaction; no-op and failed work writes neither.
- Persist stable semantic types and complete before/after payloads. Generic row/JSON diffs are not the authoritative contract.
- The complete ledger, replay, comparison, retained historical values, and undo/redo commands are administrator-only and use `Cache-Control: no-store`.
- Undo is one strict global LIFO stack across structural, catalogue, authentication, self-service, profile, photo, and import changes. Only contiguous ranges at the active head are valid.
- Undo and redo ranges execute serially, one independent transaction per item; stop on the first failure and retain earlier successful items.
- Redo remains available only until the next successful ordinary change. Failed and no-op requests do not clear it.
- Undo/redo control change sets contain the concrete inverse/reapplied events they executed; replay never depends on dereferencing an old event through a newer reader.
- Retain replaced/deleted processed photo bytes in a content-addressed store. Cleanup and retention controls are out of scope.
- Authentication identity links, OIDC issuer/subject/token data, sessions, import drafts/previews, and confirmation receipts are not replayed organisation state.
- Add no broker, background event bus, asynchronous projection service, cryptographic ledger, or analytics dependency.
- History pages default to 25 change sets and allow 1–100; undo/redo ranges allow 1–100 target change sets. Reject out-of-range values rather than silently clamping.
- Never log names, emails, profile values, event payloads, snapshots, imported documents, or photo bytes.
- Browser transport contracts originate in annotated Java DTOs/controllers, update `openapi/browser-api.json` through `OpenApiContractTests`, and are parsed with generated schemas; never hand-edit generated frontend sources.

## Review Focus

- An event-store or checkpoint write failure after JPA entities become dirty must roll back both live state and the revision; Task 5 adds transaction-failure component coverage.
- Repeated/concurrent setup completion must create exactly one revision-0 baseline, and no undo can cross it; Task 4 pins baseline idempotency and the permanent floor.
- Undoing a deleted user must restore organisation/profile/photo state but not a cascaded OIDC identity link; the next verified login may relink only through existing email/conflict policy; Task 7 covers this security boundary.
- A process restart, lost response, or ordinary concurrent write between range items must not duplicate an undo/redo or continue against a stale head; Task 12 covers durable receipts and restart/concurrency.
- An unknown event version, corrupt later checkpoint, or missing retained blob must never produce a plausible partial state; Task 8 proves baseline fallback where safe and explicit blocking where not.

---

### Task 1: Complete history state and structural semantic events

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/history/OrganisationHistoryState.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/OrganisationHistoryEvent.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/HistorySubject.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/EncodedHistoryEvent.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/OrganisationHistoryEventCodec.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/OrganisationHistoryReducer.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/event/PersonHistoryEvent.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/event/PositionHistoryEvent.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/event/TeamHistoryEvent.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/event/JobRoleHistoryEvent.java`
- Test: `src/test/java/com/jm/simpleorgchart/history/OrganisationHistoryStateTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/history/StructuralHistoryEventTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/history/OrganisationHistoryEventCodecTests.java`

**Interfaces:**
- Consumes: current normalized user, position, team, job-role, setup, profile, definition, value, visibility, and photo concepts; no persistence APIs.
- Produces: immutable `OrganisationHistoryState`; `HistorySubject(String type,UUID id,String displayName)`; `OrganisationHistoryEvent` with `String stableType()`, `int schemaVersion()`, `HistorySubject subject()`, and `OrganisationHistoryEvent inverse()`; `OrganisationHistoryState OrganisationHistoryReducer.apply(OrganisationHistoryState state,OrganisationHistoryEvent event)`; `EncodedHistoryEvent OrganisationHistoryEventCodec.encode(OrganisationHistoryEvent event)` and `OrganisationHistoryEvent decode(EncodedHistoryEvent encoded)`.

- [ ] **Step 1: Write failing state-invariant tests**

  Assert deterministic UUID ordering, unique IDs, valid position references, single occupancy, required `USER` roles, normalized emails/colours, and defensive copies. Include nested records for completed setup, people, positions, teams, job roles, standard profiles/links, field definitions/options, custom values, hidden fields, and photo digests.

- [ ] **Step 2: Run the state tests red**

  Run: `./mvnw -Dtest=OrganisationHistoryStateTests test -ntp`

  Expected: FAIL because `OrganisationHistoryState` does not exist.

- [ ] **Step 3: Implement the immutable state contract**

  `OrganisationHistoryState` owns canonical lists sorted by UUID and validates cross-references without JPA, repositories, clocks, or security context. Reuse `EmailAddress`, `UserRole`, `UserOnboardingState`, `CustomFieldType`, `ProfileFieldOrigin`, and profile link/value types only where they are persistence-neutral.

- [ ] **Step 4: Write failing structural event round-trip tests**

  Cover person create/details/roles/position/delete, position create/manager/team/job-role/delete, team create/rename/recolour/delete, and job-role create/rename/delete. For every event assert `apply(before,event)==after`, `apply(after,event.inverse())==before`, stable type/version/subject, and unchanged unrelated state.

- [ ] **Step 5: Run the structural event tests red**

  Run: `./mvnw -Dtest='StructuralHistoryEventTests,OrganisationHistoryEventCodecTests' test -ntp`

  Expected: FAIL because the event records, reducer, and codec do not exist.

- [ ] **Step 6: Implement structural event records, reducer, and strict codec**

  Use stable names such as `person.created`, `person.details-changed`, `person.position-changed`, `position.manager-changed`, `team.details-changed`, and `job-role.renamed`, all at schema version 1. Payloads carry complete typed previous/new snapshots and immutable display arguments. Decode by stable type plus exact version; reject unknown properties, types, versions, invalid UUIDs, and oversized payloads.

- [ ] **Step 7: Run the focused kernel tests green**

  Run: `./mvnw -Dtest='OrganisationHistoryStateTests,StructuralHistoryEventTests,OrganisationHistoryEventCodecTests' test -ntp`

  Expected: PASS.

- [ ] **Step 8: Commit the pure structural kernel**

  ```bash
  git add src/main/java/com/jm/simpleorgchart/history src/test/java/com/jm/simpleorgchart/history
  git commit -m "feat: add semantic history event kernel"
  ```

### Task 2: Profile, field, visibility, and photo semantic events

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/history/event/ProfileHistoryEvent.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/event/ProfileFieldHistoryEvent.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/event/ProfilePhotoHistoryEvent.java`
- Modify: `src/main/java/com/jm/simpleorgchart/history/OrganisationHistoryEventCodec.java`
- Modify: `src/main/java/com/jm/simpleorgchart/history/OrganisationHistoryReducer.java`
- Test: `src/test/java/com/jm/simpleorgchart/history/ProfileHistoryEventTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/history/OrganisationHistoryEventCodecTests.java`

**Interfaces:**
- Consumes: Task 1 state/event interfaces.
- Produces: semantic events for complete standard-profile replacement, field visibility, custom value set/clear, field definition/option create/replace/reorder/activate/delete, and photo add/replace/delete by SHA-256 digest.

- [ ] **Step 1: Write failing profile-event reducer tests**

  Assert forward/inverse round trips preserve link IDs/order, skills/expertise order, decimals/dates/booleans/select options, hidden-field membership, definition option order, and photo presence/digest without embedding bytes.

- [ ] **Step 2: Write failing codec compatibility tests**

  Assert canonical version-1 JSON round trips, unknown version/type/field rejection, missing before/after rejection, and no issuer, subject, token, raw photo, or mutable entity version in payloads.

- [ ] **Step 3: Run the focused tests red**

  Run: `./mvnw -Dtest='ProfileHistoryEventTests,OrganisationHistoryEventCodecTests' test -ntp`

  Expected: FAIL because profile event families are unregistered.

- [ ] **Step 4: Implement the profile event families**

  Keep stable event names under `profile.*`, `profile-field.*`, and `profile.photo-*`; represent a photo as digest plus processed-byte size. Complete delete events retain the state needed to recreate definitions/options/values/visibility in dependency-safe order.

- [ ] **Step 5: Extend the reducer and codec registry**

  Apply definition creation before option/value restoration and deletion in reverse dependency order. Keep all reducers pure and reuse Task 1 validation after every complete change set.

- [ ] **Step 6: Run all pure event tests green**

  Run: `./mvnw -Dtest='OrganisationHistoryStateTests,StructuralHistoryEventTests,ProfileHistoryEventTests,OrganisationHistoryEventCodecTests' test -ntp`

  Expected: PASS.

- [ ] **Step 7: Commit the complete semantic catalogue**

  ```bash
  git add src/main/java/com/jm/simpleorgchart/history src/test/java/com/jm/simpleorgchart/history
  git commit -m "feat: add profile history events"
  ```

### Task 3: V1 ledger, checkpoint, cursor, blob, and receipt schema

**Files:**
- Modify: `src/main/resources/db/migration/V1__initialise_db.sql`
- Create: `src/main/java/com/jm/simpleorgchart/history/OrganisationChangeKind.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/OrganisationChangeSource.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/StoredOrganisationChangeSet.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/OrganisationChangeSetDraft.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/CheckpointReason.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/OrganisationHistoryStore.java`
- Create: `src/test/java/com/jm/simpleorgchart/history/OrganisationHistoryStoreTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/api/DatabaseConstraintTests.java`

**Interfaces:**
- Consumes: Task 1 `EncodedHistoryEvent` and the application `JsonMapper`/`NamedParameterJdbcTemplate` conventions.
- Produces: `appendBaseline(...)`, `StoredOrganisationChangeSet appendChangeSet(OrganisationChangeSetDraft draft,List<EncodedHistoryEvent> events)`, `appendCheckpoint(long revision,CheckpointReason reason,String canonicalJson)`, `putBlob(String digest,byte[] bytes)`, keyset ledger reads, cursor reads/writes, and serial-range receipt reads/writes; no update/delete method for ledger rows.
- Defines: `OrganisationChangeKind` values `BASELINE`, `ORDINARY`, `UNDO`, and `REDO`; `OrganisationChangeSource` values `AUTHENTICATION`, `ADMINISTRATOR_EDIT`, `SELF_SERVICE_EDIT`, `CSV_USER_IMPORT`, `ORGANISATION_JSON_IMPORT`, `UNDO`, and `REDO`.

- [ ] **Step 1: Write failing database/store tests**

  Assert unique non-negative revision, one baseline at revision 0, ordered event primary key `(change_set_id,event_sequence)`, positive schema versions, valid kind/source checks, target relationships for undo/redo, singleton cursor, SHA-256 blob/digest/length checks, checkpoint reasons, actor-scoped receipt keys, ordered receipt items, and foreign-key delete restrictions.

- [ ] **Step 2: Run the persistence tests red**

  Run: `./mvnw -Dtest='OrganisationHistoryStoreTests,DatabaseConstraintTests' test -ntp`

  Expected: FAIL because the tables and store do not exist.

- [ ] **Step 3: Add the V1 tables and indexes**

  Add `organisation_change_set`, `organisation_change_event`, `organisation_history_checkpoint`, `organisation_history_blob`, `organisation_history_cursor`, `organisation_history_range_receipt`, and `organisation_history_range_receipt_item`. Index change sets by descending revision/time, events by subject, and receipts by actor/creation time. Store event/checkpoint payloads as bounded `JSONB` and blobs as bounded `BYTEA`; do not foreign-key actor IDs to deletable users.

- [ ] **Step 4: Implement the append-only JDBC store**

  Provide `appendBaseline(...)`, `appendChangeSet(OrganisationChangeSetDraft,List<EncodedHistoryEvent>)`, `appendCheckpoint(...)`, `putBlob(...)`, `findChangeSet(UUID)`, `findEvents(UUID)`, `pageBeforeRevision(Long,int)`, `loadCheckpointAtOrBefore(long)`, and cursor/receipt methods used by later tasks. Parse rows into immutable records and require exact affected-row counts.

- [ ] **Step 5: Run the persistence tests green**

  Run: `./mvnw -Dtest='OrganisationHistoryStoreTests,DatabaseConstraintTests' test -ntp`

  Expected: PASS against PostgreSQL 17 Testcontainers.

- [ ] **Step 6: Commit the durable store**

  ```bash
  git add src/main/resources/db/migration/V1__initialise_db.sql src/main/java/com/jm/simpleorgchart/history src/test/java/com/jm/simpleorgchart/history src/test/java/com/jm/simpleorgchart/api/DatabaseConstraintTests.java
  git commit -m "feat: add organisation history store"
  ```

### Task 4: Completed-setup revision-0 baseline

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/history/OrganisationHistoryStateReader.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/OrganisationHistoryStateCodec.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/OrganisationBaselineService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/setup/ApplicationSetup.java`
- Modify: `src/main/java/com/jm/simpleorgchart/setup/ApplicationSetupService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/setup/SetupWorkflowService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/setup/OrganisationWrite.java`
- Modify: `src/test/java/com/jm/simpleorgchart/ConfiguredApplicationTest.java`
- Create: `src/test/java/com/jm/simpleorgchart/history/OrganisationHistoryStateReaderTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/history/OrganisationBaselineServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/setup/SetupApiComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/setup/SetupWorkflowServiceTests.java`

**Interfaces:**
- Consumes: Tasks 1–3 state codec/store and every current organisation repository.
- Produces: `OrganisationHistoryState OrganisationHistoryStateReader.readCurrent()`, strict deterministic `String OrganisationHistoryStateCodec.encode(OrganisationHistoryState state)` and `OrganisationHistoryState decode(String canonicalJson)`, and `void OrganisationBaselineService.establish(UUID actorId,String actorDisplayName)` called exactly when setup first reaches `COMPLETE`.

- [ ] **Step 1: Write failing complete-state reader tests**

  Create representative setup, people, positions, teams, roles, standard/custom profiles, options, custom values, visibility, and photo rows; assert a deterministic complete state with photo digests but no bytes or OIDC identities.

- [ ] **Step 2: Write failing baseline lifecycle tests**

  Assert `UNCLAIMED` through `PROFILE` mutations leave revision 0 and no ledger rows; completing setup flushes live state then writes one `BASELINE` change set/checkpoint/cursor at revision 0; retry and concurrent completion create no duplicate; failed completion rolls back all three; undo head is the baseline.

- [ ] **Step 3: Run the focused baseline tests red**

  Run: `./mvnw -Dtest='OrganisationHistoryStateReaderTests,OrganisationBaselineServiceTests,SetupWorkflowServiceTests,SetupApiComponentTests' test -ntp`

  Expected: FAIL because setup still advances the revision and no baseline exists.

- [ ] **Step 4: Implement deterministic state reading and coding**

  Flush the persistence context before reading within a write transaction. Sort every collection canonically, encode checkpoint schema version 1, reject unknown/malformed fields on decode, and keep payload bounds aligned with database checks.

- [ ] **Step 5: Establish the permanent baseline on setup completion**

  Prevent revision advancement while setup is incomplete. In `completeProfile`, after all profile/setup changes and flushes, call `establish`; insert the baseline/checkpoint/cursor atomically. Return an explicit integrity error if a completed application lacks or conflicts with its baseline.

- [ ] **Step 6: Update the configured-application test fixture**

  Make `@ConfiguredApplicationTest` reset history tables and insert a minimal valid completed revision-0 baseline/checkpoint/cursor so existing component tests that bypass the setup wizard remain isolated. New replay/parity tests must establish realistic baselines through public setup services instead of relying on this shortcut.

- [ ] **Step 7: Run baseline and existing setup tests green**

  Run: `./mvnw -Dtest='OrganisationHistoryStateReaderTests,OrganisationBaselineServiceTests,Setup*Tests,ApplicationSetup*Tests' test -ntp`

  Expected: PASS with exactly one permanent revision-0 baseline.

- [ ] **Step 8: Commit the baseline**

  ```bash
  git add src/main/java/com/jm/simpleorgchart/history src/main/java/com/jm/simpleorgchart/setup src/test/java/com/jm/simpleorgchart/history src/test/java/com/jm/simpleorgchart/setup src/test/java/com/jm/simpleorgchart/ConfiguredApplicationTest.java
  git commit -m "feat: establish revision zero history baseline"
  ```

### Task 5: Explicit change context and transaction-bound recorder

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/history/OrganisationChangeContext.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/OrganisationChangeActor.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/OrganisationChangeContextFactory.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/OrganisationHistoryRecorder.java`
- Modify: `src/main/java/com/jm/simpleorgchart/setup/OrganisationWrite.java`
- Modify: `src/main/java/com/jm/simpleorgchart/setup/OrganisationWriteGuard.java`
- Modify: `src/main/java/com/jm/simpleorgchart/setup/ApplicationSetup.java`
- Modify: `src/test/java/com/jm/simpleorgchart/setup/OrganisationWriteGuardTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/history/OrganisationHistoryRecorderComponentTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/history/OrganisationChangeContextFactoryTests.java`

**Interfaces:**
- Consumes: Task 3 store, Task 4 baseline, `LocalOidcUser`, `UserRepository`, and application `Clock`.
- Produces: `OrganisationWriteGuard.lock(OrganisationChangeContext)`, transaction-bound `OrganisationWrite.record(OrganisationHistoryEvent)`, `OrganisationWrite.currentRevision()`, and context factories for administrator, self-service, authentication, import, undo, and redo sources.

- [ ] **Step 1: Write failing context and nested-transaction tests**

  Assert actor ID/display snapshot, source/correlation fields, no OIDC claims, one transaction-bound recorder shared by nested locks, compatible repeated context acceptance, and conflicting actor/source/correlation rejection.

- [ ] **Step 2: Write failing atomic recorder tests**

  Assert first event advances revision once and creates one ordinary change set, additional events preserve call order, no event means no revision, event/store failure rolls back a deliberately dirty team row and revision, and a later exception rolls back state/events together.

- [ ] **Step 3: Run recorder tests red**

  Run: `./mvnw -Dtest='OrganisationWriteGuardTests,OrganisationHistoryRecorderComponentTests,OrganisationChangeContextFactoryTests' test -ntp`

  Expected: FAIL because only `markChanged()` exists.

- [ ] **Step 4: Implement explicit contexts and recorder binding**

  Bind recorder state with Spring transaction synchronization as the existing write state is bound. Buffer events in call order, then in `beforeCommit` flush JPA, advance once, allocate UUIDv7/clock time, append the complete encoded change set, and update the ordinary-action cursor in the same transaction. If any finalisation step fails, mark the transaction rollback-only and surface the failure. Keep the old `markChanged()` package-private and deprecated only until Tasks 6–9 finish migration.

- [ ] **Step 5: Implement safe context factories**

  Resolve actor display names through the local user repository for authenticated principals. For login provisioning, create an authentication context from validated claims and bind it once to the resolved/created local user before recording; never persist issuer, subject, or raw claims.

- [ ] **Step 6: Run recorder and guard tests green**

  Run: `./mvnw -Dtest='OrganisationWriteGuardTests,OrganisationHistoryRecorderComponentTests,OrganisationChangeContextFactoryTests' test -ntp`

  Expected: PASS, including the rollback assertion from Review Focus.

- [ ] **Step 7: Commit the recording boundary**

  ```bash
  git add src/main/java/com/jm/simpleorgchart/history src/main/java/com/jm/simpleorgchart/setup src/test/java/com/jm/simpleorgchart/history src/test/java/com/jm/simpleorgchart/setup
  git commit -m "feat: record semantic organisation changes"
  ```

### Task 6: Structural, catalogue, and authentication write instrumentation

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/position/PositionController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/position/PositionService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/team/TeamController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/team/TeamService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/jobrole/JobRoleController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/jobrole/JobRoleService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/auth/AuthenticatedUserService.java`
- Modify: co-located service/controller/component tests under `src/test/java/com/jm/simpleorgchart/{user,position,team,jobrole,auth}`
- Create: `src/test/java/com/jm/simpleorgchart/history/StructuralHistoryComponentTests.java`

**Interfaces:**
- Consumes: Task 5 contexts/recorder and Task 1 structural events.
- Produces: mutation service signatures with `OrganisationChangeContext` as the first parameter; controllers create administrator/self-service context from `Authentication`; login provisioning records source `AUTHENTICATION` only after the baseline exists.

- [ ] **Step 1: Write failing public-behaviour history tests**

  Through services/controllers, assert create/replace/delete/assign operations produce exact semantic type/order and human snapshots; a multi-field position replacement remains one revision; no-op replacements produce no event; actor/source are correct.

- [ ] **Step 2: Add authentication edge tests**

  Assert post-baseline new-user provisioning and provider-email synchronisation create authentication events and clear redo later; linking an identity without an organisation change creates no revision/event; pre-baseline provisioning remains folded into revision 0.

- [ ] **Step 3: Run focused tests red**

  Run: `./mvnw -Dtest='StructuralHistoryComponentTests,UserServiceTests,PositionServiceTests,TeamServiceTests,JobRoleServiceTests,AuthenticatedUserServiceTests,AuthenticatedUserComponentTests' test -ntp`

  Expected: FAIL because current services only call `markChanged()` and several controllers do not pass authentication.

- [ ] **Step 4: Thread explicit contexts through structural commands**

  Capture normalized before/after snapshots at the service boundary, mutate through existing domain methods and validators, and record only after an effective mutation. Keep existing public DTOs and status codes unchanged.

- [ ] **Step 5: Instrument authentication provisioning**

  Bind the verified authentication context to the local user before recording create/email events. Keep `user_identity` persistence outside history and preserve current conflict/concurrency behavior.

- [ ] **Step 6: Run structural unit/component/concurrency tests green**

  Run: `./mvnw -Dtest='StructuralHistoryComponentTests,User*Tests,Position*Tests,Team*Tests,JobRole*Tests,AuthenticatedUser*Tests' test -ntp`

  Expected: PASS with unchanged domain constraints plus semantic ledger rows.

- [ ] **Step 7: Commit structural instrumentation**

  ```bash
  git add src/main/java/com/jm/simpleorgchart/{user,position,team,jobrole,auth} src/test/java/com/jm/simpleorgchart/{user,position,team,jobrole,auth,history}
  git commit -m "feat: audit structural organisation changes"
  ```

### Task 7: Profile instrumentation and retained photo blobs

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/history/OrganisationHistoryBlobStore.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/PersonHistorySnapshotReader.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserProfileController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserProfileService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/personprofile/AdminPersonProfileController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/personprofile/AdminPersonProfileService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/personprofile/PersonProfileService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/personprofile/CustomProfileValueService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/personprofile/ProfilePhotoController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/personprofile/ProfilePhotoService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/profilefield/ProfileFieldDefinitionController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/profilefield/ProfileFieldDefinitionApiService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/profilefield/CustomFieldDefinitionService.java`
- Modify: co-located profile/field/user tests
- Create: `src/test/java/com/jm/simpleorgchart/history/ProfileHistoryComponentTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/history/OrganisationHistoryBlobStoreTests.java`

**Interfaces:**
- Consumes: Tasks 2, 3, and 5 profile events/store/context.
- Produces: `OrganisationHistoryBlobStore.put(String digest,byte[] bytes)` and `require(String digest)`; complete person snapshots for user deletion; semantic profile/definition/value/visibility/photo events.

- [ ] **Step 1: Write failing profile and visibility history tests**

  Cover self-service/admin standard-profile replacement, custom value set/clear, visibility changes, definition/option lifecycle, exact actor/source, link/option ordering, and no-op behavior.

- [ ] **Step 2: Write failing photo retention tests**

  Assert add/replace/delete stores processed bytes once by digest, event payloads contain only digest/size, identical images deduplicate, digest/size mismatch is rejected, and transaction rollback leaves neither current nor history blob/event changes.

- [ ] **Step 3: Write the deleted-user identity boundary test**

  Delete a linked user and assert the deletion event retains their complete organisation/profile/photo aggregate but no issuer/subject. Apply the event inverse with the later restorer fixture, assert no `user_identity` row returns, then verify the existing verified-email login policy can relink and conflicts still fail.

- [ ] **Step 4: Run focused tests red**

  Run: `./mvnw -Dtest='ProfileHistoryComponentTests,OrganisationHistoryBlobStoreTests,Profile*Tests,Custom*Tests,AdminPersonProfile*Tests,UserServiceTests' test -ntp`

  Expected: FAIL because profile/photo writes are unstructured and old bytes are overwritten/deleted.

- [ ] **Step 5: Instrument profile and field services**

  Thread explicit contexts from controllers, capture typed normalized before/after state, record only effective events, and preserve existing ETags/optimistic locks/search refreshes. User deletion uses `PersonHistorySnapshotReader` before cascade and records one complete semantic deletion plus dependent events in deterministic order.

- [ ] **Step 6: Retain photo bytes transactionally**

  Before replacing/deleting the live photo, validate and insert the old processed bytes into the blob store; insert new processed bytes for redo; then mutate the live row and record the digest event in the same transaction.

- [ ] **Step 7: Run profile/photo tests green**

  Run: `./mvnw -Dtest='ProfileHistoryComponentTests,OrganisationHistoryBlobStoreTests,Profile*Tests,Custom*Tests,AdminPersonProfile*Tests,UserServiceTests,UserApiComponentTests' test -ntp`

  Expected: PASS, including no authentication identity in history.

- [ ] **Step 8: Commit profile history and blobs**

  ```bash
  git add src/main/java/com/jm/simpleorgchart/{history,user,personprofile,profilefield} src/test/java/com/jm/simpleorgchart/{history,user,personprofile,profilefield}
  git commit -m "feat: audit profile changes and retain photos"
  ```

### Task 8: Checkpoints, replay, and integrity verification

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/history/OrganisationHistoryCheckpointService.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/OrganisationHistoryReplayService.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/ResolvedHistoryBoundary.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/OrganisationHistoryIntegrityService.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/OrganisationHistoryDiagnostics.java`
- Create: `src/test/java/com/jm/simpleorgchart/history/OrganisationHistoryCheckpointServiceTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/history/OrganisationHistoryReplayServiceTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/history/OrganisationHistoryIntegrityServiceTests.java`

**Interfaces:**
- Consumes: Task 3 checkpoints/events, Task 4 state codec/reader, Tasks 1–2 reducer/codec.
- Produces: `void checkpoint(long revision,CheckpointReason reason,OrganisationHistoryState state)`, `void maybeCheckpointAfterOrdinary(long revision)`, `OrganisationHistoryState stateAt(long revision)`, `ResolvedHistoryBoundary resolveAtOrBefore(Instant instant)`, and read-only `OrganisationHistoryDiagnostics verifyCurrent()`.

- [ ] **Step 1: Write failing replay/checkpoint tests**

  Assert replay from baseline, latest compatible checkpoint selection, periodic checkpoint exactly after 100 ordinary actions, pre-import checkpoint reason, event revision/sequence ordering, requested-revision bounds, and instant resolution at/before commit time.

- [ ] **Step 2: Add corrupt/unknown-data Review Focus tests**

  Assert an unknown event version blocks replay; a corrupt later checkpoint falls back to the revision-0 baseline and emits only IDs/counts in diagnostics; a corrupt/missing baseline blocks replay; a missing blob blocks any state requiring it rather than omitting the photo.

- [ ] **Step 3: Add parity tests**

  Build representative state through public commands, replay to current revision from baseline and periodic checkpoint, and assert exact equality with `OrganisationHistoryStateReader.readCurrent()`. Rebuild cursor projection from immutable relationships and compare to the stored cursor.

- [ ] **Step 4: Run replay tests red**

  Run: `./mvnw -Dtest='OrganisationHistoryCheckpointServiceTests,OrganisationHistoryReplayServiceTests,OrganisationHistoryIntegrityServiceTests' test -ntp`

  Expected: FAIL because checkpoint/replay services do not exist.

- [ ] **Step 5: Implement replay and bounded diagnostics**

  Decode the closest compatible checkpoint, apply complete change sets in order, and validate state after each set. Record operation/outcome/revision/eventCount/elapsedMs only; never log payloads. `verifyCurrent()` reports divergence and cannot repair or mutate the ledger.

- [ ] **Step 6: Run replay/parity tests green**

  Run: `./mvnw -Dtest='OrganisationHistoryCheckpointServiceTests,OrganisationHistoryReplayServiceTests,OrganisationHistoryIntegrityServiceTests' test -ntp`

  Expected: PASS with explicit safe fallback/blocking behavior.

- [ ] **Step 7: Commit replay and checkpoints**

  ```bash
  git add src/main/java/com/jm/simpleorgchart/history src/test/java/com/jm/simpleorgchart/history
  git commit -m "feat: replay organisation history"
  ```

### Task 9: Import checkpoints and semantic import recording

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationApplier.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationApplier.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/setup/OrganisationWrite.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportConfirmationApplierTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/userimport/UserImportConfirmationApiComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationApiComponentTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/history/ImportHistoryComponentTests.java`

**Interfaces:**
- Consumes: Task 5 change context/recorder, Task 8 checkpoint service, and the existing durable import confirmation protocols.
- Produces: one ordinary change set per successful confirmation with source `CSV_USER_IMPORT` or `ORGANISATION_JSON_IMPORT`, import workflow/receipt correlation, semantic events ordered by dependency, and a `PRE_IMPORT` checkpoint of the immediately preceding revision.

- [ ] **Step 1: Write failing import-history tests**

  Assert user CSV and organisation JSON confirmations persist their distinct explicit source, actor, workflow correlation, row/action aggregate metadata, and semantic events that replay exactly to current state. Assert imported content and PII are absent from metadata and logs.

- [ ] **Step 2: Pin checkpoint and idempotency behavior**

  Assert the checkpoint is made from the locked pre-import state, duplicate confirmation returns the existing confirmation receipt without another checkpoint/change set, stale confirmation writes neither, and any event/checkpoint failure rolls back the import and its receipt.

- [ ] **Step 3: Run focused import tests red**

  Run: `./mvnw -Dtest='ImportHistoryComponentTests,UserImportConfirmationApplierTests,UserImportConfirmationApiComponentTests,OrganisationImportConfirmationApiComponentTests' test -ntp`

  Expected: FAIL because confirmations do not yet open an import history context or checkpoint.

- [ ] **Step 4: Instrument both confirmation boundaries**

  Open one explicit import context around each successful confirmation, capture the locked current state, append a `PRE_IMPORT` checkpoint, and record concrete events through the existing appliers. Preserve the current durable confirmation receipts and their lost-response behavior.

- [ ] **Step 5: Remove residual direct revision advancement**

  Make `OrganisationWrite` the only post-baseline path that advances the revision. Add an architecture test that scans production bytecode/source for direct `markChanged()` or revision mutation outside the setup baseline and history package.

- [ ] **Step 6: Run import and architecture tests green**

  Run: `./mvnw -Dtest='ImportHistoryComponentTests,UserImportConfirmationApplierTests,UserImportConfirmationApiComponentTests,OrganisationImportConfirmationApiComponentTests,OrganisationHistoryArchitectureTests' test -ntp`

  Expected: PASS with exactly one revision and change set per effective import.

- [ ] **Step 7: Commit import history integration**

  ```bash
  git add src/main/java/com/jm/simpleorgchart/userimport src/main/java/com/jm/simpleorgchart/orgimport src/main/java/com/jm/simpleorgchart/setup src/test/java/com/jm/simpleorgchart/userimport src/test/java/com/jm/simpleorgchart/orgimport src/test/java/com/jm/simpleorgchart/history
  git commit -m "feat: record import history"
  ```

### Task 10: Administrator ledger read API and human-readable projection

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/history/api/HistorySummaryResponse.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/api/HistoryDetailResponse.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/api/HistoryHeadResponse.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/api/OrganisationHistoryResponseFactory.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/api/OrganisationHistoryController.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/api/OrganisationHistoryApiExceptionHandler.java`
- Modify: `src/main/java/com/jm/simpleorgchart/auth/SecurityConfiguration.java`
- Create: `src/test/java/com/jm/simpleorgchart/history/api/OrganisationHistoryResponseFactoryTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/history/api/OrganisationHistoryControllerTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/history/api/OrganisationHistoryApiComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/auth/SecurityComponentTests.java`

**Interfaces:**
- Consumes: Task 3 stored change sets/events and Task 5 cursor projection.
- Produces: `HistorySummaryResponse summary(StoredOrganisationChangeSet set,List<EncodedHistoryEvent> events,HistoryCursor cursor)`, `HistoryDetailResponse detail(...)`, and `HistoryHeadResponse head(...)`; `GET /api/history?beforeRevision=&limit=`, `GET /api/history/{changeSetId}`, and `GET /api/history/head`; typed actor snapshot, commit time, source, action kind, affected subjects, before/new labels, prose, and undo/redo eligibility.

- [ ] **Step 1: Write failing human-readable projection tests**

  Cover every version-1 semantic event and control change set. Assert sentences and structured fields identify what changed and previous/new manager, team, role, occupant, user/profile value, field definition, visibility, or photo presence without exposing raw photo bytes or authentication identity data.

- [ ] **Step 2: Write failing API/security tests**

  Assert newest-first cursor pagination without gaps/duplicates, bounded limit, detail event ordering, revision-0 baseline visibility, 404s without existence leaks, current head/redo depth, `no-store`, CSRF rules, admin success, and USER/anonymous rejection.

- [ ] **Step 3: Run API tests red**

  Run: `./mvnw -Dtest='OrganisationHistoryResponseFactoryTests,OrganisationHistoryControllerTests,OrganisationHistoryApiComponentTests,SecurityComponentTests' test -ntp`

  Expected: FAIL because the API and projections do not exist.

- [ ] **Step 4: Implement the response factory and endpoints**

  Keep prose rendering versioned and server-side so stored events remain language-neutral. Return structured before/after values alongside concise English text. Resolve deleted actors solely from the immutable actor display snapshot stored on the change set.

- [ ] **Step 5: Enforce administrator-only, non-cacheable access**

  Add `/api/history/**` to the explicit administrator matcher before broader authenticated matchers. Apply the repository's JSON error envelope and `Cache-Control: no-store` to success and error responses.

- [ ] **Step 6: Run API/security tests green**

  Run: `./mvnw -Dtest='OrganisationHistoryResponseFactoryTests,OrganisationHistoryControllerTests,OrganisationHistoryApiComponentTests,SecurityComponentTests' test -ntp`

  Expected: PASS.

- [ ] **Step 7: Commit the read API**

  ```bash
  git add src/main/java/com/jm/simpleorgchart/history/api src/main/java/com/jm/simpleorgchart/auth/SecurityConfiguration.java src/test/java/com/jm/simpleorgchart/history/api src/test/java/com/jm/simpleorgchart/auth
  git commit -m "feat: expose administrator change history"
  ```

### Task 11: Strict-head single-step undo and redo

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/history/OrganisationHistoryLiveApplier.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/OrganisationHistoryControlService.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/HistoryControlCommand.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/HistoryControlResult.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/api/HistoryControlRequest.java`
- Modify: `src/main/java/com/jm/simpleorgchart/history/api/OrganisationHistoryController.java`
- Create: `src/test/java/com/jm/simpleorgchart/history/OrganisationHistoryLiveApplierTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/history/OrganisationHistoryControlServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/history/api/OrganisationHistoryApiComponentTests.java`

**Interfaces:**
- Consumes: Task 1–2 semantic events, Task 3 cursor/store, Task 5 locked recorder, Task 7 blob store, Task 8 replay verification.
- Produces: `HistoryControlResult undoOne(HistoryControlCommand command)` and `HistoryControlResult redoOne(HistoryControlCommand command)`, where the command contains expected numeric revision, target change-set UUID, actor/context, and optional range receipt item UUID; plus `POST /api/history/undo` and `POST /api/history/redo`. Each successful control action is a new immutable revision.

- [ ] **Step 1: Write failing strict-stack policy tests**

  Assert only the active ordinary head is undoable, redo only targets the top redo entry, ranges cannot cross baseline, stale expected revision returns conflict, and no-op/failed controls leave cursor/revision unchanged. Assert a successful ordinary write after undo clears all redo eligibility only when it commits.

- [ ] **Step 2: Write failing live-application tests**

  Cover dependency-safe create/update/delete for every event family, recreation with stable UUIDs, optimistic-lock conflicts, uniqueness conflicts, absent manager/team/role/occupant restoration, profile definition/value order, and photo restoration from a verified digest.

- [ ] **Step 3: Pin concrete control-event semantics**

  Assert undo stores the actual inverse events in the order executed and links `target_change_set_id`; redo stores actual reapplied events and links both target/origin as designed. Delete or mutate the original in-memory representation and prove replay still succeeds using only persisted control events.

- [ ] **Step 4: Run control tests red**

  Run: `./mvnw -Dtest='OrganisationHistoryLiveApplierTests,OrganisationHistoryControlServiceTests,OrganisationHistoryApiComponentTests' test -ntp`

  Expected: FAIL because control services/endpoints do not exist.

- [ ] **Step 5: Implement one locked transaction per control action**

  Lock the organisation/cursor, validate expected head and target, load/verify blobs before mutating, apply concrete events to live repositories, record a `UNDO` or `REDO` change set through Task 5, advance the cursor, and compare the resulting live state with pure reducer output before commit.

- [ ] **Step 6: Run strict-stack and component tests green**

  Run: `./mvnw -Dtest='OrganisationHistoryLiveApplierTests,OrganisationHistoryControlServiceTests,OrganisationHistoryApiComponentTests' test -ntp`

  Expected: PASS, including rollback after injected mid-apply failures.

- [ ] **Step 7: Commit single-step controls**

  ```bash
  git add src/main/java/com/jm/simpleorgchart/history src/test/java/com/jm/simpleorgchart/history
  git commit -m "feat: add strict history undo and redo"
  ```

### Task 12: Restart-safe serial undo/redo ranges and durable receipts

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/history/HistoryRangeCommand.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/HistoryRangeReceipt.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/OrganisationHistoryRangeService.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/OrganisationHistoryRangeItemExecutor.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/api/HistoryRangeRequest.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/api/HistoryRangeReceiptResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/history/api/OrganisationHistoryController.java`
- Create: `src/test/java/com/jm/simpleorgchart/history/OrganisationHistoryRangeServiceTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/history/OrganisationHistoryRangeRestartTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/history/OrganisationHistoryRangeConcurrencyTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/history/api/OrganisationHistoryApiComponentTests.java`

**Interfaces:**
- Consumes: Task 3 durable receipts and Task 11 single-step controls.
- Produces: `HistoryRangeReceipt undoRange(HistoryRangeCommand command)`, `HistoryRangeReceipt redoRange(HistoryRangeCommand command)`, and `HistoryControlResult OrganisationHistoryRangeItemExecutor.execute(UUID receiptId,int itemIndex,long expectedRevision)` with `REQUIRES_NEW`; resumable `POST /api/history/undo-range`, `POST /api/history/redo-range`, and `GET /api/history/ranges/{receiptId}`.

- [ ] **Step 1: Write failing range-validation tests**

  Assert selected IDs form an exact contiguous prefix of the eligible undo or redo stack in execution order, are non-empty and bounded, never include revision 0, and bind to actor, operation, initial expected head, ordered targets, and idempotency key.

- [ ] **Step 2: Write failing partial-success tests**

  Inject failure at item N and assert items 1..N-1 remain committed, item N records a sanitized terminal failure, later items stay unattempted, the receipt reports counts/current head, and retrying the same key returns that receipt without duplicating successful controls.

- [ ] **Step 3: Add Review Focus restart/lost-response/concurrency tests**

  Simulate a process restart after a committed item but before receipt completion, a lost HTTP response, two requests with the same key, and an ordinary write between items. Assert recovery reconciles already-linked control change sets, never duplicates an item, and stops stale after any unexpected head or cleared redo stack.

- [ ] **Step 4: Run range tests red**

  Run: `./mvnw -Dtest='OrganisationHistoryRangeServiceTests,OrganisationHistoryRangeRestartTests,OrganisationHistoryRangeConcurrencyTests,OrganisationHistoryApiComponentTests' test -ntp`

  Expected: FAIL because serial orchestration and range endpoints do not exist.

- [ ] **Step 5: Implement non-atomic orchestration**

  Keep the outer range service non-transactional. Persist/claim the receipt, then invoke a separate Spring bean with `REQUIRES_NEW` once per target. Re-read the cursor and receipt before every item; after restart, reconcile by the unique receipt-item/control link before deciding whether to execute.

- [ ] **Step 6: Implement API response semantics**

  Return one durable receipt for completed, partially completed, failed, or stale ranges. Use an idempotency header consistent with import confirmations, expose only bounded failure codes/messages, and keep all endpoints administrator-only and `no-store`.

- [ ] **Step 7: Run range tests green**

  Run: `./mvnw -Dtest='OrganisationHistoryRangeServiceTests,OrganisationHistoryRangeRestartTests,OrganisationHistoryRangeConcurrencyTests,OrganisationHistoryApiComponentTests' test -ntp`

  Expected: PASS with one database transaction per item and durable partial results.

- [ ] **Step 8: Commit serial range controls**

  ```bash
  git add src/main/java/com/jm/simpleorgchart/history src/test/java/com/jm/simpleorgchart/history
  git commit -m "feat: add serial history ranges"
  ```

### Task 13: Generated browser contract and history client model

**Files:**
- Modify: `openapi/browser-api.json`
- Modify: `src/test/java/com/jm/simpleorgchart/api/OpenApiContractTests.java`
- Create: `frontend/app/features/history/model.ts`
- Create: `frontend/app/features/history/model.test.ts`
- Create: `frontend/app/features/history/api.ts`
- Create: `frontend/app/features/history/api.test.ts`
- Create: `frontend/app/features/history/test-support.ts`

**Interfaces:**
- Consumes: annotated DTOs/controllers from Tasks 10–12 and generated types under `frontend/app/api/generated`.
- Produces: `loadHistory(beforeRevision?: number): Promise<HistoryPage>`, `loadHistoryDetail(id: string): Promise<HistoryDetail>`, `loadHistoryHead(): Promise<HistoryHead>`, `submitHistoryRange(operation: "undo"|"redo",request: HistoryRangeRequest,idempotencyKey: string,csrf: CsrfState): Promise<HistoryRangeReceipt>`, and `loadHistoryRangeReceipt(id: string): Promise<HistoryRangeReceipt>`; no handwritten duplicate transport types.

- [ ] **Step 1: Extend OpenAPI contract assertions**

  Assert every history path, method, status/error schema, `Idempotency-Key`, expected-head field, UUID/instant format, enum, page/range bound, and `no-store` response. Assert retained blob bytes and internal event payload JSON never appear in the browser contract.

- [ ] **Step 2: Regenerate the checked-in browser API snapshot**

  Run: `./mvnw -Dtest=OpenApiContractTests -Dopenapi.snapshot.update=true test -ntp`

  Expected: PASS and update `openapi/browser-api.json` only through the contract test.

- [ ] **Step 3: Write failing client parser tests**

  Cover valid summaries/details/head/receipts, unknown enum/status, malformed UUID/instant, absent required before/after values, partial range results, and standard API error parsing.

- [ ] **Step 4: Run frontend model tests red**

  Run: `npm --prefix frontend run test:source -- app/features/history/model.test.ts app/features/history/api.test.ts`

  Expected: FAIL because the history client does not exist.

- [ ] **Step 5: Implement generated-schema-backed client wrappers**

  Import generated request/response schemas, keep fetch/CSRF/error handling aligned with existing feature clients, and add only domain-friendly transformations such as `Date` conversion and discriminated status unions.

- [ ] **Step 6: Run contract and client tests green**

  Run: `./mvnw -Dtest=OpenApiContractTests test -ntp`

  Run: `npm --prefix frontend run generate:api && npm --prefix frontend run test:source -- app/features/history/model.test.ts app/features/history/api.test.ts`

  Expected: PASS without manual changes under `frontend/app/api/generated`.

- [ ] **Step 7: Commit the browser contract**

  ```bash
  git add openapi/browser-api.json src/test/java/com/jm/simpleorgchart/api/OpenApiContractTests.java frontend/app/features/history
  git commit -m "feat: add change history browser contract"
  ```

### Task 14: Administrator ledger and serial control UI

**Files:**
- Create: `frontend/app/routes/history.tsx`
- Create: `frontend/app/features/history/history-page.tsx`
- Create: `frontend/app/features/history/history-ledger.tsx`
- Create: `frontend/app/features/history/history-entry.tsx`
- Create: `frontend/app/features/history/history-control-dialog.tsx`
- Create: `frontend/app/features/history/history-range-progress.tsx`
- Create: `frontend/app/features/history/use-history.ts`
- Create: `frontend/app/features/history/history-page.test.tsx`
- Create: `frontend/app/features/history/history-ledger.test.tsx`
- Create: `frontend/app/features/history/history-control-dialog.test.tsx`
- Modify: `frontend/app/components/app-shell.tsx`
- Modify: `frontend/app/components/app-shell.test.tsx`
- Modify: `frontend/app/routes.test.ts`

**Interfaces:**
- Consumes: Task 13 client and current authenticated session/administrator guard.
- Produces: `HistoryPage(): ReactElement`, `HistoryLedger(props: HistoryLedgerProps): ReactElement`, `HistoryControlDialog(props: HistoryControlDialogProps): ReactElement`, and `HistoryRangeProgress(props: HistoryRangeProgressProps): ReactElement`; administrator-only `/history` with Ledger and Compare tabs, newest-first expansion, constrained contiguous selection, confirmation, serial progress, and durable partial results. Compare is a clear placeholder until Task 16.

- [ ] **Step 1: Write failing navigation/route tests**

  Assert the History item and route exist only for administrators, preserve direct-route administrator guard behavior, mark navigation current, and expose accessible Ledger/Compare tabs.

- [ ] **Step 2: Write failing ledger rendering tests**

  Assert local browser time, revision, actor, source/kind/status labels, baseline, before/after details, loading/empty/error/pagination states, undo/redo relationships, blocked actions, and invalidated redo branches.

- [ ] **Step 3: Write failing contiguous-selection tests**

  Starting at the current undo or redo head, assert checking a farther row auto-selects the exact intervening range, unchecking truncates it, ineligible rows cannot be selected, and stale refresh clears unsafe selection. Verify undo displays newest-first execution and redo original-order execution.

- [ ] **Step 4: Write failing confirmation/progress tests**

  Assert the dialog names every action in execution order and warns that earlier successes will remain after failure. Mock completed, partial, failed, stale, lost-response/retrieved-receipt, and redo-cleared outcomes with completed/failed/unstarted item states.

- [ ] **Step 5: Run history UI tests red**

  Run: `npm --prefix frontend run test:source -- app/components/app-shell.test.tsx app/routes.test.ts app/features/history`

  Expected: FAIL because route/components do not exist.

- [ ] **Step 6: Implement the ledger with accessible controls**

  Use semantic lists/tables, ordinary checkboxes/buttons, explicit text plus colour/status chips, focus restoration after dialogs, live-region progress summaries, and server-returned head/eligibility as authority. Generate a fresh idempotency key per confirmed range and reuse it on uncertain retry.

- [ ] **Step 7: Run focused UI tests green**

  Run: `npm --prefix frontend run test:source -- app/components/app-shell.test.tsx app/routes.test.ts app/features/history`

  Expected: PASS.

- [ ] **Step 8: Commit the ledger UI**

  ```bash
  git add frontend/app/routes/history.tsx frontend/app/features/history frontend/app/components/app-shell.tsx frontend/app/components/app-shell.test.tsx frontend/app/routes.test.ts
  git commit -m "feat: add organisation history ledger"
  ```

### Task 15: Historical boundaries and typed comparison API

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/history/compare/HistoryBoundary.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/compare/OrganisationHistoryDiff.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/compare/OrganisationHistoryDiffer.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/compare/OrganisationHistoryCompareService.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/api/HistoryBoundariesResponse.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/api/HistoricalOrgChartResponse.java`
- Create: `src/main/java/com/jm/simpleorgchart/history/api/HistoryCompareResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/history/api/OrganisationHistoryController.java`
- Create: `src/test/java/com/jm/simpleorgchart/history/compare/OrganisationHistoryDifferTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/history/compare/OrganisationHistoryCompareServiceTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/history/compare/OrganisationHistoryComparePerformanceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/history/api/OrganisationHistoryApiComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/api/OpenApiContractTests.java`

**Interfaces:**
- Consumes: Task 8 replay/date resolution and complete logical history states.
- Produces: `OrganisationHistoryDiff OrganisationHistoryDiffer.diff(OrganisationHistoryState from,OrganisationHistoryState to)` and `HistoryCompareResponse OrganisationHistoryCompareService.compare(Instant from,Instant to)`; `GET /api/history/boundaries` and `GET /api/history/compare?from=<instant>&to=<instant>`; each input resolves to the latest committed revision at or before that instant and returns `HistoricalOrgChartResponse` for both complete states plus typed structural/non-structural differences.

- [ ] **Step 1: Write failing boundary-resolution tests**

  Assert exact timestamp, between-change instant, current/future instant, equal instant, baseline instant, and pre-baseline instant. Pre-baseline is unavailable, not an empty chart. Return requested instant plus resolved revision/timestamp for both sides.

- [ ] **Step 2: Write failing typed-diff tests**

  Cover added/removed/renamed users and positions; previous/new manager, team, job role, and occupant; vacancy changes; roles/emails; catalogue details; standard/custom profile values; visibility; field definitions/options; and photo presence/digest metadata without bytes.

- [ ] **Step 3: Write failing chart DTO/API tests**

  Assert each side is a complete org chart preserving current root, reporting lines, teams, role labels, people, and vacancies. Assert stable changed-node IDs, explicit previous/new labels, administrator-only access, `no-store`, bounded input, and replay/blocking error codes.

- [ ] **Step 4: Add a representative performance budget**

  Build a deterministic large bounded organisation and history stream, warm once, then assert comparison stays within the documented test-environment budget and bounded memory/payload size. Choose and record the initial budget from a measured baseline rather than silently weakening the test.

- [ ] **Step 5: Run compare tests red**

  Run: `./mvnw -Dtest='OrganisationHistoryDifferTests,OrganisationHistoryCompareServiceTests,OrganisationHistoryComparePerformanceTests,OrganisationHistoryApiComponentTests' test -ntp`

  Expected: FAIL because comparison services/endpoints do not exist.

- [ ] **Step 6: Implement pure diff and replay-backed comparison**

  Resolve boundaries once, replay each revision through Task 8, compute the diff with deterministic ordering, and map logical state to chart DTOs without exposing persistence entities, raw semantic payload JSON, profile-photo bytes, or identity links.

- [ ] **Step 7: Update and verify the browser contract**

  Run: `./mvnw -Dtest=OpenApiContractTests -Dopenapi.snapshot.update=true test -ntp`

  Run: `./mvnw -Dtest='OrganisationHistoryDifferTests,OrganisationHistoryCompareServiceTests,OrganisationHistoryComparePerformanceTests,OrganisationHistoryApiComponentTests,OpenApiContractTests' test -ntp`

  Expected: PASS with measured comparison diagnostics limited to revisions/counts/duration.

- [ ] **Step 8: Commit comparison API**

  ```bash
  git add src/main/java/com/jm/simpleorgchart/history src/test/java/com/jm/simpleorgchart/history src/test/java/com/jm/simpleorgchart/api/OpenApiContractTests.java openapi/browser-api.json
  git commit -m "feat: compare historical organisation states"
  ```

### Task 16: Side-by-side visual comparison UI

**Files:**
- Modify: `frontend/app/features/history/model.ts`
- Modify: `frontend/app/features/history/api.ts`
- Create: `frontend/app/features/history/history-compare.tsx`
- Create: `frontend/app/features/history/history-boundary-picker.tsx`
- Create: `frontend/app/features/history/history-compare-chart.tsx`
- Create: `frontend/app/features/history/history-non-structural-diff.tsx`
- Create: `frontend/app/features/history/history-compare.test.tsx`
- Create: `frontend/app/features/history/history-boundary-picker.test.tsx`
- Create: `frontend/app/features/history/history-compare-chart.test.tsx`
- Modify: `frontend/app/features/history/history-page.tsx`
- Modify: `frontend/app/features/org-chart/graph.tsx`
- Modify: `frontend/app/features/org-chart/graph-node.ts`
- Modify: `frontend/app/features/org-chart/graph.test.tsx`

**Interfaces:**
- Consumes: Task 15 generated comparison contract and the existing org-chart graph/model conventions.
- Produces: `loadHistoryBoundaries(): Promise<HistoryBoundaries>`, `compareHistory(from: Date,to: Date): Promise<HistoryComparison>`, `HistoryCompare(props: HistoryCompareProps): ReactElement`, `HistoryBoundaryPicker(props: HistoryBoundaryPickerProps): ReactElement`, and `HistoryCompareChart(props: HistoryCompareChartProps): ReactElement`; browser-local inputs, resolved-boundary labels, swap, two complete synchronized charts, changed-node highlighting, and adjacent non-structural changes.

- [ ] **Step 1: Write failing boundary-picker tests**

  Assert local date/time conversion to an ISO instant, default current plus useful earlier boundary, resolved revision/timestamp display, swap, unavailable pre-baseline, same-revision, loading, and replay-error states. Include DST overlap/gap cases through an injected time-zone/date adapter.

- [ ] **Step 2: Write failing side-by-side chart tests**

  Assert both complete charts render with previous/new headings, matching stable node IDs, vacancies, structural highlights, explicit old/new manager/team/role/occupant text, linked keyboard navigation, screen-reader descriptions, and no colour-only meaning.

- [ ] **Step 3: Write failing non-structural diff tests**

  Assert accessible grouped lists for profile, visibility, photo metadata, field definitions/options, user roles, names/emails, and catalogue changes, including empty and large bounded lists.

- [ ] **Step 4: Run compare UI tests red**

  Run: `npm --prefix frontend run generate:api && npm --prefix frontend run test:source -- app/features/history app/features/org-chart/graph.test.tsx`

  Expected: FAIL because comparison components do not exist.

- [ ] **Step 5: Extract reusable read-only chart inputs**

  Adapt the existing graph to accept a supplied complete chart model and optional node annotations while leaving the live org-chart behavior unchanged. Use the same deterministic layout seed/order on both sides and synchronize pan/zoom only when it improves readability and remains keyboard operable.

- [ ] **Step 6: Implement the selected side-by-side design**

  Render responsive side-by-side panels on wide screens and clearly labelled stacked panels on narrow screens. Pair highlight colours with icons/text, show requested and resolved times, and keep historical photos as metadata only.

- [ ] **Step 7: Run focused frontend verification**

  Run: `npm --prefix frontend run test:source -- app/features/history app/features/org-chart/graph.test.tsx`

  Run: `npm --prefix frontend run typecheck:source`

  Expected: PASS.

- [ ] **Step 8: Commit visual comparison**

  ```bash
  git add frontend/app/features/history frontend/app/features/org-chart frontend/app/routes/history.tsx
  git commit -m "feat: add visual history comparison"
  ```

### Task 17: Operability, documentation, real-browser journeys, and full verification

**Files:**
- Create: `docs/adr/0014-use-a-transactional-semantic-event-ledger.md`
- Modify: `docs/adr/README.md`
- Modify: `README.md`
- Create: `docs/administration.md`
- Create: `docs/importing-organisation-data.md`
- Create: `src/test/java/com/jm/simpleorgchart/ui/pages/HistoryPage.java`
- Create: `src/test/java/com/jm/simpleorgchart/ui/OrganisationHistoryUiJourneyIT.java`
- Modify: `src/test/java/com/jm/simpleorgchart/ui/pages/Navigation.java`
- Create: `src/test/java/com/jm/simpleorgchart/history/OrganisationHistoryAuditTests.java`

**Interfaces:**
- Consumes: the complete feature.
- Produces: privacy-safe operational diagnostics, recorded architectural rationale, administrator guidance, import terminology, and end-to-end evidence for ledger, import checkpoint, partial serial undo/redo, redo invalidation, and visual comparison.

- [ ] **Step 1: Write failing audit/log-safety tests**

  Capture logs for ordinary write, import, replay, checkpoint, comparison, undo/redo, partial range, integrity failure, and missing blob. Assert operation/outcome/revision/count/duration/correlation are present while names, emails, profile values, documents, event/checkpoint payloads, and photo bytes are absent.

- [ ] **Step 2: Add focused real-browser journeys**

  As an administrator: browse and expand history; observe an import and its pre-import boundary; undo two contiguous actions with serial progress; force/observe a partial failure; retrieve its receipt; redo where allowed; make an ordinary change and observe redo invalidation; compare two local dates side by side. Add a non-admin journey that cannot see navigation and receives access denial on a direct route.

- [ ] **Step 3: Run focused journeys red, then complete missing operability hooks**

  Run: `./mvnw -Dit.test=OrganisationHistoryUiJourneyIT verify -ntp`

  Expected: initially FAIL until required diagnostics/selectors are present; then PASS without weakening authorization or using timing sleeps.

- [ ] **Step 4: Record the architecture decision**

  Document why V1 uses a transactional append-only semantic ledger plus relational live state, how complete/versioned events narrow a later full-CQRS/event-sourcing migration, why control change sets persist concrete events, and which responsibilities deliberately remain outside the event-sourced boundary.

- [ ] **Step 5: Document administrator behavior and data consequences**

  Explain the permanent revision-0 baseline, strict global stack, contiguous ranges, per-item commits/partial completion, redo invalidation, retained historical personal/photo data, comparison date resolution, import checkpoint versus confirmation receipt, and that cleanup controls are not yet available.

- [ ] **Step 6: Run backend verification**

  Run: `./mvnw test -ntp`

  Expected: PASS.

- [ ] **Step 7: Run frontend verification**

  Run: `npm --prefix frontend run verify`

  Expected: PASS.

- [ ] **Step 8: Run database/replay parity and browser journeys**

  Run: `./mvnw -Dtest='OrganisationHistoryIntegrityServiceTests,ImportHistoryComponentTests,OrganisationHistoryRangeRestartTests,OrganisationHistoryRangeConcurrencyTests' test -ntp`

  Run: `./mvnw -Dit.test=OrganisationHistoryUiJourneyIT verify -ntp`

  Expected: PASS with replay equal to current logical relational state and no direct revision-only writers.

- [ ] **Step 9: Inspect final diff and commit hardening**

  Run: `git diff --check`

  Run: `git status --short`

  Expected: no whitespace errors, generated build output, credentials, imported documents, or unrelated changes.

  ```bash
  git add README.md docs/adr/0014-use-a-transactional-semantic-event-ledger.md docs/adr/README.md docs/administration.md docs/importing-organisation-data.md src/test/java/com/jm/simpleorgchart/ui src/test/java/com/jm/simpleorgchart/history/OrganisationHistoryAuditTests.java
  # Stage only any additional diagnostics/selectors intentionally changed in this task after reviewing git status.
  git commit -m "docs: complete change history delivery"
  ```

---

## Final acceptance checklist

- [ ] Fresh setup completes once at revision 0 with one immutable visible baseline and no undo below it.
- [ ] Every effective post-baseline revision-producing path writes exactly one same-transaction change set; failed/no-op work writes none.
- [ ] Every version-1 event is semantic, typed, strict, replayable, invertible where allowed, and human-readable after referenced records are renamed/deleted.
- [ ] Replay from baseline and compatible checkpoints exactly equals live logical state; unknown events, corrupt baseline, and missing blobs block safely.
- [ ] Ledger, comparison, retained history, controls, and receipts are administrator-only and `no-store`.
- [ ] Strict undo/redo accepts only the global head and contiguous ranges; each range item is an independent transaction with restart-safe durable partial results.
- [ ] A successful ordinary change clears redo; failed/no-op work does not; invalidated branches remain visible.
- [ ] Undoing user deletion restores organisation/profile/photo state but never recreates OIDC identity links.
- [ ] Both imports create a pre-import checkpoint and exactly one semantic import change set without duplicating existing confirmation receipts.
- [ ] Two browser-local instants resolve visibly to revisions and render complete accessible side-by-side charts plus non-structural differences.
- [ ] Backend, frontend, OpenAPI, replay parity, concurrency/restart, privacy-log, and real-browser suites pass from a clean checkout.
