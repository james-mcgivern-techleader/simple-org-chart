# Job Role Normalization and Development Seed Toggle Implementation Plan

> **Status: Implemented and partially superseded.** Job-role normalization and duplicate feedback remain current. Commit `069f8e4` later removed `DevDataSeeder`, its fixtures and tests, the `app.dev-data.enabled` / `APP_DEV_DATA_ENABLED` opt-in setting, and its Compose wiring after CSV bulk import replaced development seeding. See the current `User Import API` section in `README.md` for the replacement workflow. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Canonicalize job-role names, explain duplicate names in setup, and make development seed data disabled by default but explicitly re-enableable.

**Architecture:** Enforce the trimmed-name invariant in the job-role domain service and entity while retaining the database unique index as a concurrency guard. Preserve the API's existing `DUPLICATE_JOB_ROLE_NAME` contract and decode it in the setup frontend. Gate the existing seed runner with a Spring configuration property rather than removing seed code.

**Tech Stack:** Java 25, Spring Boot 4, Spring Data JPA, PostgreSQL, React 19, TypeScript, Vitest, Testing Library.

**Spec:** `docs/superpowers/specs/2026-10-25-job-role-normalization-and-seed-toggle-design.md`

## Global Constraints

- Do not reuse an existing role during setup; duplicates remain errors.
- Do not delete seed implementation or fixture definitions.
- Do not rewrite historical database rows.
- Do not change team-name behavior.
- Seeding must remain opt-in and impossible to activate outside the `dev` profile accidentally.

## Review Focus

- Leading and trailing whitespace around a new role must be removed before both lookup and persistence.
- A whitespace-padded case variant of an existing role must return `DUPLICATE_JOB_ROLE_NAME` rather than create a second row.
- A case-only self-rename with surrounding whitespace must remain allowed and persist the trimmed casing.
- Unknown setup failures must retain the generic message; only the duplicate conflict gets duplicate-specific copy.
- Setting the seed property without the `dev` profile must not load the seeder, while `dev` plus the property must load it.

---

### Task 1: Canonicalize job-role names

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/jobrole/JobRole.java`
- Modify: `src/main/java/com/jm/simpleorgchart/jobrole/JobRoleService.java`
- Test: `src/test/java/com/jm/simpleorgchart/jobrole/JobRoleServiceTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/jobrole/JobRoleApiComponentTests.java`

**Interfaces:**
- Consumes: Existing `JobRoleService.create(String)` and `replace(UUID, String)` callers.
- Produces: Both methods query and persist `String.strip()` names; API conflicts retain code `DUPLICATE_JOB_ROLE_NAME`.

- [ ] **Step 1: Write failing service tests**

Add tests named `trimsNameBeforeCreating` and `rejectsWhitespacePaddedDuplicateName`. Assert the repository lookup receives `CTO`, persisted `JobRole.getName()` is `CTO`, and a repository match for normalized `CTO` prevents saving input `" cto "`. Extend the self-rename test to replace with `" ENGINEER "` and assert `ENGINEER` is stored.

- [ ] **Step 2: Run service tests and verify RED**

Run: `./mvnw -Dtest=JobRoleServiceTests test -ntp`

Expected: FAIL because repository calls and persisted names still include surrounding whitespace.

- [ ] **Step 3: Implement minimal canonicalization**

In `JobRoleService`, normalize once with `String.strip()` before duplicate queries and entity calls in `create` and `replace`. In `JobRole`, strip names in construction and `updateDetails` so direct domain construction preserves the invariant.

- [ ] **Step 4: Add API-level regression coverage**

Extend `rejectsDuplicatesButAllowsCaseOnlySelfRename` to assert POST `" CTO "` conflicts with existing `CTO`, and that a whitespace-padded self-rename succeeds with the trimmed response value.

- [ ] **Step 5: Run focused backend tests and verify GREEN**

Run: `./mvnw -Dtest='JobRoleServiceTests,JobRoleApiComponentTests' test -ntp`

Expected: PASS with zero failures.

- [ ] **Step 6: Commit**

```shell
git add src/main/java/com/jm/simpleorgchart/jobrole/JobRole.java src/main/java/com/jm/simpleorgchart/jobrole/JobRoleService.java src/test/java/com/jm/simpleorgchart/jobrole/JobRoleServiceTests.java src/test/java/com/jm/simpleorgchart/jobrole/JobRoleApiComponentTests.java
git commit -m "fix: normalize job role names"
```

### Task 2: Explain duplicate job roles in setup

**Files:**
- Modify: `frontend/app/features/setup/api.ts`
- Modify: `frontend/app/features/setup/setup-wizard.tsx`
- Test: `frontend/app/features/setup/api.test.ts`
- Test: `frontend/app/features/setup/setup-wizard.test.tsx`

**Interfaces:**
- Consumes: Backend 409 JSON `{ "code": "DUPLICATE_JOB_ROLE_NAME", ... }`.
- Produces: `SetupMutationResult` variant `{ status: "duplicate-job-role" }`; wizard alert text `A job role with that name already exists.`

- [ ] **Step 1: Write failing API decoder test**

Add a test asserting `createSetupJobRole` maps a 409 response with code `DUPLICATE_JOB_ROLE_NAME` to `{ status: "duplicate-job-role" }`, while malformed, wrong-code, and non-409 responses remain `{ status: "failure" }`.

- [ ] **Step 2: Write failing wizard message test**

Mock `{ status: "duplicate-job-role" }`, submit `CTO`, and assert the wizard remains on the job-role textbox with value `CTO` and displays `A job role with that name already exists.` Also retain the existing generic-failure assertion.

- [ ] **Step 3: Run frontend tests and verify RED**

Run: `cd frontend && npm test -- --run app/features/setup/api.test.ts app/features/setup/setup-wizard.test.tsx`

Expected: FAIL because the result variant and specific message do not exist.

- [ ] **Step 4: Implement duplicate decoding and message state**

Extend `SetupMutationResult`, decode only the exact 409 conflict for the job-role request, and replace the wizard's boolean error with a discriminated error state that renders the duplicate message only for that result. Preserve generic copy for every other mutation failure.

- [ ] **Step 5: Run focused frontend tests and verify GREEN**

Run: `cd frontend && npm test -- --run app/features/setup/api.test.ts app/features/setup/setup-wizard.test.tsx`

Expected: PASS with zero failures.

- [ ] **Step 6: Commit**

```shell
git add frontend/app/features/setup/api.ts frontend/app/features/setup/api.test.ts frontend/app/features/setup/setup-wizard.tsx frontend/app/features/setup/setup-wizard.test.tsx
git commit -m "fix: explain duplicate setup job roles"
```

### Task 3: Make development seeding opt-in

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/devdata/DevDataSeeder.java`
- Modify: `src/test/java/com/jm/simpleorgchart/SimpleOrgChartApplicationTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/DevDataEnabledApplicationTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/DevDataPropertyWithoutProfileApplicationTests.java`
- Modify: `docker-compose.yml`
- Modify: `README.md`

**Interfaces:**
- Consumes: Spring property `app.dev-data.enabled` / environment variable `APP_DEV_DATA_ENABLED`.
- Produces: `DevDataSeeder` bean only when profile `dev` is active and property value is exactly `true`.

- [ ] **Step 1: Write failing application-context tests**

Keep the existing default-context absence assertion. Add `DevDataEnabledApplicationTests` using `@SpringBootTest(properties = "app.dev-data.enabled=true")` and `@ActiveProfiles("dev")`, asserting exactly one `DevDataSeeder` bean. Add `DevDataPropertyWithoutProfileApplicationTests` with the property enabled but no `dev` profile, asserting no bean.

- [ ] **Step 2: Run context tests and verify RED**

Run: `./mvnw -Dtest='SimpleOrgChartApplicationTests,DevDataEnabledApplicationTests,DevDataPropertyWithoutProfileApplicationTests' test -ntp`

Expected: FAIL because the property does not currently control bean creation.

- [ ] **Step 3: Add the opt-in condition**

Annotate `DevDataSeeder` with `@ConditionalOnProperty(name = "app.dev-data.enabled", havingValue = "true")` while retaining `@Profile("dev")`.

- [ ] **Step 4: Expose the opt-in setting to Compose**

Add `APP_DEV_DATA_ENABLED: "${APP_DEV_DATA_ENABLED:-false}"` to the app service environment so a host opt-in reaches Spring while the default remains false.

- [ ] **Step 5: Update local-development documentation**

State that seed data is disabled by default. Show `APP_DEV_DATA_ENABLED=true docker compose up` for Compose and `APP_DEV_DATA_ENABLED=true SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run` for the local Spring workflow. Preserve the existing description and reset warning.

- [ ] **Step 6: Run seed and context tests and verify GREEN**

Run: `./mvnw -Dtest='SimpleOrgChartApplicationTests,DevDataEnabledApplicationTests,DevDataPropertyWithoutProfileApplicationTests,DevDataSeederTests,DevDataSeederComponentTests' test -ntp`

Expected: PASS with zero failures.

- [ ] **Step 7: Commit**

```shell
git add src/main/java/com/jm/simpleorgchart/devdata/DevDataSeeder.java src/test/java/com/jm/simpleorgchart/SimpleOrgChartApplicationTests.java src/test/java/com/jm/simpleorgchart/DevDataEnabledApplicationTests.java src/test/java/com/jm/simpleorgchart/DevDataPropertyWithoutProfileApplicationTests.java docker-compose.yml README.md
git commit -m "chore: make development seed data opt in"
```

### Task 4: Full verification and local image refresh

**Files:**
- Verify all changed files from Tasks 1-3.

**Interfaces:**
- Consumes: All prior task outputs.
- Produces: Verified source tree and a local image serving the corrected behavior.

- [ ] **Step 1: Run the full suite**

Run: `./mvnw test -ntp`

Expected: Backend and frontend tests, lint, type-check, and production build all pass.

- [ ] **Step 2: Check repository hygiene**

Run: `git diff --check && git status --short`

Expected: No whitespace errors and only intended plan-progress changes, if any.

- [ ] **Step 3: Build the local image with a clean cache if needed**

Run: `./mvnw package -DskipTests -Dspring-boot.build-image.cleanCache=true -ntp`

Expected: `Successfully built image 'docker.io/library/simple-org-chart:latest'`.

- [ ] **Step 4: Recreate Compose and verify seed default**

Run: `docker compose up -d --force-recreate`

Expected: app, db, and oidc become healthy/running; fresh database logs do not contain `Created development seed data` unless `APP_DEV_DATA_ENABLED=true` was explicitly supplied.

- [ ] **Step 5: Verify the live bundle and API behavior**

Open a fresh browser URL, log in as the first user, submit `CTO`, then retry `CTO ` after resetting only test-created setup data. Expected: the first canonical submission succeeds on an unseeded database; once `CTO` exists, `CTO ` remains on step one with the duplicate-specific message and no second database row.

- [ ] **Step 6: Final commit if verification changed documentation only**

Do not create an empty commit. Commit only intended remaining changes with a scoped message.
