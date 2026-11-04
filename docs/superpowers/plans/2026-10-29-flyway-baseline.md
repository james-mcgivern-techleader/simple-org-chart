# Flyway Baseline Consolidation Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the two development-only Flyway migrations with one V1 migration that creates the complete current schema from an empty PostgreSQL database.

**Architecture:** Preserve the current table, index, constraint, and foreign-key definitions in dependency order within one baseline migration. Model only the supported fresh-install path by directly inserting the singleton unclaimed setup row and removing upgrade-only SQL and test coverage.

**Tech Stack:** PostgreSQL 17, Flyway, Spring Boot, JUnit 5, Testcontainers, Maven

**Spec:** `docs/superpowers/specs/2026-10-29-flyway-baseline-design.md`

## Global Constraints

- The sole migration is named `src/main/resources/db/migration/V1__initialise_db.sql`.
- A fresh database contains exactly one `application_setup` row in the `UNCLAIMED` state with organisation revision zero.
- No existing database data or Flyway history is supported; the user will reset the local Docker volume separately.
- Do not modify the unrelated working-tree change in `src/main/java/com/jm/simpleorgchart/userimport/UserImportEngine.java`.

## Review Focus

- Foreign-key dependency order: Flyway must create every table successfully on an empty PostgreSQL database; covered by the focused repository integration test.
- Singleton initial state: the setup row must remain unclaimed with null references and revision zero; covered by `freshDatabaseContainsOneUnclaimedSetupRow`.
- Schema constraints: singleton ID, setup step, revision, and delete behaviour must remain enforced; covered by `ApplicationSetupRepositoryTests`.
- Upgrade residue: no V2 file, V1-to-V2 test, administrator backfill, or documentation claim may remain; covered by repository searches and diff review.
- Unrelated work: the existing user-import change must not enter this change; covered by scoped diff review.

---

### Task 1: Consolidate the Flyway baseline

**Files:**

- Create: `src/main/resources/db/migration/V1__initialise_db.sql`
- Delete: `src/main/resources/db/migration/V1__create_users.sql`
- Delete: `src/main/resources/db/migration/V2__create_application_setup.sql`
- Modify: `src/test/java/com/jm/simpleorgchart/setup/ApplicationSetupRepositoryTests.java`
- Modify: `README.md`

**Interfaces:**

- Consumes: an empty PostgreSQL database managed by Flyway.
- Produces: the complete current schema at Flyway version 1 and one unclaimed setup singleton row.

- [ ] **Step 1: Remove upgrade-only test coverage**

Delete `migrationMarksTheLowestExistingAdministratorAsCompleteOwner`, its `insertAdmin` helper, and imports used only by that upgrade scenario. Retain the fresh-database and database-constraint tests.

- [ ] **Step 2: Replace the migration history with the current-schema baseline**

Create `V1__initialise_db.sql` using the existing user-schema definitions followed by the `application_setup` definition. Replace the upgrade-aware pair of inserts with exactly:

```sql
INSERT INTO application_setup (id, step)
VALUES (1, 'UNCLAIMED');
```

Remove the two superseded migration files.

- [ ] **Step 3: Update database documentation**

Change the README to state that Flyway creates the complete schema through V1. Update troubleshooting text to describe a database that predates the current V1 baseline without referring to a particular old column or a rewritten migration history.

- [ ] **Step 4: Verify repository structure**

Run: `rg --files src/main/resources/db/migration`

Expected: only `src/main/resources/db/migration/V1__initialise_db.sql`.

Run: `rg -n "V2|MigrationVersion|migrationMarksTheLowestExistingAdministrator|insertAdmin" src/main/resources/db/migration src/test/java/com/jm/simpleorgchart/setup/ApplicationSetupRepositoryTests.java README.md`

Expected: no migration-history residue relevant to this change.

- [ ] **Step 5: Run focused integration verification**

Run: `./mvnw -Dtest=ApplicationSetupRepositoryTests test`

Expected: all tests in `ApplicationSetupRepositoryTests` pass against a disposable PostgreSQL database.

- [ ] **Step 6: Run full verification**

Run: `./mvnw test`

Expected: Maven exits successfully with all backend and frontend checks passing.

Run: `git diff --check`

Expected: no whitespace errors.

Run: `git diff -- README.md src/main/resources/db/migration src/test/java/com/jm/simpleorgchart/setup/ApplicationSetupRepositoryTests.java docs/superpowers/specs/2026-10-29-flyway-baseline-design.md docs/superpowers/plans/2026-10-29-flyway-baseline.md`

Expected: only the approved baseline consolidation, documentation, test cleanup, design, and plan changes appear.
