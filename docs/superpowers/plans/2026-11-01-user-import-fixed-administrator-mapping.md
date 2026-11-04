# Fixed Administrator Mapping Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let user imports derive administrator status from either the existing strict boolean source column or one fixed boolean value.

**Architecture:** Extend `UserImportMappings` compatibly with a nullable fixed value and compile the two API inputs into one sealed administrator-value source. Keep row processing independent of how the boolean was supplied and preserve the existing direct preview API and all current column-mapping callers.

**Tech Stack:** Java 25, Spring Boot 4.1.1, Jackson, JUnit 5, AssertJ, MockMvc, Maven

**Spec:** `docs/superpowers/specs/2026-10-31-manage-users-import-wizard-design.md`

**Plan set:** 1 of 6. This plan has no new-feature prerequisite. Plans 2–6 depend on its mapping contract.

## Global Constraints

- Existing seven-argument `UserImportMappings` construction and JSON using `isAdminColumn` must remain valid.
- A preview mapping must provide exactly one of `isAdminColumn` and `fixedIsAdmin`; a draft may temporarily provide neither.
- Column mode retains the existing case-insensitive `true`/`false` grammar and header/position rules.
- Fixed mode supplies a boolean directly and never parses text.
- Preserve all current template, field-length, final-administrator, and self-demotion behaviour.
- Add no dependency and no database migration.

## Review Focus

- Both administrator inputs supplied: reject deterministically as a mapping issue, covered in Task 1 compiler tests.
- Neither input supplied: preserve `MISSING_MAPPING`, covered in Task 1 compiler tests.
- Fixed false replacing the acting administrator: preserve self-demotion protection, covered in Task 2 engine tests.
- Fixed true across many rows: assign `ADMIN` without reading a source cell, covered in Task 2 row tests.
- Legacy multipart JSON with only `isAdminColumn`: decode and evaluate unchanged, covered in Task 3 controller/component tests.

---

### Task 1: Compile one administrator value source

**Files:**

- Create: `src/main/java/com/jm/simpleorgchart/userimport/CompiledAdministratorMapping.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportMappings.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/CompiledImportMappings.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/ImportTemplateCompiler.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportIssueCode.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/ImportTemplateCompilerTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportBoundaryTests.java`

**Interfaces:**

- Produces: `UserImportMappings(..., String isAdminColumn, Boolean fixedIsAdmin)` plus the current seven-argument constructor delegating with `fixedIsAdmin = null`.
- Produces: sealed package-private `CompiledAdministratorMapping` with `Column(int index, String header, Integer sourceColumn)` and `Fixed(boolean value)` records.
- Changes: `CompiledImportMappings.administratorMapping()` replaces the separate administrator index/header/source-column fields.
- Adds: `MULTIPLE_ADMINISTRATOR_MAPPINGS` with fixed sanitized message `Administrator mapping must use either a source column or a fixed value`.

- [ ] **Step 1: Write failing compiler and value-boundary tests**

Add tests named `compilesAFixedAdministratorValueWithoutAColumn`, `retainsDirectHeaderAndPositionalAdministratorColumns`, `rejectsBothAdministratorMappingModes`, `reportsMissingWhenNeitherModeIsPresent`, and `legacySevenArgumentMappingsDefaultFixedValueToNull`. Assert the exact sealed result and issue codes.

- [ ] **Step 2: Run focused tests and verify red**

Run: `./mvnw -Dtest=ImportTemplateCompilerTests,UserImportBoundaryTests test -ntp`

Expected: FAIL because `fixedIsAdmin` and `CompiledAdministratorMapping` do not exist.

- [ ] **Step 3: Implement compatible mapping compilation**

Add the record field and compatibility constructor. In `ImportTemplateCompiler.compile`, compile the existing direct column only when `isAdminColumn` is present, create `Fixed` only when `fixedIsAdmin` is present, emit the multiple-mode issue when both are present, and preserve `MISSING_MAPPING` when neither is present.

- [ ] **Step 4: Run compiler and boundary tests**

Run: `./mvnw -Dtest=ImportTemplateCompilerTests,UserImportBoundaryTests test -ntp`

Expected: PASS.

- [ ] **Step 5: Commit the compiled mapping contract**

```bash
git add src/main/java/com/jm/simpleorgchart/userimport/CompiledAdministratorMapping.java \
  src/main/java/com/jm/simpleorgchart/userimport/UserImportMappings.java \
  src/main/java/com/jm/simpleorgchart/userimport/CompiledImportMappings.java \
  src/main/java/com/jm/simpleorgchart/userimport/ImportTemplateCompiler.java \
  src/main/java/com/jm/simpleorgchart/userimport/UserImportIssueCode.java \
  src/test/java/com/jm/simpleorgchart/userimport/ImportTemplateCompilerTests.java \
  src/test/java/com/jm/simpleorgchart/userimport/UserImportBoundaryTests.java
git commit -m "feat: compile fixed administrator mappings"
```

### Task 2: Evaluate fixed administrator values

**Files:**

- Modify: `src/main/java/com/jm/simpleorgchart/userimport/ImportRowProcessor.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/CompiledImportMappings.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/ImportRowProcessorTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportEngineTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewEvaluationTests.java`

**Interfaces:**

- Consumes: `CompiledAdministratorMapping` from Task 1.
- Produces: package-private `Boolean renderAdministrator(CompiledAdministratorMapping mapping, CsvImportRow row, List<UserImportIssue> issues)`; fixed mode returns its value, column mode retains strict parsing and source attribution.

- [ ] **Step 1: Write failing row and complete-engine tests**

Add `fixedFalseCreatesOrdinaryUsersWithoutReadingACell`, `fixedTrueCreatesAdministratorsForEveryApplicableRow`, `columnModeStillRejectsNonBooleanText`, and `fixedFalseStillRejectsActingAdministratorSelfDemotion`. Assert row values, roles, and exact policy issue codes.

- [ ] **Step 2: Run row and engine tests and verify red**

Run: `./mvnw -Dtest=ImportRowProcessorTests,UserImportEngineTests,UserImportPreviewEvaluationTests test -ntp`

Expected: FAIL because row processing still requires a source index.

- [ ] **Step 3: Switch row processing on the sealed mapping**

Read no CSV cell in fixed mode. Keep the current column normalization, issue field/header/source-column metadata, and strict boolean grammar inside the column branch.

- [ ] **Step 4: Run every pure import test**

Run: `./mvnw -Dtest='com.jm.simpleorgchart.userimport.*Tests' test -ntp`

Expected: PASS.

- [ ] **Step 5: Commit fixed-value evaluation**

```bash
git add src/main/java/com/jm/simpleorgchart/userimport/ImportRowProcessor.java \
  src/main/java/com/jm/simpleorgchart/userimport/CompiledImportMappings.java \
  src/test/java/com/jm/simpleorgchart/userimport/ImportRowProcessorTests.java \
  src/test/java/com/jm/simpleorgchart/userimport/UserImportEngineTests.java \
  src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewEvaluationTests.java
git commit -m "feat: evaluate fixed administrator mappings"
```

### Task 3: Extend the direct preview API compatibly

**Files:**

- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewSettingsRequest.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewResponseFactory.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewControllerTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewResponseFactoryTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewApiComponentTests.java`

**Interfaces:**

- Consumes: extended `UserImportMappings` from Task 1.
- Produces: direct multipart preview settings accept legacy `isAdminColumn` or new `fixedIsAdmin`.
- Produces: preview response `mappings` echoes all seven expression/column fields plus `fixedIsAdmin`; Plan 3 expands this response further.

- [ ] **Step 1: Write failing controller and component cases**

Add tests for fixed false, fixed true, both modes, neither mode, and unchanged legacy JSON. Assert mapping errors are sanitized and the response echoes the selected mode.

- [ ] **Step 2: Run API tests and verify red**

Run: `./mvnw -Dtest=UserImportPreviewControllerTests,UserImportPreviewResponseFactoryTests,UserImportPreviewApiComponentTests test -ntp`

Expected: FAIL because the request/response contract does not expose fixed mode.

- [ ] **Step 3: Wire the compatible JSON contract**

Keep `firstRow`, `mappings`, and `existingEmailStrategy` as the settings envelope. Let Jackson use the added nullable record property; do not introduce polymorphic JSON for this compatibility endpoint.

- [ ] **Step 4: Run all import tests**

Run: `./mvnw -Dtest='com.jm.simpleorgchart.userimport.*Tests' test -ntp`

Expected: PASS.

- [ ] **Step 5: Commit the API extension**

```bash
git add src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewSettingsRequest.java \
  src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewResponse.java \
  src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewResponseFactory.java \
  src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewControllerTests.java \
  src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewResponseFactoryTests.java \
  src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewApiComponentTests.java
git commit -m "feat: expose fixed administrator import mappings"
```
