# First-login Profile Completion Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Require every newly linked OIDC user to save their profile once before the frontend shows normal application content.

**Architecture:** Persist a nullable, write-once `profileCompletedAt` instant on `User`, set it transactionally by the existing self-profile update path, and expose only a derived `profileComplete` boolean in the session contract. `AuthBoundary` keeps the existing installation-setup states ahead of a new focused profile screen; backend authorization remains unchanged.

**Tech Stack:** Java 25, Spring Boot 4.1, Spring Data JPA, Flyway/PostgreSQL, React 19, TypeScript 6, Material UI 9, Vitest/Testing Library, JUnit 5/Mockito/Testcontainers

**Spec:** `docs/superpowers/specs/2026-10-26-first-login-profile-completion-design.md`

## Global Constraints

- Enforcement is frontend-only; do not change Spring Security or application authorization rules.
- Full name remains the only required profile field; manager, team, job role, and supplier name remain optional.
- Completion requires one successful self-profile save, even when values are unchanged.
- The first completion timestamp is preserved by later saves.
- The setup owner's existing final profile step completes onboarding in the same transaction.
- Installation setup `WAITING` and incomplete `OWNER` states take precedence over the profile gate.
- Modify `V1__create_users.sql` directly; there is no data migration or backfill because the database will be reset.
- Do not expose the completion timestamp to the frontend.
- Use the exact UI copy: `First sign-in`, `Complete your profile`, `Please review your details before entering the application. Only your full name is required.`, and `Complete profile`.

## Review Focus

- A valid no-change save with every optional field null must complete onboarding; Task 2 adds service and component coverage.
- Validation, missing-reference, and reporting-cycle failures must leave completion null; Task 2 adds failure assertions.
- A second successful save must preserve the original instant; Task 1 pins write-once domain and persistence behaviour.
- Setup waiting/owner states must win over onboarding, while setup profile completion must avoid a second screen; Tasks 2 and 4 cover both sides.
- Missing or non-boolean `profileComplete` session data must fail closed instead of revealing normal routes; Tasks 3 and 4 cover decoding and rendering.

---

### Task 1: Persist write-once profile completion on `User`

**Files:**
- Modify: `src/main/resources/db/migration/V1__create_users.sql`
- Modify: `src/main/java/com/jm/simpleorgchart/user/User.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserRepositoryTests.java`

**Interfaces:**
- Consumes: existing `User.create(...)` factories; callers continue creating users without a completion argument.
- Produces: `Instant User.getProfileCompletedAt()`, `boolean User.isProfileComplete()`, and `void User.completeProfile(Instant completedAt)`.

- [ ] **Step 1: Write failing persistence and domain tests**

Add tests proving a created user starts with `getProfileCompletedAt() == null` and `isProfileComplete() == false`; `completeProfile(FIRST)` makes it complete; a later `completeProfile(SECOND)` preserves `FIRST`; administrator-style `replaceDetails(...)` neither completes an incomplete user nor clears a completed user; and a save/clear/reload round trip preserves the exact instant in PostgreSQL.

- [ ] **Step 2: Run the focused test and verify the new API/schema is missing**

Run: `./mvnw -Dtest=UserRepositoryTests test`

Expected: FAIL because the completion methods and `profile_completed_at` mapping do not exist.

- [ ] **Step 3: Implement the domain field and schema mapping**

Add nullable `profile_completed_at TIMESTAMP WITH TIME ZONE` to `app_user`. Add `Instant profileCompletedAt` with `@Column(name = "profile_completed_at")`; keep every `create(...)` factory defaulting it to null. Implement `completeProfile(Instant)` with `Objects.requireNonNull` and assign only when the field is null.

- [ ] **Step 4: Run the focused test and verify it passes**

Run: `./mvnw -Dtest=UserRepositoryTests test`

Expected: PASS.

- [ ] **Step 5: Commit the task**

```bash
git add src/main/resources/db/migration/V1__create_users.sql src/main/java/com/jm/simpleorgchart/user/User.java src/test/java/com/jm/simpleorgchart/user/UserRepositoryTests.java
git commit -m "feat: persist profile completion"
```

### Task 2: Complete onboarding through successful self-profile saves

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/SimpleOrgChartApplication.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserProfileService.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserProfileServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserProfileApiComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/setup/SetupApiComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/auth/AuthenticatedUserServiceTests.java`

**Interfaces:**
- Consumes: `User.completeProfile(Instant)` from Task 1 and the existing `UserProfileService.update(UUID, UserProfileCommand)` call used by both profile controllers and setup.
- Produces: a `Clock` bean and constructor `UserProfileService(UserRepository, TeamService, JobRoleService, ReportingLineValidator, Clock)`; the public update signature remains unchanged.

- [ ] **Step 1: Write failing service and component tests**

Use `Clock.fixed(Instant.parse("2026-10-26T10:00:00Z"), ZoneOffset.UTC)` in `UserProfileServiceTests`. Prove a successful unchanged command with null optional fields records that instant, a later successful update preserves it, and manager/team/job-role/reporting-cycle failures leave it null. In component tests, assert a normal `PUT /api/profile` and `PUT /api/setup/profile` persist completion, while failed profile/setup requests do not. Add provisioning assertions that both a dynamically created user and an existing email-linked user remain incomplete.

- [ ] **Step 2: Run the focused tests and verify completion is never recorded**

Run: `./mvnw -Dtest='UserProfileServiceTests,UserProfileApiComponentTests,SetupApiComponentTests,AuthenticatedUserServiceTests' test`

Expected: FAIL on the new completion assertions and missing `Clock` constructor dependency.

- [ ] **Step 3: Mark completion only after profile validation succeeds**

Expose `@Bean Clock applicationClock()` returning `Clock.systemUTC()` from `SimpleOrgChartApplication`. Inject it into `UserProfileService`; after all reporting-line/catalogue validation and `replaceProfile(...)` succeed, call `user.completeProfile(clock.instant())` before returning. Do not change `AuthenticatedUserService` or `SetupWorkflowService`: their existing paths should naturally leave linked users incomplete and complete the setup owner through the shared profile service.

- [ ] **Step 4: Run the focused tests and verify they pass**

Run: `./mvnw -Dtest='UserProfileServiceTests,UserProfileApiComponentTests,SetupApiComponentTests,AuthenticatedUserServiceTests' test`

Expected: PASS.

- [ ] **Step 5: Commit the task**

```bash
git add src/main/java/com/jm/simpleorgchart/SimpleOrgChartApplication.java src/main/java/com/jm/simpleorgchart/user/UserProfileService.java src/test/java/com/jm/simpleorgchart/user/UserProfileServiceTests.java src/test/java/com/jm/simpleorgchart/user/UserProfileApiComponentTests.java src/test/java/com/jm/simpleorgchart/setup/SetupApiComponentTests.java src/test/java/com/jm/simpleorgchart/auth/AuthenticatedUserServiceTests.java
git commit -m "feat: complete onboarding on profile save"
```

### Task 3: Add profile completion to the session contract

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/auth/SessionResponse.java`
- Modify: `src/test/java/com/jm/simpleorgchart/auth/SessionControllerTests.java`
- Modify: `frontend/app/auth/session.ts`
- Modify: `frontend/app/auth/session.test.ts`
- Modify authenticated-session fixtures in: `frontend/app/auth/auth-boundary.test.tsx`, `frontend/app/components/admin-only.test.tsx`, `frontend/app/features/full-org-chart/full-org-chart-page.test.tsx`, `frontend/app/features/job-roles/job-roles-page.test.tsx`, `frontend/app/features/org-chart/org-chart-page.test.tsx`, `frontend/app/features/profile/profile-page.test.tsx`, `frontend/app/features/profile/use-profile-session.test.tsx`, `frontend/app/features/teams/teams-page.test.tsx`, `frontend/app/features/users/users-page.test.tsx`, `frontend/app/routes/home.test.tsx`

**Interfaces:**
- Consumes: `User.isProfileComplete()` from Task 1.
- Produces: required `boolean profileComplete` at the authenticated session top level and required `profileComplete: boolean` on `AuthenticatedSession`.

- [ ] **Step 1: Write failing backend and frontend contract tests**

Update the exact authenticated JSON expectation to include `"profileComplete":false`, add a completed-user case returning true, and keep anonymous JSON unchanged. Update `authenticatedPayload` in `session.test.ts`; assert true/false decode exactly and missing, null, string, or numeric values reject with `Invalid session response`.

- [ ] **Step 2: Run the focused tests and verify the contract is absent**

Run: `./mvnw -Dtest=SessionControllerTests test`

Run: `cd frontend && npm test -- app/auth/session.test.ts`

Expected: both focused suites FAIL on the new field.

- [ ] **Step 3: Implement and propagate the required boolean**

Change `SessionResponse` to serialize top-level `profileComplete` for authenticated responses from `user.isProfileComplete()` while keeping the anonymous payload exactly `{"authenticated":false}` through nullable/non-included representation. Add `profileComplete` to `AuthenticatedSession`, require `typeof value.profileComplete === "boolean"` in `decodeSession`, and return it unchanged. Add `profileComplete: true` to existing authenticated fixtures unless a test specifically exercises onboarding.

- [ ] **Step 4: Run contract and TypeScript verification**

Run: `./mvnw -Dtest=SessionControllerTests test`

Run: `cd frontend && npm run typecheck && npm test -- app/auth/session.test.ts`

Expected: PASS.

- [ ] **Step 5: Commit the task**

```bash
git add src/main/java/com/jm/simpleorgchart/auth/SessionResponse.java src/test/java/com/jm/simpleorgchart/auth/SessionControllerTests.java frontend/app
git commit -m "feat: expose profile completion in session"
```

### Task 4: Gate normal routes with the focused completion screen

**Files:**
- Create: `frontend/app/features/profile/first-login-profile.tsx`
- Create: `frontend/app/features/profile/first-login-profile.test.tsx`
- Modify: `frontend/app/auth/auth-boundary.tsx`
- Modify: `frontend/app/auth/auth-boundary.test.tsx`

**Interfaces:**
- Consumes: `AuthenticatedSession.profileComplete`, `useProfile()`, `useTeams("api")`, `useJobRoles("api")`, `useSession().request`, and reusable `ProfileForm`.
- Produces: `FirstLoginProfile(): ReactElement`; no new route or backend endpoint.

- [ ] **Step 1: Write failing focused-screen and boundary tests**

Test the exact heading/supporting copy/button, loaded OIDC name and read-only email, optional empty fields, absence of `Back to home` and route content, and loading/catalogue/save failure behaviour. In `auth-boundary.test.tsx`, prove incomplete profiles render `FirstLoginProfile`; a successful no-change save refreshes to `profileComplete: true` and reveals the originally requested content; `WAITING` and incomplete `OWNER` setup states still render their existing screens first; and a completed setup owner never sees a second profile screen.

- [ ] **Step 2: Run the focused frontend tests and verify the screen is missing**

Run: `cd frontend && npm test -- app/features/profile/first-login-profile.test.tsx app/auth/auth-boundary.test.tsx`

Expected: FAIL because `FirstLoginProfile` and profile gating do not exist.

- [ ] **Step 3: Implement the focused profile component**

Create a `Stack`/`Box` presentation matching existing Material UI patterns. Render eyebrow `First sign-in`, heading `Complete your profile`, the exact supporting sentence, and `ProfileForm` with `submitLabel="Complete profile"`. Reuse the ordinary profile/catalogue hooks and their loading/error states; do not add a back, skip, dismiss, route, or API.

- [ ] **Step 4: Add the gate with setup-first precedence**

In `AuthBoundary`, resolve content in this order: `SetupHoldingPage`, incomplete `SetupWizard`, `FirstLoginProfile` when `!session.profileComplete`, then `children`. Keep all states inside the existing `AppShell` so logout remains available.

- [ ] **Step 5: Run focused and full verification**

Run: `cd frontend && npm test -- app/features/profile/first-login-profile.test.tsx app/auth/auth-boundary.test.tsx`

Run: `./mvnw test`

Run: `cd frontend && npm run lint && npm run typecheck && npm run test && npm run build`

Expected: all commands PASS.

- [ ] **Step 6: Commit the task**

```bash
git add frontend/app/features/profile/first-login-profile.tsx frontend/app/features/profile/first-login-profile.test.tsx frontend/app/auth/auth-boundary.tsx frontend/app/auth/auth-boundary.test.tsx
git commit -m "feat: require first-login profile completion"
```
