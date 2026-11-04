# Job Roles and Enriched Org Chart Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace free-text user job roles with a managed UUIDv7 JobRole catalogue, add administrator CRUD, and serve an enriched organisation forest from a dedicated Org Chart backend.

**Architecture:** A new `jobrole` slice follows the existing Team controller/service/repository shape, while `User` owns a nullable many-to-one JobRole reference and exposes only `jobRoleId` through user APIs. A separate `OrgChartService` composes users, teams, and job roles in memory and returns enriched recursive DTOs through `/api/org-chart`; Manage Users resolves reference catalogues client-side.

**Tech Stack:** Java 25, Spring Boot 4.1, Spring MVC/Security/Data JPA, Flyway, PostgreSQL 17/Testcontainers, React 19, TypeScript 6, React Router 7, Material UI 9, Vitest/Testing Library.

**Spec:** `docs/superpowers/specs/2026-10-20-job-role-and-org-chart-design.md`

## Global Constraints

- Modify `src/main/resources/db/migration/V1__create_users.sql` directly; do not add a follow-on migration or preserve existing free-text values because the database will be reset.
- `JobRole` contains only UUIDv7 `id` and required `name`; do not add colour, description, ordering, archival state, or user collections.
- Job-role names are at most 200 characters and unique case-insensitively.
- `User.jobRole` remains nullable but becomes a unidirectional foreign-key-backed JPA relationship.
- User CRUD and search APIs expose nullable `jobRoleId`; only `/api/org-chart` embeds nested team and job-role objects.
- Job-role reads and Org Chart reads require a recognized `USER`; job-role mutations require `ADMIN` plus CSRF.
- Reject deletion of an assigned job role with HTTP 409 and code `JOB_ROLE_IN_USE`.
- Remove `/api/users/tree`; do not retain a compatibility alias.
- Add no dependencies and do not change manager or team persistence constraints.
- Preserve existing UI accessibility, safe error handling, team-colour contrast, and stale-request protections.

## Review Focus

- A user create or replace with an unknown `jobRoleId` must return `404 JOB_ROLE_NOT_FOUND` without persisting partial changes; pin this in Task 2 service and component tests.
- A job-role delete racing with or following a user assignment must be stopped by `fk_app_user_job_role` and translated to `409 JOB_ROLE_IN_USE`; pin this in Task 2 service/controller and PostgreSQL component tests.
- A case-only rename of a role to its own current name must succeed, while a rename to another role's case variant must conflict; pin this in Task 1 service and component tests.
- An Org Chart user with a stale scalar `teamId`, no job role, or neither association must still render as a valid node with nullable enrichment; pin this in Task 3 service/controller tests.
- Malformed catalogue data or an unresolved non-null `jobRoleId` must never silently submit a different role from Manage Users; pin this in Task 5 route and picker tests.

---

### Task 1: JobRole catalogue backend

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/jobrole/JobRole.java`
- Create: `src/main/java/com/jm/simpleorgchart/jobrole/JobRoleRepository.java`
- Create: `src/main/java/com/jm/simpleorgchart/jobrole/JobRoleService.java`
- Create: `src/main/java/com/jm/simpleorgchart/jobrole/JobRoleController.java`
- Create: `src/main/java/com/jm/simpleorgchart/jobrole/JobRoleRequest.java`
- Create: `src/main/java/com/jm/simpleorgchart/jobrole/JobRoleResponse.java`
- Create: `src/main/java/com/jm/simpleorgchart/jobrole/JobRoleNotFoundException.java`
- Create: `src/main/java/com/jm/simpleorgchart/jobrole/DuplicateJobRoleNameException.java`
- Modify: `src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java`
- Modify: `src/main/resources/db/migration/V1__create_users.sql`
- Create: `src/test/java/com/jm/simpleorgchart/jobrole/JobRoleServiceTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/jobrole/JobRoleRepositoryTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/jobrole/JobRoleControllerTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/jobrole/JobRoleApiComponentTests.java`

**Interfaces:**
- Consumes: `UuidV7Generator.generate()`, the existing `ApiError` format, `LocalUserAuthorization`, and the Team slice's transaction and validation conventions.
- Produces: `JobRole.create(String)`, `updateDetails(String)`, getters `getId()`/`getName()`; repository duplicate queries and `findAllByOrderByIdAsc()`; service methods `create(String)`, `get(UUID)`, `list()`, `replace(UUID,String)`, and `delete(UUID)`; CRUD endpoints under `/api/job-roles`; `JobRoleResponse.from(JobRole)`.

- [ ] **Step 1: Write failing domain, repository, and service tests**

Add tests named `createsJobRoleWithUuidV7`, `persistsRestoresAndRenamesJobRole`, `listsJobRolesInIdentifierOrder`, `databaseRejectsCaseInsensitiveDuplicateName`, `rejectsDuplicateNameOnCreate`, `allowsCaseOnlyRenameOfSameRole`, `rejectsRenameToAnotherRolesCaseVariant`, and `getReplaceDeleteRejectMissingId`. Assert the 200-character invariant is handled at the request boundary, not silently truncated.

- [ ] **Step 2: Run the backend tests and verify the new slice is absent**

Run: `./mvnw -Dtest='JobRoleServiceTests,JobRoleRepositoryTests' test`

Expected: FAIL during test compilation because the `jobrole` types do not exist.

- [ ] **Step 3: Implement the JobRole domain, repository, service, and initial table**

Add `job_role(id UUID PRIMARY KEY, name VARCHAR(200) NOT NULL)` and `ux_job_role_name_lower` before `app_user`, temporarily leaving the legacy user column untouched until Task 2. Use `@Service @Transactional(readOnly = true)` with write transactions on mutations and the same pre-check-plus-database-constraint strategy as Team.

- [ ] **Step 4: Run domain, repository, and service tests**

Run: `./mvnw -Dtest='JobRoleServiceTests,JobRoleRepositoryTests' test`

Expected: PASS.

- [ ] **Step 5: Write failing MVC and component tests for the API contract**

Cover create/location/UUIDv7, get, ID-ordered list, replace, delete, blank and 201-character names, malformed UUIDs, missing IDs, duplicate names including database-race translation, authenticated USER reads, ADMIN writes, USER write rejection, anonymous rejection, and a case-only self-rename that returns 200.

- [ ] **Step 6: Run API tests and verify endpoints are missing**

Run: `./mvnw -Dtest='JobRoleControllerTests,JobRoleApiComponentTests' test`

Expected: FAIL because `JobRoleController`, request/response records, and exception mappings are absent.

- [ ] **Step 7: Implement the API and stable errors**

Define `JobRoleRequest(@NotBlank @Size(max = 200) String name)` and `JobRoleResponse(UUID id, String name)`. Add `POST`, `GET /{id}`, `GET`, `PUT /{id}`, and `DELETE /{id}`; annotate mutations for ADMIN and both GET operations for USER. Map missing roles to `404 JOB_ROLE_NOT_FOUND` and duplicate names or `ux_job_role_name_lower` races to `409 DUPLICATE_JOB_ROLE_NAME`.

- [ ] **Step 8: Run all JobRole backend tests**

Run: `./mvnw -Dtest='JobRoleServiceTests,JobRoleRepositoryTests,JobRoleControllerTests,JobRoleApiComponentTests' test`

Expected: PASS.

- [ ] **Step 9: Commit the catalogue backend**

```bash
git add src/main/java/com/jm/simpleorgchart/jobrole src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java src/main/resources/db/migration/V1__create_users.sql src/test/java/com/jm/simpleorgchart/jobrole
git commit -m "feat: add job role catalogue API"
```

### Task 2: User–JobRole relationship and reference-oriented user APIs

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/jobrole/JobRoleInUseException.java`
- Modify: `src/main/java/com/jm/simpleorgchart/jobrole/JobRoleService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/User.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserCommand.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserRequest.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserSearchResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserController.java`
- Delete: `src/main/java/com/jm/simpleorgchart/user/UserTree.java`
- Delete: `src/main/java/com/jm/simpleorgchart/user/UserTreeResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java`
- Modify: `src/main/resources/db/migration/V1__create_users.sql`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserRepositoryTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserApiComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/jobrole/JobRoleServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/jobrole/JobRoleApiComponentTests.java`
- Modify fixtures in: `src/test/java/com/jm/simpleorgchart/auth/AuthenticatedUserComponentTests.java`, `src/test/java/com/jm/simpleorgchart/auth/AuthenticatedUserServiceTests.java`, `src/test/java/com/jm/simpleorgchart/auth/LocalOidcUserServiceTests.java`, `src/test/java/com/jm/simpleorgchart/auth/SecurityComponentTests.java`, `src/test/java/com/jm/simpleorgchart/auth/SessionControllerTests.java`, `src/test/java/com/jm/simpleorgchart/auth/UserIdentityRepositoryTests.java`, `src/test/java/com/jm/simpleorgchart/team/TeamApiComponentTests.java`

**Interfaces:**
- Consumes: Task 1's `JobRoleService.get(UUID)` and JobRole entity.
- Produces: `UserCommand(..., UUID jobRoleId, Set<UserRole> roles)`; `UserRequest.jobRoleId()`; `UserResponse.jobRoleId()`; `UserSearchResponse.jobRoleId()`; nullable `User.getJobRole()`; `JobRoleService.delete(UUID)` translating assigned-role FK failures to `JobRoleInUseException`.

- [ ] **Step 1: Write failing user relationship and API tests**

Update tests to create real JobRole fixtures and assert assignment persistence, nullable create, replace with another role, clearing to null, `jobRoleId` in CRUD/search JSON, and no embedded role name. Add service and component cases proving an unknown ID returns `404 JOB_ROLE_NOT_FOUND` and leaves the user unchanged. Replace tree tests with an assertion that `/api/users/tree` is no longer mapped.

- [ ] **Step 2: Write failing assigned-role deletion tests**

In the service test, make repository deletion/flush throw a `DataIntegrityViolationException` whose cause names `fk_app_user_job_role`, and assert `JobRoleInUseException`. In the PostgreSQL component test, persist a user assigned to a role, DELETE it, assert `409 JOB_ROLE_IN_USE`, and then verify both user and role still exist.

- [ ] **Step 3: Run focused tests and verify the old string contract fails**

Run: `./mvnw -Dtest='UserServiceTests,UserControllerTests,UserRepositoryTests,UserApiComponentTests,JobRoleServiceTests,JobRoleApiComponentTests' test`

Expected: FAIL because User still accepts a string and the schema still contains `job_role`.

- [ ] **Step 4: Implement the relationship and request/response contract**

Replace the V1 user column with nullable `job_role_id UUID` and named `fk_app_user_job_role`. Map `User.jobRole` as a nullable unidirectional `@ManyToOne(fetch = FetchType.LAZY)` with `@JoinColumn(name = "job_role_id")`. Change create/replace signatures to accept a `JobRole`; make `UserService(UserRepository, JobRoleService)` resolve non-null IDs before mutating. Map responses using `user.getJobRole() == null ? null : user.getJobRole().getId()`.

- [ ] **Step 5: Remove the old user-tree API and update all Java fixtures**

Delete the tree records and `UserService.getUserTree`, remove `GET /api/users/tree`, and update every `User.create`/`replaceDetails` test fixture to pass `JobRole` or null. Do not replace the endpoint until Task 3.

- [ ] **Step 6: Implement race-safe assigned-role deletion errors**

Make `JobRoleService.delete` delete and flush inside its write transaction. Translate only a cause chain containing `fk_app_user_job_role` to `JobRoleInUseException`; rethrow unrelated integrity violations. Map it to `409 JOB_ROLE_IN_USE` and add the same named-FK recognition to the generic integrity handler.

- [ ] **Step 7: Run focused relationship tests**

Run: `./mvnw -Dtest='UserServiceTests,UserControllerTests,UserRepositoryTests,UserApiComponentTests,JobRoleServiceTests,JobRoleApiComponentTests' test`

Expected: PASS.

- [ ] **Step 8: Compile and run all backend tests to catch fixture drift**

Run: `./mvnw -DskipTests=false test`

Expected: PASS for the backend and existing frontend baseline; no Java test retains a string JobRole constructor call.

- [ ] **Step 9: Commit the relationship migration**

```bash
git add src/main/java src/main/resources/db/migration/V1__create_users.sql src/test/java
git commit -m "feat: relate users to managed job roles"
```

### Task 3: Dedicated enriched Org Chart backend

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/orgchart/OrgChartNode.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgchart/OrgChartResponse.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgchart/OrgChartService.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgchart/OrgChartController.java`
- Create: `src/test/java/com/jm/simpleorgchart/orgchart/OrgChartServiceTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/orgchart/OrgChartControllerTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/orgchart/OrgChartApiComponentTests.java`

**Interfaces:**
- Consumes: `UserService.list()`, `TeamService.list()`, `JobRoleService.list()`, `User.getManagerId()`, `User.getTeamId()`, and nullable `User.getJobRole()`.
- Produces: `OrgChartService.getOrgChart(): List<OrgChartNode>`; `GET /api/org-chart`; recursive `OrgChartResponse` with user scalar fields, nullable `team {id,name,colour}`, nullable `jobRole {id,name}`, and `reports`.

- [ ] **Step 1: Write failing service tests for forest construction and enrichment**

Cover two roots, a nested report, deterministic input order, exactly one call to each list service, resolved nested team and role objects, null team/role, and a stale non-null team ID producing `team: null`. Assert nodes retain user IDs, email, manager ID, and role sets; assert sorted role output in the controller response test.

- [ ] **Step 2: Run service tests and verify the Org Chart slice is absent**

Run: `./mvnw -Dtest='OrgChartServiceTests' test`

Expected: FAIL during compilation because `OrgChartService` and `OrgChartNode` do not exist.

- [ ] **Step 3: Implement in-memory composition**

Implement `OrgChartService(UserService, TeamService, JobRoleService)` using UUID-indexed maps and a `LinkedHashMap<UUID,List<User>>` grouping. Keep recursive construction in a focused private method and store immutable report lists in `OrgChartNode`.

- [ ] **Step 4: Run service tests**

Run: `./mvnw -Dtest='OrgChartServiceTests' test`

Expected: PASS.

- [ ] **Step 5: Write failing controller and component tests**

Assert the exact nested JSON shape, null enrichment, recursive reports, USER access, ADMIN access through USER membership, and anonymous JSON 401. Assert `/api/users/tree` returns no user-tree handler while `/api/org-chart` returns 200.

- [ ] **Step 6: Implement response mapping and controller**

Define `OrgChartResponse.from(OrgChartNode)` and nested summary records for team and job role. Add a USER-authorized `GET /api/org-chart` controller that delegates once and maps the forest.

- [ ] **Step 7: Run all Org Chart backend tests**

Run: `./mvnw -Dtest='OrgChartServiceTests,OrgChartControllerTests,OrgChartApiComponentTests' test`

Expected: PASS.

- [ ] **Step 8: Commit the Org Chart backend**

```bash
git add src/main/java/com/jm/simpleorgchart/orgchart src/test/java/com/jm/simpleorgchart/orgchart
git commit -m "feat: add enriched org chart API"
```

### Task 4: Manage Job Roles page

**Files:**
- Create: `frontend/app/routes/job-roles.tsx`
- Create: `frontend/app/routes/job-roles.test.tsx`
- Modify: `frontend/app/routes.ts`
- Modify: `frontend/app/routes/home.tsx`
- Modify: `frontend/app/routes/home.test.tsx`
- Modify: `src/main/java/com/jm/simpleorgchart/auth/SecurityConfiguration.java`
- Modify: `src/test/java/com/jm/simpleorgchart/auth/SecurityComponentTests.java`

**Interfaces:**
- Consumes: Task 1's `/api/job-roles` CRUD contract and the existing session-aware `request` helper.
- Produces: administrator route `/job-roles`, `JobRolesRoute`, an admin home link labelled `Manage job roles`, and direct-browser GET authorization matching `/users` and `/teams`.

- [ ] **Step 1: Write failing navigation, access, and route-registration tests**

Assert the admin home shows `/job-roles`, a USER home hides it, a non-admin route renders Access denied without fetching the catalogue, and direct GET `/job-roles` requires ADMIN while API GET `/api/job-roles` remains readable by USER.

- [ ] **Step 2: Write failing page-state and CRUD interaction tests**

Cover name-sorted listing, loading, empty, malformed list, load failure, populated edit dialog, create, rename, client-side collection updates, blank-name prevention, generic save failure, delete confirmation/cancel/success, generic delete failure, and a 409 body with code `JOB_ROLE_IN_USE` showing the reassignment message without removing the row.

- [ ] **Step 3: Run frontend and security tests and verify the route is absent**

Run: `cd frontend && npm test -- app/routes/job-roles.test.tsx app/routes/home.test.tsx`

Run: `./mvnw -Dtest='SecurityComponentTests' test`

Expected: FAIL because the route, link, page, and browser authorization matcher do not exist.

- [ ] **Step 4: Implement the admin page and navigation**

Follow the Teams route's discriminated load/dialog states, but decode only `{id:string,name:string}`. Use one create/edit dialog, close it before opening a separate destructive confirmation dialog, send CSRF-aware POST/PUT/DELETE calls, sort successful updates by name, and branch delete messaging on parsed `JOB_ROLE_IN_USE` only.

- [ ] **Step 5: Add route and browser authorization**

Register `route("job-roles", "routes/job-roles.tsx")`, add the admin home link, and include `/job-roles` plus descendants in the existing ADMIN-only browser GET matcher.

- [ ] **Step 6: Run focused frontend and security tests**

Run: `cd frontend && npm test -- app/routes/job-roles.test.tsx app/routes/home.test.tsx`

Run: `./mvnw -Dtest='SecurityComponentTests' test`

Expected: PASS.

- [ ] **Step 7: Commit the management page**

```bash
git add frontend/app/routes/job-roles.tsx frontend/app/routes/job-roles.test.tsx frontend/app/routes.ts frontend/app/routes/home.tsx frontend/app/routes/home.test.tsx src/main/java/com/jm/simpleorgchart/auth/SecurityConfiguration.java src/test/java/com/jm/simpleorgchart/auth/SecurityComponentTests.java
git commit -m "feat: add job role management page"
```

### Task 5: Client-side JobRole composition in Manage Users

**Files:**
- Create: `frontend/app/routes/job-role-picker.tsx`
- Create: `frontend/app/routes/job-role-picker.test.tsx`
- Modify: `frontend/app/routes/manager-search.ts`
- Modify: `frontend/app/routes/manager-search.test.ts`
- Modify: `frontend/app/routes/manager-picker.tsx`
- Modify: `frontend/app/routes/manager-picker.test.tsx`
- Modify: `frontend/app/routes/users.tsx`
- Modify: `frontend/app/routes/users.test.tsx`

**Interfaces:**
- Consumes: `/api/users` and `/api/users/search` values with `jobRoleId`, `/api/teams`, `/api/job-roles`, and Task 4's `{id,name}` JobRole wire shape.
- Produces: `JobRoleOptionsState`; `JobRolePicker` props `disabled`, `jobRoleId`, `jobRolesState`, `onJobRoleIdChange`; `ManagerOption.jobRoleId`; `ManagerPicker.jobRoleNames: ReadonlyMap<string,string>`; user drafts and writes containing `jobRoleId`.

- [ ] **Step 1: Write failing decoder and picker tests**

Change manager-option tests to accept nullable string `jobRoleId` and reject old `jobRole`. Add JobRolePicker tests for selection, clearing, loading/error disabling, an unresolved non-null ID warning, and preserving that ID until an explicit clear.

- [ ] **Step 2: Write failing Manage Users composition tests**

Update fixtures to `jobRoleId`. Assert the route starts users, teams, and job-role requests without waiting for one another; resolves names for table display, role sorting/filtering, dialog selection, and manager subtitles; submits selected/null IDs; shows `Unknown job role` for unresolved non-null IDs; rejects malformed catalogues; and disables save when either catalogue failed or the current non-null role cannot be resolved.

- [ ] **Step 3: Run focused tests and verify the string-based UI fails**

Run: `cd frontend && npm test -- app/routes/job-role-picker.test.tsx app/routes/manager-search.test.ts app/routes/manager-picker.test.tsx app/routes/users.test.tsx`

Expected: FAIL because decoders, drafts, manager options, and controls still use `jobRole` strings.

- [ ] **Step 4: Implement shared JobRole picker and manager option changes**

Implement the picker by adapting TeamPicker to `{id,name}` and role-specific copy. Change manager decoders to require `jobRoleId`, pass the job-role map into ManagerPicker, and render `map.get(id)`, `Unknown job role`, or `No job role` without changing manager search caching or selection identity.

- [ ] **Step 5: Implement three-source Manage Users composition**

Add independent job-role load state beside users and teams, build memoized `teamNames` and `jobRoleNames`, and use the latter for display, search, and sort. Replace the text field with JobRolePicker, change the draft and save body to `jobRoleId`, and prevent create/save while reference catalogues are failed or a non-null selection is unresolved.

- [ ] **Step 6: Run focused Manage Users tests**

Run: `cd frontend && npm test -- app/routes/job-role-picker.test.tsx app/routes/manager-search.test.ts app/routes/manager-picker.test.tsx app/routes/users.test.tsx`

Expected: PASS.

- [ ] **Step 7: Run frontend typecheck and lint**

Run: `cd frontend && npm run lint && npm run typecheck`

Expected: PASS with no old `jobRole` user property remaining outside Org Chart's nested object.

- [ ] **Step 8: Commit Manage Users composition**

```bash
git add frontend/app/routes/job-role-picker.tsx frontend/app/routes/job-role-picker.test.tsx frontend/app/routes/manager-search.ts frontend/app/routes/manager-search.test.ts frontend/app/routes/manager-picker.tsx frontend/app/routes/manager-picker.test.tsx frontend/app/routes/users.tsx frontend/app/routes/users.test.tsx
git commit -m "feat: assign managed job roles to users"
```

### Task 6: Consume the enriched Org Chart API

**Files:**
- Modify: `frontend/app/routes/org-chart.tsx`
- Modify: `frontend/app/routes/org-chart.test.tsx`

**Interfaces:**
- Consumes: Task 3's recursive `/api/org-chart` response with nested nullable `team` and `jobRole`.
- Produces: a single-request Org Chart route whose decoder, visual nodes, and accessible hierarchy use the enriched response directly.

- [ ] **Step 1: Rewrite tests around the enriched response**

Replace user-tree/team mocks with one `/api/org-chart` fixture. Assert exactly one chart request, no `/api/users/tree` or `/api/teams` request, recursive contract rejection for malformed nested team/role data, team colour and contrast, white fallback for null team, nested role-name display, null-role omission, multiple roots, collapse controls, and accessible hierarchy text.

- [ ] **Step 2: Run Org Chart tests and verify the old two-request implementation fails**

Run: `cd frontend && npm test -- app/routes/org-chart.test.tsx`

Expected: FAIL because the route still calls `/api/users/tree` and `/api/teams` and decodes scalar associations.

- [ ] **Step 3: Implement the enriched recursive decoder and renderer**

Change `UserTreeNode` to contain `team: {id,name,colour}|null` and `jobRole: {id,name}|null`. Fetch only `/api/org-chart`; validate every recursive node and manager relationship; pass `team?.colour ?? "#ffffff"` and `jobRole?.name ?? ""` into tree data; use the same nested role name in accessible output.

- [ ] **Step 4: Run Org Chart tests**

Run: `cd frontend && npm test -- app/routes/org-chart.test.tsx`

Expected: PASS.

- [ ] **Step 5: Run complete frontend verification**

Run: `cd frontend && npm run verify && npm run build`

Expected: PASS.

- [ ] **Step 6: Commit the Org Chart frontend**

```bash
git add frontend/app/routes/org-chart.tsx frontend/app/routes/org-chart.test.tsx
git commit -m "feat: render enriched org chart data"
```

### Task 7: Documentation and full-system verification

**Files:**
- Modify: `README.md`

**Interfaces:**
- Consumes: all completed backend and frontend contracts.
- Produces: accurate setup/API documentation and a fully verified repository with no stale free-text JobRole or `/api/users/tree` references.

- [ ] **Step 1: Update README contracts and reset guidance**

Document `job_role` initialization, the database-reset requirement, `/api/job-roles`, nullable user `jobRoleId`, `GET /api/org-chart`, nested Org Chart team/job-role objects, assigned-role deletion conflict, and USER/ADMIN authorization. Remove examples that send or receive a user `jobRole` string.

- [ ] **Step 2: Scan for stale contracts**

Run: `rg -n '"jobRole": "|/api/users/tree|String jobRole|job_role VARCHAR' README.md src frontend/app`

Expected: no stale user request/response, endpoint, Java field, or schema matches; nested Org Chart `jobRole` fixtures may remain and must be inspected rather than removed.

- [ ] **Step 3: Run database and backend verification**

Run: `./mvnw test`

Expected: BUILD SUCCESS with all Spring, PostgreSQL/Testcontainers, and Maven-wired frontend checks passing.

- [ ] **Step 4: Run explicit frontend verification and production build**

Run: `cd frontend && npm run verify && npm run build`

Expected: PASS and a successful React Router production build.

- [ ] **Step 5: Run change-quality checks**

Run: `git diff --check`

Expected: no whitespace errors.

Run: `git status --short`

Expected: only the intended README change is uncommitted. If verification exposed a code defect, return to the task that owns that file, add the missing regression test, and complete that task's red-green cycle before continuing.

- [ ] **Step 6: Commit documentation and any verification fixes**

```bash
git add README.md
git commit -m "docs: describe job roles and org chart API"
```

- [ ] **Step 7: Record final evidence**

Run: `git status --short && git log -7 --oneline`

Expected: clean working tree and one focused commit per completed task. Report exact test/build commands and any residual risk; do not claim success from earlier or partial output.
