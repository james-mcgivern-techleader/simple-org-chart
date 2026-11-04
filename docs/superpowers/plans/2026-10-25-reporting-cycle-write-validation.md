# Reporting Cycle Write Validation Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Reject cyclic reporting assignments atomically across every supported application write path, including concurrent writes, and show an actionable frontend error.

**Architecture:** Add a focused user-domain validator that acquires one PostgreSQL transaction-level advisory lock and walks only the proposed manager's ancestor chain. Wire it into admin replacement and profile update before mutation; setup inherits the rule through profile delegation. Preserve the stable `REPORTING_CYCLE` API code through narrow typed frontend results so each form can distinguish it from generic save failures.

**Tech Stack:** Java 25, Spring Boot 4.1, Spring Data JPA, Spring JDBC, PostgreSQL 17, JUnit 5, Mockito, MockMvc, Testcontainers, TypeScript 6, React 19, Material UI 9, Vitest 5

**Spec:** `docs/superpowers/specs/2026-10-25-reporting-cycle-write-validation-design.md`

## Global Constraints

- Protect supported application writes only; do not add a trigger, migration, direct-SQL guarantee, or data repair.
- Keep `User.managerId` as a nullable UUID and successful HTTP request/response shapes unchanged.
- Keep direct self-management as `400 INVALID_REQUEST`, missing managers as `404 USER_NOT_FOUND`, multi-user cycles as `409 REPORTING_CYCLE`, and read-time invalid graphs as `409 ORG_CHART_INVALID`.
- Use one blocking `pg_advisory_xact_lock` with no feature-specific timeout, retry, or contention error.
- Acquire the advisory lock for every non-null manager assignment, including an apparently unchanged ID; skip it for null assignments and user creation.
- Validate before entity mutation so rejected admin, profile, and setup operations are atomic.
- Do not add client-side graph validation or render server-provided error messages.
- Use exactly: `That manager assignment would create a reporting cycle. Choose a different manager.`

## Review Focus

- A proposed manager chain already containing an externally introduced cycle must terminate and reject rather than loop; Task 1 pins this with a repeated-ancestor test.
- A non-null manager repeated by a full replacement must still acquire the lock and validate; Task 2 covers it in both write services.
- A null manager must remain valid and avoid advisory-lock work; Tasks 1 and 2 cover the short circuit and service behavior.
- Direct self-management must retain `400 INVALID_REQUEST` while a two-user cycle returns `409 REPORTING_CYCLE`; Task 2 covers both contracts.
- Malformed, unknown, and network frontend failures must keep generic copy and drafts, while only `REPORTING_CYCLE` gets actionable copy; Tasks 3 and 4 cover those distinctions.

---

### Task 1: Transactional advisory lock and ancestor validator

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/user/ReportingLineWriteLock.java`
- Create: `src/main/java/com/jm/simpleorgchart/user/ReportingLineValidator.java`
- Create: `src/main/java/com/jm/simpleorgchart/user/ReportingCycleException.java`
- Create: `src/test/java/com/jm/simpleorgchart/user/ReportingLineWriteLockTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/user/ReportingLineValidatorTests.java`

**Interfaces:**
- Consumes: `JdbcTemplate`, `UserRepository.findById(UUID)`, and an existing Spring-managed write transaction.
- Produces: package-private `ReportingLineWriteLock.acquire(): void`, package-private `ReportingLineValidator.validate(UUID userId, UUID proposedManagerId): void`, and public `ReportingCycleException` with public message `Reporting line would create a cycle`.

- [ ] **Step 1: Write failing validator tests**

Create `ReportingLineValidatorTests` with a mocked `ReportingLineWriteLock` and `UserRepository`. Add these behavior tests:

- `nullManagerReturnsWithoutLockingOrLookingUpUsers`
- `rootManagerAcquiresLockAndPasses`
- `deepAcyclicManagerChainPasses`
- `pathBackToEditedUserThrowsReportingCycle`
- `repeatedAncestorInExistingInvalidBranchThrowsReportingCycle`
- `missingAncestorPreservesUserNotFound`
- `lockIsAcquiredBeforeTheFirstAncestorLookup`

Assert `validate(userId, managerId)` follows manager UUIDs iteratively, compares IDs before fetching the edited user, uses a visited set, and never mutates entities.

- [ ] **Step 2: Run the validator tests to verify they fail**

Run: `./mvnw -Dtest=ReportingLineValidatorTests test`

Expected: FAIL because the validator, lock boundary, and cycle exception do not exist.

- [ ] **Step 3: Implement the exception and minimal validator**

Create:

```java
public class ReportingCycleException extends RuntimeException {
    public ReportingCycleException() { /* fixed public message */ }
}
```

Create package-private Spring component `ReportingLineValidator` with constructor dependencies `ReportingLineWriteLock` and `UserRepository`, and exact method:

```java
void validate(UUID userId, UUID proposedManagerId)
```

Return for `null`; otherwise acquire the lock, then iteratively follow `User.getManagerId()`. Throw `ReportingCycleException` when `userId` is reached or another UUID repeats, and `UserNotFoundException` when a referenced UUID is absent.

- [ ] **Step 4: Run the validator tests**

Run: `./mvnw -Dtest=ReportingLineValidatorTests test`

Expected: PASS.

- [ ] **Step 5: Write failing PostgreSQL lock-adapter tests**

Create `ReportingLineWriteLockTests` as a `@SpringBootTest` extending `PostgresIntegrationTest`. Assert:

- `acquireRequiresAnExistingTransaction` invokes the proxied bean outside a transaction and receives `IllegalTransactionStateException`.
- `acquireUsesATransactionLevelPostgresLock` uses two executor threads, separate `TransactionTemplate` calls, latches, and bounded futures: while transaction one holds `acquire()`, transaction two's `SELECT pg_try_advisory_xact_lock(?)` for `0x534F435F5250544CL` returns false; after transaction one completes, a fresh transaction can acquire the same key. Do not use sleeps.

- [ ] **Step 6: Run the lock tests to verify they fail**

Run: `./mvnw -Dtest=ReportingLineWriteLockTests test`

Expected: FAIL because `ReportingLineWriteLock` does not exist.

- [ ] **Step 7: Implement the concrete lock adapter**

Create package-private Spring component `ReportingLineWriteLock` with constructor-injected `JdbcTemplate`, constant:

```java
static final long REPORTING_LINE_LOCK_KEY = 0x534F435F5250544CL;
```

and exact method:

```java
@Transactional(propagation = Propagation.MANDATORY)
void acquire()
```

Keep the component and method non-final so Spring's class-based transaction proxy can enforce `MANDATORY`. Use a prepared `JdbcTemplate` query for `SELECT pg_advisory_xact_lock(?)` and discard its `void` result. Do not manually unlock or start a transaction.

- [ ] **Step 8: Run the focused core tests**

Run: `./mvnw -Dtest=ReportingLineValidatorTests,ReportingLineWriteLockTests test`

Expected: PASS.

- [ ] **Step 9: Commit the reporting-line core**

```bash
git add src/main/java/com/jm/simpleorgchart/user/ReportingLineWriteLock.java src/main/java/com/jm/simpleorgchart/user/ReportingLineValidator.java src/main/java/com/jm/simpleorgchart/user/ReportingCycleException.java src/test/java/com/jm/simpleorgchart/user/ReportingLineWriteLockTests.java src/test/java/com/jm/simpleorgchart/user/ReportingLineValidatorTests.java
git commit -m "feat: validate reporting line cycles"
```

### Task 2: Enforce and expose the invariant across backend write paths

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserProfileService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserProfileServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserApiComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserProfileApiComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/setup/SetupWorkflowServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/setup/SetupApiComponentTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/user/ReportingLineConcurrencyTests.java`

**Interfaces:**
- Consumes: `ReportingLineValidator.validate(UUID, UUID)` from Task 1 and existing transactional service methods.
- Produces: `UserService(UserRepository, TeamService, JobRoleService, ReportingLineValidator)`, `UserProfileService(UserRepository, TeamService, JobRoleService, ReportingLineValidator)`, and the stable `409 REPORTING_CYCLE` API contract.

- [ ] **Step 1: Write failing user-service integration tests**

Inject a mocked `ReportingLineValidator` into both service unit-test fixtures. Add or update tests proving:

- `UserService.create` validates manager existence but never calls the reporting-line validator.
- `UserService.replace` rejects self-management before invoking the validator.
- every non-self replacement calls `validate(id, command.managerId())`, including null and unchanged non-null IDs, before `replaceDetails`.
- validator failure leaves every original user field unchanged.
- `UserProfileService.update` has the equivalent null, unchanged, valid, and cycle-failure behavior before `replaceProfile`.
- existing missing-manager and missing-team failures remain unchanged.

- [ ] **Step 2: Write failing API and setup rollback tests**

Add assertions for the exact response body `{status: 409, code: "REPORTING_CYCLE", message: "Reporting line would create a cycle", path: ...}`:

- `UserControllerTests`: mocked `UserService.replace` throws `ReportingCycleException`.
- `UserApiComponentTests`: make a report the proposed manager of its current ancestor; assert `PUT /api/users/{id}` returns the cycle contract and every persisted field remains unchanged.
- `UserProfileApiComponentTests`: perform the equivalent descendant-as-manager profile update and assert unchanged persistence.
- `SetupWorkflowServiceTests`: a cycle exception from `profileService.update` prevents `setup.complete()`.
- `SetupApiComponentTests`: advance to `PROFILE`, propose a descendant as the owner's manager, and assert both the owner and setup step remain unchanged.

Retain explicit component assertions that self-manager returns `INVALID_REQUEST`, missing manager returns `USER_NOT_FOUND`, and the existing org-chart read tests still return `ORG_CHART_INVALID` for externally invalid data.

- [ ] **Step 3: Write the failing concurrent inverse-assignment test**

Create `ReportingLineConcurrencyTests` as a PostgreSQL `@SpringBootTest` extending `PostgresIntegrationTest`. Persist two roots A and B. Use two executor threads, separate `TransactionTemplate` calls, `CountDownLatch` barriers, and bounded `Future.get` calls—never arbitrary sleeps—to establish this sequence:

1. transaction one replaces A with manager B, signals after the service returns, and pauses before its transaction commits;
2. transaction two starts replacing B with manager A and cannot complete while transaction one owns the lock;
3. release transaction one to commit;
4. transaction two wakes, reads A's committed manager, and throws `ReportingCycleException`;
5. persisted state contains exactly A -> B and B -> null, never a cycle.

- [ ] **Step 4: Run all new backend tests to verify the red state**

Run: `./mvnw -Dtest=UserServiceTests,UserProfileServiceTests,UserControllerTests,UserApiComponentTests,UserProfileApiComponentTests,SetupWorkflowServiceTests,SetupApiComponentTests,ReportingLineConcurrencyTests test`

Expected: FAIL because the write services do not invoke the validator, the API has no cycle mapping, and concurrent inverse assignments can both commit.

- [ ] **Step 5: Wire validation into both transactional services**

Add constructor injection to both services. In `replace` and `update`, keep the explicit self-manager guard first, then call:

```java
reportingLineValidator.validate(id, command.managerId());
```

Use the validator as manager-existence validation for these two update paths; keep `UserService.create`'s existing `validateManager` lookup because creation deliberately does not acquire the reporting lock. Perform email, team, job-role, and entity mutation work only after reporting validation succeeds.

- [ ] **Step 6: Add the stable API mapping**

Add a dedicated `ApiExceptionHandler` method for `ReportingCycleException` that returns HTTP `409`, code `REPORTING_CYCLE`, message `Reporting line would create a cycle`, and the existing request path. Do not include user IDs or the traversed chain.

- [ ] **Step 7: Run service, API, and concurrency tests**

Run: `./mvnw -Dtest=UserServiceTests,UserProfileServiceTests,UserControllerTests,UserApiComponentTests,UserProfileApiComponentTests,SetupWorkflowServiceTests,SetupApiComponentTests,ReportingLineConcurrencyTests test`

Expected: PASS, with one inverse assignment committed and the other rejected after it observes the committed graph.

- [ ] **Step 8: Run all focused backend tests**

Run: `./mvnw -Dtest=ReportingLineValidatorTests,ReportingLineWriteLockTests,ReportingLineConcurrencyTests,UserServiceTests,UserProfileServiceTests,UserControllerTests,UserApiComponentTests,UserProfileApiComponentTests,SetupWorkflowServiceTests,SetupApiComponentTests,OrgChartServiceTests,OrgChartApiComponentTests test`

Expected: PASS.

- [ ] **Step 9: Commit backend enforcement**

```bash
git add src/main/java/com/jm/simpleorgchart/user/UserService.java src/main/java/com/jm/simpleorgchart/user/UserProfileService.java src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java src/test/java/com/jm/simpleorgchart/user/UserServiceTests.java src/test/java/com/jm/simpleorgchart/user/UserProfileServiceTests.java src/test/java/com/jm/simpleorgchart/user/UserControllerTests.java src/test/java/com/jm/simpleorgchart/user/UserApiComponentTests.java src/test/java/com/jm/simpleorgchart/user/UserProfileApiComponentTests.java src/test/java/com/jm/simpleorgchart/setup/SetupWorkflowServiceTests.java src/test/java/com/jm/simpleorgchart/setup/SetupApiComponentTests.java src/test/java/com/jm/simpleorgchart/user/ReportingLineConcurrencyTests.java
git commit -m "feat: reject reporting cycles on user writes"
```

### Task 3: Preserve reporting-cycle failures through the admin user flow

**Files:**
- Create: `frontend/app/reporting-cycle.ts`
- Create: `frontend/app/reporting-cycle.test.ts`
- Modify: `frontend/app/features/users/api.ts`
- Modify: `frontend/app/features/users/api.test.ts`
- Modify: `frontend/app/features/users/use-users.ts`
- Modify: `frontend/app/features/users/use-users.test.tsx`
- Modify: `frontend/app/features/users/user-dialog.tsx`
- Modify: `frontend/app/features/users/user-dialog.test.tsx`
- Modify: `frontend/app/features/users/users-page.test.tsx`

**Interfaces:**
- Consumes: non-success `Response` objects containing the API error shape.
- Produces: `isReportingCycleResponse(response: Response): Promise<boolean>`, constant `REPORTING_CYCLE_MESSAGE`, `SaveUserResult` statuses `success | reporting-cycle | failure`, and `UseUsersResult.create/update` returning those status literals.

- [ ] **Step 1: Write failing focused error-decoder tests**

Create `reporting-cycle.test.ts` asserting `isReportingCycleResponse` returns true only for a JSON object whose `code` is exactly `REPORTING_CYCLE`. Assert false for arrays, null, wrong codes, missing codes, malformed JSON, and a body whose message happens to contain the cycle copy. Pin:

```ts
export const REPORTING_CYCLE_MESSAGE =
  "That manager assignment would create a reporting cycle. Choose a different manager.";
```

- [ ] **Step 2: Write failing admin API, hook, and dialog tests**

Add tests that:

- `createUser` and `updateUser` return `{ status: "reporting-cycle" }` only for the recognized error code and use `{ status: "failure" }` for malformed/unknown/network failures.
- `useUsers.create/update` return `"success" | "reporting-cycle" | "failure"`, mutate the loaded collection only on success, and preserve stale-response generation protection.
- `UserDialog` keeps its draft open after `reporting-cycle`, renders `REPORTING_CYCLE_MESSAGE`, clears it on the next submit, and retains the existing generic copy for `failure` or thrown callbacks.
- `UsersPage` passes the typed outcomes through create and edit dialogs.

- [ ] **Step 3: Run focused frontend tests to verify they fail**

Run: `cd frontend && npm test -- app/reporting-cycle.test.ts app/features/users/api.test.ts app/features/users/use-users.test.tsx app/features/users/user-dialog.test.tsx app/features/users/users-page.test.tsx`

Expected: FAIL because every failed save currently collapses to boolean/generic failure.

- [ ] **Step 4: Implement the narrow decoder and typed user results**

In `reporting-cycle.ts`, safely parse only the error code and never return the server message. In `api.ts`, inspect non-success HTTP responses before returning generic failure. In `use-users.ts`, reconcile collections exactly as today on `success` and return the three status literals unchanged to callers.

Change `UserDialog.onSubmit` to return `Promise<"success" | "reporting-cycle" | "failure">`. Replace boolean `saveError` with `null | "reporting-cycle" | "failure"`, close only on `success`, and select the fixed or generic alert copy from that state. Keep the draft mounted and unchanged.

- [ ] **Step 5: Run focused admin frontend tests**

Run: `cd frontend && npm test -- app/reporting-cycle.test.ts app/features/users/api.test.ts app/features/users/use-users.test.tsx app/features/users/user-dialog.test.tsx app/features/users/users-page.test.tsx`

Expected: PASS.

- [ ] **Step 6: Commit admin reporting-cycle feedback**

```bash
git add frontend/app/reporting-cycle.ts frontend/app/reporting-cycle.test.ts frontend/app/features/users/api.ts frontend/app/features/users/api.test.ts frontend/app/features/users/use-users.ts frontend/app/features/users/use-users.test.tsx frontend/app/features/users/user-dialog.tsx frontend/app/features/users/user-dialog.test.tsx frontend/app/features/users/users-page.test.tsx
git commit -m "feat: explain reporting cycles in user editor"
```

### Task 4: Preserve reporting-cycle failures through profile and setup flows

**Files:**
- Modify: `frontend/app/features/profile/api.ts`
- Modify: `frontend/app/features/profile/api.test.ts`
- Modify: `frontend/app/features/profile/use-profile.ts`
- Modify: `frontend/app/features/profile/use-profile.test.tsx`
- Modify: `frontend/app/features/profile/profile-form.tsx`
- Modify: `frontend/app/features/profile/profile-form.test.tsx`
- Modify: `frontend/app/features/profile/profile-page.test.tsx`
- Modify: `frontend/app/features/setup/api.ts`
- Modify: `frontend/app/features/setup/api.test.ts`
- Modify: `frontend/app/features/setup/setup-wizard.tsx`
- Modify: `frontend/app/features/setup/setup-wizard.test.tsx`

**Interfaces:**
- Consumes: `isReportingCycleResponse` and `REPORTING_CYCLE_MESSAGE` from Task 3.
- Produces: `ProfileSaveResult` statuses `success | reporting-cycle | failure`, `ProfileSaveStatus` extended with `reporting-cycle`, and `SetupMutationResult` extended with `reporting-cycle`.

- [ ] **Step 1: Write failing profile API, hook, and form tests**

Split load and save result types so only `saveProfile` can return `{ status: "reporting-cycle" }`. Add tests that:

- recognize only the stable code and retain generic behavior for malformed/unknown/network failures;
- move `useProfile` from `saving` to `reporting-cycle` without replacing the loaded profile or refreshing the session;
- render `REPORTING_CYCLE_MESSAGE` in `ProfileForm`, retain the draft, hide the result after the next edit, and preserve the existing generic and success messages.

- [ ] **Step 2: Run profile tests to verify they fail**

Run: `cd frontend && npm test -- app/features/profile/api.test.ts app/features/profile/use-profile.test.tsx app/features/profile/profile-form.test.tsx app/features/profile/profile-page.test.tsx`

Expected: FAIL because profile failures have only one generic status.

- [ ] **Step 3: Implement typed profile failure state**

Add `reporting-cycle` to `ProfileSaveStatus`. Keep `save(input): Promise<boolean>` for the form contract, returning false for either failure while storing the specific save status in hook state. `ProfileForm` renders the shared fixed copy only when that status is present and `editedSinceResult` is false.

- [ ] **Step 4: Run profile tests**

Run: `cd frontend && npm test -- app/features/profile/api.test.ts app/features/profile/use-profile.test.tsx app/features/profile/profile-form.test.tsx app/features/profile/profile-page.test.tsx`

Expected: PASS.

- [ ] **Step 5: Write failing setup API and wizard tests**

Add tests that:

- `completeSetupProfile` returns `{ status: "reporting-cycle" }` only for the stable code while catalogue-step errors retain their existing classifications.
- `SetupWizard` keeps the profile step and entered draft, renders `REPORTING_CYCLE_MESSAGE`, clears it before retry, and does not call `refresh`.
- generic profile completion failure still renders `We couldn’t save this step. Please try again.`
- only the wizard-level alert owns setup mutation failures, avoiding duplicate alerts from the embedded `ProfileForm`.

- [ ] **Step 6: Run setup tests to verify they fail**

Run: `cd frontend && npm test -- app/features/setup/api.test.ts app/features/setup/setup-wizard.test.tsx`

Expected: FAIL because setup recognizes only duplicate-job-role and generic failures.

- [ ] **Step 7: Implement typed setup failure state**

Extend `SetupMutationResult` and the wizard error union with `reporting-cycle`. Replace the existing duplicate-only detection flag with a narrow optional recognized-conflict discriminator so job-role creation checks `DUPLICATE_JOB_ROLE_NAME` and profile completion checks `REPORTING_CYCLE`. Keep malformed bodies generic.

Let the wizard-level alert render setup mutation failures, including the shared reporting-cycle copy; do not mirror that error into the embedded `ProfileForm`. Preserve its local draft by keeping the profile step mounted.

- [ ] **Step 8: Run all focused profile and setup frontend tests**

Run: `cd frontend && npm test -- app/reporting-cycle.test.ts app/features/profile/api.test.ts app/features/profile/use-profile.test.tsx app/features/profile/profile-form.test.tsx app/features/profile/profile-page.test.tsx app/features/setup/api.test.ts app/features/setup/setup-wizard.test.tsx`

Expected: PASS.

- [ ] **Step 9: Commit profile and setup feedback**

```bash
git add frontend/app/features/profile/api.ts frontend/app/features/profile/api.test.ts frontend/app/features/profile/use-profile.ts frontend/app/features/profile/use-profile.test.tsx frontend/app/features/profile/profile-form.tsx frontend/app/features/profile/profile-form.test.tsx frontend/app/features/profile/profile-page.test.tsx frontend/app/features/setup/api.ts frontend/app/features/setup/api.test.ts frontend/app/features/setup/setup-wizard.tsx frontend/app/features/setup/setup-wizard.test.tsx
git commit -m "feat: explain reporting cycles in profile flows"
```

### Task 5: Document the contract and verify the complete change

**Files:**
- Modify: `README.md`
- Modify: `docs/superpowers/specs/2026-10-25-reporting-cycle-write-validation-design.md` only if implementation evidence requires a factual correction
- Modify: `docs/superpowers/plans/2026-10-25-reporting-cycle-write-validation.md` only to mark completed checkboxes during execution

**Interfaces:**
- Consumes: the completed backend and frontend behavior from Tasks 1–4.
- Produces: documented write-time and read-time cycle contracts plus a fully verified repository.

- [ ] **Step 1: Update API documentation**

In the README user API section, document that supported admin replacements reject multi-user cycles with `409 REPORTING_CYCLE` and preserve the existing self-manager behavior. In the profile/setup sections, state that the same cycle contract applies. Retain the org-chart section's `409 ORG_CHART_INVALID` description as the read-time defense for externally corrupted data.

- [ ] **Step 2: Run backend verification**

Run: `./mvnw test`

Expected: Maven exits 0; all Java tests and the Maven-bound frontend lint, typecheck, and Vitest suite pass.

- [ ] **Step 3: Run repository hygiene checks**

Run: `git diff --check`

Expected: no output.

Run: `git status --short`

Expected: only the intended source, test, README, spec, and plan files are modified or added.

- [ ] **Step 4: Commit documentation and final verification state**

```bash
git add README.md docs/superpowers/specs/2026-10-25-reporting-cycle-write-validation-design.md docs/superpowers/plans/2026-10-25-reporting-cycle-write-validation.md
git commit -m "docs: document reporting cycle protection"
```
