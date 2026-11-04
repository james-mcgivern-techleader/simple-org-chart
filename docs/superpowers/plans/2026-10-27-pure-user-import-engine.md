# Pure User Import Engine Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build a deterministic, side-effect-free Java engine that evaluates a bounded mapped CSV against an immutable organisation snapshot and returns either a complete valid import proposal or structured issues.

**Architecture:** A plain-Java functional core processes immutable values through explicit CSV parsing, template compilation, row normalization/classification, catalogue resolution, complete-state assembly, and whole-state validation stages. Apache Commons CSV owns CSV syntax; no engine type reads repositories, mutates JPA entities, allocates persistent IDs, or performs I/O beyond parsing the supplied in-memory bytes.

**Tech Stack:** Java 25, Maven, Apache Commons CSV 1.14.1, JUnit 5, AssertJ

**Spec:** `docs/superpowers/specs/2026-10-27-pure-user-import-engine-design.md`

## Global Constraints

- Pin `org.apache.commons:commons-csv:1.14.1` directly in `pom.xml`; do not implement CSV quoting or delimiter detection.
- Accept only strict UTF-8 with an optional UTF-8 BOM, comma delimiters, at most 5,000,000 raw bytes, and at most 1,000 data records.
- Require one normalized, nonblank, case-insensitively unique header row, at least one data record, and a consistent field count.
- Templates use literals, `{Header}` references, and doubled-brace escaping; each mapping is at most 1,000 UTF-16 code units and 100 tokens.
- `isAdmin` is a direct column and accepts only trimmed, case-insensitive `true` or `false`.
- Existing-email handling is an explicit `ERROR`, `REPLACE`, or `SKIP` input; duplicate normalized emails inside the CSV always invalidate every member of the duplicate group.
- Imports are additive/upsert-only. Missing job roles and teams are proposed in first-applicable-record order; new teams use `#ffffff`.
- Resolve managers and validate reporting cycles against the complete proposed state, independent of CSV row order.
- Preserve at least one administrator and reject actor self-demotion; never silently promote a user.
- Expected bad CSV or mapping input returns sanitized structured issues, never parser exceptions or partial accepted proposals.
- Keep the engine free of Spring, repositories, JPA entities, database locks, clocks, randomness, files, network access, persistent ID allocation, and global versioning.

## Review Focus

- A quoted field containing CRLF must remain one logical record and must not bypass the 1,000-record or consistent-column checks; Task 2 pins this in `countsQuotedNewlinesAsOneLogicalRecord`.
- A repeated template reference to a large cell must stop at the target limit rather than materializing an oversized string; Task 3 pins this in `boundsRenderedOutputBeforeConcatenationGrows`.
- A case/whitespace duplicate-email group that also matches an existing user must mark and exclude every CSV member before applying `ERROR`, `REPLACE`, or `SKIP`; Task 4 pins this in `duplicateCsvIdentityPrecedesExistingEmailStrategy`.
- A reporting cycle that crosses a replacement, a later CSV row, and an unchanged existing user must be detected with a stable record anchor; Task 6 pins this in `rejectsCycleAcrossNewReplacedAndUnchangedUsers`.
- An invalid row must not hide actor self-demotion or final-administrator loss in otherwise resolvable rows, and no rejected evaluation may expose a proposal; Task 7 pins this in `aggregatesRowAndAdministratorIssuesWithoutReturningProposal`.

---

### Task 1: Define the immutable import boundary

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/userimport/ExistingEmailStrategy.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportMappings.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/ImportUserSnapshot.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/ImportTeamSnapshot.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/ImportJobRoleSnapshot.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportSnapshot.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportRequest.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportIssueCode.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportIssuePhase.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportField.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportIssue.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportBoundaryTests.java`
- Test support: `src/test/java/com/jm/simpleorgchart/userimport/UserImportFixtures.java`

**Interfaces:**
- Produces: `ExistingEmailStrategy { ERROR, REPLACE, SKIP }`.
- Produces: `UserImportMappings(String fullNameTemplate, String emailTemplate, String jobRoleNameTemplate, String managerEmailTemplate, String teamNameTemplate, String supplierNameTemplate, String isAdminColumn)`; the manager/team/supplier templates are nullable only to mean “mapping absent.”
- Produces: `ImportUserSnapshot(UUID id, String fullName, EmailAddress email, UUID managerId, UUID teamId, UUID jobRoleId, String supplierName, Set<UserRole> roles, UserOnboardingState onboardingState)`.
- Produces: `ImportTeamSnapshot(UUID id, String name, String colour)` and `ImportJobRoleSnapshot(UUID id, String name)`.
- Produces: `UserImportSnapshot(List<ImportUserSnapshot> users, List<ImportTeamSnapshot> teams, List<ImportJobRoleSnapshot> jobRoles)` with immutable copies and constructor validation for IDs, normalized unique emails/names, references, roles, and the rule that only `PROVISIONED` users may have a null job role.
- Produces: `UserImportRequest(byte[] csvBytes, UserImportMappings mappings, ExistingEmailStrategy existingEmailStrategy, UUID actorId, UserImportSnapshot snapshot)` as a final immutable class whose constructor and accessor defensively copy the byte array.
- Produces: `UserImportIssue(UserImportIssueCode code, UserImportIssuePhase phase, Long recordNumber, UserImportField field, String sourceHeader, String message)`; nullable location members mean the issue does not apply at that level. Expose `UserImportIssue.ORDER`, comparing phase declaration order, nullable record number with null first, nullable field declaration order with null first, then code declaration order.
- Produces: phases `FILE`, `MAPPING`, `ROW`, `PROPOSED_STATE` and fields `FULL_NAME`, `EMAIL`, `MANAGER_EMAIL`, `TEAM_NAME`, `JOB_ROLE_NAME`, `SUPPLIER_NAME`, `IS_ADMIN`.
- Produces these codes and fixed messages: `FILE_TOO_LARGE` / “CSV file must not exceed 5 MB”; `INVALID_UTF8` / “CSV file must be UTF-8”; `EMPTY_FILE` / “CSV file must contain a header row”; `MALFORMED_CSV` / “CSV file is malformed”; `TOO_MANY_ROWS` / “CSV file must not contain more than 1,000 data rows”; `NO_DATA_ROWS` / “CSV file must contain at least one data row”; `BLANK_HEADER` / “CSV headers must not be blank”; `DUPLICATE_HEADER` / “CSV headers must be unique ignoring case”; `INCONSISTENT_COLUMN_COUNT` / “CSV rows must match the header column count”; `MISSING_MAPPING` / “Required import mapping is missing”; `INVALID_TEMPLATE` / “Import mapping template is invalid”; `MAPPING_TOO_COMPLEX` / “Import mapping template is too complex”; `UNKNOWN_TEMPLATE_HEADER` / “Import mapping references an unknown header”; `UNKNOWN_DIRECT_COLUMN` / “Import mapping references an unknown direct column”; `REQUIRED_VALUE` / “Required import value is blank”; `VALUE_TOO_LONG` / “Import value exceeds the maximum length”; `INVALID_EMAIL` / “Import email value is invalid”; `INVALID_BOOLEAN` / “Administrator value must be true or false”; `DUPLICATE_CSV_EMAIL` / “Email appears more than once in the CSV”; `EXISTING_EMAIL_CONFLICT` / “Email already belongs to an existing user”; `MANAGER_NOT_FOUND` / “Manager email does not resolve to a user”; `SELF_MANAGER` / “A user cannot be their own manager”; `REPORTING_CYCLE` / “Reporting line would create a cycle”; `SELF_ADMIN_CHANGE_NOT_ALLOWED` / “An administrator cannot remove their own administrative access”; and `ADMINISTRATOR_REQUIRED` / “Import must leave at least one administrator”.

- [ ] **Step 1: Write failing boundary tests**

Add named tests asserting exact enum values, defensive copies for request bytes and every collection, stable value equality, accepted `PROVISIONED` users with null job roles, and constructor rejection of duplicate IDs/emails/catalogue keys, broken manager/team/job-role references, missing `USER`, null roles, non-provisioned null job roles, and an actor absent from the snapshot.

```java
@Test
void allowsOnlyProvisionedSnapshotUsersToLackAJobRole() {
    assertThatCode(() -> snapshotWith(provisionedUser(null))).doesNotThrowAnyException();
    assertThatThrownBy(() -> snapshotWith(completeUser(null)))
            .isInstanceOf(IllegalArgumentException.class);
}

@Test
void requestDefensivelyCopiesCsvBytes() {
    byte[] bytes = "email\n".getBytes(UTF_8);
    UserImportRequest request = requestWith(bytes);
    bytes[0] = 'X';
    byte[] returned = request.csvBytes();
    returned[0] = 'Y';
    assertThat(request.csvBytes()).containsExactly("email\n".getBytes(UTF_8));
}
```

- [ ] **Step 2: Run the focused test and verify it fails**

Run: `./mvnw -Dtest=UserImportBoundaryTests test -ntp`

Expected: FAIL because the `userimport` boundary types do not exist.

- [ ] **Step 3: Implement the boundary records, enums, and validated immutable containers**

Keep snapshot validation at construction so later stages can trust index uniqueness and references. Use the existing `EmailAddress`, `UserRole`, and `UserOnboardingState` domain types; do not accept JPA `User`, `Team`, or `JobRole` entities.

- [ ] **Step 4: Run the focused boundary tests**

Run: `./mvnw -Dtest=UserImportBoundaryTests test -ntp`

Expected: PASS.

- [ ] **Step 5: Commit the boundary**

```bash
git add src/main/java/com/jm/simpleorgchart/userimport src/test/java/com/jm/simpleorgchart/userimport
git commit -m "feat: define user import boundary"
```

### Task 2: Parse a strictly bounded CSV table

**Files:**
- Modify: `pom.xml`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/CsvImportParser.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/CsvParsingResult.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/ParsedCsv.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/CsvImportRow.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/CsvImportParserTests.java`

**Interfaces:**
- Consumes: `UserImportIssue`, its enums, and raw bytes from Task 1.
- Produces: package-private `CsvImportParser.parse(byte[] csvBytes) -> CsvParsingResult`.
- Produces: sealed package-private `CsvParsingResult` with `Parsed(ParsedCsv csv)` and `Rejected(List<UserImportIssue> issues)`.
- Produces: package-private `ParsedCsv(List<String> headers, List<CsvImportRow> rows)` and `CsvImportRow(long recordNumber, List<String> values)` with immutable copies.

- [ ] **Step 1: Add Apache Commons CSV and write failing parser tests**

Pin version `1.14.1`. Cover empty/missing/header-only input; strict UTF-8 and optional UTF-8 BOM; UTF-16 BOM rejection; exact 5,000,000/5,000,001-byte boundaries; comma delimiter; quotes, escaped quotes, LF/CRLF, and embedded newlines; malformed quoting; exactly 1,000/1,001 data records; normalized headers; case/whitespace duplicate headers; blank headers; blank lines; and short/long rows.

```java
@Test
void countsQuotedNewlinesAsOneLogicalRecord() {
    CsvParsingResult result = parser.parse(utf8("Name,Email\r\n\"Ada\r\nLovelace\",ada@example.com\r\n"));
    ParsedCsv csv = parsed(result);
    assertThat(csv.rows()).singleElement().satisfies(row -> {
        assertThat(row.recordNumber()).isEqualTo(2);
        assertThat(row.values()).containsExactly("Ada\r\nLovelace", "ada@example.com");
    });
}

@Test
void rejectsTheThousandAndFirstDataRecordInsteadOfTruncating() {
    assertThat(rejected(parser.parse(csvWithDataRows(1_001))))
            .extracting(UserImportIssue::code)
            .containsExactly(UserImportIssueCode.TOO_MANY_ROWS);
}
```

- [ ] **Step 2: Run the parser tests and verify red**

Run: `./mvnw -Dtest=CsvImportParserTests test -ntp`

Expected: FAIL because the parser types are absent.

- [ ] **Step 3: Implement strict decoding and structural parsing**

Check byte size before decode. Detect/remove only the UTF-8 BOM, use a reporting UTF-8 decoder, and configure a dedicated strict format derived from `CSVFormat.RFC4180`. Iterate to record 1,001 rather than using a truncating max-row feature. Convert every expected failure to fixed issue data and retain logical record numbers.

- [ ] **Step 4: Run parser and boundary tests**

Run: `./mvnw -Dtest=CsvImportParserTests,UserImportBoundaryTests test -ntp`

Expected: PASS.

- [ ] **Step 5: Commit the parser**

```bash
git add pom.xml src/main/java/com/jm/simpleorgchart/userimport src/test/java/com/jm/simpleorgchart/userimport
git commit -m "feat: parse bounded user import CSV"
```

### Task 3: Compile and safely render mapping templates

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/userimport/ImportTemplateCompiler.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/MappingCompilationResult.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/CompiledImportMappings.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/CompiledImportTemplate.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/RenderedFieldPolicy.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/TemplateRenderResult.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/ImportTemplateCompilerTests.java`

**Interfaces:**
- Consumes: `UserImportMappings`, normalized `ParsedCsv.headers()`, `CsvImportRow`, and issue types from Tasks 1–2.
- Produces: package-private `ImportTemplateCompiler.compile(UserImportMappings mappings, List<String> headers) -> MappingCompilationResult`.
- Produces: sealed `MappingCompilationResult` with `Compiled(CompiledImportMappings mappings)` and `Rejected(List<UserImportIssue> issues)`.
- Produces: `CompiledImportTemplate.render(CsvImportRow row, RenderedFieldPolicy policy) -> TemplateRenderResult`, where the policy supplies the normalized UTF-16 limit and outer-whitespace predicate and `Rendered(String value)` or `TooLong` prevents oversized allocation.
- Produces: package-private `RenderedFieldPolicy(int maximumCodeUnits, IntPredicate outerWhitespace)`; callers provide Java-strip, email-trim, or supplier whitespace semantics without duplicating template traversal.
- Produces: `CompiledImportMappings` accessors for six compiled optional/required templates and the direct `isAdmin` column index/header.

- [ ] **Step 1: Write failing compiler and renderer tests**

Cover `{First name} {Last name}`, literal-only segments, repeated references, case-insensitive lookup, stripped token names, `{{`/`}}`, absent optional mappings, all malformed brace forms, unknown headers, blank supplied templates, direct-column syntax rejection, the 1,000/1,001-code-unit boundary, and the 100/101-token boundary.

```java
@Test
void compilesLiteralAndHeaderTokensOnce() {
    CompiledImportTemplate template = compiled("{First name} {Last name}", headers("First name", "Last name"));
    assertThat(rendered(template.render(row("Ada", "Lovelace"), 200)))
            .isEqualTo("Ada Lovelace");
}

@Test
void boundsRenderedOutputBeforeConcatenationGrows() {
    CompiledImportTemplate template = compiled("{Large}{Large}{Large}", headers("Large"));
    assertThat(template.render(row("x".repeat(200)), javaStripPolicy(320)))
            .isInstanceOf(TemplateRenderResult.TooLong.class);
}
```

Also assert that a multi-megabyte whitespace-only cell rendered through a repeated-reference template
normalizes to an empty value without `TooLong`, while the same-size meaningful value returns `TooLong`.

- [ ] **Step 2: Run the template tests and verify red**

Run: `./mvnw -Dtest=ImportTemplateCompilerTests test -ntp`

Expected: FAIL because compilation and rendering types are absent.

- [ ] **Step 3: Implement token compilation and bounded rendering**

Represent literals and column positions as immutable package-private tokens. Accumulate independent mapping issues in target-field order. Render in a streaming pass that discards outer policy whitespace and buffers at most the normalized limit plus one UTF-16 code unit; never concatenate the raw repeated value. Make `isAdminColumn` a plain header lookup and reject braces rather than compiling it as a template.

- [ ] **Step 4: Run template and parser tests**

Run: `./mvnw -Dtest=ImportTemplateCompilerTests,CsvImportParserTests test -ntp`

Expected: PASS.

- [ ] **Step 5: Commit template support**

```bash
git add src/main/java/com/jm/simpleorgchart/userimport src/test/java/com/jm/simpleorgchart/userimport
git commit -m "feat: compile user import templates"
```

### Task 4: Classify conflicts and normalize applicable rows

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/user/SupplierNames.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/SupplierNamesTests.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/ImportRowProcessor.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/ProcessedImportRows.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/ImportCandidate.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/ImportRowProcessorTests.java`

**Interfaces:**
- Consumes: parsed rows, compiled mappings, `ExistingEmailStrategy`, and `UserImportSnapshot` from Tasks 1–3.
- Produces: public `SupplierNames.normalize(String value)`, `SupplierNames.MAX_LENGTH`, and `SupplierNames.isNormalizationWhitespace(int codePoint)` without changing existing normalization behaviour; the predicate lets bounded template rendering reuse the pinned character set.
- Produces: package-private `ImportRowProcessor.process(ParsedCsv csv, CompiledImportMappings mappings, ExistingEmailStrategy strategy, UserImportSnapshot snapshot) -> ProcessedImportRows`.
- Produces: `ProcessedImportRows(List<ImportCandidate> candidates, List<UserImportIssue> issues)`.
- Produces: `ImportCandidate(long recordNumber, UUID existingUserId, String fullName, EmailAddress email, EmailAddress managerEmail, String teamName, String jobRoleName, String supplierName, Set<UserRole> roles)`; `existingUserId` is non-null only for `REPLACE`.

- [ ] **Step 1: Write failing normalization and strategy tests**

Test full-name, email, optional manager/team/supplier, required job-role, exact 200/201 UTF-16-unit limits, strict boolean variants, and fixed field ordering. Prove Java-strip, email-trim, and pinned supplier outer-whitespace policies preserve internal characters and accept very large whitespace-only optional cells without materializing them. Add all three existing-email strategies, proving `ERROR` and `SKIP` stop after a valid identifying email and cannot create non-email issues.

Add a full email-classification pre-pass test: two case/whitespace variants matching one existing email receive one `DUPLICATE_CSV_EMAIL` issue each, neither becomes a candidate, and the result is identical under all strategies.

```java
@ParameterizedTest
@EnumSource(ExistingEmailStrategy.class)
void duplicateCsvIdentityPrecedesExistingEmailStrategy(ExistingEmailStrategy strategy) {
    ProcessedImportRows result = process(strategy,
            row(" Existing@Example.com ", "bad boolean"),
            row("existing@example.com", "true"));
    assertThat(result.candidates()).isEmpty();
    assertThat(result.issues()).extracting(UserImportIssue::code)
            .containsExactly(DUPLICATE_CSV_EMAIL, DUPLICATE_CSV_EMAIL);
}
```

- [ ] **Step 2: Run row and supplier tests and verify red**

Run: `./mvnw -Dtest=ImportRowProcessorTests,SupplierNamesTests test -ntp`

Expected: FAIL because the row processor does not exist and supplier normalization is not public.

- [ ] **Step 3: Expose the existing supplier normalizer and implement row processing**

Render/normalize all emails first, group valid normalized identities, exclude complete duplicate groups, then apply the existing-email strategy. Only fully field-valid create/replacement rows become candidates. Use `{USER}` or `{USER, ADMIN}` directly from the parsed boolean; never merge roles.

- [ ] **Step 4: Run row, mapping, and supplier tests**

Run: `./mvnw -Dtest=ImportRowProcessorTests,ImportTemplateCompilerTests,SupplierNamesTests test -ntp`

Expected: PASS with all pre-existing supplier cases unchanged.

- [ ] **Step 5: Commit row processing**

```bash
git add src/main/java/com/jm/simpleorgchart/user/SupplierNames.java src/main/java/com/jm/simpleorgchart/userimport src/test/java/com/jm/simpleorgchart/user/SupplierNamesTests.java src/test/java/com/jm/simpleorgchart/userimport
git commit -m "feat: normalize user import rows"
```

### Task 5: Resolve existing and proposed catalogues

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/userimport/TeamImportReference.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/JobRoleImportReference.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/ProposedTeam.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/ProposedJobRole.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/ResolvedImportCandidate.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/ResolvedImportCatalogues.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/ImportCatalogueResolver.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/ImportCatalogueResolverTests.java`

**Interfaces:**
- Consumes: valid `ImportCandidate` values and `UserImportSnapshot` from Tasks 1 and 4.
- Produces: sealed `TeamImportReference` with `Existing(UUID id)` and `Proposed(String normalizedKey)`, plus the equivalent `JobRoleImportReference`.
- Produces: `ProposedTeam(TeamImportReference.Proposed reference, String name, String colour, long sourceRecord)` and `ProposedJobRole(JobRoleImportReference.Proposed reference, String name, long sourceRecord)`.
- Produces: `ResolvedImportCandidate` carrying the candidate's normalized scalar fields, unresolved manager email, and resolved typed team/job-role references.
- Produces: package-private `ImportCatalogueResolver.resolve(List<ImportCandidate> candidates, UserImportSnapshot snapshot) -> ResolvedImportCatalogues` containing resolved candidates plus proposed teams and job roles.

- [ ] **Step 1: Write failing catalogue-resolution tests**

Assert existing case-insensitive names retain stored IDs/spelling/colour; first new applicable spelling establishes one proposal; later whitespace/case variants share its reference; candidate order is preserved; job roles and teams have independent key spaces; blank teams remain null; and every proposed team is exactly `#ffffff`.

```java
@Test
void firstApplicableSpellingCreatesOneSharedJobRoleProposal() {
    ResolvedImportCatalogues result = resolve(
            candidateAt(2, "Engineer"), candidateAt(3, " engineer "), candidateAt(4, "ENGINEER"));
    assertThat(result.proposedJobRoles()).singleElement()
            .extracting(ProposedJobRole::name)
            .isEqualTo("Engineer");
    assertThat(result.candidates()).extracting(ResolvedImportCandidate::jobRole)
            .containsOnly(result.proposedJobRoles().getFirst().reference());
}
```

- [ ] **Step 2: Run the catalogue tests and verify red**

Run: `./mvnw -Dtest=ImportCatalogueResolverTests test -ntp`

Expected: FAIL because catalogue proposal/reference types are absent.

- [ ] **Step 3: Implement deterministic catalogue resolution**

Index existing catalogues by stripped `Locale.ROOT` lowercase key, then process valid candidates in ascending logical record order using insertion-ordered maps. Do not allocate UUIDs or copy existing catalogue entries into proposed-create lists.

- [ ] **Step 4: Run catalogue and row tests**

Run: `./mvnw -Dtest=ImportCatalogueResolverTests,ImportRowProcessorTests test -ntp`

Expected: PASS.

- [ ] **Step 5: Commit catalogue resolution**

```bash
git add src/main/java/com/jm/simpleorgchart/userimport src/test/java/com/jm/simpleorgchart/userimport
git commit -m "feat: resolve import catalogues"
```

### Task 6: Assemble and validate the complete reporting state

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportReference.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/ProposedUser.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/ProposedOrganisation.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/ReportingResolution.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/ProposedStateAssembler.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/ProposedStateAssemblerTests.java`

**Interfaces:**
- Consumes: `ResolvedImportCatalogues` and `UserImportSnapshot` from Tasks 1 and 5.
- Produces: sealed `UserImportReference` with `Existing(UUID id)` and `Proposed(EmailAddress email)`.
- Produces: `ProposedUser(UserImportReference reference, Long sourceRecord, String fullName, EmailAddress email, UserImportReference manager, TeamImportReference team, JobRoleImportReference jobRole, String supplierName, Set<UserRole> roles, UserOnboardingState onboardingState)`; nullable source record identifies unchanged snapshot users, and only retained `PROVISIONED` users may have a null job role.
- Produces: `ProposedOrganisation(List<ProposedUser> users)` with immutable stable ordering and indexed lookup helpers that do not escape mutable maps.
- Produces: sealed `ReportingResolution` with `Resolved(ProposedOrganisation organisation)` and `Rejected(List<UserImportIssue> issues)`; unresolved manager data never becomes even an internal partial organisation.
- Produces: `ProposedStateAssembler.assemble(ResolvedImportCatalogues catalogues, UserImportSnapshot snapshot) -> ReportingResolution`.

- [ ] **Step 1: Write failing state-assembly and reporting tests**

Cover unchanged, replaced, and new user shapes; retained versus new onboarding state (`PROFILE_PENDING` for new users); managers appearing earlier/later; existing managers; blank managers; malformed manager emails already excluded upstream; missing managers; direct self-manager; deep acyclic chains; cycles wholly in CSV; and cycles crossing new, replaced, and unchanged users.

```java
@Test
void rejectsCycleAcrossNewReplacedAndUnchangedUsers() {
    ReportingResolution result = assemble(snapshotWithExistingChain(),
            replaceAt(2, "actor@example.com", "new@example.com"),
            createAt(3, "new@example.com", "unchanged@example.com"));
    assertThat(rejectedIssues(result)).extracting(UserImportIssue::code)
            .containsExactly(REPORTING_CYCLE);
    assertThat(rejectedIssues(result).getFirst().recordNumber()).isEqualTo(2L);
}
```

- [ ] **Step 2: Run proposed-state tests and verify red**

Run: `./mvnw -Dtest=ProposedStateAssemblerTests test -ntp`

Expected: FAIL because user references, proposal state, and reporting validation are absent.

- [ ] **Step 3: Implement complete user resolution and iterative graph validation**

Index every final user by normalized email before resolving manager emails so row order is irrelevant. Build replacements with retained IDs/onboarding state and new users with email references/`PROFILE_PENDING`. Validate the finished manager graph with an iterative path-state/colour algorithm, emitting one sanitized issue per distinct cycle at its lowest changed source record.

- [ ] **Step 4: Run state, catalogue, and row tests**

Run: `./mvnw -Dtest=ProposedStateAssemblerTests,ImportCatalogueResolverTests,ImportRowProcessorTests test -ntp`

Expected: PASS.

- [ ] **Step 5: Commit complete-state assembly**

```bash
git add src/main/java/com/jm/simpleorgchart/userimport src/test/java/com/jm/simpleorgchart/userimport
git commit -m "feat: resolve proposed reporting state"
```

### Task 7: Enforce administrator policy and expose the engine result

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportProposal.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/ImportEvaluation.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/AdministratorImportPolicy.java`
- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportEngine.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/AdministratorImportPolicyTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportEngineTests.java`

**Interfaces:**
- Consumes: every stage contract from Tasks 1–6.
- Produces: `UserImportProposal(ProposedOrganisation organisation, List<ProposedJobRole> newJobRoles, List<ProposedTeam> newTeams, List<ProposedUser> newUsers, List<ProposedUser> replacements)` with immutable copies and no unchanged users in write lists.
- Produces: sealed public `ImportEvaluation` with `Accepted(UserImportProposal proposal)` and `Rejected(List<UserImportIssue> issues)`; rejection cannot carry a proposal.
- Produces: package-private `AdministratorImportPolicy.validate(UUID actorId, UserImportSnapshot snapshot, List<ResolvedImportCandidate> candidates) -> List<UserImportIssue>`; it overlays candidate role sets on the snapshot independently of manager resolution and orders actor self-demotion before final-administrator retention.
- Produces: public stateless `UserImportEngine.evaluate(UserImportRequest request) -> ImportEvaluation`.

- [ ] **Step 1: Write failing administrator-policy tests**

Assert actor self-demotion is rejected even when another administrator remains; editing oneself while retaining `ADMIN` is allowed; another admin can be demoted when one remains; final-admin removal is rejected; new admins count; skipped/absent admins remain unchanged; and no rule silently changes roles.

- [ ] **Step 2: Write failing end-to-end engine tests**

Exercise the public engine only. Add one accepted CSV using combined-name/email templates, a forward manager, a new team, a case-variant shared new job role, and each conflict strategy. Assert the complete state and exact change-set order. Add rejection cases for each stage boundary and stable phase/record/field/code ordering. Evaluate semantically equal snapshots with reversed input-list order and assert identical proposal and issue ordering.

```java
@Test
void aggregatesRowAndAdministratorIssuesWithoutReturningProposal() {
    ImportEvaluation result = engine.evaluate(requestReplacingActorAndContainingInvalidRow());
    assertThat(result).isInstanceOfSatisfying(ImportEvaluation.Rejected.class, rejected ->
            assertThat(rejected.issues()).extracting(UserImportIssue::code)
                    .contains(INVALID_BOOLEAN, SELF_ADMIN_CHANGE_NOT_ALLOWED));
}

@Test
void equalInputsProduceEqualResultsWithoutMutation() {
    UserImportRequest request = completeRequest();
    byte[] before = request.csvBytes();
    assertThat(engine.evaluate(request)).isEqualTo(engine.evaluate(request));
    assertThat(request.csvBytes()).containsExactly(before);
}
```

- [ ] **Step 3: Run policy and engine tests and verify red**

Run: `./mvnw -Dtest=AdministratorImportPolicyTests,UserImportEngineTests test -ntp`

Expected: FAIL because policy, proposal, evaluation, and orchestration types are absent.

- [ ] **Step 4: Implement policy checks and pipeline orchestration**

Stop only when a stage cannot safely feed the next stage (file/header/mapping failures). Otherwise preserve accumulated issues while continuing with valid candidates and catalogue resolution; run reporting validation and the independent candidate-role administrator overlay even when the other produces issues. Sort once by the specified deterministic issue key. Return `Accepted` only when the complete issue list is empty and reporting resolution produced a complete organisation; derive new/replacement write lists from source record/existing reference without duplicating unchanged users.

- [ ] **Step 5: Run every import-engine test**

Run: `./mvnw -Dtest='com.jm.simpleorgchart.userimport.*Tests' test -ntp`

Expected: PASS.

- [ ] **Step 6: Verify the pure-core dependency boundary**

Run: `rg -n 'org\.springframework|jakarta\.persistence|Repository|JdbcTemplate|Clock|Random|Files\.|Path\.|UUID\.randomUUID' src/main/java/com/jm/simpleorgchart/userimport`

Expected: no output. Imports of immutable user-domain value types are allowed; JPA entities are not.

- [ ] **Step 7: Commit the complete engine**

```bash
git add src/main/java/com/jm/simpleorgchart/userimport src/test/java/com/jm/simpleorgchart/userimport
git commit -m "feat: validate complete user import proposals"
```

### Task 8: Run full regression and dependency verification

**Files:**
- Modify only if verification exposes an import-engine defect: files introduced or changed in Tasks 1–7

**Interfaces:**
- Consumes: the completed engine and all existing application behaviour.
- Produces: verified build evidence; no new production contract.

- [ ] **Step 1: Run the complete Maven verification suite**

Run: `./mvnw test -ntp`

Expected: BUILD SUCCESS with backend and frontend tests passing.

- [ ] **Step 2: Inspect the resolved dependency**

Run: `./mvnw dependency:tree -Dincludes=org.apache.commons:commons-csv -ntp`

Expected: exactly one direct `org.apache.commons:commons-csv:jar:1.14.1:compile` entry and no alternate Commons CSV version.

- [ ] **Step 3: Check formatting and scope**

Run: `git diff --check`

Expected: no whitespace errors.

Run: `git status --short`

Expected: only intentional import-engine changes, or a clean tree if every task commit is complete.

- [ ] **Step 4: Commit verification fixes only if needed**

```bash
git add pom.xml src/main/java/com/jm/simpleorgchart/user src/main/java/com/jm/simpleorgchart/userimport src/test/java/com/jm/simpleorgchart/user src/test/java/com/jm/simpleorgchart/userimport
git commit -m "fix: complete user import engine verification"
```

Skip this commit when verification required no changes.
