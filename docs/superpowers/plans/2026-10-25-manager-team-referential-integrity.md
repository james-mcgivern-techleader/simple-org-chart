# Manager and Team Referential Integrity Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Guarantee that every non-null manager and team ID references an existing record and prevent referenced managers or teams from being deleted.

**Architecture:** Keep `User.managerId` and `User.teamId` as UUID fields, validate them inside service-owned write transactions, and enforce the same invariants with named PostgreSQL foreign keys. Pre-check delete usage for clear domain errors, flush deletes inside the transaction, and translate constraint races to stable API responses.

**Tech Stack:** Java 25, Spring Boot 4, Spring Data JPA/Hibernate, PostgreSQL/Flyway, JUnit 5, Mockito, MockMvc, Testcontainers, Maven

**Spec:** `docs/superpowers/specs/2026-10-25-manager-team-referential-integrity-design.md`

## Global Constraints

- Keep `managerId` and `teamId` as nullable UUID fields; do not introduce JPA associations or lazy loading.
- Modify `V1__create_users.sql`; development starts from a recreated blank database, so do not add data repair or a follow-up migration.
- Use restrictive foreign keys: no cascade and no automatic nulling.
- Keep the existing request and response JSON unchanged.
- Keep self-manager rejection, but do not add multi-user reporting-cycle validation to writes.
- Keep service classes read-only by default and mark every mutation with an explicit write `@Transactional` boundary.
- Perform lookup, validation, mutation, and required flushes within the owning service method's one transaction.
- Treat pre-checks as error-reporting aids and PostgreSQL constraints as the concurrency authority.

## Review Focus

- A replacement that repeats an existing non-null manager or team ID must still validate it and leave the user unchanged if it is missing.
- Null manager and team IDs must remain valid on create, replacement, and profile update.
- Self-management must still return `400 INVALID_REQUEST`, not be mistaken for a missing or in-use reference.
- A concurrent reference/write versus delete must produce a sanitized resource error and never expose PostgreSQL diagnostics.
- Clearing or reassigning every reference must make a previously blocked delete succeed without affecting unrelated records.

---

### Task 1: Database invariants and usage queries

**Files:**
- Modify: `src/main/resources/db/migration/V1__create_users.sql`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserRepository.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserRepositoryTests.java`

**Interfaces:**
- Consumes: existing `User` UUID fields and `TeamRepository` fixtures.
- Produces: `boolean UserRepository.existsByManagerId(UUID managerId)` and `boolean UserRepository.existsByTeamId(UUID teamId)`; named constraints `fk_app_user_manager` and `fk_app_user_team`.

- [ ] **Step 1: Write failing repository tests for valid and nullable references**

Update `persistsAndRestoresUserDomainValues` and `replacesMutableDetailsWithoutChangingIdentifier` to persist a real manager and team before assigning their IDs. Retain `preservesNullableRelationships` to assert both nullable fields still round-trip as `null`. Save manager rows before their reports in hierarchy fixtures.

- [ ] **Step 2: Write failing repository tests for database rejection**

Add `databaseRejectsUnknownManagerReference` and `databaseRejectsUnknownTeamReference`. Each saves and flushes a user with one random missing ID and asserts `DataIntegrityViolationException` whose cause contains the expected named constraint.

- [ ] **Step 3: Write failing repository tests for usage queries and restricted deletes**

Add tests proving `existsByManagerId` and `existsByTeamId` are true only for referenced IDs. Add separate tests showing flush fails with `fk_app_user_manager` when deleting a referenced manager and with `fk_app_user_team` when deleting an assigned team.

- [ ] **Step 4: Run the repository tests to verify they fail**

Run: `./mvnw -Dtest=UserRepositoryTests test`

Expected: FAIL because the repository methods and foreign-key constraints do not exist.

- [ ] **Step 5: Add the repository query methods**

In `UserRepository`, add:

```java
boolean existsByManagerId(UUID managerId);
boolean existsByTeamId(UUID teamId);
```

- [ ] **Step 6: Add the named foreign keys to the initial migration**

Within `app_user`, add `fk_app_user_manager` from `manager_id` to `app_user(id)` and `fk_app_user_team` from `team_id` to `team(id)`, both using PostgreSQL's default restrictive delete behaviour.

- [ ] **Step 7: Run the repository tests**

Run: `./mvnw -Dtest=UserRepositoryTests test`

Expected: PASS.

- [ ] **Step 8: Commit the persistence invariant**

```bash
git add src/main/resources/db/migration/V1__create_users.sql src/main/java/com/jm/simpleorgchart/user/UserRepository.java src/test/java/com/jm/simpleorgchart/user/UserRepositoryTests.java
git commit -m "feat: enforce manager and team references"
```

### Task 2: Transactional reference validation on user writes

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserProfileService.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserProfileServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserApiComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserProfileApiComponentTests.java`

**Interfaces:**
- Consumes: `TeamService.get(UUID)`, `UserRepository.findById(UUID)`, and the named constraints from Task 1.
- Produces: `UserService(UserRepository, TeamService, JobRoleService)` and write paths that throw `UserNotFoundException` or `TeamNotFoundException` before entity mutation.

- [ ] **Step 1: Write failing `UserService` validation tests**

Add a `TeamService` mock. Cover create and replace with valid manager/team IDs, missing managers, and missing teams. Assert invalid create never saves; invalid replace preserves all prior fields. Add a replace case where the command repeats non-null IDs and assert both references are still resolved. Retain explicit null-reference and self-manager coverage.

- [ ] **Step 2: Write failing `UserProfileService` validation and transaction tests**

Replace `preservesExistingUnresolvedManagerAndTeamWhenTheyAreUnchanged` with tests that unchanged non-null IDs are validated and rejected when unresolved. Add reflection assertions that the class default transaction is read-only and `update(UUID, UserProfileCommand)` has a write transaction.

- [ ] **Step 3: Write failing component tests for API behaviour and atomicity**

In `UserApiComponentTests`, persist a real manager and team for the existing update success case. Add create and replace requests for missing manager/team IDs and assert exact `404 USER_NOT_FOUND` or `404 TEAM_NOT_FOUND`; after replacement failures, GET must return the original name, email, manager, and team. In `UserProfileApiComponentTests`, add equivalent missing-reference update cases and assert the profile remains unchanged.

- [ ] **Step 4: Run focused tests to verify they fail**

Run: `./mvnw -Dtest=UserServiceTests,UserProfileServiceTests,UserApiComponentTests,UserProfileApiComponentTests test`

Expected: FAIL because admin writes do not validate references and profile writes skip unchanged values.

- [ ] **Step 5: Implement admin-write validation within existing write transactions**

Inject `TeamService` into `UserService`. Add private `validateManager(UUID managerId)` and `validateTeam(UUID teamId)` methods. Call both for every non-null supplied ID before `User.create(...)` or `user.replaceDetails(...)`; keep `id.equals(command.managerId())` as the first replacement guard. Do not store the resolved entities.

- [ ] **Step 6: Make profile validation unconditional within its write transaction**

Change the private helpers to `validateManager(UUID userId, UUID managerId)` and `validateTeam(UUID teamId)`. Retain the self-manager guard, but resolve every non-null manager/team even when its ID matches the current value. Perform all validation before `replaceProfile(...)`.

- [ ] **Step 7: Keep integration fixtures referentially valid**

Inject `TeamRepository` into `UserApiComponentTests`, create referenced records before sending IDs, and extend its pre-test `@Sql` cleanup with `DELETE FROM app_user` followed by `DELETE FROM team`. Ensure all PostgreSQL-backed fixtures insert managers before reports.

- [ ] **Step 8: Run the focused validation tests**

Run: `./mvnw -Dtest=UserServiceTests,UserProfileServiceTests,UserApiComponentTests,UserProfileApiComponentTests test`

Expected: PASS.

- [ ] **Step 9: Commit transactional write validation**

```bash
git add src/main/java/com/jm/simpleorgchart/user/UserService.java src/main/java/com/jm/simpleorgchart/user/UserProfileService.java src/test/java/com/jm/simpleorgchart/user/UserServiceTests.java src/test/java/com/jm/simpleorgchart/user/UserProfileServiceTests.java src/test/java/com/jm/simpleorgchart/user/UserApiComponentTests.java src/test/java/com/jm/simpleorgchart/user/UserProfileApiComponentTests.java
git commit -m "feat: validate user manager and team references"
```

### Task 3: Transactional restricted deletes and stable API errors

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/user/UserInUseException.java`
- Create: `src/main/java/com/jm/simpleorgchart/team/TeamInUseException.java`
- Create: `src/test/java/com/jm/simpleorgchart/team/TeamServiceTests.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/team/TeamService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/team/TeamControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserApiComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/team/TeamApiComponentTests.java`

**Interfaces:**
- Consumes: `UserRepository.existsByManagerId(UUID)`, `UserRepository.existsByTeamId(UUID)`, and Task 1's named constraints.
- Produces: `UserInUseException(UUID)` and `TeamInUseException(UUID)`; `409 USER_IN_USE` and `409 TEAM_IN_USE` API contracts.

- [ ] **Step 1: Write failing user-delete service tests**

Add `deleteRejectsManagerWithDirectReports` and assert no delete or flush. Update successful deletion to assert `delete` followed by `flush`. Add a race test where the pre-check is false but `flush()` throws a `DataIntegrityViolationException` containing `fk_app_user_manager`; assert `UserInUseException`. Confirm `delete(UUID)` remains an explicit write transaction.

- [ ] **Step 2: Write failing team-delete service tests**

Create `TeamServiceTests` with mocked `TeamRepository` and `UserRepository`. Cover missing teams, referenced teams rejected before delete, unreferenced teams deleted and flushed, and a flush-time `fk_app_user_team` race translated to `TeamInUseException`. Assert class-level read-only transactions and write annotations on `create`, `replace`, and `delete`.

- [ ] **Step 3: Write failing controller error-contract tests**

In `UserControllerTests`, make delete throw `UserInUseException` and assert status `409`, code `USER_IN_USE`, a nonblank sanitized message, and exact path. In `TeamControllerTests`, add the parallel `TEAM_IN_USE` assertion. Add mocked write-race tests for `fk_app_user_manager` and `fk_app_user_team` asserting sanitized `404 USER_NOT_FOUND` and `404 TEAM_NOT_FOUND` responses without SQL text.

- [ ] **Step 4: Write failing component tests for blocked then successful deletion**

In `UserApiComponentTests`, create a manager and report, assert manager deletion returns `409 USER_IN_USE` and both remain, clear the report's manager through PUT, then assert manager deletion returns `204`. In `TeamApiComponentTests`, assign a user to a team, assert `409 TEAM_IN_USE` and preserved records, clear the assignment and flush it, then assert `204`. Use `@Sql` cleanup with `DELETE FROM app_user` before `DELETE FROM team`; do not rely on row-by-row `deleteAll()` ordering for self-referencing users.

- [ ] **Step 5: Run focused delete tests to verify they fail**

Run: `./mvnw -Dtest=UserServiceTests,TeamServiceTests,UserControllerTests,TeamControllerTests,UserApiComponentTests,TeamApiComponentTests test`

Expected: FAIL because in-use exceptions, pre-checks, flushes, and API mappings do not exist.

- [ ] **Step 6: Add the in-use exceptions**

Implement `UserInUseException(UUID id)` with message `User <id> manages one or more users` and `TeamInUseException(UUID id)` with message `Team <id> is assigned to one or more users`.

- [ ] **Step 7: Implement manager deletion inside the existing write transaction**

After `get(id)`, call `repository.existsByManagerId(id)` and throw `UserInUseException` when true. Otherwise call `delete(user)` and `flush()`. Catch only `DataIntegrityViolationException` caused by `fk_app_user_manager`, translate it to `UserInUseException`, and rethrow every other integrity failure.

- [ ] **Step 8: Implement team deletion inside one write transaction**

Change the constructor to `TeamService(TeamRepository repository, UserRepository userRepository)`. Pre-check `existsByTeamId(id)`, then delete and flush. Translate only `fk_app_user_team` flush failures to `TeamInUseException`; rethrow all others.

- [ ] **Step 9: Map domain and constraint-race errors**

Add exception handlers returning `409 USER_IN_USE` and `409 TEAM_IN_USE`. Extend the integrity fallback so `fk_app_user_manager` returns sanitized `404 USER_NOT_FOUND` with `Manager does not exist`, and `fk_app_user_team` returns sanitized `404 TEAM_NOT_FOUND` with `Team does not exist`. Delete services must intercept their own constraint failures first, so these fallback mappings apply only to referencing writes.

- [ ] **Step 10: Run focused delete and error tests**

Run: `./mvnw -Dtest=UserServiceTests,TeamServiceTests,UserControllerTests,TeamControllerTests,UserApiComponentTests,TeamApiComponentTests test`

Expected: PASS.

- [ ] **Step 11: Commit restricted deletion**

```bash
git add src/main/java/com/jm/simpleorgchart/user/UserInUseException.java src/main/java/com/jm/simpleorgchart/team/TeamInUseException.java src/main/java/com/jm/simpleorgchart/user/UserService.java src/main/java/com/jm/simpleorgchart/team/TeamService.java src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java src/test/java/com/jm/simpleorgchart/user/UserServiceTests.java src/test/java/com/jm/simpleorgchart/team/TeamServiceTests.java src/test/java/com/jm/simpleorgchart/user/UserControllerTests.java src/test/java/com/jm/simpleorgchart/team/TeamControllerTests.java src/test/java/com/jm/simpleorgchart/user/UserApiComponentTests.java src/test/java/com/jm/simpleorgchart/team/TeamApiComponentTests.java
git commit -m "feat: block deletion of referenced records"
```

### Task 4: Documentation and full verification

**Files:**
- Modify: `README.md`

**Interfaces:**
- Consumes: the API behaviour completed in Tasks 1-3.
- Produces: documented reference validity, not-found errors, and restricted-delete recovery guidance.

- [ ] **Step 1: Update the API documentation**

In the User API section, state that every non-null manager/team ID must exist, identify the `404` codes for invalid values, and document `409 USER_IN_USE` on deleting a manager with reports. In the Team API section, document `409 TEAM_IN_USE` and instruct administrators to clear or reassign users before retrying.

- [ ] **Step 2: Run formatting and complete backend verification**

Run: `./mvnw test`

Expected: BUILD SUCCESS with the complete Java test suite passing against a fresh Flyway-managed PostgreSQL database.

- [ ] **Step 3: Run the repository diff check**

Run: `git diff --check`

Expected: no output and exit status 0.

- [ ] **Step 4: Review the final diff against the design**

Confirm no JPA manager/team associations were added, all mutation methods have write transactions, nullable references remain supported, constraint names and error codes exactly match the spec, and no unrelated frontend or schema changes are present.

- [ ] **Step 5: Commit documentation**

```bash
git add README.md
git commit -m "docs: describe reference integrity rules"
```

