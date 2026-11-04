# First-login Setup Wizard Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make the first successful login the sole bootstrap administrator, guide that user through durable organisation setup, and hold all other users outside the application until setup completes.

**Architecture:** A singleton PostgreSQL `application_setup` row owns first-login serialization and wizard progress. Backend setup services claim the owner and perform each wizard mutation atomically; session state and Spring Security expose either owner progress or a waiting state. React renders the wizard or holding page at the authentication boundary and reuses the existing profile inputs.

**Tech Stack:** Java 21, Spring Boot, Spring Security, Spring Data JPA, Flyway, PostgreSQL/Testcontainers, React 19, TypeScript, Material UI, Vitest/Testing Library.

**Spec:** `docs/superpowers/specs/2026-10-25-first-login-setup-wizard-design.md`

## Global Constraints

- Exactly one first-login user receives `ADMIN`, even across concurrent requests or application instances.
- `APP_BOOTSTRAP_ADMIN_EMAILS` and its policy entirely disappear; existing persisted administrator roles remain unchanged.
- Setup progress is durable across logout and restart and advances only after a successful transactional step.
- During incomplete setup, the owner may use safe supporting reads and `/api/setup/**` mutations only; other users may use session, CSRF, and logout only.
- Waiting sessions expose neither the setup owner's identity nor their current progress.
- Email stays visible and read-only; roles and identifiers are not profile-editable.
- Exact holding copy: `This application is being configured. Please speak to your administrator.`
- Do not add a general workflow framework or new frontend dependency.

## Review Focus

- Two different OIDC identities arrive concurrently on an unclaimed installation: exactly one becomes owner/admin and the other receives `WAITING`.
- A setup mutation fails after creating or updating domain data: both domain data and setup step roll back together.
- A stale browser retries an already-completed or out-of-order step: return `409 SETUP_STEP_CONFLICT` without duplicate data.
- A setup owner calls an ordinary unsafe API directly: return `403` while preserving setup and referenced data.
- A waiting browser checks again immediately after completion: the refreshed session omits setup state and renders the requested application route.

---

### Task 1: Persisted application setup domain

**Files:**
- Create: `src/main/resources/db/migration/V2__create_application_setup.sql`
- Create: `src/main/java/com/jm/simpleorgchart/setup/SetupStep.java`
- Create: `src/main/java/com/jm/simpleorgchart/setup/SetupStepConflictException.java`
- Create: `src/main/java/com/jm/simpleorgchart/setup/ApplicationSetup.java`
- Create: `src/main/java/com/jm/simpleorgchart/setup/ApplicationSetupRepository.java`
- Create: `src/test/java/com/jm/simpleorgchart/setup/ApplicationSetupTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/setup/ApplicationSetupRepositoryTests.java`

**Interfaces:**
- Produces: `SetupStep { UNCLAIMED, JOB_ROLE, TEAM, PROFILE, COMPLETE }`.
- Produces: singleton entity `ApplicationSetup` with fixed ID `1`, nullable `ownerUserId`, `jobRoleId`, and `teamId`, plus transition methods `claim(UUID)`, `recordJobRole(UUID)`, `recordTeam(UUID)`, `skipTeam()`, and `complete()`.
- Produces: `ApplicationSetupRepository.findSingleton()` and `findSingletonForUpdate()`; the latter uses `PESSIMISTIC_WRITE`.

- [ ] **Step 1: Write failing entity tests**

Add tests named `claimsOnlyAnUnclaimedSetup`, `enforcesStepOrder`, `recordsTeamOrExplicitSkip`, and `cannotCompleteBeforeProfile` with assertions for every field and rejected transition.

- [ ] **Step 2: Run the entity tests and confirm failure**

Run: `./mvnw -Dtest=ApplicationSetupTests test`

Expected: FAIL because the setup domain does not exist.

- [ ] **Step 3: Implement the setup enum and entity**

Keep transition validation inside `ApplicationSetup`; invalid current steps throw `SetupStepConflictException` so later workflow code shares the same invariant and error type.

- [ ] **Step 4: Run the entity tests and confirm they pass**

Run: `./mvnw -Dtest=ApplicationSetupTests test`

Expected: PASS.

- [ ] **Step 5: Write failing repository and migration tests**

Cover the singleton seed, fixed-ID/step constraints, pessimistic lock lookup, `ON DELETE SET NULL` for completed-owner and catalogue references, and an unclaimed row on a fresh database.

- [ ] **Step 6: Add the Flyway migration and repository**

The migration creates one fixed row. If an administrator already exists, choose the lowest ordered administrator user ID as owner and seed `COMPLETE`; otherwise seed `UNCLAIMED`. Use nullable foreign keys with `ON DELETE SET NULL` so normal deletion after completion remains possible.

- [ ] **Step 7: Run setup persistence tests**

Run: `./mvnw -Dtest='ApplicationSetupTests,ApplicationSetupRepositoryTests' test`

Expected: PASS.

- [ ] **Step 8: Commit**

```bash
git add src/main/resources/db/migration/V2__create_application_setup.sql src/main/java/com/jm/simpleorgchart/setup src/test/java/com/jm/simpleorgchart/setup
git commit -m "feat: persist application setup state"
```

### Task 2: Atomic first-login ownership and admin assignment

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/setup/ApplicationSetupService.java`
- Create: `src/test/java/com/jm/simpleorgchart/setup/ApplicationSetupServiceTests.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/User.java`
- Modify: `src/main/java/com/jm/simpleorgchart/auth/AuthenticatedUserService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/auth/SecurityConfiguration.java`
- Modify: `src/main/resources/application.properties`
- Modify: `src/test/java/com/jm/simpleorgchart/auth/AuthenticatedUserServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/auth/AuthenticatedUserComponentTests.java`
- Delete: `src/main/java/com/jm/simpleorgchart/auth/BootstrapAdminPolicy.java`
- Delete: `src/main/java/com/jm/simpleorgchart/auth/BootstrapAdminProperties.java`
- Delete: `src/test/java/com/jm/simpleorgchart/auth/BootstrapAdminPropertiesTests.java`

**Interfaces:**
- Consumes: `ApplicationSetupRepository.findSingletonForUpdate()` and `ApplicationSetup.claim(UUID)` from Task 1.
- Produces: `User.grantRole(UserRole role)`.
- Produces: transactional `ApplicationSetupService.claimFirstLogin(User user): User`, which grants `ADMIN` only while claiming `UNCLAIMED` and otherwise leaves roles unchanged.

- [ ] **Step 1: Write failing claim-service and user-role tests**

Assert that an unclaimed row records the user and advances to `JOB_ROLE`, a claimed/completed row does not grant admin, and `grantRole` preserves mandatory `USER` without changing profile fields.

- [ ] **Step 2: Run the focused tests and confirm failure**

Run: `./mvnw -Dtest='ApplicationSetupServiceTests,AuthenticatedUserServiceTests' test`

Expected: FAIL on missing claim behavior and old allowlist expectations.

- [ ] **Step 3: Replace allowlist provisioning with setup claiming**

Resolve or save the local user first, call `claimFirstLogin` for new, email-linked, and already-linked identities, then persist the identity as today. Remove the bootstrap property/policy dependency, configuration enablement, and application property.

- [ ] **Step 4: Make authentication unit tests pass**

Run: `./mvnw -Dtest='ApplicationSetupServiceTests,AuthenticatedUserServiceTests' test`

Expected: PASS with first-login, later-login, existing-email, and linked-user cases.

- [ ] **Step 5: Add the distinct-identity concurrency test**

Reset the singleton to `UNCLAIMED`, start two different verified identities behind a barrier, and assert two users/identities, exactly one `ADMIN`, one owner, and `JOB_ROLE` state. Preserve the existing same-identity concurrency coverage.

- [ ] **Step 6: Run authentication component tests**

Run: `./mvnw -Dtest=AuthenticatedUserComponentTests test`

Expected: PASS repeatedly without two owners or two administrators.

- [ ] **Step 7: Commit**

```bash
git add src/main/java/com/jm/simpleorgchart src/main/resources/application.properties src/test/java/com/jm/simpleorgchart
git commit -m "feat: make first login the setup administrator"
```

### Task 3: Transactional setup workflow API

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/setup/SetupAccess.java`
- Create: `src/main/java/com/jm/simpleorgchart/setup/SetupStatus.java`
- Create: `src/main/java/com/jm/simpleorgchart/setup/SetupResponse.java`
- Create: `src/main/java/com/jm/simpleorgchart/setup/SetupOwnerRequiredException.java`
- Create: `src/main/java/com/jm/simpleorgchart/setup/SetupWorkflowService.java`
- Create: `src/main/java/com/jm/simpleorgchart/setup/SetupController.java`
- Create: `src/test/java/com/jm/simpleorgchart/setup/SetupWorkflowServiceTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/setup/SetupControllerTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/setup/SetupApiComponentTests.java`
- Modify: `src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserProfileRequest.java`

**Interfaces:**
- Consumes: existing `JobRoleService.create`, `TeamService.create`, and `UserProfileService.update` in the same transaction.
- Produces: `SetupStatus(SetupAccess access, SetupStep step, UUID jobRoleId, UUID teamId)` with owner/waiting factories that do not expose progress to `WAITING`.
- Produces: `ApplicationSetupService.statusFor(UUID userId): Optional<SetupStatus>` and `isComplete(): boolean`.
- Produces: `SetupWorkflowService.createJobRole(UUID, JobRoleRequest)`, `createTeam(UUID, TeamRequest)`, `skipTeam(UUID)`, and `completeProfile(UUID, UserProfileCommand)`, each returning owner `SetupStatus`.
- Produces: `POST /api/setup/job-role`, `POST /api/setup/team`, `POST /api/setup/team/skip`, and `PUT /api/setup/profile`.

- [ ] **Step 1: Write failing service tests for every transition and rollback**

Cover owner validation, required step, persisted IDs, explicit team skip, profile completion, duplicate/out-of-order retries, and a downstream exception leaving both setup and domain data unchanged.

- [ ] **Step 2: Run service tests and confirm failure**

Run: `./mvnw -Dtest=SetupWorkflowServiceTests test`

Expected: FAIL because the workflow service is absent.

- [ ] **Step 3: Implement workflow services and response model**

Lock the singleton before checking owner/step. Keep calls to existing domain services inside the outer transaction. Make `UserProfileRequest.toCommand()` public rather than duplicating profile mapping.

- [ ] **Step 4: Run service tests and confirm pass**

Run: `./mvnw -Dtest=SetupWorkflowServiceTests test`

Expected: PASS.

- [ ] **Step 5: Write controller and API tests**

Assert request validation, authenticated-owner derivation, `403 SETUP_OWNER_REQUIRED`, `409 SETUP_STEP_CONFLICT`, exact success JSON, no user ID accepted from clients, CSRF enforcement, and rollback-visible database state.

- [ ] **Step 6: Implement controller and exception mappings**

Map owner failures to `403 SETUP_OWNER_REQUIRED` and stale/order failures to `409 SETUP_STEP_CONFLICT`; preserve existing duplicate-name/validation responses.

- [ ] **Step 7: Run setup API tests**

Run: `./mvnw -Dtest='SetupControllerTests,SetupApiComponentTests' test`

Expected: PASS.

- [ ] **Step 8: Commit**

```bash
git add src/main/java/com/jm/simpleorgchart/setup src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java src/main/java/com/jm/simpleorgchart/user/UserProfileRequest.java src/test/java/com/jm/simpleorgchart/setup
git commit -m "feat: add transactional setup workflow API"
```

### Task 4: Session setup state and incomplete-setup authorization

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/setup/ApplicationSetupAuthorization.java`
- Create: `src/test/java/com/jm/simpleorgchart/setup/ApplicationSetupAuthorizationTests.java`
- Modify: `src/main/java/com/jm/simpleorgchart/auth/SessionResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/auth/SessionController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/auth/SecurityConfiguration.java`
- Modify: `src/test/java/com/jm/simpleorgchart/auth/SessionControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/auth/SecurityComponentTests.java`
- Modify: API component test setup annotations/fixtures that assume an already configured application

**Interfaces:**
- Consumes: `ApplicationSetupService.statusFor(UUID)` and `isComplete()` from Task 3.
- Produces: `ApplicationSetupAuthorization.canRead(Authentication)`, `canMutateNormally(Authentication)`, and `canRunSetup(Authentication)`.
- Produces: authenticated session JSON with optional top-level `setup`; owner state includes `access: "OWNER"`, `step`, `jobRoleId`, and `teamId`, waiting state includes only `access: "WAITING"`, completed state omits `setup`.

- [ ] **Step 1: Write failing session serialization tests**

Pin exact anonymous, owner, waiting, and completed JSON. Explicitly assert waiting JSON contains no owner ID, step, job-role ID, or team ID.

- [ ] **Step 2: Implement session setup state**

Inject `ApplicationSetupService` into `SessionController` and pass the safe optional response through `SessionResponse.authenticated`.

- [ ] **Step 3: Run session tests**

Run: `./mvnw -Dtest=SessionControllerTests test`

Expected: PASS.

- [ ] **Step 4: Write failing authorization unit/component tests**

Cover owner safe reads and setup writes, owner ordinary unsafe denial, waiting-user normal API denial, session/CSRF/logout availability, direct-route holding-page delivery where existing page-role rules permit it, and restored normal access immediately after completion.

- [ ] **Step 5: Implement security matchers and authorization helper**

Order `/api/setup/**` before general `/api/**` rules. For incomplete setup, allow owner GET/HEAD/OPTIONS and dedicated setup mutations only; deny waiting users normal APIs. Keep `/api/session`, `/api/csrf`, and logout reachable and preserve current admin-page and role rules after completion.

- [ ] **Step 6: Stabilize existing API component fixtures**

Tests unrelated to onboarding must explicitly seed `application_setup` as `COMPLETE`; onboarding tests reset it to `UNCLAIMED`. Centralize SQL in test resources if it avoids repeated annotation literals.

- [ ] **Step 7: Run backend security and API regression tests**

Run: `./mvnw -Dtest='ApplicationSetupAuthorizationTests,SessionControllerTests,SecurityComponentTests,*ApiComponentTests' test`

Expected: PASS.

- [ ] **Step 8: Commit**

```bash
git add src/main/java/com/jm/simpleorgchart src/test/java/com/jm/simpleorgchart src/test/resources
git commit -m "feat: gate application access during setup"
```

### Task 5: Frontend setup contract and API client

**Files:**
- Create: `frontend/app/features/setup/model.ts`
- Create: `frontend/app/features/setup/model.test.ts`
- Create: `frontend/app/features/setup/api.ts`
- Create: `frontend/app/features/setup/api.test.ts`
- Modify: `frontend/app/auth/session.ts`
- Modify: `frontend/app/auth/session.test.ts`

**Interfaces:**
- Produces: `SetupOwnerState`, `SetupWaitingState`, `SetupState`, and strict `decodeSetupState(value)`.
- Produces: `AuthenticatedSession.setup?: SetupState`.
- Produces: `createSetupJobRole(request, JobRoleInput)`, `createSetupTeam(request, TeamInput)`, `skipSetupTeam(request)`, and `completeSetupProfile(request, ProfileInput)`, each returning `{ status: "success"; setup: SetupOwnerState } | { status: "failure" }`.

- [ ] **Step 1: Write failing strict-decoder tests**

Cover valid owner states for each step, valid waiting state, omission after completion, unknown access/step, leaked waiting fields, malformed IDs, and incomplete owner payloads.

- [ ] **Step 2: Implement setup and session decoding**

Keep malformed authenticated payloads fail-closed as anonymous, matching current session behavior.

- [ ] **Step 3: Run model/session tests**

Run from `frontend/`: `npm test -- app/features/setup/model.test.ts app/auth/session.test.ts`

Expected: PASS.

- [ ] **Step 4: Write failing API client tests**

Assert exact paths, HTTP methods, JSON bodies, normalization of supplier name, success decoding, non-2xx handling, malformed response handling, and thrown-network handling.

- [ ] **Step 5: Implement setup API functions**

Reuse `ApiRequest`, `JobRoleInput`, `TeamInput`, `ProfileInput`, and the existing supplier-name normalizer.

- [ ] **Step 6: Run setup contract/API tests**

Run from `frontend/`: `npm test -- app/features/setup/model.test.ts app/features/setup/api.test.ts app/auth/session.test.ts`

Expected: PASS.

- [ ] **Step 7: Commit**

```bash
git add frontend/app/auth frontend/app/features/setup
git commit -m "feat: add frontend setup API contract"
```

### Task 6: Reusable profile form and three-step wizard

**Files:**
- Create: `frontend/app/features/profile/profile-form.tsx`
- Create: `frontend/app/features/profile/profile-form.test.tsx`
- Create: `frontend/app/features/setup/setup-wizard.tsx`
- Create: `frontend/app/features/setup/setup-wizard.test.tsx`
- Modify: `frontend/app/features/profile/profile-page.tsx`
- Modify: `frontend/app/features/profile/profile-page.test.tsx`

**Interfaces:**
- Consumes: setup API functions from Task 5 and existing profile/team/job-role loaders and pickers.
- Produces: exported `ProfileForm` accepting `profile`, `initialInput`, catalogue states, `save(input): Promise<boolean>`, `saveStatus`, and configurable submit/success copy.
- Produces: `SetupWizard({ setup: SetupOwnerState })`, with local step state updated only by successful setup responses.

- [ ] **Step 1: Write failing reusable-profile tests**

Assert ordinary profile defaults remain unchanged, email is read-only, supplied job-role/team initial selections win, all existing editable fields submit, empty full name blocks submit, and configurable `Complete setup` copy renders.

- [ ] **Step 2: Extract `ProfileForm` and keep profile-page tests green**

Move form state/validation without changing ordinary profile API behavior or success/error copy.

- [ ] **Step 3: Run profile tests**

Run from `frontend/`: `npm test -- app/features/profile/profile-form.test.tsx app/features/profile/profile-page.test.tsx`

Expected: PASS.

- [ ] **Step 4: Write failing wizard tests**

Cover the three labels/order, job-role validation/failure/success, team validation/failure/success, explicit skip, no back/close action, state retained after failed requests, profile data loading, created IDs preselected, exact profile fields, failed completion staying on step three, and successful completion calling session refresh.

- [ ] **Step 5: Implement `SetupWizard`**

Use Material UI `Stepper`; use focused inline forms for the first two steps and the reusable `ProfileForm` for the final step. Persist only successful server-returned setup state.

- [ ] **Step 6: Run wizard/profile tests**

Run from `frontend/`: `npm test -- app/features/setup/setup-wizard.test.tsx app/features/profile`

Expected: PASS.

- [ ] **Step 7: Commit**

```bash
git add frontend/app/features/profile frontend/app/features/setup
git commit -m "feat: build resumable setup wizard"
```

### Task 7: Holding page and authentication-boundary routing

**Files:**
- Create: `frontend/app/features/setup/setup-holding-page.tsx`
- Create: `frontend/app/features/setup/setup-holding-page.test.tsx`
- Modify: `frontend/app/auth/auth-boundary.tsx`
- Modify: `frontend/app/auth/auth-boundary.test.tsx`
- Modify: `frontend/app/auth/session-context.tsx`
- Modify: `frontend/app/features/profile/use-profile-session.test.tsx`

**Interfaces:**
- Consumes: `AuthenticatedSession.setup`, `SetupWizard`, `AppShell`, and `SessionContext.refresh`.
- Produces: `SetupHoldingPage` with exact copy and a `Check again` button that awaits session refresh; `SessionProvider.refresh()` preserves an already-authenticated session on a transient refresh failure while still exposing error state.
- Produces: boundary precedence `loading → anonymous → WAITING → OWNER → normal route`, all authenticated branches inside `AppShell` with logout.

- [ ] **Step 1: Write failing holding-page tests**

Assert exact message, no owner/progress disclosure, logout remains available through the shell, `Check again` refreshes once per click, duplicate clicks are disabled in flight, and a refresh failure leaves the holding page usable.

- [ ] **Step 2: Implement the holding page**

Keep retry state local; reuse the existing session refresh rather than polling.

- [ ] **Step 3: Write failing boundary tests**

Assert `WAITING` and `OWNER` suppress route children, direct URLs still render the correct gate, completed sessions render route children, and a waiting refresh after completion transitions without logout.

- [ ] **Step 4: Integrate setup states into `AuthBoundary`**

Render both gates inside `AppShell` so identity, role chip, CSRF-backed logout, and responsive layout remain consistent.

- [ ] **Step 5: Run authentication/setup frontend tests**

Run from `frontend/`: `npm test -- app/auth app/features/setup`

Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add frontend/app/auth frontend/app/features/setup
git commit -m "feat: hold users while setup is incomplete"
```

### Task 8: Configuration documentation and full verification

**Files:**
- Modify: `README.md`
- Modify: `docker-compose.yml`
- Test: complete backend and frontend suites

**Interfaces:**
- Consumes: all prior tasks.
- Produces: operator documentation with no bootstrap-email configuration and a description of first-login ownership, resumable setup, and waiting users.

- [ ] **Step 1: Update deployment and role documentation**

Remove `APP_BOOTSTRAP_ADMIN_EMAILS` from examples, environment tables, and Compose. Document that the first successful login becomes administrator and owns setup; later users wait until completion.

- [ ] **Step 2: Verify no live allowlist references remain**

Run: `rg -n "APP_BOOTSTRAP_ADMIN_EMAILS|BootstrapAdmin|bootstrap-admin" README.md docker-compose.yml src frontend`

Expected: no matches.

- [ ] **Step 3: Run the complete backend suite**

Run: `./mvnw test`

Expected: BUILD SUCCESS.

- [ ] **Step 4: Run complete frontend verification**

Run from `frontend/`: `npm run verify && npm run build`

Expected: lint, typecheck, Vitest, and production build all succeed.

- [ ] **Step 5: Inspect migration and diff hygiene**

Run: `git diff --check && git status --short`

Expected: no whitespace errors; only intentional implementation/documentation changes remain.

- [ ] **Step 6: Commit**

```bash
git add README.md docker-compose.yml
git commit -m "docs: document first-login setup"
```
