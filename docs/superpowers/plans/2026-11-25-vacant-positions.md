# Vacant Positions Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make positions the stable organisation-chart nodes so a position can remain in the hierarchy without an occupant, while preserving user identity, onboarding, import safety, chart behavior, health reporting, and read-only MCP queries.

**Architecture:** A new `position` backend slice owns job role, team, and manager-position relationships; `app_user.position_id` is the unique nullable occupancy link and is null only while a user is provisioned. All structure reads traverse positions and optionally join occupants, while people APIs, profile flows, imports, and MCP map through that boundary. The frontend adds a dedicated Positions feature and changes chart nodes from people to discriminated occupied/vacant positions.

**Tech Stack:** Java 25, Spring Boot 4.1.1, Spring MVC/Security/Data JPA, PostgreSQL 17/Testcontainers, Flyway, React 19, TypeScript 6, React Router 7, Material UI 9, AntV G6 5, Graphviz, Vitest/Testing Library.

**Spec:** `docs/superpowers/specs/2026-11-25-vacant-positions-design.md`

## Global Constraints

- Adopt with a fresh database by editing `src/main/resources/db/migration/V1__initialise_db.sql`; add no backfill, compatibility endpoint, dual write, or follow-on migration.
- Store manager, team, and required job role only on `org_position`; never mirror them on `app_user`.
- Store occupancy only as unique nullable `app_user.position_id`; only `PROVISIONED` users may have a null position.
- Preserve a position and its reports when its occupant moves or is deleted.
- Delete a position only when it is vacant and has no reports.
- Use server-generated UUIDv7 position IDs for ordinary creation and preserve supplied UUIDs during organisation import; add no position code or duplicate portable reference.
- Keep standalone occupant removal out of v1; vacate through reassignment or user deletion.
- Keep `orgVersion: 1` and rewrite its unreleased contract in place; CSV remains unable to express vacancies.
- Keep organisation writes revision-guarded, atomic, no-op aware, stale-safe, and retry-safe where the existing workflow provides those guarantees.
- Add no dependencies and preserve current authorization, CSRF, escaping, resource bounds, accessibility, and privacy behavior.
- Frontend and backend deploy together against a recreated database; no mixed-version compatibility is required.

## Review Focus

- Two concurrent attempts to fill one vacant position must produce one success and one `409 POSITION_OCCUPIED`, leaving both users in valid occupancy states; pin this in Task 3 component/concurrency tests.
- A failed self-profile structural update—unknown reference or cycle—must change neither the user nor the position and must not advance the organisation revision; pin this in Task 2 service/component tests.
- Progressive chart loading through a vacant manager must retain the vacant position as the parent and reject a response whose `managerPositionId` differs; pin this in Tasks 5 and 6 backend/frontend tests.
- JSON must reject two positions naming the same occupant, block export when a provisioned user has no position, and reimport an unchanged vacant-position export as a no-op; pin this in Tasks 10 and 11.
- User deletion from a management position must leave a vacant manager with its reports, while deleting that occupied or reporting position itself must conflict; pin this in Tasks 2 and 5.

---

### Task 1: Position domain, persistence, and reporting invariants

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/position/Position.java`
- Create: `src/main/java/com/jm/simpleorgchart/position/PositionCommand.java`
- Create: `src/main/java/com/jm/simpleorgchart/position/PositionRepository.java`
- Create: `src/main/java/com/jm/simpleorgchart/position/PositionService.java`
- Create: `src/main/java/com/jm/simpleorgchart/position/PositionReportingLineValidator.java`
- Create: `src/main/java/com/jm/simpleorgchart/position/PositionNotFoundException.java`
- Create: `src/main/java/com/jm/simpleorgchart/position/PositionReportingCycleException.java`
- Modify: `src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java`
- Modify: `src/main/resources/db/migration/V1__initialise_db.sql`
- Create: `src/test/java/com/jm/simpleorgchart/position/PositionRepositoryTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/position/PositionServiceTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/position/PositionReportingLineValidatorTests.java`

**Interfaces:**
- Consumes: `UuidV7Generator.generate()`, `TeamService.get(UUID)`, `JobRoleService.get(UUID)`, and `OrganisationWriteGuard.lock()`.
- Produces: `Position.create(UUID managerPositionId, UUID teamId, JobRole jobRole)`, `Position.imported(UUID id, ...)`, `replaceDetails(...)`, getters for `id`, `managerPositionId`, `teamId`, `jobRole`, and `version`; `PositionService.create(PositionCommand)`, `createImported(UUID, PositionCommand)`, `get(UUID)`, `list()`, and `replace(UUID, PositionCommand)`.

- [ ] **Step 1: Write failing domain and PostgreSQL tests**

Add tests named `createsPositionWithUuidV7`, `preservesImportedPositionId`, `persistsRequiredRoleOptionalTeamAndManager`, `databaseRejectsMissingRole`, `databaseRejectsUnknownReferences`, and `databaseRejectsSelfManager`. Assert deterministic ID ordering from `findAllByOrderByIdAsc()`.

- [ ] **Step 2: Run the new tests and verify the slice is absent**

Run: `./mvnw -Dtest='PositionRepositoryTests,PositionServiceTests,PositionReportingLineValidatorTests' test -ntp`

Expected: FAIL during test compilation because the `position` types do not exist.

- [ ] **Step 3: Add `org_position` and implement the domain/repository**

Create the table before `app_user`, with named manager/team/job-role foreign keys, required `job_role_id`, self-manager check, row version, manager traversal index, and UUID primary key. Keep the old user structural columns only until Task 2 so the intermediate commit can run existing tests.

- [ ] **Step 4: Implement service validation and cycle detection**

Validate manager existence, team, and job role before mutation. `PositionReportingLineValidator.validate(UUID editedPositionId, UUID proposedManagerPositionId)` must walk manager positions iteratively, reject self-management and cycles, and fail on dangling references rather than mutating.

- [ ] **Step 5: Run focused position tests**

Run: `./mvnw -Dtest='PositionRepositoryTests,PositionServiceTests,PositionReportingLineValidatorTests' test -ntp`

Expected: PASS, including a multi-node cycle attempt and an effective identical replace that does not call `markChanged()`.

- [ ] **Step 6: Commit the position foundation**

```bash
git add src/main/java/com/jm/simpleorgchart/position src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java src/main/resources/db/migration/V1__initialise_db.sql src/test/java/com/jm/simpleorgchart/position
git commit -m "feat: add position domain model"
```

### Task 2: User occupancy, deletion lifecycle, setup, and profile backend

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/user/User.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserCommand.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserRequest.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserSearchResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserRepository.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserPageRepositoryImpl.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserProfileCommand.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserProfileRequest.java`
- Create: `src/main/java/com/jm/simpleorgchart/user/UserProfileResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserProfileService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserProfileController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/setup/SetupWorkflowService.java`
- Delete: `src/main/java/com/jm/simpleorgchart/user/ReportingLineValidator.java`
- Delete: `src/main/java/com/jm/simpleorgchart/user/ReportingCycleException.java`
- Delete: `src/main/java/com/jm/simpleorgchart/user/UserInUseException.java`
- Create: `src/main/java/com/jm/simpleorgchart/position/PositionOccupiedException.java`
- Modify: `src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java`
- Modify: `src/main/resources/db/migration/V1__initialise_db.sql`
- Modify tests under: `src/test/java/com/jm/simpleorgchart/user/`, `src/test/java/com/jm/simpleorgchart/setup/`, and `src/test/java/com/jm/simpleorgchart/auth/`
- Modify fixtures under: `src/test/java/com/jm/simpleorgchart/team/` and `src/test/java/com/jm/simpleorgchart/jobrole/`

**Interfaces:**
- Consumes: Task 1 `PositionService` and `PositionReportingLineValidator`.
- Produces: `User.getPositionId()`/`assignPosition(UUID)`; `UserCommand(fullName,email,positionId,supplierName,roles)`; `UserService.assignPosition(UUID userId, UUID positionId)`; profile structural fields `managerPositionId`, `teamId`, and `jobRoleId`; `UserProfileResponse` with resolved position structure.

- [ ] **Step 1: Rewrite failing user persistence and API tests around `positionId`**

Assert complete/profile-pending creation requires a vacant position, provisioned users may be positionless, two users cannot share a position, responses expose `positionId` and no structural user fields, and list/search filters join through `org_position`.

- [ ] **Step 2: Write failing lifecycle, onboarding, and profile tests**

Cover idempotent assignment, moving a user while preserving the previous position, user deletion leaving its position/reports intact, first profile completion creating one occupied position, setup owner receiving a root position, later profile updates preserving position ID, and resolved profile responses.

- [ ] **Step 3: Add atomicity and revision regression tests**

Capture user/position rows and organisation revision, submit a failing profile reference/cycle update, and assert all remain unchanged. Assert an effective identical update does not advance revision.

- [ ] **Step 4: Run focused tests against the old user model**

Run: `./mvnw -Dtest='User*Tests,Setup*Tests,AuthenticatedUserComponentTests' test -ntp`

Expected: FAIL because user/profile/setup still store structure on `app_user`.

- [ ] **Step 5: Replace structural persistence with occupancy**

Remove user manager/team/job-role columns and add nullable `position_id`, its named FK, partial unique index, and `ck_app_user_position_required`. Update JPA, native paging joins, filters, hydration, and fixtures.

- [ ] **Step 6: Implement occupancy, deletion, and profile transactions**

Reject another occupant, assign under the organisation write guard, and preserve the former position. Delete users without checking reports. For positionless provisioned profiles, validate then create/assign a position; for occupants, replace the current position and person fields atomically. Setup reuses the same workflow.

- [ ] **Step 7: Run focused tests and production compilation**

Run: `./mvnw -Dtest='Position*Tests,User*Tests,Setup*Tests,AuthenticatedUserComponentTests' test -ntp`

Expected: PASS.

Run: `./mvnw test -ntp -DskipTests`

Expected: PASS with no production reference to user-owned manager/team/job-role state.

- [ ] **Step 8: Commit occupancy and onboarding**

```bash
git add src/main/java src/main/resources/db/migration/V1__initialise_db.sql src/test/java
git commit -m "feat: assign people to positions"
```

### Task 3: Position CRUD and occupancy API

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/position/PositionRequest.java`
- Create: `src/main/java/com/jm/simpleorgchart/position/PositionOccupantRequest.java`
- Create: `src/main/java/com/jm/simpleorgchart/position/PositionResponse.java`
- Create: `src/main/java/com/jm/simpleorgchart/position/PositionController.java`
- Create: `src/main/java/com/jm/simpleorgchart/position/PositionInUseException.java`
- Modify: `src/main/java/com/jm/simpleorgchart/position/PositionService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java`
- Create: `src/test/java/com/jm/simpleorgchart/position/PositionControllerTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/position/PositionApiComponentTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/position/PositionOccupancyConcurrencyTests.java`

**Interfaces:**
- Consumes: Task 1 structure services and Task 2 occupancy queries/commands.
- Produces: USER-readable position list/get, ADMIN create/replace/delete, `PUT /api/positions/{positionId}/occupant`, and `PositionResponse(id,managerPositionId,teamId,jobRoleId,occupant)`.

- [ ] **Step 1: Write failing controller and component contract tests**

Cover USER reads, ADMIN mutations, create/location/replace validation, nullable occupant summary, idempotent same-user assignment, moving a user while preserving the old position, and absence of an occupant-removal route.

- [ ] **Step 2: Write failing deletion and concurrency tests**

Assert occupied positions and vacant positions with reports return specific `409` errors, a vacant leaf deletes, and concurrent fills yield one success plus one `POSITION_OCCUPIED` without corrupting either user's prior position.

- [ ] **Step 3: Run focused API tests**

Run: `./mvnw -Dtest='PositionControllerTests,PositionApiComponentTests,PositionOccupancyConcurrencyTests' test -ntp`

Expected: FAIL because the HTTP contracts are absent.

- [ ] **Step 4: Implement contracts, deletion, and stable errors**

Validate `PositionRequest(managerPositionId,teamId,@NotNull jobRoleId)` and `PositionOccupantRequest(@NotNull userId)`. Map missing to `404 POSITION_NOT_FOUND`, occupied/in-use/cycle to `409`, and self-manager to `400 INVALID_REQUEST`. Delete only vacant leaves.

- [ ] **Step 5: Run API/concurrency tests**

Run: `./mvnw -Dtest='PositionControllerTests,PositionApiComponentTests,PositionOccupancyConcurrencyTests' test -ntp`

Expected: PASS.

- [ ] **Step 6: Commit position APIs**

```bash
git add src/main/java/com/jm/simpleorgchart/position src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java src/test/java/com/jm/simpleorgchart/position
git commit -m "feat: add position administration API"
```

### Task 4: Frontend position model, People administration, profile, and setup

**Files:**
- Create: `frontend/app/features/positions/model.ts`
- Create: `frontend/app/features/positions/model.test.ts`
- Create: `frontend/app/features/positions/api.ts`
- Create: `frontend/app/features/positions/api.test.ts`
- Create: `frontend/app/features/positions/position-picker.tsx`
- Create: `frontend/app/features/positions/position-picker.test.tsx`
- Modify: all files under `frontend/app/features/users/`
- Modify: all files under `frontend/app/features/profile/`
- Modify: `frontend/app/features/setup/api.ts`
- Modify: `frontend/app/features/setup/api.test.ts`
- Modify: `frontend/app/features/setup/setup-wizard.tsx`
- Modify: `frontend/app/features/setup/setup-wizard.test.tsx`

**Interfaces:**
- Consumes: Task 3 position/list/occupancy APIs and Task 2 profile contract.
- Produces: strict `Position`/`PositionOption` decoders, vacant-position picker, position-based user drafts, and profile/setup requests that submit `managerPositionId`.

- [ ] **Step 1: Write failing strict-decoder and API tests**

Cover nullable occupant, required UUID/reference fields, unknown/missing properties, list/get/create/replace/assign requests, and safe generic failures. Decode no legacy user manager/team/job-role fields.

- [ ] **Step 2: Rewrite failing People page/dialog tests**

Assert table resolution through position catalogues, create requires a vacant position, edit can move to a vacancy with confirmation, occupied choices are disabled, old position becomes vacant after success, and delete no longer shows `USER_IN_USE` for reports.

- [ ] **Step 3: Rewrite failing profile/setup tests**

Assert profile displays resolved structure, submits manager position IDs, preserves first-login behavior, and handles malformed/missing position data safely.

- [ ] **Step 4: Run focused frontend tests**

Run: `cd frontend && npm test -- app/features/positions app/features/users app/features/profile app/features/setup`

Expected: FAIL against legacy models and payloads.

- [ ] **Step 5: Implement the shared position client slice and adapt workflows**

Keep catalogue loading abort-safe and pessimistic. Use position UUID as form identity, show occupant plus role for occupied manager choices, and `Vacant — <role>` only where administrators may choose vacant managers.

- [ ] **Step 6: Run focused verification**

Run: `cd frontend && npm test -- app/features/positions app/features/users app/features/profile app/features/setup && npm run typecheck`

Expected: PASS.

- [ ] **Step 7: Commit frontend occupancy workflows**

```bash
git add frontend/app/features/positions frontend/app/features/users frontend/app/features/profile frontend/app/features/setup
git commit -m "feat: manage people through positions"
```

### Task 5: Position-backed Org Chart backend and progressive reads

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/orgchart/OrgChartNode.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgchart/OrgChartResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgchart/OrgChartService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgchart/OrgChartController.java`
- Modify: `src/test/java/com/jm/simpleorgchart/orgchart/OrgChartServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/orgchart/OrgChartControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/orgchart/OrgChartApiComponentTests.java`

**Interfaces:**
- Consumes: `PositionService.list/get`, position repository report queries, and `UserRepository.findByPositionId`/bulk occupant lookup.
- Produces: recursive position DTOs with `id`, `managerPositionId`, `occupancy`, nullable occupant, team, job role, `reportCount`, and reports; `/positions/{positionId}/reports`; `/focused-position/{positionId}`; user focus resolved through position.

- [ ] **Step 1: Rewrite service tests around position forests**

Cover occupied/vacant roots, vacant managers with occupied reports, team focus including vacancies, focused user/position, default one-level loading, report counts, cycles/orphans/duplicate occupants, and user deletion leaving the same forest topology.

- [ ] **Step 2: Rewrite controller/contract tests**

Assert exact `OCCUPIED` and `VACANT` JSON shapes, position IDs on parent and progressive routes, no legacy `/managers/{userId}/reports`, and stable authorization/errors.

- [ ] **Step 3: Run focused backend tests**

Run: `./mvnw -Dtest='OrgChartServiceTests,OrgChartControllerTests,OrgChartApiComponentTests' test -ntp`

Expected: FAIL because the service still builds a user forest.

- [ ] **Step 4: Implement position traversal and enrichment**

Bulk-index positions, occupants, teams, and roles; validate the complete position graph before recursive reads. Progressive direct-report lookup must query `manager_position_id` and preserve a vacant parent instead of jumping to an occupied ancestor.

- [ ] **Step 5: Run Org Chart backend tests**

Run: `./mvnw -Dtest='OrgChartServiceTests,OrgChartControllerTests,OrgChartApiComponentTests' test -ntp`

Expected: PASS.

- [ ] **Step 6: Commit position-based chart APIs**

```bash
git add src/main/java/com/jm/simpleorgchart/orgchart src/test/java/com/jm/simpleorgchart/orgchart
git commit -m "feat: build org charts from positions"
```

### Task 6: Interactive and full-image vacancy rendering

**Files:**
- Modify: `frontend/app/features/org-chart/model.ts`
- Modify: `frontend/app/features/org-chart/model.test.ts`
- Modify: `frontend/app/features/org-chart/api.ts`
- Modify: `frontend/app/features/org-chart/api.test.ts`
- Modify: `frontend/app/features/org-chart/graph-node.ts`
- Modify: `frontend/app/features/org-chart/graph-node.test.ts`
- Modify: `frontend/app/features/org-chart/graph.tsx`
- Modify: `frontend/app/features/org-chart/graph.test.tsx`
- Modify: `frontend/app/features/org-chart/use-org-chart.ts`
- Modify: `frontend/app/features/org-chart/use-org-chart.test.tsx`
- Modify: `frontend/app/features/org-chart/org-chart-page.tsx`
- Modify: `frontend/app/features/org-chart/org-chart-page.test.tsx`
- Modify: `src/main/java/com/jm/simpleorgchart/orgchart/image/OrgChartDotBuilder.java`
- Modify: `src/test/java/com/jm/simpleorgchart/orgchart/image/OrgChartDotBuilderTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/orgchart/image/GraphvizCommandFixtureMain.java`
- Modify: `scripts/verify-org-chart-graphviz-image.sh`

**Interfaces:**
- Consumes: Task 5 chart contracts.
- Produces: discriminated `PositionTreeNode`, occupied/vacant G6 node data, strict progressive merge by `managerPositionId`, and matching Graphviz vacancy cards.

- [ ] **Step 1: Write failing decoder/graph-model tests**

Assert occupied and vacant decoding, UUID uniqueness, report-count bounds, vacant manager parentage, focused-position behavior, and rejection of a progressively loaded report whose `managerPositionId` is not the requested position.

- [ ] **Step 2: Write failing visual/accessibility tests**

Assert vacant cards show `Vacant`, role, optional team colour, dashed border, no email/supplier/person edit, accessible vacancy text, and working report toggles. Assert occupied cards retain current detail behavior.

- [ ] **Step 3: Write failing DOT/Graphviz tests**

Cover mixed trees, vacant root/manager/leaf, position-derived IDs, dashed border plus visible label, escaping, readable team contrast, and unchanged byte/time bounds.

- [ ] **Step 4: Run focused tests**

Run: `cd frontend && npm test -- app/features/org-chart`

Expected: FAIL against user-only nodes.

Run: `./mvnw -Dtest='OrgChartDotBuilderTests,OrgChartImage*Tests' test -ntp`

Expected: FAIL against user-only `OrgChartNode` rendering.

- [ ] **Step 5: Implement both renderers and navigation**

Use a dashed stroke and explicit `Vacant` text so colour is not the only signal. Route admin edit actions to `/positions?editPositionId=<id>`; keep user focus URLs and add `positionId` focus without permitting contradictory focus parameters.

- [ ] **Step 6: Run focused and packaged visual verification**

Run: `cd frontend && npm test -- app/features/org-chart app/features/full-org-chart && npm run typecheck`

Expected: PASS.

Run: `./mvnw -Dtest='OrgChart*Tests' test -ntp`

Expected: PASS.

Run after packaging during Task 14: `scripts/verify-org-chart-graphviz-image.sh simple-org-chart:latest`.

- [ ] **Step 7: Commit vacancy rendering**

```bash
git add frontend/app/features/org-chart frontend/app/features/full-org-chart src/main/java/com/jm/simpleorgchart/orgchart/image src/test/java/com/jm/simpleorgchart/orgchart/image scripts/verify-org-chart-graphviz-image.sh
git commit -m "feat: render vacant positions in org charts"
```

### Task 7: Manage Positions page

**Files:**
- Create: `frontend/app/routes/positions.tsx`
- Modify: `frontend/app/routes.ts`
- Modify: `frontend/app/components/app-shell.tsx`
- Modify: `frontend/app/components/app-shell.test.tsx`
- Create: `frontend/app/features/positions/use-positions.ts`
- Create: `frontend/app/features/positions/use-positions.test.tsx`
- Create: `frontend/app/features/positions/position-dialog.tsx`
- Create: `frontend/app/features/positions/position-dialog.test.tsx`
- Create: `frontend/app/features/positions/position-delete-dialog.tsx`
- Create: `frontend/app/features/positions/position-delete-dialog.test.tsx`
- Create: `frontend/app/features/positions/positions-table.tsx`
- Create: `frontend/app/features/positions/positions-table.test.tsx`
- Create: `frontend/app/features/positions/positions-page.tsx`
- Create: `frontend/app/features/positions/positions-page.test.tsx`
- Modify: `frontend/app/routes/home.tsx`
- Modify: `frontend/app/routes/home.test.tsx`

**Interfaces:**
- Consumes: Task 4 client slice and Task 3 APIs.
- Produces: administrator route `/positions`, create/edit/delete/fill/move workflows, and query-param deep link `editPositionId`.

- [ ] **Step 1: Write failing route/page state tests**

Cover admin-only navigation, non-admin access denial without requests, loading/empty/malformed/failure states, and rows showing role, team, manager display, occupant, and visible vacancy status.

- [ ] **Step 2: Write failing mutation-dialog tests**

Cover create/edit validation, manager candidates including vacancies but excluding self, fill by creating a person, move confirmation, retained drafts, occupied/reporting delete guidance, confirmation cancellation, and safe local updates after validated success.

- [ ] **Step 3: Run positions tests**

Run: `cd frontend && npm test -- app/features/positions app/components/app-shell.test.tsx app/routes/home.test.tsx`

Expected: FAIL because the management route/components are absent.

- [ ] **Step 4: Implement the page and route integration**

Reuse Team/JobRole pickers and the user dialog rather than duplicating catalogue rules. Keep mutations pessimistic, confirm moves that vacate an old position, and display `Vacant — <role>` for vacant managers.

- [ ] **Step 5: Run frontend verification**

Run: `cd frontend && npm test -- app/features/positions app/components/app-shell.test.tsx app/routes/home.test.tsx && npm run lint && npm run typecheck`

Expected: PASS.

- [ ] **Step 6: Commit Manage Positions**

```bash
git add frontend/app/routes.ts frontend/app/routes/positions.tsx frontend/app/components frontend/app/features/positions frontend/app/routes/home.tsx frontend/app/routes/home.test.tsx
git commit -m "feat: add position administration"
```

### Task 8: CSV import over positions

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/userimport/ImportPositionSnapshot.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/PositionImportReference.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/ProposedPosition.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/ImportUserSnapshot.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportSnapshot.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportSnapshotReader.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/ProposedUser.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/ProposedOrganisation.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/ProposedStateAssembler.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportEngine.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportProposal.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportProposalIntegrityValidator.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationApplier.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/AppliedUserImportValidator.java`
- Modify tests under: `src/test/java/com/jm/simpleorgchart/userimport/`
- Modify fixtures under: `frontend/app/features/user-import/`

**Interfaces:**
- Consumes: CSV's unchanged people-facing columns and position/user services.
- Produces: import snapshots/proposals with separate people, positions, teams, and roles; manager email resolves to manager position; create generates position UUIDv7 and replace preserves current position ID.

- [ ] **Step 1: Rewrite failing snapshot/engine/proposal tests**

Assert new people create occupied positions, manager email resolves to a position, existing `REPLACE` edits the current position, `SKIP` changes neither aggregate, and positionless provisioned `REPLACE` creates one position. Cover cycles, duplicate occupancy, and retained reports.

- [ ] **Step 2: Rewrite failing confirmation and integrity tests**

Assert user and position writes are atomic, idempotent retry receipts retain existing counts, stale previews fail before mutation, post-apply snapshots match both aggregates, and named constraint races are translated safely.

- [ ] **Step 3: Run CSV import backend tests**

Run: `./mvnw -Dtest='com.jm.simpleorgchart.userimport.*Tests' test -ntp`

Expected: FAIL because snapshots and proposals still store structure on users.

- [ ] **Step 4: Implement position-aware pure proposal and applier paths**

Keep parsing/mapping fields unchanged. Generate proposal-local references for new positions, resolve them during confirmation, and validate the whole position graph before applying. Do not add vacancy rows or UI controls.

- [ ] **Step 5: Run backend and frontend CSV tests**

Run: `./mvnw -Dtest='com.jm.simpleorgchart.userimport.*Tests' test -ntp`

Expected: PASS.

Run: `cd frontend && npm test -- app/features/user-import`

Expected: PASS after fixture contract updates, with no new vacancy semantics.

- [ ] **Step 6: Commit CSV position import**

```bash
git add src/main/java/com/jm/simpleorgchart/userimport src/test/java/com/jm/simpleorgchart/userimport frontend/app/features/user-import
git commit -m "feat: import people into positions"
```

### Task 9: Organisation JSON position contract, parser, snapshot, and export

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationDocumentV1.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationJsonParser.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationDocumentValidator.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationDataSnapshot.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationDataSnapshotReader.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationExportDocumentFactory.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationExportService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationExportLimitError.java`
- Modify tests: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationJsonParserTests.java`
- Modify tests: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationDocumentValidatorTests.java`
- Modify tests: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationDataSnapshotReaderTests.java`
- Modify tests: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationExportDocumentFactoryTests.java`
- Modify tests: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationExportServiceTests.java`
- Modify tests: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationExportApiComponentTests.java`

**Interfaces:**
- Consumes: final position/user schema.
- Produces: `OrganisationDocumentV1(..., List<PositionEntry> positions, List<PersonEntry> people)` where `PositionEntry(id,jobRole,team,managerPositionId,occupantEmail)`; snapshots with separate `PositionSnapshot` and person-owned fields.

- [ ] **Step 1: Write failing exact-contract parser and validator tests**

Cover required `positions`, UUID syntax/uniqueness, exact properties, nullable manager/occupant, duplicate occupancy, missing references, cycles, 1,000-position and byte bounds, and rejection of the old person structural properties without incrementing `orgVersion`.

- [ ] **Step 2: Write failing export and round-trip representation tests**

Assert all vacant/occupied positions export in UUID order, people contain only person-owned fields, provisioned positionless users produce aggregate-only `ORGANISATION_EXPORT_INCOMPLETE_PROFILES`, limits include position counts, and no operational IDs except position IDs leak.

- [ ] **Step 3: Run focused contract/export tests**

Run: `./mvnw -Dtest='OrganisationJsonParserTests,OrganisationDocumentValidatorTests,OrganisationDataSnapshotReaderTests,OrganisationExport*Tests' test -ntp`

Expected: FAIL against the old people-only structural document.

- [ ] **Step 4: Implement the rewritten v1 parser, validator, snapshots, and export**

Keep strict duplicate-key/unknown-property handling and existing normalization. Position IDs are preserved; user/team/role IDs remain excluded. Reject export before serialization if any provisioned user is positionless.

- [ ] **Step 5: Run contract/export tests**

Run: `./mvnw -Dtest='OrganisationJsonParserTests,OrganisationDocumentValidatorTests,OrganisationDataSnapshotReaderTests,OrganisationExport*Tests' test -ntp`

Expected: PASS.

- [ ] **Step 6: Commit the portable position contract**

```bash
git add src/main/java/com/jm/simpleorgchart/orgimport src/test/java/com/jm/simpleorgchart/orgimport
git commit -m "feat: export positions in organisation JSON"
```

### Task 10: Organisation JSON proposal, preview, and atomic confirmation

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/ProposedOrganisationPerson.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/ProposedOrganisationPosition.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportProposal.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportEngine.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportProposalIntegrityValidator.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportReviewFactory.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewResponseFactory.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationApplier.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/AppliedOrganisationImportValidator.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportConfirmationResult.java`
- Modify tests under: `src/test/java/com/jm/simpleorgchart/orgimport/`

**Interfaces:**
- Consumes: Task 9 document/snapshot contract and existing-person strategy.
- Produces: authoritative matching-position updates for structure/occupancy, person strategy limited to person-owned fields, explicit position preview actions/counts, and atomic applied references for positions.

- [ ] **Step 1: Write failing pure-engine and preview tests**

Cover create/match/no-op position UUIDs, authoritative structure/occupancy changes independent of person strategy, existing person omitted from `people` but referenced as occupant, duplicate occupant conflicts, position cycles, missing occupant, and exact before/after position review rows.

- [ ] **Step 2: Write failing confirmation/concurrency/restart tests**

Assert catalogue/people/position changes commit atomically, unchanged export reimport is a no-op with no revision advance, stale preview is rejected, retry receipts include position counts, and two positions cannot acquire one occupant during a race.

- [ ] **Step 3: Run organisation import tests**

Run: `./mvnw -Dtest='com.jm.simpleorgchart.orgimport.*Tests' test -ntp`

Expected: FAIL because proposals and appliers are people-structure based.

- [ ] **Step 4: Implement pure proposal and transactional apply changes**

Separate person and position actions. Resolve supplied/import-created position UUIDs directly; order writes so referenced catalogues and positions exist before occupancy, while validation proves the final graph before mutation. Preserve existing ETags, fingerprinting, revision locking, and receipt retry semantics.

- [ ] **Step 5: Run all organisation import/export tests**

Run: `./mvnw -Dtest='com.jm.simpleorgchart.orgimport.*Tests' test -ntp`

Expected: PASS, including journey and API component tests.

- [ ] **Step 6: Commit position-aware organisation import**

```bash
git add src/main/java/com/jm/simpleorgchart/orgimport src/test/java/com/jm/simpleorgchart/orgimport
git commit -m "feat: import occupied and vacant positions"
```

### Task 11: Organisation JSON frontend review and summary

**Files:**
- Modify: `frontend/app/features/organisation-data/model.ts`
- Modify: `frontend/app/features/organisation-data/model.test.ts`
- Modify: `frontend/app/features/organisation-data/api.ts`
- Modify: `frontend/app/features/organisation-data/api.test.ts`
- Modify: `frontend/app/features/organisation-data/fixtures.ts`
- Create: `frontend/app/features/organisation-data/organisation-positions-review.tsx`
- Create: `frontend/app/features/organisation-data/organisation-positions-review.test.tsx`
- Modify: `frontend/app/features/organisation-data/organisation-people-review.tsx`
- Modify: `frontend/app/features/organisation-data/organisation-people-review.test.tsx`
- Modify: `frontend/app/features/organisation-data/organisation-import-stepper.tsx`
- Modify: `frontend/app/features/organisation-data/organisation-import-summary.tsx`
- Modify: `frontend/app/features/organisation-data/organisation-import-summary.test.tsx`
- Modify: `frontend/app/features/organisation-data/use-organisation-import-workflow.ts`
- Modify: `frontend/app/features/organisation-data/use-organisation-import-workflow.test.tsx`
- Modify: `frontend/app/features/organisation-data/organisation-data-page.test.tsx`

**Interfaces:**
- Consumes: Task 10 preview/confirmation contracts.
- Produces: strict position review models, a position review step showing create/update/no-op and occupancy changes, and summary counts for created/updated positions and vacancies.

- [ ] **Step 1: Write failing decoder/workflow tests**

Assert position rows/counts are required, malformed UUID/occupancy data fails safely, navigation persists the new step, stale recovery works, and person strategy labels do not claim to control position changes.

- [ ] **Step 2: Write failing presentation tests**

Cover vacant/occupied rows, manager/role/team labels, occupant moves showing both positions, no-op state, blocking issues, confirmation disabled on invalid proposals, and exact final counts.

- [ ] **Step 3: Run organisation-data frontend tests**

Run: `cd frontend && npm test -- app/features/organisation-data`

Expected: FAIL because position review contracts/components are absent.

- [ ] **Step 4: Implement the strict model, workflow step, and UI**

Keep all server-provided IDs opaque, show vacancy in text, and preserve existing draft/preview ETag and pending-confirmation recovery behavior.

- [ ] **Step 5: Run frontend verification**

Run: `cd frontend && npm test -- app/features/organisation-data && npm run lint && npm run typecheck`

Expected: PASS.

- [ ] **Step 6: Commit organisation position review UI**

```bash
git add frontend/app/features/organisation-data
git commit -m "feat: review positions in organisation imports"
```

### Task 12: Position-based organisation health

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/health/OrganisationHealthSnapshot.java`
- Modify: `src/main/java/com/jm/simpleorgchart/health/OrganisationHealthResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/health/OrganisationHealthService.java`
- Modify: `src/test/java/com/jm/simpleorgchart/health/OrganisationHealthServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/health/OrganisationHealthControllerTests.java`
- Modify: `frontend/app/features/organisation-health/model.ts`
- Modify: `frontend/app/features/organisation-health/model.test.ts`
- Modify: `frontend/app/features/organisation-health/organisation-overview.tsx`
- Modify: `frontend/app/features/organisation-health/organisation-overview.test.tsx`
- Modify: `frontend/app/features/organisation-health/organisation-attention.tsx`
- Modify: `frontend/app/features/organisation-health/organisation-attention.test.tsx`
- Modify: `frontend/app/routes/home.test.tsx`

**Interfaces:**
- Consumes: complete position graph and occupant map.
- Produces: total/occupied/vacant positions, vacancy rate, vacant managers with report counts, position-based span/depth/root attention, while team size remains occupied headcount.

- [ ] **Step 1: Write failing backend metric-definition tests**

Cover vacant leaf/manager/root, empty organisation, all-vacant positions, mixed team occupancy, maximum/average depth and span, and explicit separation of headcount from positions. Assert malformed cycles still fail safely.

- [ ] **Step 2: Write failing frontend decoder/presentation tests**

Assert exact labels and arithmetic-free server values, vacancy communicated in text, links to position editing, empty states, and malformed metric rejection.

- [ ] **Step 3: Run health tests**

Run: `./mvnw -Dtest='OrganisationHealth*Tests' test -ntp`

Expected: FAIL against user-derived metrics.

Run: `cd frontend && npm test -- app/features/organisation-health app/routes/home.test.tsx`

Expected: FAIL against the old response model.

- [ ] **Step 4: Implement position-derived health and UI**

Compute structure from positions, occupancy from users, and retain team-size meaning as people. Add no unlabeled combined metric.

- [ ] **Step 5: Run focused tests and commit**

Run: `./mvnw -Dtest='OrganisationHealth*Tests' test -ntp && cd frontend && npm test -- app/features/organisation-health app/routes/home.test.tsx`

Expected: PASS.

```bash
git add src/main/java/com/jm/simpleorgchart/health src/test/java/com/jm/simpleorgchart/health frontend/app/features/organisation-health frontend/app/routes/home.test.tsx
git commit -m "feat: report position vacancy health"
```

### Task 13: Position-backed read-only MCP directory

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/mcp/McpDirectoryRepositoryImpl.java`
- Modify: `src/main/java/com/jm/simpleorgchart/mcp/McpDirectoryService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/mcp/McpReportingChainRead.java`
- Modify: `src/test/java/com/jm/simpleorgchart/mcp/McpDirectoryRepositoryTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/mcp/McpDirectoryServiceComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/mcp/McpDirectoryServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/mcp/McpScaleComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/mcp/McpStreamableHttpEndToEndTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/mcp/McpNonDisclosureTests.java`

**Interfaces:**
- Consumes: position/user schema and existing ten MCP tool contracts.
- Produces: unchanged people-shaped MCP DTO/tool schemas whose team, role, manager, reports, and chain semantics join through positions; vacant manager yields `manager: null`; team size remains occupant count.

- [ ] **Step 1: Rewrite failing repository/component fixtures and semantics tests**

Cover occupied reports, a vacant direct manager, vacant intermediate position, team vacancies excluded from member/size results, chain stopping at a vacancy rather than skipping it, and existing cursor ordering at 1,000-person scale.

- [ ] **Step 2: Add query-plan/index and privacy regressions**

Assert bounded query counts with the new joins, required indexes are present, SQL failures do not expose names/emails/position IDs, and the tool catalogue remains exactly the existing ten read-only tools.

- [ ] **Step 3: Run MCP tests**

Run: `./mvnw -Dtest='com.jm.simpleorgchart.mcp.*Tests' test -ntp`

Expected: FAIL because SQL still reads user structural columns.

- [ ] **Step 4: Rewrite directory queries through positions**

Join occupant `app_user -> org_position`, manager position -> optional manager occupant, and direct-report positions -> optional report occupants. Preserve normalization, cursor schema, page bounds, audit metadata, and non-disclosure behavior; add no position tools.

- [ ] **Step 5: Run all MCP tests and commit**

Run: `./mvnw -Dtest='com.jm.simpleorgchart.mcp.*Tests' test -ntp`

Expected: PASS.

```bash
git add src/main/java/com/jm/simpleorgchart/mcp src/test/java/com/jm/simpleorgchart/mcp
git commit -m "refactor: resolve MCP people through positions"
```

### Task 14: Documentation, architecture record, fixtures, and full verification

**Files:**
- Create: `docs/adr/0011-model-organisation-structure-as-positions.md`
- Modify: `docs/adr/README.md`
- Modify: `README.md`
- Modify fixtures throughout: `src/test/java/` and `frontend/app/`
- Modify: `docs/superpowers/specs/2026-11-25-vacant-positions-design.md` only if implementation review exposes a genuine design correction.

**Interfaces:**
- Consumes: all prior tasks.
- Produces: an ADR for position-owned structure, accurate public documentation/examples, representative fresh-database/dev fixtures with vacancies, and release-level verification evidence.

- [ ] **Step 1: Reconcile representative fixtures**

Ensure shared Java and frontend fixtures create explicit positions and include deterministic vacant leaf and vacant manager scenarios. Keep `test-data/user-import-100-balanced.csv` unchanged and people-only; its import behavior is already covered by Task 8.

- [ ] **Step 2: Write ADR 0011 and update README/contracts**

Document context, decision, alternatives, consequences, fresh-database adoption, schema, position/user/profile APIs, vacancy lifecycle, chart JSON, JSON v1, CSV limitation, health definitions, MCP behavior, authorization, and reset instructions.

- [ ] **Step 3: Remove legacy terminology and structural references**

Run: `rg -n 'manager_id|team_id|job_role_id|getManagerId|getTeamId|getJobRole|managerId|jobRoleId' src/main src/test frontend/app README.md docs/adr`

Expected: only intentional position-table fields, portable/profile field names, historical ADR/spec context, and explicit compatibility notes remain; no active user persistence or current API example stores structure on a user.

- [ ] **Step 4: Run frontend verification**

Run: `cd frontend && npm run verify`

Expected: PASS for lint, generated route types, TypeScript, and all Vitest tests.

- [ ] **Step 5: Run complete backend/application verification**

Run: `./mvnw test -ntp`

Expected: PASS for all backend, PostgreSQL component, security, import, MCP, and frontend-bound Maven phases.

- [ ] **Step 6: Build the application image and verify Graphviz**

Run: `./mvnw clean package -ntp`

Expected: PASS and create the executable JAR plus `simple-org-chart:latest` when the Docker daemon is available.

Run: `scripts/verify-org-chart-graphviz-image.sh simple-org-chart:latest`

Expected: PASS for minimal, mixed occupied/vacant, multiple-root, wide-glyph, 999-position, and deep-hierarchy fixtures within existing time/size bounds.

- [ ] **Step 7: Run whitespace and worktree checks**

Run: `git diff --check && git status --short`

Expected: no whitespace errors; status contains only intentional vacant-position changes.

- [ ] **Step 8: Commit documentation and final fixture updates**

```bash
git add README.md docs/adr src/test/java frontend/app docs/superpowers/specs/2026-11-25-vacant-positions-design.md docs/superpowers/plans/2026-11-25-vacant-positions.md
git commit -m "docs: document position-based organisation model"
```
