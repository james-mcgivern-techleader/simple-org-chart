# Retain an Administrator Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Prevent every supported user mutation from leaving a claimed installation without an administrator, while forbidding administrator self-demotion and self-deletion.

**Architecture:** Serialize user replacement and deletion on the existing pessimistically locked `application_setup` singleton, then evaluate administrator policy from committed server state inside the same transaction. Pass the authenticated local-user ID into the service, expose stable conflict codes, and use session identity to disable self-demotion in the React dialog while retaining server enforcement.

**Tech Stack:** Java 25, Spring Boot 4.1, Spring Data JPA, PostgreSQL 17, JUnit 5, Testcontainers, React 19, TypeScript 6, Material UI 9, Vitest, Testing Library.

**Spec:** `docs/superpowers/specs/2026-10-26-retain-an-administrator-design.md`

## Global Constraints

- Zero administrators are permitted only while `application_setup.step` is `UNCLAIMED`.
- Administrators cannot remove their own `ADMIN` role or delete their own user account.
- UI state is advisory; server transactions are the enforcement boundary.
- Do not silently promote a replacement administrator or add an automated recovery workflow.
- Do not add a database trigger, schema migration, dependency, feature flag, or frontend delete control.
- Preserve existing user request and success-response JSON shapes.
- Use exact conflict codes `SELF_ADMIN_CHANGE_NOT_ALLOWED` and `ADMINISTRATOR_REQUIRED`.

## Review Focus

- Two different administrators removing each other concurrently: exactly one operation commits and one administrator remains; covered by Task 3 concurrency tests.
- A demotion racing a deletion: the setup-row lock serializes both operation types and the second unsafe operation fails; covered by Task 3 concurrency tests.
- An administrator editing their own ordinary profile fields while retaining `ADMIN`: the update succeeds; covered by Task 1 service tests and Task 4 dialog tests.
- A missing setup singleton: replacement and deletion fail before the target is mutated; covered by Task 1 service tests.
- A stale browser submitting an operation that became unsafe after rendering: the API returns a specific conflict and the open dialog shows actionable copy; covered by Tasks 2 and 4.

---

### Task 1: Transactional Administrator Policy

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/user/AdministratorWriteLock.java`
- Create: `src/main/java/com/jm/simpleorgchart/user/AdministratorRequiredException.java`
- Create: `src/main/java/com/jm/simpleorgchart/user/SelfAdminChangeNotAllowedException.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserRepository.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserService.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/ReportingLineConcurrencyTests.java`

**Interfaces:**
- Consumes: `ApplicationSetupRepository.findSingletonForUpdate()` and the existing `UserRole.ADMIN` element collection.
- Produces: package-private `void AdministratorWriteLock.acquire()`; `boolean UserRepository.existsAdministratorOtherThan(UUID excludedId)`; `User UserService.replace(UUID actorId, UUID targetId, UserCommand command)`; `void UserService.delete(UUID actorId, UUID targetId)`; `AdministratorRequiredException`; `SelfAdminChangeNotAllowedException`.

- [ ] **Step 1: Write failing service-policy tests**

Add focused tests to `UserServiceTests` for these outcomes:

- `replaceRejectsSelfDemotionEvenWhenAnotherAdministratorExists`: throws `SelfAdminChangeNotAllowedException` and leaves every target field unchanged.
- `deleteRejectsSelfDeletionEvenWhenAnotherAdministratorExists`: throws the same exception and never calls `delete` or `flush`.
- `replaceRejectsRemovingTheFinalAdministrator`: throws `AdministratorRequiredException` and preserves roles.
- `deleteRejectsTheFinalAdministrator`: throws `AdministratorRequiredException` and preserves the user.
- `deleteChecksAdministratorPolicyBeforeManagerInUse`: the final-administrator error wins and no
  delete occurs even when the target has direct reports.
- `replaceAllowsDemotingAnotherAdministratorWhenOneRemains` and `deleteAllowsAnotherAdministratorWhenOneRemains`.
- `replaceAllowsSelfProfileEditWhenAdminIsRetained`.
- `replaceAndDeleteFailBeforeMutationWhenSetupStateIsMissing`.
- Existing replace/delete tests supply a distinct administrator actor ID and verify the lock is acquired before `repository.findById(targetId)`.

Mock `AdministratorWriteLock` in this unit suite. Stub `existsAdministratorOtherThan(targetId)` only for current administrators whose role is being removed.

- [ ] **Step 2: Run the service test to verify it fails**

Run: `./mvnw -Dtest=UserServiceTests test`

Expected: FAIL because the new lock, exceptions, repository query, and actor-aware service signatures do not exist.

- [ ] **Step 3: Add the lock and administrator lookup**

Implement `AdministratorWriteLock` as a Spring component whose `acquire()` method requires an existing transaction with `Propagation.MANDATORY`, calls `findSingletonForUpdate()`, and throws `IllegalStateException("Application setup state is missing")` when absent.

Add an explicit JPQL query behind `existsAdministratorOtherThan(UUID excludedId)` that joins `User.roles`, selects users with `UserRole.ADMIN`, and excludes `excludedId`.

- [ ] **Step 4: Add the policy exceptions and actor-aware service methods**

Give both exceptions sanitized fixed messages suitable for `ApiError`. Change `replace` and `delete` to their actor-aware signatures. Each method must acquire `AdministratorWriteLock` before loading the target.

For replacement, reject actor/target equality only when the current target has `ADMIN` and the command omits it. For deletion, reject actor/target equality unconditionally. When either operation removes a current administrator, require `existsAdministratorOtherThan(targetId)` before mutation. Keep all existing validation and delete-flush translation after these guards.

- [ ] **Step 5: Update direct service callers for the new signature**

Update existing calls in `UserServiceTests` and `ReportingLineConcurrencyTests` to supply an actor ID. Preserve each existing test's intent: use the target ID only where the test deliberately exercises self-policy; use a distinct ID elsewhere.

- [ ] **Step 6: Run the backend unit tests**

Run: `./mvnw -Dtest='UserServiceTests,ReportingLineConcurrencyTests' test`

Expected: PASS, including the existing reporting-cycle concurrency contract.

- [ ] **Step 7: Commit the transactional policy**

```bash
git add src/main/java/com/jm/simpleorgchart/user/AdministratorWriteLock.java src/main/java/com/jm/simpleorgchart/user/AdministratorRequiredException.java src/main/java/com/jm/simpleorgchart/user/SelfAdminChangeNotAllowedException.java src/main/java/com/jm/simpleorgchart/user/UserRepository.java src/main/java/com/jm/simpleorgchart/user/UserService.java src/test/java/com/jm/simpleorgchart/user/UserServiceTests.java src/test/java/com/jm/simpleorgchart/user/ReportingLineConcurrencyTests.java
git commit -m "feat: retain an administrator during user changes"
```

### Task 2: Authenticated Actor and API Error Contract

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserApiComponentTests.java`

**Interfaces:**
- Consumes: actor-aware `UserService.replace` and `UserService.delete` plus the two Task 1 domain exceptions.
- Produces: `409 SELF_ADMIN_CHANGE_NOT_ALLOWED` and `409 ADMINISTRATOR_REQUIRED` `ApiError` responses; controller calls whose first service argument is `LocalOidcUser.localUserId()`.

- [ ] **Step 1: Write failing controller tests for actor propagation**

Update the successful replace/delete tests to capture the local user ID from the existing `LocalOidcUser` test principal and verify calls to `service.replace(actorId, targetId, command)` and `service.delete(actorId, targetId)`. Keep authorization and CSRF expectations unchanged.

- [ ] **Step 2: Write failing API error tests**

Add controller tests that throw each new exception from replacement and deletion and assert exact status `409`, the exact code, four-field error shape, sanitized non-empty message, and request path.

Add component scenarios proving:

- the signed-in administrator can edit their own non-security fields while retaining `ADMIN`;
- self-demotion and self-deletion return `SELF_ADMIN_CHANGE_NOT_ALLOWED` and preserve the persisted user;
- demoting another administrator succeeds when the acting administrator remains.

The `ADMINISTRATOR_REQUIRED` controller contract is exercised with the mocked service here; its
reachable stale/concurrent request path is exercised against PostgreSQL in Task 3.

- [ ] **Step 3: Run the API tests to verify they fail**

Run: `./mvnw -Dtest='UserControllerTests,UserApiComponentTests' test`

Expected: FAIL because the controller does not forward actor identity and the exception mappings do not exist.

- [ ] **Step 4: Pass actor identity through the controller**

Add `Authentication authentication` to replace/delete controller methods and a private `UUID localUserId(Authentication authentication)` helper that casts the principal to `LocalOidcUser`, matching `UserProfileController` and `SetupController`. Call the Task 1 service signatures with actor ID first.

- [ ] **Step 5: Map the domain conflicts**

Add handlers in `ApiExceptionHandler` returning `409` with exact codes `SELF_ADMIN_CHANGE_NOT_ALLOWED` and `ADMINISTRATOR_REQUIRED`. Do not expose stack traces, SQL, target IDs, or authentication details.

- [ ] **Step 6: Run the API tests**

Run: `./mvnw -Dtest='UserControllerTests,UserApiComponentTests' test`

Expected: PASS with exact actor propagation and error contracts.

- [ ] **Step 7: Commit the API contract**

```bash
git add src/main/java/com/jm/simpleorgchart/user/UserController.java src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java src/test/java/com/jm/simpleorgchart/user/UserControllerTests.java src/test/java/com/jm/simpleorgchart/user/UserApiComponentTests.java
git commit -m "feat: expose administrator policy conflicts"
```

### Task 3: PostgreSQL Concurrency Proof

**Files:**
- Create: `src/test/java/com/jm/simpleorgchart/user/AdministratorConcurrencyTests.java`

**Interfaces:**
- Consumes: actor-aware user replacement/deletion, `ApplicationSetupRepository.findSingletonForUpdate()`, and PostgreSQL transaction locks.
- Produces: an integration regression test proving the invariant under competing transactions.

- [ ] **Step 1: Write the concurrent-demotion test**

Create two persisted administrators. In separate `TransactionTemplate` calls, have each actor demote the other. Hold the first transaction open after the service returns, record the second connection's backend PID, and use bounded polling of PostgreSQL lock-wait state to prove the second transaction is blocked rather than using an arbitrary sleep. Release the first transaction, then assert one future succeeds, the other has root cause `AdministratorRequiredException`, and exactly one `ADMIN` role remains.

- [ ] **Step 2: Run the test and verify it passes against the Task 1 guard**

Run: `./mvnw -Dtest=AdministratorConcurrencyTests#concurrentDemotionsCommitOnlyOne test`

Expected: PASS; the second transaction waits for the singleton setup-row lock and then rejects its stale decision.

- [ ] **Step 3: Add the mixed demotion/delete test**

Race one administrator demoting the other against the other administrator deleting the first. Use the same explicit lock-wait synchronization. Assert exactly one transaction commits, the other fails with `AdministratorRequiredException`, one user with `ADMIN` remains, and no zero-administrator intermediate state is committed.

- [ ] **Step 4: Run the concurrency test class**

Run: `./mvnw -Dtest=AdministratorConcurrencyTests test`

Expected: PASS for both deterministic races without sleeps.

- [ ] **Step 5: Commit the concurrency proof**

```bash
git add src/test/java/com/jm/simpleorgchart/user/AdministratorConcurrencyTests.java
git commit -m "test: prove administrator retention under concurrency"
```

### Task 4: Disabled Self-Demotion and Actionable Frontend Errors

**Files:**
- Create: `frontend/app/features/users/administrator-policy.ts`
- Modify: `frontend/app/reporting-cycle.ts`
- Modify: `frontend/app/features/users/api.ts`
- Modify: `frontend/app/features/users/api.test.ts`
- Modify: `frontend/app/features/users/user-dialog.tsx`
- Modify: `frontend/app/features/users/user-dialog.test.tsx`
- Modify: `frontend/app/features/users/users-page.tsx`
- Modify: `frontend/app/features/users/users-page.test.tsx`
- Modify: `frontend/app/features/users/use-users.test.tsx`

**Interfaces:**
- Consumes: authenticated `session.user.id` and Task 2 conflict codes.
- Produces: save statuses `"administrator-required"` and `"self-admin-change-not-allowed"`; `UserDialog` optional prop `currentUserId?: string`; exported user-facing message constants from `administrator-policy.ts`.

- [ ] **Step 1: Write failing API decoder tests**

In `api.test.ts`, assert that exact `409` payload codes map to their corresponding save statuses for update, while unknown codes, malformed JSON, and misleading message text remain `failure`. Update `use-users.test.tsx`'s local status type and passthrough table to include both statuses.

- [ ] **Step 2: Run the focused API tests to verify they fail**

Run: `cd frontend && npm test -- app/features/users/api.test.ts app/features/users/use-users.test.tsx`

Expected: FAIL because the new statuses and decoder do not exist.

- [ ] **Step 3: Implement exact error-code decoding**

Add `ADMINISTRATOR_REQUIRED_MESSAGE` and `SELF_ADMIN_CHANGE_NOT_ALLOWED_MESSAGE` constants in `administrator-policy.ts`. Extend `SaveUserResult` and parse a non-OK response body once in `api.ts`, mapping only the three exact codes `REPORTING_CYCLE`, `ADMINISTRATOR_REQUIRED`, and `SELF_ADMIN_CHANGE_NOT_ALLOWED`; keep every other failure generic. Remove the superseded `isReportingCycleResponse` parser from `reporting-cycle.ts` while retaining `REPORTING_CYCLE_MESSAGE`.

- [ ] **Step 4: Run the API tests**

Run: `cd frontend && npm test -- app/features/users/api.test.ts app/features/users/use-users.test.tsx`

Expected: PASS.

- [ ] **Step 5: Write failing dialog and page tests**

Add dialog tests proving an editing administrator whose ID equals `currentUserId` sees a checked, disabled `ADMIN` checkbox plus `You cannot remove your own administrator access.`; their ordinary fields and Save button remain usable; a different administrator's checkbox remains enabled.

Add dialog/page tests proving both policy failure statuses retain the draft, keep the dialog and deep-link URL open, and show the matching trusted local message. Do not render server-provided message text.

- [ ] **Step 6: Run the UI tests to verify they fail**

Run: `cd frontend && npm test -- app/features/users/user-dialog.test.tsx app/features/users/users-page.test.tsx`

Expected: FAIL because the current-user prop, disabled state, helper text, and error copy do not exist.

- [ ] **Step 7: Implement dialog policy state and messages**

Extend `UserDialog` with `currentUserId?: string`. Disable only the `ADMIN` checkbox when editing the same current user whose initial/draft roles contain `ADMIN`; render the exact helper text without disabling other fields or form submission. Map both new save statuses to their trusted local message constants.

In `UsersPage`, read `session` alongside `request` and pass the authenticated session user ID to the edit dialog. The create dialog requires no current-user prop.

- [ ] **Step 8: Run all focused frontend tests**

Run: `cd frontend && npm test -- app/features/users/api.test.ts app/features/users/use-users.test.tsx app/features/users/user-dialog.test.tsx app/features/users/users-page.test.tsx`

Expected: PASS.

- [ ] **Step 9: Commit the frontend behaviour**

```bash
git add frontend/app/reporting-cycle.ts frontend/app/features/users/administrator-policy.ts frontend/app/features/users/api.ts frontend/app/features/users/api.test.ts frontend/app/features/users/user-dialog.tsx frontend/app/features/users/user-dialog.test.tsx frontend/app/features/users/users-page.tsx frontend/app/features/users/users-page.test.tsx frontend/app/features/users/use-users.test.tsx
git commit -m "feat: prevent administrator self-demotion in the UI"
```

### Task 5: Documentation and Full Verification

**Files:**
- Modify: `README.md`
- Verify: all backend and frontend production/test sources changed above

**Interfaces:**
- Consumes: the completed backend and frontend behaviour.
- Produces: operator/user documentation and release-level verification evidence.

- [ ] **Step 1: Update authorization documentation**

Extend the README authorization section to state that only unclaimed setup may contain no administrator, administrators cannot demote or delete themselves, and another administrator must be assigned before removing the final administrator. Mention explicit database recovery for an invalid claimed installation without assigning an automatic replacement.

- [ ] **Step 2: Run backend verification**

Run: `./mvnw test`

Expected: `BUILD SUCCESS`, including unit, component, PostgreSQL, concurrency, and frontend lifecycle tests configured by Maven.

- [ ] **Step 3: Run explicit frontend production verification**

Run: `cd frontend && npm run verify && npm run build`

Expected: lint, typecheck, all Vitest tests, and the React Router production build pass.

- [ ] **Step 4: Check the final diff**

Run: `git diff --check && git status --short`

Expected: no whitespace errors; only the approved spec, plan, implementation, tests, and README are changed.

- [ ] **Step 5: Commit documentation**

```bash
git add README.md docs/superpowers/specs/2026-10-26-retain-an-administrator-design.md docs/superpowers/plans/2026-10-26-retain-an-administrator.md
git commit -m "docs: describe administrator retention policy"
```
