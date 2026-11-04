# Required Job Role Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Require a managed job role on every ordinary user write while allowing only incomplete OIDC-provisioned users to persist temporarily without one.

**Architecture:** Replace the profile-completion timestamp with a string-backed three-state `UserOnboardingState` owned by `User`. Ordinary manual/profile paths require and resolve a job role; the dedicated OIDC provisioning factory is the only null-role constructor. The frontend keeps nullable read models for provisioned users but makes every write form require a resolved selection and removes clearing behavior.

**Tech Stack:** Java 25, Spring Boot 4, Jakarta Bean Validation/JPA, PostgreSQL/Flyway, React 19, TypeScript 6, Material UI 9, Vitest/Testing Library, JUnit 5/Mockito/Testcontainers

**Spec:** `docs/superpowers/specs/2026-10-26-required-job-role-design.md`

## Global Constraints

- Use the existing `JobRole`/`jobRoleId` domain and **Job role** product wording; do not rename it to “Job title.”
- The database is reset in development: edit `V1__create_users.sql` directly and add no compatibility migration or backfill.
- `profileComplete` remains the public session boolean; do not expose `onboardingState` to frontend contracts.
- Manager, team, and supplier remain optional.
- Read models keep nullable job-role fields because a `PROVISIONED` user may be returned before completion.
- Do not add backend authorization for incomplete profiles.
- Preserve and do not stage the pre-existing Team changes in `Team.java`, `TeamService.java`, and their tests unless the user separately brings them into scope.

## Review Focus

- A crafted missing or explicit-null `jobRoleId` on every ordinary write endpoint returns `400` and changes neither profile, setup, nor onboarding state; covered in Task 1 controller/component tests.
- An administrator editing a null-role `PROVISIONED` user cannot save without assigning a role, and the edit does not mark the user complete; covered in Task 1 service/API tests and Task 3 dialog tests.
- Linking an OIDC identity to a manually created `PROFILE_PENDING` user preserves first-login gating; covered in Task 1 provisioning/session tests.
- Concurrent profile completion or a stale administrator write cannot regress `COMPLETE` or lose a committed profile update; covered by the adapted concurrency tests in Task 1.
- Mouse, keyboard, Escape, and Material UI adornments cannot change a selected job role back to null; covered in Task 2 picker tests.

---

### Task 1: Enforce onboarding and job-role invariants in the backend

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/user/UserOnboardingState.java`
- Modify: `src/main/resources/db/migration/V1__create_users.sql`
- Modify: `src/main/java/com/jm/simpleorgchart/user/User.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserCommand.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserRequest.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserProfileCommand.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserProfileRequest.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserProfileService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/auth/AuthenticatedUserService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/SimpleOrgChartApplication.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserRepositoryTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserApiComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserProfileServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserProfileControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserProfileApiComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/ProfileCompletionConcurrencyTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/auth/AuthenticatedUserServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/auth/AuthenticatedUserComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/auth/AuthenticatedUserConcurrencyTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/auth/SessionControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/auth/SecurityComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/setup/SetupWorkflowServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/setup/SetupApiComponentTests.java`
- Modify as required for valid role-bearing fixtures: other tests returned by `rg -l 'User\.create\(' src/test/java`

**Interfaces:**
- Produces: `enum UserOnboardingState { PROVISIONED, PROFILE_PENDING, COMPLETE }`.
- Produces: `User.provision(String fullName, EmailAddress email, Set<UserRole> roles)` as the sole null-role factory.
- Preserves: both existing `User.create(...)` overload signatures, now requiring non-null `JobRole` and producing `PROFILE_PENDING`.
- Produces: `UserOnboardingState User.getOnboardingState()`, `boolean User.isProfileComplete()`, and parameterless `void User.completeProfile()`.
- Requires: non-null `UUID jobRoleId` in `UserCommand` and `UserProfileCommand`; request records enforce the same boundary with `@NotNull`.

- [ ] **Step 1: Write failing domain and persistence tests for the state model**

In `UserRepositoryTests`, replace timestamp assertions with tests named for these contracts:

```java
void manualUsersStartProfilePendingAndAdministratorEditsPreserveState()
void provisionedUsersMayPersistWithoutAJobRole()
void completionTransitionsBothIncompleteStatesAndIsIdempotent()
void persistsAndRestoresOnboardingState()
void databaseRejectsNullRoleForProfilePendingAndCompleteUsers()
```

Assert manual creation requires a role and yields `PROFILE_PENDING`; provisioning yields `PROVISIONED`, a null role, and `isProfileComplete() == false`; `completeProfile()` yields `COMPLETE`; direct SQL updates that set a manual or complete row’s role to null fail with constraint name `ck_app_user_job_role_required`; and a null-role provisioned row succeeds. Assert `ck_app_user_onboarding_state` rejects unknown state text.

- [ ] **Step 2: Run the focused repository tests and verify they fail**

Run: `./mvnw -Dtest=UserRepositoryTests test`

Expected: FAIL because `UserOnboardingState`, provisioning construction, and the schema constraints do not exist.

- [ ] **Step 3: Implement the schema and `User` state machine**

In `V1__create_users.sql`, replace `profile_completed_at` with:

```sql
onboarding_state VARCHAR(32) NOT NULL,
CONSTRAINT ck_app_user_onboarding_state
    CHECK (onboarding_state IN ('PROVISIONED', 'PROFILE_PENDING', 'COMPLETE')),
CONSTRAINT ck_app_user_job_role_required
    CHECK (job_role_id IS NOT NULL OR onboarding_state = 'PROVISIONED')
```

Map the enum with `@Enumerated(EnumType.STRING)` and a non-null length-32 column. Route `User.create(...)` through a private constructor with `PROFILE_PENDING` and `Objects.requireNonNull(jobRole, "Job role is required")`; implement the narrow three-argument `User.provision(...)` factory with `PROVISIONED` and null manager/team/role/supplier. Make both replacement methods require a non-null role. Replace the timestamp getter/mutator with `getOnboardingState()`, `isProfileComplete() == (state == COMPLETE)`, and an idempotent `completeProfile()` assignment.

- [ ] **Step 4: Write failing request, command, service, setup, and concurrency tests**

Add or update tests to assert:

- `UserRequest` and `UserProfileRequest` reject omitted and explicit-null roles with the normal `400 INVALID_REQUEST` response.
- `UserCommand` and `UserProfileCommand` reject null `jobRoleId` at construction with `"Job role is required"`.
- `UserService.create` resolves the role, returns `PROFILE_PENDING`, and never saves a null-role user.
- `UserService.replace` requires/resolves the role and preserves `PROVISIONED`, `PROFILE_PENDING`, or `COMPLETE` on the target.
- `UserProfileService.update` resolves a required role, applies fields, calls parameterless completion, and ends at `COMPLETE`; manager/team/role failure leaves the former state and every field unchanged.
- Setup completion delegates the required role and completes both setup and onboarding transactionally; null-role setup requests fail before service mutation.
- Adapt `ProfileCompletionConcurrencyTests`: concurrent profile saves still produce one successful commit and one optimistic-lock failure with final state `COMPLETE`; a stale administrator edit cannot regress a concurrently committed completion and must itself fail optimistically.

Use real `JobRole` fixtures for all ordinary/manual users. Use `User.provision(...)` only where a test intentionally models an OIDC-created null-role user or read-side nullable behavior.

- [ ] **Step 5: Run the focused backend write tests and verify they fail**

Run:

```bash
./mvnw -Dtest='UserServiceTests,UserControllerTests,UserApiComponentTests,UserProfileServiceTests,UserProfileControllerTests,UserProfileApiComponentTests,SetupWorkflowServiceTests,SetupApiComponentTests,ProfileCompletionConcurrencyTests' test
```

Expected: FAIL because requests, commands, and services still accept null roles and profile completion still uses a clock/timestamp.

- [ ] **Step 6: Enforce required roles through requests, commands, and services**

Add `@NotNull` to both request `jobRoleId` components. Add compact record constructors to both commands using `Objects.requireNonNull(jobRoleId, "Job role is required")`. Replace nullable role resolvers with direct `jobRoleService.get(command.jobRoleId())`; preserve validation-before-mutation ordering. Call `user.completeProfile()` only after manager, team, and role resolution succeeds. Remove `Clock` from `UserProfileService`, remove the unused application `Clock` bean/import, and keep setup using the same profile service transaction.

- [ ] **Step 7: Wire the dedicated OIDC provisioning path and preserve the session contract**

Change only the new-user branch of `AuthenticatedUserService.provision(...)` to call `User.provision(...)`. Existing email matches retain their state. Update provisioning tests to assert new users are null-role `PROVISIONED`, manually created email matches remain `PROFILE_PENDING`, later linked logins retain state, and setup ownership does not itself complete onboarding. Update `SessionControllerTests` to call parameterless completion and prove `profileComplete` remains false for both incomplete states and true only for `COMPLETE`.

- [ ] **Step 8: Repair backend fixtures without weakening production invariants**

Run `rg -l 'User\.create\(' src/test/java` and classify every call:

- ordinary/manual fixture: create or reuse a `JobRole` and pass it;
- intentional pre-profile OIDC/read fixture: use `User.provision(...)`;
- completed ordinary fixture: call `User.create(...)` with a role, then `completeProfile()`; completed formerly-provisioned fixture: call `User.provision(...)`, assign a role through `replaceProfile(...)`, then call `completeProfile()`.

Update Security, authentication, org-chart, team, job-role, setup, dev-data, reporting-line, and administrator tests mechanically. Do not add nullable overloads or test-only production escape hatches. Retain read-response assertions for legitimate provisioned null roles.

- [ ] **Step 9: Run all backend tests**

Run: `./mvnw test`

Expected: PASS. No `profile_completed_at`, `getProfileCompletedAt`, `completeProfile(Instant)`, or application `Clock` references remain.

- [ ] **Step 10: Commit the backend invariant**

```bash
git add src/main/java src/main/resources/db/migration/V1__create_users.sql src/test/java
git commit -m "feat: require job roles outside provisioning"
```

### Task 2: Make the shared job-role picker non-clearable and required

**Files:**
- Modify: `frontend/app/features/job-roles/job-role-picker.tsx`
- Modify: `frontend/app/features/job-roles/job-role-picker.test.tsx`

**Interfaces:**
- Preserves: `jobRoleId: string | null` so an unselected provisioned user can render.
- Changes: `onJobRoleIdChange` from `(jobRoleId: string | null) => void` to `(jobRoleId: string) => void`.
- Produces: a required Material UI autocomplete that permits initial null but never emits null after selection.

- [ ] **Step 1: Replace picker clearing tests with required-selection tests**

Assert the picker:

- renders an empty required combobox for a null current value;
- selects and directly replaces roles, emitting only their string IDs;
- has no button or accessible control named `Clear job role` or `Clear` after selection;
- does not emit null when Escape, Backspace, or the clear-adornment interaction is attempted;
- reports an unresolved non-null ID without an action button and retains it; and
- remains disabled while the catalogue is loading or failed.

- [ ] **Step 2: Run the picker test and verify it fails**

Run: `npm --prefix frontend test -- job-role-picker.test.tsx`

Expected: FAIL because the explicit clear buttons and nullable callback still exist.

- [ ] **Step 3: Implement the non-clearable picker**

Set `disableClearable` and `clearOnEscape={false}` on the autocomplete, mark its `TextField` required, and call the callback only when `jobRole` is non-null. Delete both explicit **Clear job role** buttons. Keep the unresolved alert with the exact non-destructive copy “We couldn’t resolve this job role. Reload the page or contact an administrator.” Keep the existing catalogue load error.

- [ ] **Step 4: Run picker tests, typecheck, and lint**

Run:

```bash
npm --prefix frontend test -- job-role-picker.test.tsx
npm --prefix frontend run typecheck
npm --prefix frontend run lint
```

Expected: PASS.

- [ ] **Step 5: Commit the shared control**

```bash
git add frontend/app/features/job-roles/job-role-picker.tsx frontend/app/features/job-roles/job-role-picker.test.tsx
git commit -m "feat: make job role selection required"
```

### Task 3: Require resolved roles in administrator, profile, and setup forms

**Files:**
- Modify: `frontend/app/features/users/user-dialog.tsx`
- Modify: `frontend/app/features/users/user-dialog.test.tsx`
- Modify: `frontend/app/features/users/users-page.test.tsx`
- Modify: `frontend/app/features/profile/profile-form.tsx`
- Modify: `frontend/app/features/profile/profile-form.test.tsx`
- Modify: `frontend/app/features/profile/first-login-profile.tsx`
- Modify: `frontend/app/features/profile/first-login-profile.test.tsx`
- Modify: `frontend/app/features/profile/profile-page.test.tsx`
- Modify: `frontend/app/features/profile/api.test.ts`
- Modify: `frontend/app/auth/auth-boundary.test.tsx`
- Modify: `frontend/app/features/setup/setup-wizard.test.tsx`
- Modify as required: write-path fixtures in `frontend/app/features/users/api.test.ts`, `use-users.test.tsx`, `use-profile.test.tsx`, and `use-profile-session.test.tsx`

**Interfaces:**
- Consumes: Task 2’s string-only `onJobRoleIdChange` callback.
- Preserves: nullable `User.jobRoleId` and `Profile.jobRoleId` response types.
- Produces: form submission rules requiring `jobRoleId !== null && jobRoleNames.has(jobRoleId)`.

- [ ] **Step 1: Write failing form and page tests**

For `UserDialog`, assert create and edit submit buttons are disabled when role is null, become enabled only after selecting a loaded role, submit that ID, allow replacing but not clearing it, and keep unresolved roles blocked without a clear escape hatch. Preserve team and manager clearing behavior.

For `ProfileForm`, assert the same null/unresolved/resolved rules for ordinary profile and setup labels. Confirm a provisioned profile with null role can render but cannot submit until selection. For `FirstLoginProfile`, change the exact supporting copy to “Review your details before entering the application. Your full name and job role are required.” and assert the empty role keeps **Complete profile** disabled.

In page/API integration tests, replace null role write payloads with a selected catalogue role while retaining intentional nullable response/search fixtures. Assert admin create, admin edit, profile save, and setup completion send the selected ID.

- [ ] **Step 2: Run focused form tests and verify they fail**

Run:

```bash
npm --prefix frontend test -- user-dialog.test.tsx profile-form.test.tsx first-login-profile.test.tsx users-page.test.tsx profile-page.test.tsx auth-boundary.test.tsx setup-wizard.test.tsx
```

Expected: FAIL because forms currently permit null roles and tests still use clear paths/null write payloads.

- [ ] **Step 3: Implement required form predicates and copy**

In `UserDialog.canSave`, require a loaded catalogue plus a non-null role present in `jobRoleNames`; retain the current team predicate. In `ProfileForm`, derive the same `roleReady` predicate, check it in `submit`, and include it in the submit button’s disabled condition. Adapt callbacks to Task 2’s string-only signature. Change first-login copy exactly as tested. Do not change response decoder nullability or read-only “No job role” fallbacks.

- [ ] **Step 4: Update write-path fixtures and remove stale clear expectations**

Update create/edit/profile/setup request expectations to use an available job-role ID. Split mixed tests where necessary so null remains tested only as incoming provisioned/read data, not as an outgoing ordinary write. Replace “preserves unresolved references until explicitly cleared” expectations for job roles with “blocks unresolved role until a valid replacement is selected”; leave manager/team behavior intact.

- [ ] **Step 5: Run the entire frontend verification and build**

Run:

```bash
npm --prefix frontend run verify
npm --prefix frontend run build
```

Expected: PASS. `rg -n 'Clear job role|onJobRoleIdChange\([^)]*null|Only your full name is required' frontend/app` returns no stale UI behavior or copy.

- [ ] **Step 6: Commit the required write forms**

```bash
git add frontend/app
git commit -m "feat: require job roles in user forms"
```

### Task 4: Document the invariant and verify the complete repository

**Files:**
- Modify: `README.md`
- Verify: `docs/superpowers/specs/2026-10-26-required-job-role-design.md`
- Verify: all files changed in Tasks 1–3

**Interfaces:**
- Documents: required `jobRoleId` for ordinary user/profile/setup writes, nullable provisioned reads, onboarding-state semantics, and development database reset.
- Preserves: existing public endpoint names and `profileComplete` session representation.

- [ ] **Step 1: Update API and development documentation**

Change the User API text so only `managerId` and `teamId` are nullable on create/replace; state that `jobRoleId` is required and must resolve. Update Profile API wording similarly. Explain that automatic OIDC provisioning may temporarily create a null-role user until profile completion and that read/search responses remain nullable for that reason. Replace “reassign or clear” role-deletion guidance with “reassign.” Document the `PROVISIONED` → `COMPLETE` and `PROFILE_PENDING` → `COMPLETE` behavior at the persistence/setup level, without exposing the enum as a public API.

- [ ] **Step 2: Run stale-reference and diff checks**

Run:

```bash
rg -n 'profile_completed_at|getProfileCompletedAt|completeProfile\(.*Instant|Clear job role|Only your full name is required|jobRoleId may be `null`|reassign or clear' README.md src frontend/app
git diff --check
git status --short
```

Expected: no stale matches. Status contains only this feature’s files plus the previously existing unrelated Team changes, which remain unstaged.

- [ ] **Step 3: Run final backend and frontend verification**

Run:

```bash
./mvnw test
npm --prefix frontend run verify
npm --prefix frontend run build
```

Expected: every command exits 0.

- [ ] **Step 4: Review the final diff against the spec**

Confirm every ordinary write requires a role at UI, request, command, service/domain, and database boundaries; only `User.provision(...)` can create the null-role state; session gating still derives `profileComplete`; nullable read models remain; and no unrelated Team change appears in this feature’s staged diff.

- [ ] **Step 5: Commit documentation**

```bash
git add README.md
git commit -m "docs: describe required user job roles"
```
