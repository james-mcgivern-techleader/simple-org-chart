# Development Profile Seed Data Implementation Plan

> **Status: Implemented and superseded.** The development seeder was delivered and later removed after the CSV bulk-import workflow became available. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Automatically create a small, deterministic organisation in a completely empty database when the Spring `dev` profile is active, with Docker Compose activating that profile by default.

**Architecture:** A `@Profile("dev")` transactional `ApplicationRunner` checks the three domain repositories before making any writes. If and only if `app_user`, `team`, and `job_role` are all empty, it creates the approved catalogues and reporting structure through the existing services; otherwise it logs and returns without changing data. Compose selects the profile, while ordinary application and test startup remain unchanged.

**Tech Stack:** Java 25, Spring Boot 4.1.1, Spring Data JPA, PostgreSQL 17, JUnit 5, Mockito, Testcontainers, Docker Compose

**Spec:** Approved bounded design in the 2026-10-22 conversation; no separate specification document is required for this bounded change.

## Global Constraints

- Activate seeding only under the Spring `dev` profile.
- Seed only when `app_user`, `team`, and `job_role` all contain zero rows; if any table is non-empty, skip the entire seed without modifying data.
- Execute the emptiness check and every seed write in one transaction.
- Do not catch seed failures: the transaction must roll back and application startup must fail.
- Do not create `user_identity` rows or reuse either local OIDC email address.
- Give every dummy user only the application permission `USER`.
- Do not add dependencies, migrations, bulk APIs, reset endpoints, or production seed behaviour.
- Never overwrite, delete, or reconcile existing application data.

## Approved Fixtures

| Type | Name | Other values |
| --- | --- | --- |
| Team | Team A | `#2563eb` |
| Team | Team B | `#16a34a` |
| Team | Team C | `#d97706`; initially unused |
| Job role | CTO | Assigned to Alex Morgan |
| Job role | Engineering Manager | Assigned to Sam Taylor and Jordan Lee |
| Job role | Tech Team Lead | Initially unused |
| User | Alex Morgan | `alex.morgan@example.test`; no team; no manager; CTO; `USER` |
| User | Sam Taylor | `sam.taylor@example.test`; Team A; manager Alex Morgan; Engineering Manager; `USER` |
| User | Jordan Lee | `jordan.lee@example.test`; Team B; manager Alex Morgan; Engineering Manager; `USER` |

## Review Focus

- A database with users but empty catalogues must be left unchanged, rather than partially backfilled.
- A database with teams or job roles but no users must be left unchanged.
- A second invocation against an already seeded database must not duplicate or alter fixtures.
- A creation failure must escape the runner so Spring fails startup; no catch-and-continue path is allowed.
- Activating ordinary or test startup without `dev` must not register or run the seeder.

---

### Task 1: Add the profile-gated transactional seeder

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/devdata/DevDataSeeder.java`
- Create: `src/test/java/com/jm/simpleorgchart/devdata/DevDataSeederTests.java`

**Interfaces:**
- Consumes: `TeamRepository.count()`, `JobRoleRepository.count()`, `UserRepository.count()`; `TeamService.create(String, String)`; `JobRoleService.create(String)`; `UserService.create(UserCommand)`.
- Produces: `DevDataSeeder implements ApplicationRunner` with constructor-injected repositories and services and transactional `void run(ApplicationArguments arguments)` startup behaviour.

- [ ] **Step 1: Write focused unit tests for the empty-database gate and failure propagation**

  In `DevDataSeederTests`, construct the runner with mocked repositories and services. Add tests named:

  - `seedsOnlyWhenAllDomainTablesAreEmpty`: all three counts are zero; verify the three teams and three job roles are created with the exact approved values, then verify Alex is created before Sam and Jordan and that the returned Alex ID is used as both manager IDs.
  - `skipsWhenUsersExist`: user count is non-zero; verify no create service is called.
  - `skipsWhenTeamsExist`: team count is non-zero; verify no create service is called.
  - `skipsWhenJobRolesExist`: job-role count is non-zero; verify no create service is called.
  - `propagatesSeedFailure`: make a create service throw; assert the same exception escapes `run` and is not converted into a successful result.

  Assert all three users receive exactly `Set.of(UserRole.USER)`, Team C and Tech Team Lead are created but never assigned, Alex has no manager/team, and Sam/Jordan use Team A/Team B respectively.

- [ ] **Step 2: Run the focused tests and verify they fail**

  Run: `./mvnw -Dtest=DevDataSeederTests test`

  Expected: FAIL because `DevDataSeeder` does not exist.

- [ ] **Step 3: Implement the minimal `DevDataSeeder`**

  Create `com.jm.simpleorgchart.devdata.DevDataSeeder` as a Spring component annotated with `@Profile("dev")`. Implement `ApplicationRunner`, inject the three repositories plus the existing team, job-role, and user services, and annotate `run(ApplicationArguments)` with `@Transactional`.

  At the start of `run`, read all three counts. If any is non-zero, log an informational message containing the three counts and return before invoking a create service. Otherwise create all three roles and teams, then Alex, then Sam and Jordan, using returned entity IDs for associations. Log successful completion with the created counts. Do not catch service exceptions.

- [ ] **Step 4: Run the focused tests and verify they pass**

  Run: `./mvnw -Dtest=DevDataSeederTests test`

  Expected: PASS.

- [ ] **Step 5: Commit the seeder and unit tests**

  ```shell
  git add src/main/java/com/jm/simpleorgchart/devdata/DevDataSeeder.java src/test/java/com/jm/simpleorgchart/devdata/DevDataSeederTests.java
  git commit -m "feat: seed development organisation data"
  ```

### Task 2: Verify profile isolation and persisted organisation structure

**Files:**
- Create: `src/test/java/com/jm/simpleorgchart/devdata/DevDataSeederComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/SimpleOrgChartApplicationTests.java`

**Interfaces:**
- Consumes: the `DevDataSeeder` bean from Task 1 and the existing repositories/entities.
- Produces: component-level proof that the `dev` profile persists exactly the approved graph and that the default profile does not load the seeder.

- [ ] **Step 1: Write the default-profile isolation assertion**

  Inject `ApplicationContext` into `SimpleOrgChartApplicationTests` and add `doesNotLoadDevelopmentSeederByDefault`, asserting `getBeansOfType(DevDataSeeder.class)` is empty. Keep the existing context-load test.

- [ ] **Step 2: Write the development-profile component tests**

  Create `DevDataSeederComponentTests` extending `PostgresIntegrationTest`, annotated with `@SpringBootTest` and `@ActiveProfiles("dev")`. Assert after context startup:

  - exactly three teams, three job roles, and three users exist;
  - every approved name, email, and colour is persisted exactly;
  - Alex has null team and manager, and has the CTO role;
  - Sam and Jordan both reference Alex as manager, reference Team A and Team B respectively, and share Engineering Manager;
  - Team C and Tech Team Lead are unreferenced;
  - all users have exactly `USER` and no user identities were created.

  Add `secondRunSkipsWithoutChangingData`: snapshot entity IDs and values, invoke the runner again with `DefaultApplicationArguments`, then assert counts and snapshots are unchanged.

- [ ] **Step 3: Run the profile tests and verify their expected state**

  Run: `./mvnw -Dtest='SimpleOrgChartApplicationTests,DevDataSeederComponentTests' test`

  Expected before completing profile wiring: the new tests fail. After Task 1 is present and imports are correct: PASS, with the default context empty and the `dev` context seeded once.

- [ ] **Step 4: Make only the minimal test-support adjustments required**

  If shared Testcontainers state needs cleanup, use test-local `@Sql` cleanup in foreign-key-safe order. Do not activate `dev` in `PostgresIntegrationTest`, global test properties, or ordinary component tests.

- [ ] **Step 5: Re-run the profile tests**

  Run: `./mvnw -Dtest='SimpleOrgChartApplicationTests,DevDataSeederComponentTests' test`

  Expected: PASS.

- [ ] **Step 6: Commit the profile and persistence coverage**

  ```shell
  git add src/test/java/com/jm/simpleorgchart/SimpleOrgChartApplicationTests.java src/test/java/com/jm/simpleorgchart/devdata/DevDataSeederComponentTests.java
  git commit -m "test: verify development seed profile"
  ```

### Task 3: Activate development seeding in Compose and document operation

**Files:**
- Modify: `docker-compose.yml`
- Modify: `README.md`

**Interfaces:**
- Consumes: Spring's standard `SPRING_PROFILES_ACTIVE` environment variable and the `dev`-profile bean from Task 1.
- Produces: Compose application startup with `dev` active and developer instructions for activation, skip behaviour, failure behaviour, and clean reset.

- [ ] **Step 1: Add the Compose profile activation**

  Add `SPRING_PROFILES_ACTIVE: dev` to the `app.environment` mapping in `docker-compose.yml`. Do not set it on PostgreSQL or the OIDC toolkit, and do not add a global default to `application.properties`.

- [ ] **Step 2: Document the seed lifecycle**

  Add a concise README section near the local-development workflows covering:

  - Compose activates `dev` automatically for the packaged application;
  - local Spring can opt in with `SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run`;
  - the exact three-user reporting structure and the three teams/job roles;
  - seeding occurs only when all three domain tables are empty;
  - any existing domain data causes an all-or-nothing skip;
  - seed errors roll back and fail startup;
  - subsequent manual additions are preserved;
  - `docker compose down --volumes` is the destructive way to obtain a fresh database, linking back to the existing clean-install warning rather than duplicating it ambiguously.

- [ ] **Step 3: Inspect the resolved Compose configuration**

  Run: `docker compose config`

  Expected: exit 0 and the resolved `app` environment contains `SPRING_PROFILES_ACTIVE: dev` exactly once.

- [ ] **Step 4: Run documentation and diff checks**

  Run: `git diff --check`

  Expected: exit 0 with no whitespace errors.

- [ ] **Step 5: Commit Compose activation and documentation**

  ```shell
  git add docker-compose.yml README.md
  git commit -m "docs: enable development seed data in compose"
  ```

### Task 4: Full verification

**Files:**
- Verify all files changed in Tasks 1-3.

**Interfaces:**
- Consumes: the complete development seed implementation.
- Produces: evidence that backend, frontend, packaging tests, and repository hygiene remain sound.

- [ ] **Step 1: Run the complete project test suite**

  Run: `./mvnw test`

  Expected: BUILD SUCCESS, including backend tests plus frontend lint, type-check, and component tests.

- [ ] **Step 2: Check the final diff**

  Run: `git diff --check`

  Expected: exit 0.

  Run: `git status --short`

  Expected: only the intended plan/implementation files are present; no generated frontend, Maven, database, or environment files are tracked.

- [ ] **Step 3: Optionally smoke-test a fresh Compose database when a container runtime is available**

  Because deleting the current Compose volume is destructive, do not run `docker compose down --volumes` without explicit confirmation. Against an already empty disposable database, package and start Compose, verify the application reaches healthy startup, and confirm the org chart contains the approved three users. If the available database is non-empty, verify the skip log instead and record that a fresh-database smoke test remains unexecuted.

- [ ] **Step 4: Commit any final verification-only corrections**

  If verification required source corrections, commit only those focused corrections with a message describing the corrected behaviour. Do not create an empty commit.
