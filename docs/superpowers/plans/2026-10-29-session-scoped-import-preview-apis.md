# Session-Scoped Import Preview APIs Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add administrator APIs that create, retrieve, and revalidate one immutable CSV import preview per Spring-managed HTTP session without retaining raw CSV bytes.

**Architecture:** Split the existing pure import engine into structural parsing and snapshot-dependent evaluation, retaining a compatibility facade for current callers. Store one immutable preview in a Spring `@SessionScope` component, load coherent revisioned organisation snapshots through the existing singleton lock, and expose multipart create, conditional GET, and replacement-style revalidation endpoints.

**Tech Stack:** Java 25, Spring Boot 4.1.1, Spring MVC/Security/Data JPA, servlet `HttpSession` through Spring `@SessionScope`, PostgreSQL 17, Apache Commons CSV 1.14.1, JUnit 5, AssertJ, Mockito, MockMvc, Testcontainers, Maven

**Spec:** `docs/superpowers/specs/2026-10-29-session-scoped-import-preview-apis-design.md`

## Global Constraints

- `FirstRow` has exactly `HEADER` and `DATA`; `#{1}` is the first column.
- `HEADER` permits named `{Header}` and positional `#{n}` references; `DATA` rejects every named reference.
- `{#2}` is the header literally named `#2`; `#{2}` is the second column.
- Preserve the exact 5,000,000-byte, 1,000-data-row, 1,000-template-code-unit, 100-token, and rendered-field limits.
- Store parsed cells and settings only; never store raw byte arrays, `MultipartFile`, servlet requests, JPA entities, or mutable collections in session state.
- Use Spring's standard `@SessionScope`; do not introduce a custom session ID, cookie, registry, scheduler, or session-lifecycle implementation.
- A create or successful revalidation replaces the current preview; a stale revalidation may not overwrite a newer preview.
- A structurally rejected preview has null revisions and is not revalidatable; a mapping-rejected preview has a parsed source and captured revision.
- No database migration and no new dependency are required.
- Preserve the user's existing unstaged changes, especially the pattern-matching edit in `UserImportEngine.java`, and the unrelated Flyway-baseline work in the working tree. Adapt overlapping code rather than reverting or staging unrelated files.

## Review Focus

- Headerless width and numbering: `FirstRow.DATA` must import record 1, reject inconsistent later widths, and count the first record toward 1,000; covered in Task 1 parser tests.
- Positional grammar ambiguity: malformed, zero, leading-zero, overflow, and out-of-range `#{n}` references must never become named headers or runtime index errors; covered in Task 2 compiler tests.
- Partial invalid evaluation: skipped/conflicting/duplicate rows must preserve the existing short circuits while independent valid rows and whole-state errors remain visible; covered in Task 3 evaluation tests.
- Snapshot/session races: copied entities must match the captured revision, and an old revalidation must not replace a newer session preview; covered in Tasks 4–5 snapshot and compare-and-replace tests.
- HTTP privacy and cache semantics: cross-session IDs must look missing, stale previews must remain viewable/non-confirmable, and ETags must change with current revision without making stale previews valid; covered in Tasks 6–7 API tests.

---

### Task 1: Split structural parsing and support `FirstRow`

**Files:**

- Create: `src/main/java/com/jm/simpleorgchart/userimport/FirstRow.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/ParsedImportSource.java`
- Delete: `src/main/java/com/jm/simpleorgchart/userimport/ParsedCsv.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/CsvImportParser.java:23-143`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/CsvParsingResult.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportIssueCode.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportRequest.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportEngine.java:11-23`
- Modify: `src/test/java/com/jm/simpleorgchart/userimport/CsvImportParserTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/userimport/UserImportBoundaryTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/userimport/UserImportEngineTests.java`

**Interfaces:**

- Produces: `public enum FirstRow { HEADER, DATA }`.
- Produces: package-private immutable `ParsedImportSource(FirstRow firstRow, List<String> headers, int columnCount, List<CsvImportRow> rows)`; `headers` is normalized/non-empty only for `HEADER`, `columnCount` is positive, and all rows have that width.
- Produces: `CsvImportParser.parse(byte[] csvBytes, FirstRow firstRow) -> CsvParsingResult` and a compatibility `parse(byte[])` overload that delegates to `HEADER` until all current callers migrate.
- Changes: `CsvParsingResult.Parsed` contains `ParsedImportSource source`.
- Changes: `EMPTY_FILE` keeps its code and uses the mode-neutral fixed message `CSV file must contain at least one record`.
- Changes: `UserImportRequest` gains `FirstRow firstRow`; retain the current five-argument constructor as an overload that delegates with `HEADER` so existing engine clients keep their behavior.

- [ ] **Step 1: Write failing parser and boundary tests for both first-row modes**

Add exact tests named:

```java
@Test
void dataModeTreatsTheFirstRecordAsDataAndDerivesItsWidth() {
    ParsedImportSource source = parsed(parser.parse(utf8("Ada,ada@example.com\nGrace,grace@example.com\n"), FirstRow.DATA));
    assertThat(source.firstRow()).isEqualTo(FirstRow.DATA);
    assertThat(source.headers()).isEmpty();
    assertThat(source.columnCount()).isEqualTo(2);
    assertThat(source.rows()).extracting(CsvImportRow::recordNumber).containsExactly(1L, 2L);
}

@Test
void headerModeRetainsCurrentHeaderAndRecordNumbering() {
    ParsedImportSource source = parsed(parser.parse(utf8("Name,Email\nAda,ada@example.com\n"), FirstRow.HEADER));
    assertThat(source.headers()).containsExactly("Name", "Email");
    assertThat(source.rows()).singleElement().extracting(CsvImportRow::recordNumber).isEqualTo(2L);
}
```

Also pin: empty input in both modes; `HEADER` header-only rejection; `DATA` one-record acceptance; blank and duplicate checks only in `HEADER`; inconsistent widths in both modes; exactly 1,000/1,001 records in `DATA`; immutable source collections; null `FirstRow`; and the legacy request/parser overload defaulting to `HEADER`.

- [ ] **Step 2: Run the focused tests and verify red**

Run: `./mvnw -Dtest=CsvImportParserTests,UserImportBoundaryTests,UserImportEngineTests test -ntp`

Expected: FAIL because `FirstRow`, `ParsedImportSource`, and the new overloads do not exist.

- [ ] **Step 3: Implement mode-aware structural parsing**

Decode and create the Commons CSV iterator exactly once. In `HEADER`, consume/normalize/validate the first record before collecting data. In `DATA`, use the first record as the first `CsvImportRow` and its size as `columnCount`. Share one bounded row-collection path so the 1,001st data record is rejected in either mode. Construct only `ParsedImportSource`; retain no bytes or decoded whole-source string after return.

Update the engine's current compatibility path to pass `request.firstRow()` and consume `ParsedImportSource`. Preserve the existing unstaged pattern-matching changes in this file.

- [ ] **Step 4: Run parser, boundary, and legacy engine tests**

Run: `./mvnw -Dtest=CsvImportParserTests,UserImportBoundaryTests,UserImportEngineTests test -ntp`

Expected: PASS with all pre-existing `HEADER` behavior unchanged and the new `DATA` cases green.

- [ ] **Step 5: Commit the parsing boundary**

```bash
git add src/main/java/com/jm/simpleorgchart/userimport/FirstRow.java \
  src/main/java/com/jm/simpleorgchart/userimport/ParsedImportSource.java \
  src/main/java/com/jm/simpleorgchart/userimport/ParsedCsv.java \
  src/main/java/com/jm/simpleorgchart/userimport/CsvImportParser.java \
  src/main/java/com/jm/simpleorgchart/userimport/CsvParsingResult.java \
  src/main/java/com/jm/simpleorgchart/userimport/UserImportIssueCode.java \
  src/main/java/com/jm/simpleorgchart/userimport/UserImportRequest.java \
  src/main/java/com/jm/simpleorgchart/userimport/UserImportEngine.java \
  src/test/java/com/jm/simpleorgchart/userimport/CsvImportParserTests.java \
  src/test/java/com/jm/simpleorgchart/userimport/UserImportBoundaryTests.java \
  src/test/java/com/jm/simpleorgchart/userimport/UserImportEngineTests.java
git commit -m "feat: parse headerless user imports"
```

### Task 2: Compile named and one-based positional mappings

**Files:**

- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportIssue.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportIssueCode.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/ImportTemplateCompiler.java:14-154`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/CompiledImportMappings.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/ImportRowProcessor.java:203-228`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportEngine.java:16-23`
- Modify: `src/test/java/com/jm/simpleorgchart/userimport/ImportTemplateCompilerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/userimport/UserImportBoundaryTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/userimport/UserImportEngineTests.java`

**Interfaces:**

- Changes: `ImportTemplateCompiler.compile(UserImportMappings mappings, ParsedImportSource source) -> MappingCompilationResult`.
- Changes: canonical `UserImportIssue(UserImportIssueCode code, UserImportIssuePhase phase, Long recordNumber, UserImportField field, String sourceHeader, Integer sourceColumn, String message)` adds nullable `sourceColumn`; retain a six-argument convenience constructor that supplies null so existing callers and tests migrate incrementally.
- Adds issue codes/messages: `INVALID_COLUMN_REFERENCE("Positional column reference is invalid")`, `COLUMN_OUT_OF_RANGE("Positional column reference is outside the CSV column range")`, and `HEADER_REFERENCE_NOT_ALLOWED("Header references require FirstRow.HEADER")`.
- Changes: `CompiledImportMappings` retains zero-based `isAdminColumnIndex` for lookup and carries nullable `isAdminHeader` plus nullable one-based `isAdminSourceColumn` for issues.

- [ ] **Step 1: Write failing positional-reference tests**

Add compiler tests asserting:

```java
@Test
void distinguishesALiteralHashHeaderFromAOneBasedPosition() {
    ParsedImportSource source = headerSource(List.of("#2", "Second"));
    assertThat(render("{#2}", source, row("named", "position"))).isEqualTo("named");
    assertThat(render("#{2}", source, row("named", "position"))).isEqualTo("position");
}

@Test
void dataModeRejectsNamedReferencesButAcceptsPositions() {
    assertThat(rejected(compile(requiredMappings("{Name}"), dataSource(4))))
            .extracting(UserImportIssue::code)
            .containsExactly(UserImportIssueCode.HEADER_REFERENCE_NOT_ALLOWED);
    assertThat(compile(requiredMappings("#{1}"), dataSource(4)))
            .isInstanceOf(MappingCompilationResult.Compiled.class);
}
```

Cover mixing named/positional tokens in `HEADER`; `#{1}` and the final in-range position; `#{0}`, `#{01}`, `#{-1}`, `#{ 1}`, `#{1.0}`, missing braces, empty digits, non-digits, numeric overflow, and out-of-range indexes; token-limit counting; and direct `isAdminColumn` accepting a complete `#{n}` but no mixed template. Assert `sourceHeader`/`sourceColumn` are mutually appropriate.

- [ ] **Step 2: Run compiler and boundary tests and verify red**

Run: `./mvnw -Dtest=ImportTemplateCompilerTests,UserImportBoundaryTests test -ntp`

Expected: FAIL because positional grammar and `sourceColumn` do not exist.

- [ ] **Step 3: Implement a single reference compiler**

Scan templates left-to-right, recognizing `#{` before ordinary named `{` tokens. Parse canonical positive decimal digits with bounded accumulation so overflow becomes `INVALID_COLUMN_REFERENCE`, convert one-based input to the existing zero-based column token only after range validation, and count it against the same 100-token limit. Named resolution consults headers only in `HEADER`; any named token in `DATA` emits `HEADER_REFERENCE_NOT_ALLOWED`.

Use the same positional parser for the direct administrator column. Keep named direct-column input as the existing bare header spelling in `HEADER`; in `DATA`, any non-positional direct value emits `HEADER_REFERENCE_NOT_ALLOWED`. Populate row issues from `isAdminHeader` or `isAdminSourceColumn` without inventing a header.

- [ ] **Step 4: Run mapping and full pure-engine tests**

Run: `./mvnw -Dtest=ImportTemplateCompilerTests,ImportRowProcessorTests,UserImportBoundaryTests,UserImportEngineTests test -ntp`

Expected: PASS, including current named-header templates and new positional mappings.

- [ ] **Step 5: Commit positional mappings**

```bash
git add src/main/java/com/jm/simpleorgchart/userimport \
  src/test/java/com/jm/simpleorgchart/userimport/ImportTemplateCompilerTests.java \
  src/test/java/com/jm/simpleorgchart/userimport/ImportRowProcessorTests.java \
  src/test/java/com/jm/simpleorgchart/userimport/UserImportBoundaryTests.java \
  src/test/java/com/jm/simpleorgchart/userimport/UserImportEngineTests.java
git commit -m "feat: map user imports by column position"
```

### Task 3: Produce partial row results and overwrite markers

**Files:**

- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportRowAction.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportOverwriteField.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportRowValues.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportRowResult.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewEvaluation.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/ProcessedImportRow.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/ImportPreviewRowAssembler.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/ProcessedImportRows.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/ImportRowProcessor.java:32-233`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/ReportingResolution.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/ProposedStateAssembler.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportEngine.java`
- Create: `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewEvaluationTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/userimport/ImportRowProcessorTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/userimport/ProposedStateAssemblerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/userimport/UserImportEngineTests.java`

**Interfaces:**

- Produces: `UserImportRowAction { CREATE, REPLACE, SKIP, INVALID }`.
- Produces: `UserImportOverwriteField { FULL_NAME, EMAIL, MANAGER, TEAM, JOB_ROLE, SUPPLIER_NAME, ADMINISTRATOR }`.
- Produces: immutable `UserImportRowValues(String fullName, String email, String managerEmail, String teamName, String jobRoleName, String supplierName, Boolean isAdmin)`.
- Produces: immutable `UserImportRowResult(long recordNumber, UserImportRowAction action, UUID existingUserId, UserImportRowValues values, List<UserImportOverwriteField> overwriteFields, List<UserImportIssueCode> errorCodes)`.
- Produces: immutable `UserImportPreviewEvaluation(List<UserImportRowResult> rows, List<UserImportIssue> issues, List<ProposedTeam> newTeams, List<ProposedJobRole> newJobRoles, Optional<UserImportProposal> proposal)` with `valid()` equal to `proposal.isPresent()`.
- Produces: package-private `UserImportEngine.evaluate(ParsedImportSource source, UserImportMappings mappings, ExistingEmailStrategy strategy, UUID actorId, UserImportSnapshot snapshot) -> UserImportPreviewEvaluation`.
- Preserves: public `UserImportEngine.evaluate(UserImportRequest) -> ImportEvaluation` as a compatibility facade over parse plus preview evaluation.

- [ ] **Step 1: Write failing row-result tests for every classification**

Pin exact actions and visible values for: create; replacement with every changed field; no-op replacement with an empty overwrite list; skip exposing only normalized email/existing ID; error conflict exposing only email/existing ID; duplicate rows exposing only email and no existing ID; partially invalid field rows retaining valid siblings; and mapping failures returning zero rows.

```java
@Test
void skipShortCircuitsRemainingFieldsAndStaysSuccessful() {
    UserImportPreviewEvaluation result = evaluate(SKIP,
            "Ignored,actor@example.com,Ignored,not-an-email,Ignored,,maybe\n");
    assertThat(result.rows()).singleElement().satisfies(row -> {
        assertThat(row.action()).isEqualTo(UserImportRowAction.SKIP);
        assertThat(row.values().email()).isEqualTo("actor@example.com");
        assertThat(row.values().fullName()).isNull();
        assertThat(row.errorCodes()).isEmpty();
    });
}
```

Also assert that a named reporting error marks its row invalid, a global administrator error leaves row actions intact but invalidates the preview, row/error order is deterministic, and equal inputs yield equal values.

- [ ] **Step 2: Run row-processing and preview tests and verify red**

Run: `./mvnw -Dtest=ImportRowProcessorTests,ProposedStateAssemblerTests,UserImportPreviewEvaluationTests,UserImportEngineTests test -ntp`

Expected: FAIL because row drafts, preview evaluation, and overwrite markers do not exist.

- [ ] **Step 3: Retain row drafts through the existing staged pipeline**

Make `ImportRowProcessor` return one `ProcessedImportRow` per parsed row in addition to valid candidates and issues. Render all sibling fields for an applicable row, retain successful normalized values when another field fails, and create a candidate only when the complete applicable row is valid. Preserve the existing email pre-pass and conflict short circuits exactly.

Change `ReportingResolution.Rejected` to carry both the partially assembled `ProposedOrganisation` and issues; the assembler already has enough resolved state to return it. Use `ImportPreviewRowAssembler` to combine drafts, final proposed users, snapshot users, and canonical issues into final row results. Compare resolved identities for manager/team/job role and effective `ADMIN` membership for the field-level overwrite list.

Build a `UserImportProposal` only when all issues are empty. The legacy engine facade converts a valid preview to `ImportEvaluation.Accepted` and an invalid one to the existing sorted `ImportEvaluation.Rejected`.

- [ ] **Step 4: Run every pure import test**

Run: `./mvnw -Dtest='com.jm.simpleorgchart.userimport.*Tests' test -ntp`

Expected: PASS with existing proposal semantics unchanged and new partial preview semantics covered.

- [ ] **Step 5: Commit preview evaluation**

```bash
git add src/main/java/com/jm/simpleorgchart/userimport \
  src/test/java/com/jm/simpleorgchart/userimport
git commit -m "feat: evaluate user import preview rows"
```

### Task 4: Read coherent revisioned organisation snapshots

**Files:**

- Create: `src/main/java/com/jm/simpleorgchart/userimport/RevisionedUserImportSnapshot.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportSnapshotReader.java`
- Modify: `src/main/java/com/jm/simpleorgchart/setup/ApplicationSetupRepository.java:11-18`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserRepository.java:38-48`
- Create: `src/test/java/com/jm/simpleorgchart/userimport/UserImportSnapshotReaderTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/setup/ApplicationSetupRepositoryTests.java`

**Interfaces:**

- Produces: immutable `RevisionedUserImportSnapshot(long organisationRevision, UserImportSnapshot snapshot)` rejecting negative revisions.
- Produces: Spring service `UserImportSnapshotReader.read() -> RevisionedUserImportSnapshot` in a short read-only transaction.
- Produces: `UserImportSnapshotReader.currentRevision() -> long` in a separate read-only transaction for dynamic GET responses.
- Adds: `ApplicationSetupRepository.findSingletonForSnapshot()` with `@Lock(PESSIMISTIC_READ)` on the singleton query.
- Adds: `UserRepository.findAllForImportSnapshot()` with a job-role fetch join and deterministic user-ID ordering.

- [ ] **Step 1: Write failing repository and snapshot-reader tests**

Assert the new repository method declares `PESSIMISTIC_READ`. In a PostgreSQL-backed service test, create complete and provisioned users, teams, and roles; set a known organisation revision; call `read()`; clear the persistence context; and assert every projection, nullable reference, role, onboarding state, catalogue value, ordering-independent snapshot invariant, and captured revision.

Add a regression test that changes the committed singleton revision after `read()` and proves the returned immutable snapshot/revision do not change while `currentRevision()` observes the new value.

- [ ] **Step 2: Run the focused integration tests and verify red**

Run: `./mvnw -Dtest=ApplicationSetupRepositoryTests,UserImportSnapshotReaderTests test -ntp`

Expected: FAIL because the snapshot lock and reader do not exist.

- [ ] **Step 3: Implement the bounded snapshot-copy transaction**

Acquire `findSingletonForSnapshot()` before reading any user/team/job-role repository. Copy every entity field into existing immutable import projections while the transaction and lock are active. Do not expose entities or lazy collections. End the transaction before returning to preview evaluation. Implement `currentRevision()` with `findSingleton()` only; staleness is advisory until a later confirmation locks and checks again.

- [ ] **Step 4: Run snapshot and organisation-revision regression tests**

Run: `./mvnw -Dtest=ApplicationSetupRepositoryTests,UserImportSnapshotReaderTests,OrganisationWriteGuardTests,UserRevisionComponentTests test -ntp`

Expected: PASS; snapshot reads do not advance the revision and existing writes still do.

- [ ] **Step 5: Commit snapshot reading**

```bash
git add src/main/java/com/jm/simpleorgchart/userimport/RevisionedUserImportSnapshot.java \
  src/main/java/com/jm/simpleorgchart/userimport/UserImportSnapshotReader.java \
  src/main/java/com/jm/simpleorgchart/setup/ApplicationSetupRepository.java \
  src/main/java/com/jm/simpleorgchart/user/UserRepository.java \
  src/test/java/com/jm/simpleorgchart/userimport/UserImportSnapshotReaderTests.java \
  src/test/java/com/jm/simpleorgchart/setup/ApplicationSetupRepositoryTests.java
git commit -m "feat: read revisioned user import snapshots"
```

### Task 5: Manage one immutable preview with Spring session scope

**Files:**

- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewSettings.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/StoredUserImportPreview.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewView.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewSession.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewService.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewNotFoundException.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewNotRevalidatableException.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewChangedException.java`
- Create: `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewSessionTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewServiceTests.java`

**Interfaces:**

- Produces: immutable `UserImportPreviewSettings(FirstRow firstRow, UserImportMappings mappings, ExistingEmailStrategy existingEmailStrategy)`.
- Produces: immutable `StoredUserImportPreview(UUID id, UUID actorId, UserImportPreviewSettings settings, ParsedImportSource source, Long capturedOrganisationRevision, List<UserImportRowResult> rows, List<UserImportIssue> issues, List<ProposedTeam> newTeams, List<ProposedJobRole> newJobRoles, Optional<UserImportProposal> proposal)`; nullable `source`/revision represent structural rejection, and the record contains no byte array or servlet/JPA type.
- Produces: `@Component @SessionScope` `UserImportPreviewSession` with synchronized `current(UUID actorId)`, `replace(StoredUserImportPreview)`, and `replaceIfCurrent(UUID actorId, UUID expectedId, StoredUserImportPreview replacement) -> boolean`.
- Produces: `UserImportPreviewService.create(UUID actorId, byte[] csvBytes, UserImportPreviewSettings settings) -> UserImportPreviewView`, `get(UUID actorId, UUID previewId)`, and `revalidate(UUID actorId, UUID previewId)`.

- [ ] **Step 1: Write failing session replacement and orchestration tests**

Test the session component directly: actor mismatch looks absent; replacement removes the old ID; `replaceIfCurrent` succeeds once for the expected ID and fails without altering a newer value.

Test the service with focused fakes/mocks: structural rejection skips snapshot reading and stores null revisions/source; parsed mapping rejection reads and stores a snapshot/source; create replaces the current preview only after evaluation; get computes current revision without reevaluation; revalidation reuses the exact source/settings, issues a UUIDv7 replacement, and fails with fixed exceptions for missing/non-revalidatable/changed previews.

Use reflection over the fields/components of `StoredUserImportPreview` to assert it has no `byte[]`, `MultipartFile`, `HttpServletRequest`, `HttpSession`, or JPA entity component.

- [ ] **Step 2: Run session service tests and verify red**

Run: `./mvnw -Dtest=UserImportPreviewSessionTests,UserImportPreviewServiceTests test -ntp`

Expected: FAIL because session-scoped storage and orchestration do not exist.

- [ ] **Step 3: Implement Spring-scoped compare-and-replace orchestration**

Let Spring create one `UserImportPreviewSession` target per standard `HttpSession`; do not access cookies or session IDs. Generate IDs with `UuidV7Generator.generate()`. Parse before reading a snapshot. For parsed input, read one revisioned snapshot and evaluate outside the snapshot transaction. For revalidation, copy the current stored value, evaluate outside its synchronized section, then use `replaceIfCurrent`; throw `UserImportPreviewChangedException` on a race.

Emit one SLF4J key/value-style event per completed create/revalidation containing only operation, valid flag, stale-at-response flag, row count, and elapsed milliseconds. Do not log actor/preview IDs, mappings, row values, errors containing input, or source data.

- [ ] **Step 4: Run pure and session service tests**

Run: `./mvnw -Dtest='com.jm.simpleorgchart.userimport.*Tests' test -ntp`

Expected: PASS; no Spring web request is needed for pure evaluation tests, and the scoped holder's compare-and-replace behavior is deterministic.

- [ ] **Step 5: Commit session-scoped orchestration**

```bash
git add src/main/java/com/jm/simpleorgchart/userimport \
  src/test/java/com/jm/simpleorgchart/userimport
git commit -m "feat: store session user import previews"
```

### Task 6: Expose preview resources, ETags, and error envelopes

**Files:**

- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewSettingsRequest.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewResponse.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewResponseFactory.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewEtag.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java:207-230`
- Modify: `src/main/resources/application.properties:26-28`
- Create: `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewResponseFactoryTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewControllerTests.java`

**Interfaces:**

- Consumes multipart `file` and JSON `settings` with required `firstRow`, `mappings`, and `existingEmailStrategy`.
- Produces: `POST /api/user-import-previews`, `GET /api/user-import-previews/{previewId}`, and `POST /api/user-import-previews/{previewId}/revalidations`.
- Produces: response fields and nested row/error/summary records exactly as listed in the spec; `etag` contains the same quoted validator sent in the `ETag` header.
- Produces: opaque strong ETag as quoted Base64URL-without-padding SHA-256 over preview UUID, captured-revision sentinel/value, and current-revision sentinel/value.
- Produces error codes: `USER_IMPORT_PREVIEW_NOT_FOUND` (`404`), `USER_IMPORT_PREVIEW_NOT_REVALIDATABLE` (`409`), and `USER_IMPORT_PREVIEW_CHANGED` (`409`).

- [ ] **Step 1: Write failing response-factory and controller contract tests**

Factory tests pin every top-level field, nested normalized values, source header/column, deterministic summary counts, null revisions for structural rejection, valid/stale/confirmable/revalidatable truth table, quoted stable ETags for equal views, and changed ETags when current revision changes.

Controller tests with mocked service pin `201` plus `Location`/`ETag` for valid and invalid create/revalidate, `200` GET, `304` for matching `If-None-Match`, actor ID extraction from `LocalOidcUser`, exact two-part multipart validation, and no filename/content-type echo.

- [ ] **Step 2: Run response and controller tests and verify red**

Run: `./mvnw -Dtest=UserImportPreviewResponseFactoryTests,UserImportPreviewControllerTests test -ntp`

Expected: FAIL because the HTTP DTOs, validator, controller, and exception mappings do not exist.

- [ ] **Step 3: Implement the public HTTP boundary**

Use `@RequestPart("file") MultipartFile` and `@Valid @RequestPart("settings") UserImportPreviewSettingsRequest`. Inspect servlet parts to reject missing, duplicate, or unexpected names before service invocation. Copy `file.getBytes()` only for the synchronous parse call and retain no reference afterward. Add method-level `ADMIN` authorization to all three methods.

Use Spring's conditional-request support (not hand-written comma parsing) for `If-None-Match`. Return the same not-found envelope for absent, foreign-session, actor-mismatched, and replaced IDs. Map missing/malformed multipart/JSON into the existing `400 INVALID_REQUEST` path and the three workflow exceptions to their fixed codes.

Set `spring.servlet.multipart.max-file-size=6MB` and `spring.servlet.multipart.max-request-size=7MB`: the container remains bounded while allowing the pure engine to return the exact structured 5,000,001-byte rejection when it receives the part.

- [ ] **Step 4: Run controller, exception-handler, and security unit tests**

Run: `./mvnw -Dtest=UserImportPreviewResponseFactoryTests,UserImportPreviewControllerTests,SecurityComponentTests test -ntp`

Expected: PASS; existing API exception/security behavior remains green.

- [ ] **Step 5: Commit the HTTP boundary**

```bash
git add src/main/java/com/jm/simpleorgchart/userimport \
  src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java \
  src/main/resources/application.properties \
  src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewResponseFactoryTests.java \
  src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewControllerTests.java
git commit -m "feat: expose user import preview APIs"
```

### Task 7: Verify session isolation, staleness, revalidation, and authorization end to end

**Files:**

- Create: `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewApiComponentTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewConcurrencyTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/auth/SecurityComponentTests.java`
- Modify: `README.md`

**Interfaces:**

- Verifies: the complete externally observable API and Spring-managed session lifecycle.
- Documents: multipart settings, `FirstRow`, mapping grammar, response actions/counts, ETag/staleness, and revalidation lifecycle.

- [ ] **Step 1: Write failing MockMvc acceptance tests**

Use real PostgreSQL, `MockHttpSession`, `MockMultipartFile`, CSRF, and local OIDC principals. Cover:

- valid `HEADER` create using mixed `{Header}`/`#{n}` mappings;
- valid `DATA` create using positional mappings and record 1;
- invalid row preview returning `201` with valid sibling rows, errors, overwrite fields, and summaries;
- mapping-invalid parsed preview with no rows but `revalidatable=true`;
- structural rejection with null revisions and revalidation `409`;
- second create and successful revalidation replacing the old ID with a UUIDv7 ID;
- separate sessions and actors receiving indistinguishable `404` for another preview ID;
- organisation mutation changing GET to `stale=true`, `confirmable=false`, and a new ETag while row data remains equal;
- `If-None-Match` returning `304` only for the current representation;
- revalidation capturing the latest revision and returning a new non-stale representation;
- malformed, duplicate, missing, and unexpected multipart parts leaving the current preview unchanged.

- [ ] **Step 2: Write the failing revalidation-race test**

In `UserImportPreviewConcurrencyTests`, coordinate two service calls with latches around snapshot/evaluation: start revalidation of preview A, replace the session preview with B, release A, and assert A returns `USER_IMPORT_PREVIEW_CHANGED` while B remains retrievable. Use bounded latch waits, not sleeps.

- [ ] **Step 3: Add security and logout coverage**

Extend `SecurityComponentTests` to assert all endpoints reject unauthenticated, unknown, and non-admin users; both POST endpoints reject missing/invalid CSRF; and logout invalidates the `MockHttpSession` containing the scoped preview. Keep setup-completion rules unchanged.

- [ ] **Step 4: Run component tests and fix only acceptance gaps**

Run: `./mvnw -Dtest=UserImportPreviewApiComponentTests,UserImportPreviewConcurrencyTests,SecurityComponentTests test -ntp`

Expected: PASS with no test depending on another test's session or database state.

- [ ] **Step 5: Document the preview API**

Add a `User Import Preview API` README section with the three endpoints, multipart example, settings JSON, `FirstRow` behavior, `{Header}` versus `#{n}`, session replacement/expiry, invalid/stale/revalidatable flags, and the statement that raw CSV bytes are discarded after parsing. State that confirmation is not yet implemented.

- [ ] **Step 6: Run the full verification suite**

Run: `./mvnw test -ntp`

Expected: Maven exits successfully with all backend tests and frontend lint/type/component checks passing.

Run: `git diff --check`

Expected: no whitespace errors.

Run: `git status --short`

Expected: only this feature's intended files plus the pre-existing unrelated Flyway-baseline working-tree changes; no raw CSV fixture, generated output, or accidental session data is present.

- [ ] **Step 7: Commit acceptance coverage and documentation**

```bash
git add src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewApiComponentTests.java \
  src/test/java/com/jm/simpleorgchart/userimport/UserImportPreviewConcurrencyTests.java \
  src/test/java/com/jm/simpleorgchart/auth/SecurityComponentTests.java \
  README.md
git commit -m "test: verify session user import previews"
```
