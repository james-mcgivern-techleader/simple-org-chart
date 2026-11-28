# API Error Feature Boundaries Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the cross-feature API exception hub and free-text database matching with controller-scoped feature advice and structured constraint extraction without changing HTTP contracts.

**Architecture:** A small API-infrastructure utility extracts constraint names from Hibernate or PostgreSQL typed fields. Feature-owned `@RestControllerAdvice` classes translate only failures from their controller packages; the central advice retains request-shape failures, and the shared import kernel owns only the common import protocol mapping.

**Tech Stack:** Java 25, Spring Boot 4.1.1 MVC, Hibernate 7, PostgreSQL JDBC, JUnit 5, AssertJ, MockMvc, Maven.

**Spec:** `docs/superpowers/specs/2026-11-28-api-error-feature-boundaries-design.md`

## Global Constraints

- Preserve every existing response status, code, message, content type, and request path.
- Keep domain exceptions independent of Spring HTTP types.
- Add no runtime dependency and no new repository abstraction.
- Never fall back to searching exception messages for constraint names.
- Rethrow unrecognised integrity violations so unexpected database failures are not misclassified.

## Review Focus

- A `DataIntegrityViolationException` containing only message text that names a constraint must not be translated; Task 1 tests an empty result.
- A PostgreSQL server error with a null constraint field must not cause a null dereference or false match; Task 1 tests an empty result.
- An unknown structured constraint from a feature controller must escape unchanged; Task 2 tests rethrowing the same exception.
- Org-chart endpoints that surface user/team lookup failures must retain their existing not-found contracts despite advice scoping; Task 3 tests both paths.
- User-import and organisation-import protocol failures must produce identical shared envelopes while retaining different invalid-draft issue payloads; Task 4 tests all three mappings.

---

### Task 1: Structured Database Constraint Extraction

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/api/DatabaseConstraint.java`
- Create: `src/test/java/com/jm/simpleorgchart/api/DatabaseConstraintTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/api/PostgresConstraintTestException.java`

**Interfaces:**
- Produces: `DatabaseConstraint.name(Throwable): Optional<String>`.
- Produces for tests: `PostgresConstraintTestException.violation(String): DataIntegrityViolationException` using a real `PSQLException` and structured `ServerErrorMessage` fields.

- [ ] **Step 1: Write failing extraction tests**

Add tests named `extractsHibernateConstraintName`, `extractsPostgresServerConstraintName`,
`ignoresConstraintTextInExceptionMessages`, `returnsEmptyForPostgresErrorWithoutConstraint`, and
`returnsEmptyWhenNoStructuredConstraintExists`. Assert exact `Optional` values and ensure the message-only
case contains a known production constraint string.

- [ ] **Step 2: Run the tests and verify red**

Run: `mvn -Dtest=DatabaseConstraintTests test`

Expected: compilation failure because `DatabaseConstraint` does not exist.

- [ ] **Step 3: Implement the extractor and test fixture**

Implement the static method by walking the cause chain once. Prefer a non-blank Hibernate
`ConstraintViolationException#getConstraintName()`; otherwise read a non-blank
`PSQLException#getServerErrorMessage().getConstraint()`. Never inspect `Throwable#getMessage()`.

- [ ] **Step 4: Run the focused tests and verify green**

Run: `mvn -Dtest=DatabaseConstraintTests test`

Expected: all five tests pass.

- [ ] **Step 5: Commit**

Commit message: `refactor: extract structured database constraints`

### Task 2: CRUD Feature Advice

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/api/ApiErrors.java`
- Create: `src/main/java/com/jm/simpleorgchart/user/UserApiExceptionHandler.java`
- Create: `src/main/java/com/jm/simpleorgchart/team/TeamApiExceptionHandler.java`
- Create: `src/main/java/com/jm/simpleorgchart/jobrole/JobRoleApiExceptionHandler.java`
- Create: `src/main/java/com/jm/simpleorgchart/position/PositionApiExceptionHandler.java`
- Modify: `src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/team/TeamControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/jobrole/JobRoleControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/position/PositionControllerTests.java`

**Interfaces:**
- Consumes: `DatabaseConstraint.name(Throwable)` and `PostgresConstraintTestException.violation(String)`.
- Produces: `ApiErrors.response(HttpStatus, String, String, HttpServletRequest): ResponseEntity<ApiError>`.
- Produces: controller-scoped advice for `user`, `team`, `jobrole`, and `position` packages.

- [ ] **Step 1: Make controller tests require structured translation**

Replace message-fabricated integrity failures with `PostgresConstraintTestException.violation(...)` and add
HTTP contract tests for `ux_app_user_email_lower`, `ux_app_user_position_id`,
`fk_org_position_job_role`, and `fk_org_position_manager`. Add one package-level advice test proving an
unknown structured constraint rethrows the identical exception instance.

- [ ] **Step 2: Run the four controller test classes and verify red**

Run: `mvn -Dtest='UserControllerTests,TeamControllerTests,JobRoleControllerTests,PositionControllerTests' test`

Expected: structured constraint cases fail because the central handler only searches message text.

- [ ] **Step 3: Add shared response construction and feature advice**

Move mappings without changing values. Scope every advice with `basePackageClasses` for its controller.
Use this constraint ownership table:

| Feature | Constraint | Existing API code |
| --- | --- | --- |
| user | `ux_app_user_email_lower` | `DUPLICATE_EMAIL` |
| user | `ux_app_user_position_id` | `POSITION_OCCUPIED` |
| team | `ux_team_name_lower` | `DUPLICATE_TEAM_NAME` |
| team | `fk_org_position_team` | `TEAM_IN_USE` |
| job role | `ux_job_role_name_lower` | `DUPLICATE_JOB_ROLE_NAME` |
| job role | `fk_org_position_job_role` | `JOB_ROLE_IN_USE` |
| position | `fk_org_position_manager` | `POSITION_NOT_FOUND` |
| position | `fk_org_position_team` | `TEAM_IN_USE` |
| position | `fk_org_position_job_role` | `JOB_ROLE_IN_USE` |

The team and job-role foreign-key mappings also belong to position advice because those constraints can race
after position reference validation. Each integrity handler obtains the typed name once, handles only its
table entries, and otherwise throws the original exception. Remove the moved exception imports, constants,
handlers, and `causeContains` method from the central advice in the same edit.

- [ ] **Step 4: Run the four controller test classes and verify green**

Run: `mvn -Dtest='UserControllerTests,TeamControllerTests,JobRoleControllerTests,PositionControllerTests' test`

Expected: all tests pass with unchanged JSON contracts.

- [ ] **Step 5: Commit**

Commit message: `refactor: move CRUD API errors to feature advice`

### Task 3: Setup and Org-chart Feature Advice

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/setup/SetupApiExceptionHandler.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgchart/OrgChartApiExceptionHandler.java`
- Modify: `src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java`
- Modify: `src/test/java/com/jm/simpleorgchart/setup/SetupControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/orgchart/OrgChartControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/orgchart/image/OrgChartImageControllerTests.java`

**Interfaces:**
- Consumes: `ApiErrors.response(...)`.
- Produces: setup advice scoped to `SetupController`; org-chart advice scoped to the `orgchart` base package,
  including image controllers.

- [ ] **Step 1: Add boundary assertions before moving handlers**

Extend controller tests to assert exact status, code, safe message, path, and JSON content type for setup
owner/step failures; focused org-chart user/team not-found failures; invalid charts; and both render reasons.
The not-found tests must prove the org-chart advice intentionally owns those cross-domain projections.

- [ ] **Step 2: Run the three controller test classes as the behavior baseline**

Run: `mvn -Dtest='SetupControllerTests,OrgChartControllerTests,OrgChartImageControllerTests' test`

Expected: tests pass against the existing central mappings.

- [ ] **Step 3: Remove the central counterparts and verify the tests turn red**

Delete the setup and org-chart handlers from `ApiExceptionHandler`, then rerun the Step 2 command.

Expected: the new boundary cases fail because no applicable feature advice exists.

- [ ] **Step 4: Add the feature mappings**

Preserve the safe fixed messages for chart validation/rendering rather than exposing exception messages.
Include `UserNotFoundException` and `TeamNotFoundException` mappings in org-chart advice because those
failures originate from org-chart endpoints.

- [ ] **Step 5: Re-run the tests and verify green after the move**

Run: `mvn -Dtest='SetupControllerTests,OrgChartControllerTests,OrgChartImageControllerTests' test`

Expected: all tests pass unchanged.

- [ ] **Step 6: Commit**

Commit message: `refactor: move setup and chart API errors to features`

### Task 4: Import and Export Feature Advice

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/importworkflow/ImportWorkflowApiExceptionHandler.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportApiExceptionHandler.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportApiExceptionHandler.java`
- Modify: `src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java`
- Modify: `src/test/java/com/jm/simpleorgchart/importworkflow/ImportHttpContractTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/userimport/UserImportDraftControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationImportDraftControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/orgimport/OrganisationExportControllerTests.java`

**Interfaces:**
- Produces: shared protocol advice scoped with both `UserImportWorkflowController` and
  `OrganisationImportWorkflowController` package classes.
- Produces: separate user/organisation invalid-draft mappings with their existing generic issue types.
- Produces: organisation export limit and incomplete-profile mappings owned by `orgimport`.

- [ ] **Step 1: Add/strengthen HTTP contract tests**

For one representative protocol failure from each import package, assert identical shared envelope fields.
Assert user invalid-draft issues are projected to `UserImportIssue`, organisation invalid-draft issues remain
`OrganisationImportIssue`, and both export failure bodies retain all existing extension fields.

- [ ] **Step 2: Run the import/export contract tests as the behavior baseline**

Run: `mvn -Dtest='ImportHttpContractTests,UserImportDraftControllerTests,OrganisationImportDraftControllerTests,OrganisationExportControllerTests' test`

Expected: tests pass against the central handler.

- [ ] **Step 3: Remove the central mappings and verify the tests turn red**

Delete the import protocol, invalid-draft, and export handlers from `ApiExceptionHandler`, then rerun the
Step 2 command.

Expected: the new boundary cases fail because no applicable import advice exists.

- [ ] **Step 4: Add shared and feature-specific mappings**

Move the `ImportProtocolException` switch exactly once into `ImportWorkflowApiExceptionHandler`. Move each
invalid-draft mapping without sharing its issue conversion. Move organisation export handlers into
`OrganisationImportApiExceptionHandler`. Remove all corresponding imports and handlers from central advice.

- [ ] **Step 5: Re-run the focused tests and verify green**

Run: `mvn -Dtest='ImportHttpContractTests,UserImportDraftControllerTests,OrganisationImportDraftControllerTests,OrganisationExportControllerTests' test`

Expected: all tests pass with unchanged envelopes.

- [ ] **Step 6: Commit**

Commit message: `refactor: move import API errors to workflow boundaries`

### Task 5: Minimal Central Advice and Full Verification

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java`
- Modify if required by test discovery only: feature advice tests from Tasks 2-4.

**Interfaces:**
- Final central contract: handles only `IllegalArgumentException` and Spring/Jakarta request-shape exceptions,
  delegating response construction to `ApiErrors.response(...)`.

- [ ] **Step 1: Remove obsolete central helpers and imports**

Delete any remaining feature imports, feature handlers, integrity constants, import helpers, and unused
response builders. Keep `invalidMessage(Exception)` because it defines the shared invalid-request contract.

- [ ] **Step 2: Prove the structural boundary**

Run: `rg -n 'com\.jm\.simpleorgchart\.(user|team|jobrole|position|setup|orgchart|orgimport|userimport|importworkflow)|DataIntegrityViolationException|causeContains' src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java`

Expected: no matches.

Run: `rg -n 'getMessage\(\).*contains|causeContains' src/main/java/com/jm/simpleorgchart`

Expected: no database-constraint message matching remains; if unrelated text processing matches, inspect and
document it rather than deleting it blindly.

- [ ] **Step 3: Run formatting/static diff checks**

Run: `git diff --check`

Expected: exit 0 with no whitespace errors.

- [ ] **Step 4: Run the complete backend test suite**

Run: `mvn test`

Expected: `BUILD SUCCESS` with zero failures and zero errors.

- [ ] **Step 5: Review the complete diff against the design**

Confirm every former central mapping has exactly one applicable feature owner (with deliberate org-chart
user/team projection), all status/code/message/path contracts are unchanged, and unknown integrity failures
remain unhandled.

- [ ] **Step 6: Commit**

Commit message: `refactor: minimise central API exception fallback`
