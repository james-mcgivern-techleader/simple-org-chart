# Organisation Revision Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add one durable organisation revision and one global write lock that advances exactly once for every successful transaction changing users, teams, or job roles.

**Architecture:** Extend the existing `application_setup` singleton in the V2 fresh-database baseline and use its pessimistic row lock as the sole organisation write lock. `OrganisationWriteGuard` binds an idempotence marker to the active Spring transaction with `TransactionSynchronizationManager.bindSynchronizedResource`, while a returned `OrganisationWrite` handle separates locking from conditional `markChanged()` calls. All production mutation services enter through this guard; the existing administrator row lock and reporting advisory lock are removed.

**Tech Stack:** Java 25, Spring Boot 4.1.1, Spring Framework 7 transaction synchronization, Spring Data JPA, PostgreSQL, Flyway, JUnit 5, Mockito, AssertJ, Testcontainers

**Spec:** `docs/superpowers/specs/2026-10-28-organisation-revision-design.md`

## Global Constraints

- Amend `V2__create_application_setup.sql`; do not add V3 because all databases are disposable local development databases.
- Store `organisation_revision` as non-negative `BIGINT NOT NULL DEFAULT 0`; fail rather than wrap at `Long.MAX_VALUE`.
- Acquire the `application_setup` singleton row before organisation reads that decide a mutation.
- Advance at most once per transaction, including nested service calls and after a JPA flush/clear.
- Failed or rolled-back mutations do not change the committed revision.
- User, team, and job-role commands mark changed; setup-only team skip and no-op OIDC login do not.
- Use the existing Spring transaction API; add no third-party transaction-context dependency.
- Remove `AdministratorWriteLock` and `ReportingLineWriteLock`; the singleton row is the only organisation mutation lock.
- Preserve all existing HTTP contracts and the pure user-import engine.
- Preserve the user's unrelated uncommitted change in `src/main/java/com/jm/simpleorgchart/userimport/UserImportEngine.java`.

## Review Focus

- A nested guarded service after `EntityManager.flush()` and `clear()` must not increment twice; covered by Task 1 guard integration tests.
- A transaction that marks changed and then fails must leave both organisation data and revision unchanged; covered by Tasks 1 and 2 rollback tests.
- An unchanged OIDC login must not increment, while provisioning, email synchronization, and first-admin grant must; covered by Task 4 unit and component tests.
- Competing reporting-line and final-administrator writes must serialize on the singleton row and preserve their invariants; covered by Task 2 concurrency tests.
- Revision overflow or a negative database value must fail safely rather than wrap or commit invalid state; covered by Task 1 domain and repository tests.

---

### Task 1: Revision Baseline and Transaction-Bound Guard

**Files:**
- Modify: `src/main/resources/db/migration/V2__create_application_setup.sql`
- Modify: `src/main/java/com/jm/simpleorgchart/setup/ApplicationSetup.java`
- Create: `src/main/java/com/jm/simpleorgchart/setup/OrganisationWrite.java`
- Create: `src/main/java/com/jm/simpleorgchart/setup/OrganisationWriteGuard.java`
- Modify: `src/test/java/com/jm/simpleorgchart/setup/ApplicationSetupTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/setup/ApplicationSetupRepositoryTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/setup/OrganisationWriteGuardTests.java`

**Interfaces:**
- Consumes: `ApplicationSetupRepository.findSingletonForUpdate()` and an active Spring transaction.
- Produces: `long ApplicationSetup.getOrganisationRevision()`; package-private `void ApplicationSetup.advanceOrganisationRevision()`; public `OrganisationWrite OrganisationWriteGuard.lock()`; public `void OrganisationWrite.markChanged()`; package-private `ApplicationSetup OrganisationWrite.setup()` for setup-package workflows.

- [ ] **Step 1: Write failing entity and baseline tests**

Add these assertions:

- `ApplicationSetupTests.newSingletonStartsAtRevisionZeroAndAdvancesMonotonically`: `unclaimed()` starts at `0`, then two direct advances produce `1` and `2`.
- `ApplicationSetupTests.revisionOverflowFailsInsteadOfWrapping`: set the package-owned entity to `Long.MAX_VALUE` through a focused test helper or reflection and assert `ArithmeticException`, with the value still non-negative.
- `ApplicationSetupRepositoryTests.freshDatabaseContainsOneUnclaimedSetupRow`: also asserts revision `0`.
- `ApplicationSetupRepositoryTests.databaseRejectsNegativeOrganisationRevision`: native SQL `-1` fails.
- `migrationMarksTheLowestExistingAdministratorAsCompleteOwner`: after migrating V1 then the amended V2, also assert revision `0`.

- [ ] **Step 2: Run the baseline tests and verify red**

Run: `./mvnw -Dtest='ApplicationSetupTests,ApplicationSetupRepositoryTests' test -ntp`

Expected: FAIL because the column and entity revision API do not exist.

- [ ] **Step 3: Add the revision to V2 and `ApplicationSetup`**

Add the exact V2 column and check constraint from the spec. Map it with:

```java
@Column(name = "organisation_revision", nullable = false)
private long organisationRevision;

public long getOrganisationRevision();
void advanceOrganisationRevision();
```

Use `Math.incrementExact(organisationRevision)` before assignment so overflow leaves the field unchanged.

- [ ] **Step 4: Run the baseline tests**

Run: `./mvnw -Dtest='ApplicationSetupTests,ApplicationSetupRepositoryTests' test -ntp`

Expected: PASS against a fresh Testcontainers database migrated from the amended baseline.

- [ ] **Step 5: Write failing guard integration tests**

Create `OrganisationWriteGuardTests` as a PostgreSQL `@SpringBootTest`, resetting revision to `0` before each test. Cover:

- `lockWithoutMarkDoesNotAdvanceRevision`;
- `repeatedMarksAndNestedLocksAdvanceOnceInOneTransaction`;
- `flushClearAndNestedLockStillAdvanceOnlyOnce`;
- `separateTransactionsAdvanceSeparately`;
- `rollbackAfterMarkLeavesCommittedRevisionUnchanged`;
- `markChangedAfterTransactionCompletionIsRejected`;
- `lockRequiresAnExistingTransaction`; and
- `concurrentTransactionsSerializeOnTheSingletonRow`, using latches, backend PIDs, bounded PostgreSQL lock-wait polling, and no sleeps.

Read committed revision in a separate transaction or with `JdbcTemplate` after each tested transaction; never rely on a stale managed singleton.

- [ ] **Step 6: Run the guard test and verify red**

Run: `./mvnw -Dtest=OrganisationWriteGuardTests test -ntp`

Expected: FAIL because the guard and write handle do not exist.

- [ ] **Step 7: Implement the transaction-bound guard and handle**

`OrganisationWriteGuard.lock()` must use `Propagation.MANDATORY`, call `findSingletonForUpdate()`, and throw `IllegalStateException("Application setup state is missing")` if absent. Bind one private-keyed transaction state with `TransactionSynchronizationManager.bindSynchronizedResource`; reuse it on nested calls.

`OrganisationWrite.markChanged()` must verify its state is still bound to the current transaction, advance its managed setup only when the shared state is not already advanced, and then set the marker. `setup()` remains package-private. Do not implement custom thread-local cleanup.

- [ ] **Step 8: Run the guard and setup tests**

Run: `./mvnw -Dtest='ApplicationSetupTests,ApplicationSetupRepositoryTests,OrganisationWriteGuardTests' test -ntp`

Expected: PASS, including rollback, persistence-context clear, and deterministic cross-transaction blocking.

- [ ] **Step 9: Commit the revision primitive**

```bash
git add src/main/resources/db/migration/V2__create_application_setup.sql src/main/java/com/jm/simpleorgchart/setup/ApplicationSetup.java src/main/java/com/jm/simpleorgchart/setup/OrganisationWrite.java src/main/java/com/jm/simpleorgchart/setup/OrganisationWriteGuard.java src/test/java/com/jm/simpleorgchart/setup/ApplicationSetupTests.java src/test/java/com/jm/simpleorgchart/setup/ApplicationSetupRepositoryTests.java src/test/java/com/jm/simpleorgchart/setup/OrganisationWriteGuardTests.java
git commit -m "feat: add organisation revision guard"
```

### Task 2: User Mutations and Consolidated Invariant Locking

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserProfileService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/ReportingLineValidator.java`
- Delete: `src/main/java/com/jm/simpleorgchart/user/AdministratorWriteLock.java`
- Delete: `src/main/java/com/jm/simpleorgchart/user/ReportingLineWriteLock.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserProfileServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/ReportingLineValidatorTests.java`
- Delete: `src/test/java/com/jm/simpleorgchart/user/ReportingLineWriteLockTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/AdministratorConcurrencyTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/ReportingLineConcurrencyTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/user/UserRevisionComponentTests.java`

**Interfaces:**
- Consumes: Task 1 `OrganisationWriteGuard.lock()` and `OrganisationWrite.markChanged()`.
- Produces: all `UserService` and `UserProfileService` write methods serialized and revisioned; `ReportingLineValidator(UserRepository repository)` with no lock dependency.

- [ ] **Step 1: Write failing user-service guard tests**

Mock `OrganisationWriteGuard` and `OrganisationWrite` in `UserServiceTests` and `UserProfileServiceTests`. For create, replace, delete, and profile update, verify `guard.lock()` occurs before the first repository or catalogue read and `markChanged()` is called. For existing validation failures, assert the entity/repository outcome remains unchanged; marking is allowed because the real transaction rolls back.

Update `ReportingLineValidatorTests` to construct the validator with only `UserRepository` and retain all graph-validation assertions.

- [ ] **Step 2: Run focused unit tests and verify red**

Run: `./mvnw -Dtest='UserServiceTests,UserProfileServiceTests,ReportingLineValidatorTests' test -ntp`

Expected: FAIL because user services do not accept the guard and the validator still requires the advisory lock.

- [ ] **Step 3: Wire the global guard through user mutation services**

Inject `OrganisationWriteGuard` into both services. At the start of each transactional write method, call `lock()`, then `markChanged()`, before duplicate, target, manager, team, job-role, reporting, or administrator queries. Preserve existing validation ordering after the guard.

Remove `AdministratorWriteLock`. Remove `ReportingLineWriteLock` from `ReportingLineValidator`; the validator only traverses `UserRepository` because its callers now hold the global lock.

- [ ] **Step 4: Run focused unit tests**

Run: `./mvnw -Dtest='UserServiceTests,UserProfileServiceTests,ReportingLineValidatorTests' test -ntp`

Expected: PASS with the global lock first and all existing domain outcomes unchanged.

- [ ] **Step 5: Update concurrency tests to the single lock**

Delete `ReportingLineWriteLockTests`. In `ReportingLineConcurrencyTests`, remove the advisory-lock branch and assert both administrative and profile-based inverse assignments wait on `application_setup`. Keep the existing latch/PID polling and prove only one inverse edge commits.

Keep `AdministratorConcurrencyTests` on the same setup-row wait and add revision assertions: the successful transaction advances by one; the rejected competing transaction does not add another increment.

- [ ] **Step 6: Add committed user revision component tests**

Create PostgreSQL-backed `UserRevisionComponentTests` using production services. Record the revision before and after each committed transaction and assert a delta of exactly one for:

- user creation;
- administrator replacement;
- self-profile update; and
- user deletion.

Add one rollback scenario, such as duplicate-email creation or reporting-cycle replacement, and assert revision delta `0` and unchanged user data. Use fresh fixture data and separate `TransactionTemplate` calls so assertions observe committed state.

- [ ] **Step 7: Run user integration and concurrency tests**

Run: `./mvnw -Dtest='UserRevisionComponentTests,AdministratorConcurrencyTests,ReportingLineConcurrencyTests,UserApiComponentTests,UserProfileApiComponentTests' test -ntp`

Expected: PASS with both invariants serialized solely by the singleton row and exact committed revision deltas.

- [ ] **Step 8: Commit consolidated user locking**

```bash
git add src/main/java/com/jm/simpleorgchart/user src/test/java/com/jm/simpleorgchart/user
git commit -m "feat: revision all user mutations"
```

### Task 3: Team, Job-Role, Setup, and Seed Transactions

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/team/TeamService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/jobrole/JobRoleService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/setup/ApplicationSetupService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/setup/SetupWorkflowService.java`
- Modify: `src/test/java/com/jm/simpleorgchart/team/TeamServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/jobrole/JobRoleServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/setup/ApplicationSetupServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/setup/SetupWorkflowServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/team/TeamApiComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/jobrole/JobRoleApiComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/devdata/DevDataSeederComponentTests.java`

**Interfaces:**
- Consumes: Task 1 guard and package-private `OrganisationWrite.setup()`.
- Produces: globally serialized/revisioned team and job-role writes; setup workflows using the same guard; setup-only skip without revision change; one revision increment for the atomic development seed.

- [ ] **Step 1: Write failing catalogue service tests**

Update `TeamServiceTests` and `JobRoleServiceTests` to inject mocked guard/write handles. For every create, replace, and delete method, verify `lock()` and `markChanged()` precede the first repository/user-reference query. Retain duplicate, missing, and in-use error assertions.

- [ ] **Step 2: Run catalogue unit tests and verify red**

Run: `./mvnw -Dtest='TeamServiceTests,JobRoleServiceTests' test -ntp`

Expected: FAIL because the services do not yet depend on the guard.

- [ ] **Step 3: Guard all catalogue mutations**

Inject `OrganisationWriteGuard` into both services and mark changed at the start of each transactional create, replace, and delete method. Leave read methods unguarded.

- [ ] **Step 4: Write failing setup guard tests**

Update `ApplicationSetupServiceTests` and `SetupWorkflowServiceTests` to mock the guard and handles instead of `ApplicationSetupRepository`. Assert `claimFirstLogin` marks only when it grants `ADMIN`; job-role/team/profile setup delegates may mark through their nested domain services; and `skipTeam` locks and advances setup without calling `markChanged()`.

- [ ] **Step 5: Run setup unit tests and verify red**

Run: `./mvnw -Dtest='ApplicationSetupServiceTests,SetupWorkflowServiceTests' test -ntp`

Expected: FAIL because both setup services still lock through the repository directly.

- [ ] **Step 6: Update setup services**

Replace direct `ApplicationSetupRepository.findSingletonForUpdate()` mutation-path use in `ApplicationSetupService` and `SetupWorkflowService` with `OrganisationWriteGuard.lock()` and package-private `write.setup()`.

In `ApplicationSetupService.claimFirstLogin`, call `markChanged()` only when `UNCLAIMED` causes the user to receive `ADMIN` and setup to be claimed. In setup workflow tests, prove job-role/team/profile operations rely on their nested guarded domain service for the increment, while `skipTeam` only locks and never calls `markChanged()`.

- [ ] **Step 7: Run catalogue and setup unit tests**

Run: `./mvnw -Dtest='TeamServiceTests,JobRoleServiceTests,ApplicationSetupServiceTests,SetupWorkflowServiceTests' test -ntp`

Expected: PASS with setup state ordering unchanged.

- [ ] **Step 8: Add committed revision assertions to component tests**

For team and job-role API component tests, capture revision around successful create, replace, and delete requests and assert a delta of one; for duplicate/in-use failures assert delta zero. Reset or compare relative values rather than assuming global test order.

In `DevDataSeederComponentTests`, assert the completed startup seed has revision `1`, proving all nested catalogue and user creates shared one outer transaction. In `secondRunSkipsWithoutChangingData`, also assert the revision is unchanged.

- [ ] **Step 9: Run catalogue, setup, and seed integration tests**

Run: `./mvnw -Dtest='TeamApiComponentTests,JobRoleApiComponentTests,SetupApiComponentTests,DevDataSeederComponentTests' test -ntp`

Expected: PASS with one revision per committed transaction and none for rejected or skipped work.

- [ ] **Step 10: Commit remaining domain coverage**

```bash
git add src/main/java/com/jm/simpleorgchart/team src/main/java/com/jm/simpleorgchart/jobrole src/main/java/com/jm/simpleorgchart/setup src/test/java/com/jm/simpleorgchart/team src/test/java/com/jm/simpleorgchart/jobrole src/test/java/com/jm/simpleorgchart/setup src/test/java/com/jm/simpleorgchart/devdata/DevDataSeederComponentTests.java
git commit -m "feat: revision catalogue and setup mutations"
```

### Task 4: Conditional OIDC Revision and Full Verification

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/auth/AuthenticatedUserService.java`
- Modify: `src/test/java/com/jm/simpleorgchart/auth/AuthenticatedUserServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/auth/AuthenticatedUserComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/auth/AuthenticatedUserConcurrencyTests.java`

**Interfaces:**
- Consumes: Task 1 guard/write and Task 3 conditionally revisioned `ApplicationSetupService.claimFirstLogin`.
- Produces: OIDC path locks before identity/user/setup decisions; provisioning and changed email mark changed; identity linkage and unchanged login alone do not.

- [ ] **Step 1: Write failing OIDC unit tests**

Inject mocked `OrganisationWriteGuard` and `OrganisationWrite`. Add or update tests proving:

- identity validation failure performs no lock or repository access;
- after valid claim validation, `lock()` precedes identity, user, and setup repository/service reads;
- a newly provisioned user calls `markChanged()`;
- linking an existing matching user does not itself call `markChanged()`;
- a different synchronized email calls `markChanged()` before `synchronizeEmail`;
- an unchanged linked email skips the bulk update and does not call `markChanged()`; and
- `ApplicationSetupService.claimFirstLogin` may independently mark the shared transaction when it grants the first `ADMIN` role.

- [ ] **Step 2: Run OIDC unit tests and verify red**

Run: `./mvnw -Dtest='AuthenticatedUserServiceTests,ApplicationSetupServiceTests' test -ntp`

Expected: FAIL because authentication is not yet guarded or conditional on email difference.

- [ ] **Step 3: Implement conditional OIDC revisioning**

Validate the untrusted OIDC identity before locking. Then take `OrganisationWriteGuard.lock()` before identity/user/setup database reads. Pass the handle into the email synchronization helper or otherwise keep it in the changing branch.

Call `markChanged()` for new user creation and before a genuinely different email's targeted bulk update. When the normalized email equals the stored email, skip `existsByEmailAndIdNot`, `synchronizeEmail`, and reload; return the claimed managed user. Do not mark solely for saving a new `UserIdentity` link.

- [ ] **Step 4: Run OIDC unit tests**

Run: `./mvnw -Dtest='AuthenticatedUserServiceTests,ApplicationSetupServiceTests' test -ntp`

Expected: PASS with exact lock order and conditional marking.

- [ ] **Step 5: Add OIDC committed revision scenarios**

Extend `AuthenticatedUserComponentTests` with committed revision deltas for:

- a new first login that provisions the user and grants initial `ADMIN`: delta exactly one despite nested marks;
- a later changed-email login: delta one;
- a later unchanged-email login: delta zero; and
- linking a pre-created matching user while setup is already complete: delta zero.

Update `AuthenticatedUserConcurrencyTests` to keep its deterministic setup-row wait proof with the new guard and assert repeat login cannot deadlock with replace/delete. Include revision outcomes appropriate to the committed operations without assuming which racing transaction starts first.

- [ ] **Step 6: Run authentication integration tests**

Run: `./mvnw -Dtest='AuthenticatedUserComponentTests,AuthenticatedUserConcurrencyTests,AuthenticatedUserServiceTests,ApplicationSetupServiceTests' test -ntp`

Expected: PASS with no-op logins stable and every actual user change revisioned once.

- [ ] **Step 7: Run the complete backend suite and static diff checks**

Run: `./mvnw test -ntp`

Expected: PASS for the complete Java and frontend verification lifecycle.

Run: `git diff --check`

Expected: no whitespace errors. Confirm `git diff -- src/main/java/com/jm/simpleorgchart/userimport/UserImportEngine.java` still contains only the user's pre-existing edit.

- [ ] **Step 8: Commit authentication coverage**

```bash
git add src/main/java/com/jm/simpleorgchart/auth/AuthenticatedUserService.java src/test/java/com/jm/simpleorgchart/auth/AuthenticatedUserServiceTests.java src/test/java/com/jm/simpleorgchart/auth/AuthenticatedUserComponentTests.java src/test/java/com/jm/simpleorgchart/auth/AuthenticatedUserConcurrencyTests.java
git commit -m "feat: revision authenticated user changes"
```

- [ ] **Step 9: Record the local database reset requirement**

In the implementation handoff, state that the amended V2 checksum requires recreating any existing local PostgreSQL volume. Do not add production migration or rollback instructions.
