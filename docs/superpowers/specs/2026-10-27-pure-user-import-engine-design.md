# Pure User Import Engine Design

## Intent

Build a deterministic, side-effect-free engine that turns one bounded CSV file, a set of column
mappings, an existing organisation snapshot, and an existing-email conflict strategy into either a
fully resolved proposed organisation or a structured list of validation issues. The engine is the
functional core of a later import workflow: it decides what an import means and whether the complete
result is valid, without reading repositories, mutating entities, allocating persistent identifiers,
or writing any state.

This increment deliberately excludes the HTTP upload, preview UI, persistence transaction, and
concurrency/versioning protocol. Those consumers will be designed around the engine's explicit input
and output contracts later.

## Goals

- Parse standard quoted CSV with a focused, maintained dependency rather than custom quote handling.
- Enforce a strict UTF-8, comma-delimited, 5,000,000-byte, 1,000-data-record input contract.
- Compile mapping templates into validated literal and header-reference tokens before evaluating rows.
- Keep `isAdmin` as a direct source-column mapping with a strict case-insensitive boolean grammar.
- Normalise all identity, optional-value, and catalogue names before resolution.
- Resolve all applicable rows and the complete post-import organisation in memory, independent of row
  order except for the intentional first-new-catalogue-spelling rule.
- Support `ERROR`, `REPLACE`, and `SKIP` strategies for CSV emails already present in the snapshot.
- Create proposed job roles and teams missing from the snapshot, reusing a single proposed entry for
  case and surrounding-whitespace variants.
- Validate duplicate CSV emails, required values, lengths, booleans, manager references, self-management,
  reporting cycles, administrator retention, and administrator self-demotion.
- Return deterministic, structured, sanitized issues suitable for later API and UI presentation.
- Make the engine repeatable and heavily unit-testable without Spring, JPA, PostgreSQL, clocks, random
  values, or mocks.

## Non-goals

- Do not add an upload endpoint, multipart configuration, authorization rule, frontend, preview screen,
  or import-history model.
- Do not persist a successful proposal or define the later transaction that applies it.
- Do not allocate UUIDs for proposed users, teams, or job roles.
- Do not delete users or catalogue entries. Existing users absent from the CSV remain unchanged.
- Do not rename or recolour existing teams or rename existing job roles.
- Do not add global state versioning, optimistic concurrency tokens, snapshot freshness checks, locks,
  retries, or an import-specific database schema.
- Do not infer delimiters, encodings, headers, boolean synonyms, or fuzzy manager matches.
- Do not repair an invalid existing snapshot or silently promote an administrator.
- Do not expose raw row contents, email addresses, names, or template output in issue messages or logs.

## Constraints and Existing Behaviour

- The application runs Java 25 with Spring Boot 4.1.1 and Maven.
- `EmailAddress` trims, lowercases with `Locale.ROOT`, validates syntax, and defines the application's
  case-insensitive user identity.
- Every user has `USER`; `ADMIN` is the only additional role.
- Job roles are required for non-provisioned user details. Team, manager, and supplier name are optional.
- Team and job-role names are stored without surrounding whitespace and are unique ignoring case.
- New teams require a colour. The existing database and frontend default is white, `#ffffff`.
- Supplier names use the application's pinned ECMAScript-whitespace normalization, convert blank to
  `null`, and have a 200 UTF-16-code-unit maximum.
- Full names, team names, and job-role names have a 200 UTF-16-code-unit maximum. Emails have the
  existing `EmailAddress` 320-character and syntax contract.
- Existing application writes reject reporting cycles, removal of the final administrator, and an
  administrator demoting themself. Import evaluation must produce the same final-state policy result
  without calling the stateful write services.
- The snapshot supplied to the engine is trusted to describe one internally referential database
  read. The engine nevertheless evaluates the complete proposed reporting graph because replacements
  can make a previously valid graph invalid.

## Approaches Considered

### Chosen: explicit staged functional pipeline

Use immutable input, intermediate, issue, and proposal types. Evaluation proceeds through named
stages:

```text
bounded bytes
  -> decoded CSV table
  -> compiled mappings
  -> classified rows
  -> normalized applicable candidates
  -> catalogue and user resolution
  -> complete proposed organisation
  -> whole-state validation
  -> accepted proposal or rejected issues
```

Each stage consumes values and returns values. A stage may accumulate independent issues, but invalid
records do not leak placeholder values into later resolution. Phase ordering is therefore explicit,
reviewable, and directly testable. It also makes the deliberate row-order dependency for new
catalogue display names easy to isolate.

### Draft graph with reusable rule objects

An alternative was to build one mutable graph and pass it through independently registered
`ImportRule` objects. That could make adding many future rules convenient, but mutation and rule
ordering would be implicit, incomplete graph nodes would be easy to misuse, and tests would couple to
orchestration details. V1 has a bounded set of ordered transformations, so this machinery would add
complexity without improving the contract.

### Reuse stateful user and catalogue services

The engine could translate rows into existing service commands and attempt to reuse service
validation. This was rejected because the services read repositories, acquire database locks, mutate
managed entities, and validate one write at a time. They cannot resolve forward manager references or
prove a complete proposed state without side effects. The engine should share domain semantics and
value types where practical, not call stateful services.

## Public Boundary

Place the feature in `com.jm.simpleorgchart.userimport`; `import` itself cannot be used as a Java
package segment. The central API is a plain final class with no Spring annotation:

```java
public final class UserImportEngine {
    public ImportEvaluation evaluate(UserImportRequest request);
}
```

`UserImportRequest` contains:

- the CSV as a byte array;
- `UserImportMappings`;
- `ExistingEmailStrategy` (`ERROR`, `REPLACE`, or `SKIP`);
- the acting administrator's existing user ID; and
- an immutable `UserImportSnapshot`.

The request and all nested collections make defensive copies. Null top-level arguments, duplicate
snapshot IDs, broken snapshot references, a non-`PROVISIONED` snapshot user without a job role, or an
actor absent from the snapshot are programmer errors and fail construction rather than becoming CSV
issues. A `PROVISIONED` snapshot user may have no job role, matching the database constraint. CSV data
and mapping definitions are untrusted input and always produce a rejected evaluation instead of
escaping parser or validation exceptions.

`ImportEvaluation` is a sealed result with exactly two forms:

- `Accepted(UserImportProposal proposal)`; or
- `Rejected(List<UserImportIssue> issues)`.

There is no partially accepted proposal. Issues are non-empty on rejection and sorted deterministically.
Calling `evaluate` repeatedly with equal requests produces equal results and does not modify any request
object, snapshot object, or supplied byte array.

## Snapshot Contract

The engine consumes projections rather than JPA entities. This prevents lazy loading and accidental
entity mutation and keeps persistence concerns outside the core. The snapshot contains immutable
projections of:

- existing users: ID, full name, normalized email, nullable manager ID, nullable team ID, nullable job
  role ID, nullable supplier name, roles, and onboarding state;
- existing teams: ID, name, and colour; and
- existing job roles: ID and name.

Snapshot users are indexed by ID and normalized email. Catalogues are indexed by ID and by a name key
formed by removing surrounding Java whitespace and lowercasing with `Locale.ROOT`. The same catalogue
key algorithm is used for CSV-derived names. Existing catalogue entries always win over proposed ones
and retain their stored name and colour.

The engine does not depend on snapshot ordering. All output lists use documented stable ordering:
existing snapshot items by UUID, CSV-originated items by first applicable CSV record, and issues by
phase, record number, field order, then code.

## CSV Input Contract

### Byte size and encoding

- `5 MB` means exactly 5,000,000 raw bytes.
- Reject 5,000,001 bytes before decoding or parsing; accept exactly 5,000,000 when otherwise valid.
- Decode with a UTF-8 `CharsetDecoder` configured to report malformed and unmappable input.
- Accept and remove one optional leading UTF-8 BOM (`EF BB BF`). Reject UTF-16/UTF-32 BOMs and every
  non-UTF-8 byte sequence as `INVALID_UTF8`.
- An empty byte array or a file containing no header is invalid.

### Parser dependency and format

Add a direct Maven dependency on Apache Commons CSV 1.14.1. It is an Apache-licensed, actively
maintained CSV component, supports Java 8 and later, and provides the required RFC-style quoting and
strict header controls. The project already uses an Apache Commons component, so this follows the
local dependency style. Configure a dedicated format from `CSVFormat.RFC4180` with:

- delimiter `,`;
- quote character `"` and doubled-quote escaping;
- empty lines retained rather than silently discarded;
- missing header names disallowed;
- duplicate headers disallowed; and
- lenient EOF and trailing-data compatibility disabled.

Do not use `setMaxRows(1000)` as the enforcement mechanism because silently stopping at a limit cannot
prove that the file did not contain more records. Iterate at most 1,001 data records and reject the
file as soon as record 1,001 is observed. The header does not count toward this limit. Quoted embedded
newlines remain part of one logical data record.

### Headers and records

- The first logical record is the one required header record.
- Normalize each header by removing surrounding Java whitespace; preserve its remaining spelling.
- Reject blank headers.
- Reject headers that collide case-insensitively after normalization. Thus `Email`, ` email `, and
  `EMAIL` cannot coexist.
- Resolve template header references case-insensitively against the normalized headers.
- Allow unreferenced source columns; mappings, not a fixed import schema, decide which columns matter.
- Require at least one data record.
- Require every data record to contain exactly the header's number of fields. A blank line is a data
  record and will normally fail required-field or column-count validation rather than disappear.
- Report logical CSV record numbers, with the header as record 1 and the first data record as record 2.
  Do not call these physical line numbers because a quoted value may span lines.

Malformed quoting, unexpected input after a closing quote, parser I/O failures over the in-memory
reader, or any other Commons CSV parse exception becomes one sanitized `MALFORMED_CSV` issue. No
library exception or partial table escapes the boundary.

## Mapping and Template Contract

`UserImportMappings` defines required templates for:

- `fullName`;
- `email`;
- `jobRoleName`;

and optional templates for:

- `managerEmail`;
- `teamName`; and
- `supplierName`.

It also defines required `isAdminColumn`, which is a direct header name rather than a template. An
absent optional mapping produces `null` for every row. A supplied mapping must be nonblank and valid;
an empty template is not another spelling of an absent mapping.

Compile every template once after header validation. A supplied template or direct-column name may
contain at most 1,000 UTF-16 code units, and one template may compile to at most 100 total tokens.
Longer or more complex definitions produce `MAPPING_TOO_COMPLEX`. These are defensive resource limits,
not field-length rules; rendered values still use their smaller target-specific limits below.

The grammar contains:

- literal text;
- `{Header name}` for a column-reference token;
- `{{` for a literal `{`; and
- `}}` for a literal `}`.

The text inside a reference is stripped and resolved case-insensitively against normalized headers.
Empty references, unknown headers, lone closing braces, unmatched opening braces, and nested braces are
mapping issues. Compilation yields an immutable token list of literals and integer column positions;
row rendering performs only indexed lookup and normalization-aware bounded concatenation. The renderer
streams literals and referenced cells through the target field's existing outer-whitespace policy,
discards leading and trailing normalization whitespace, preserves internal whitespace, and retains at
most one more normalized UTF-16 code unit than that field permits. It can therefore normalize an
arbitrarily large whitespace-only optional value to `null` without materializing template amplification,
while a genuinely overlong normalized value produces `VALUE_TOO_LONG`. A header may be referenced more
than once and multiple headers may appear in one template. For example, `{First name} {Last name}`
renders the two cell values separated by one literal space.

`isAdminColumn` is compiled directly to one column position. It cannot contain literals, braces, or a
default value. After removing surrounding Java whitespace, its row value must equal `true` or `false`
case-insensitively. `True`, `TRUE`, and other case variants are valid; blank, `yes`, `no`, `1`, and `0`
are invalid.

## Row Classification and Conflict Strategies

Email rendering and normalization happens first for every structurally valid CSV data record because
email is needed for CSV duplicate detection and existing-user classification. Invalid or blank emails
produce a field issue and cannot participate in later resolution.

Two or more CSV records with the same normalized email are always invalid, regardless of conflict
strategy. Detect duplicate groups in a complete email-classification pre-pass, emit one
`DUPLICATE_CSV_EMAIL` issue on every record in the group, and exclude every record in the group from
catalogue precedence and proposed-state validation. This validation is about duplicates inside the
file; the selected strategy applies only to matches in the existing snapshot.

For a unique, valid CSV email already in the snapshot:

- `ERROR` emits `EXISTING_EMAIL_CONFLICT` and stops evaluating that record;
- `REPLACE` evaluates the remaining mappings and proposes replacement details for the same existing
  user ID; and
- `SKIP` stops evaluating that record without an issue.

An `ERROR` or `SKIP` record cannot create a proposed catalogue entry, contribute a manager edge, or
produce errors from unused non-email fields. Global byte, CSV structure, header, template, and
duplicate-CSV-email checks still apply. This makes `SKIP` genuinely ignore the conflicting payload
after it has safely identified the user.

A unique valid email absent from the snapshot is an applicable create record under every strategy.
Existing users absent from the CSV and existing users reached by `SKIP` remain unchanged in the final
state.

## Field Normalization and Validation

Applicable create and replacement records use target-specific normalization:

- `fullName`: remove surrounding Java whitespace, require nonblank, preserve internal characters, and
  enforce at most 200 UTF-16 code units;
- `email`: use `EmailAddress.of`, retaining its trim, lowercase, length, and syntax contract;
- `managerEmail`: remove surrounding Java whitespace; blank becomes `null`; nonblank must satisfy
  `EmailAddress.of`;
- `jobRoleName`: remove surrounding Java whitespace, require nonblank, and enforce at most 200 UTF-16
  code units;
- `teamName`: remove surrounding Java whitespace; blank becomes `null`; nonblank is limited to 200
  UTF-16 code units;
- `supplierName`: apply the existing pinned `SupplierNames` normalization exactly, including blank to
  `null` and its 200 UTF-16-code-unit maximum; and
- `isAdmin`: apply the strict boolean grammar above.

This may require moving the existing supplier normalization into a reusable public domain value or
focused normalizer while preserving all current API and persistence behaviour. Do not create a second
almost-equivalent whitespace definition inside the import package.

Every proposed user's roles are `{USER}` when `isAdmin` is false and `{USER, ADMIN}` when it is true.
For `REPLACE`, the CSV therefore replaces the existing role set rather than merging it. This is what
makes administrator-retention and self-demotion checks necessary.

Invalid fields on one applicable record do not prevent independent fields and records from being
checked, but that record is excluded from catalogue precedence, manager resolution, and the final
proposal. This avoids inventing partially valid users. Validation order and issue ordering are fixed
so repeated evaluation produces the same diagnostics.

## Catalogue Resolution

Resolve job roles and teams only from fully field-valid applicable records, in ascending CSV record
order.

For each nonblank name:

1. Compute its stripped, lowercase catalogue key.
2. If the key matches an existing snapshot entry, reference that entry and retain its persisted
   spelling and, for a team, colour.
3. Otherwise, if the key already has a proposed entry, reference that proposal.
4. Otherwise, create one proposal-local catalogue entry whose display name is the current row's
   stripped spelling.

Thus the first applicable occurrence of `Engineer` creates that spelling and later `engineer` or
` ENGINEER ` values reference it. CSV rows never produce parallel catalogue entries for these
variants. Skipped and conflict-error rows do not establish precedence.

Every proposed team uses the product default colour `#ffffff`. No team-colour mapping exists in V1.
An existing team always retains its current colour. Catalogue proposal references are typed values,
not fabricated UUIDs; the later persistence layer will map them to persistent IDs.

## Complete Proposed State

After row and catalogue resolution, build one immutable `ProposedOrganisation` containing every
existing user plus every valid create/replacement:

- unchanged existing users retain their IDs and complete existing details, including a nullable job
  role only when their retained onboarding state is `PROVISIONED`;
- replacements retain the existing user ID and onboarding state while using all CSV-derived editable
  details;
- new users have `PROFILE_PENDING`, matching `User.create`, and use a proposal-local identity based on
  their normalized email and source record rather than a UUID; and
- catalogue and manager relationships use typed references capable of addressing existing and
  proposal-local objects.

The accepted `UserImportProposal` contains both:

- this complete validated proposed organisation, useful for preview and deterministic verification;
  and
- an explicit change set: proposed job roles, proposed teams, new users, and existing-user
  replacements.

Unchanged users and catalogues are not repeated as writes in the change set. No proposal contains
repository interfaces, JPA entities, callbacks, lazy values, clocks, random suppliers, or mutation
methods.

## Manager Resolution and Reporting Validation

A blank normalized `managerEmail` means no manager. A nonblank value resolves by normalized email
against the complete proposed user set, including:

- unchanged existing users;
- existing users replaced by applicable CSV rows; and
- new users from earlier or later CSV records.

Row order therefore does not constrain reporting lines. A nonblank manager with no unique proposed
user produces `MANAGER_NOT_FOUND`. A user's manager resolving to the same proposed identity produces
`SELF_MANAGER`.

Once all resolvable edges are present, validate the complete reporting graph with a linear-time colour
or iterative path-state traversal. Reject every detected cycle, including one created by multiple CSV
rows, one involving an unchanged existing user, or a replacement attached to an already invalid
branch. Emit one deterministic `REPORTING_CYCLE` issue per distinct detected cycle, anchored to the
lowest CSV record participating in the change when possible; otherwise emit a proposal-level issue.
Do not include the cycle path or user identities in the public message.

The pure engine performs no database advisory locking. Concurrency protection belongs to the future
proposal-application boundary, not evaluation of an immutable snapshot.

## Administrator Policies

The acting administrator ID is required input so the engine can apply the existing self-action rule.

- If a `REPLACE` record targets the actor, the existing actor has `ADMIN`, and the row has
  `isAdmin=false`, emit `SELF_ADMIN_CHANGE_NOT_ALLOWED` even when another administrator would remain.
- After applying every otherwise valid create and replacement, the complete proposed state must
  contain at least one administrator. Otherwise emit `ADMINISTRATOR_REQUIRED`.
- `SKIP` cannot demote anyone. Existing administrators absent from the CSV remain administrators.
- The engine never silently promotes a user and never treats `USER` as optional.

Self-demotion is checked before the final administrator count so the actor receives the more specific
policy issue. Independent applicable rows may still contribute their own issues. An accepted proposal
necessarily satisfies both rules.

## Issue Model and Failure Boundaries

`UserImportIssue` contains:

- a stable `UserImportIssueCode` enum;
- issue phase (`FILE`, `MAPPING`, `ROW`, or `PROPOSED_STATE`);
- nullable logical CSV record number;
- nullable target field enum;
- nullable normalized source-header name when it helps locate a mapping problem; and
- a fixed sanitized message selected from the issue code.

The initial code set covers at least:

- `FILE_TOO_LARGE`, `INVALID_UTF8`, `EMPTY_FILE`, `MALFORMED_CSV`, `TOO_MANY_ROWS`,
  `NO_DATA_ROWS`, `BLANK_HEADER`, `DUPLICATE_HEADER`, and `INCONSISTENT_COLUMN_COUNT`;
- `MISSING_MAPPING`, `INVALID_TEMPLATE`, `MAPPING_TOO_COMPLEX`, `UNKNOWN_TEMPLATE_HEADER`, and
  `UNKNOWN_DIRECT_COLUMN`;
- `REQUIRED_VALUE`, `VALUE_TOO_LONG`, `INVALID_EMAIL`, `INVALID_BOOLEAN`,
  `DUPLICATE_CSV_EMAIL`, and `EXISTING_EMAIL_CONFLICT`; and
- `MANAGER_NOT_FOUND`, `SELF_MANAGER`, `REPORTING_CYCLE`,
  `SELF_ADMIN_CHANGE_NOT_ALLOWED`, and `ADMINISTRATOR_REQUIRED`.

File failures that prevent a trustworthy table (`FILE_TOO_LARGE`, `INVALID_UTF8`, empty input, or
malformed CSV) stop later phases. Header failures prevent mapping compilation. Mapping failures prevent
row rendering. Once rows are safely renderable, the engine accumulates independent row and state
issues where doing so cannot rely on fabricated values. This produces useful diagnostics without
pretending that an invalid partial proposal is meaningful.

Expected import rejection is data, not an exception. Unexpected programming failures remain ordinary
exceptions so defects are not mislabeled as bad CSV.

## Security, Privacy, Performance, and Operability

CSV and mapping definitions are untrusted input. Byte and record limits bound memory and CPU before
whole-state work begins. At most 1,000 CSV records plus the supplied existing snapshot are held in
memory. Parsing, indexing, catalogue grouping, manager resolution, and graph validation are linear in
input bytes and proposed organisation size, apart from bounded string/template work.

Template compilation prevents repeated header lookup and makes malformed syntax fail before row data
is processed. Rendering must not evaluate expressions, invoke methods, substitute environment
variables, perform regex replacement, or interpret CSV contents as template syntax.

The engine itself does not log. Public issues identify record and target field but do not repeat cell
contents or email addresses. A later HTTP adapter may record aggregate issue codes and counts but must
not log uploaded content or proposals by default.

The Commons CSV dependency is pinned directly in `pom.xml`; dependency-update tooling can upgrade it
deliberately. Its Apache License 2.0 is compatible with the existing project. No runtime service,
network call, configuration property, or health check is introduced.

## Testing Strategy

Use focused JUnit tests through the engine and small package-private pure components where a failure
would otherwise be difficult to localize. Prefer explicit CSV strings converted to UTF-8 and immutable
snapshot builders over mocks.

### CSV and resource-boundary tests

- Exact 5,000,000-byte acceptance and 5,000,001-byte rejection without parser invocation.
- Empty file, missing header, header-only file, optional UTF-8 BOM, malformed UTF-8, and UTF-16 BOM.
- Quoted commas, doubled quotes, CRLF/LF records, and quoted embedded newlines.
- Malformed/unclosed quotes and trailing junk after a closing quote.
- Comma-only behaviour, including a semicolon-delimited file failing the declared mapping/header
  contract rather than being auto-detected.
- Exactly 1,000 data records accepted and record 1,001 rejected.
- Too few and too many columns, blank lines, blank headers, whitespace-padded headers, and duplicate
  case/whitespace header variants.

### Template and mapping tests

- Literal-only fragments combined with one or multiple header references.
- Repeated references, case-insensitive header resolution, normalized header whitespace, and
  `{{`/`}}` literal braces.
- Missing required mappings and unknown direct `isAdmin` columns.
- Empty references, unknown headers, unmatched/lone/nested braces, and blank supplied templates.
- The 1,000-code-unit and 100-token mapping boundaries, including bounded rendering of a repeatedly
  referenced large source cell.
- A direct `isAdmin` mapping cannot contain template syntax.

### Row and strategy tests

- Required/optional normalization and exact 200/201 UTF-16-unit boundaries.
- Email trim/lowercase/syntax parity with `EmailAddress`.
- Every case variant of `true` and `false`, plus rejection of blank, numeric, and yes/no values.
- Duplicate normalized CSV emails under every strategy, including case and surrounding whitespace;
  every member is marked and no member contributes a proposal or catalogue precedent.
- `ERROR` rejects an existing email and ignores that row's other fields.
- `REPLACE` retains the user ID and replaces all editable fields and roles.
- `SKIP` validates only the identifying email and contributes no other issue, catalogue, or edge.
- Existing users absent from the file remain unchanged; no deletion appears in the change set.

### Catalogue tests

- Existing case-insensitive match retains stored spelling, ID, and team colour.
- First applicable new spelling wins and later case/whitespace variants share its typed reference.
- A skipped or conflict-error row cannot establish catalogue precedence.
- Every new team receives exactly `#ffffff`; no existing team is recoloured.
- Blank optional team resolves to no team; blank and overlong required job roles fail.

### Complete-state tests

- Managers resolve to unchanged existing users and to CSV users both before and after the report row.
- Blank manager, malformed manager email, missing manager, and self-manager behaviour.
- Deep acyclic trees; two-user and longer CSV-created cycles; cycles crossing replaced and unchanged
  users; and a pre-existing invalid branch reached by a replacement.
- New admins, safe replacement of another admin, final-admin removal, and actor self-demotion even when
  another admin remains.
- Mixed valid and invalid rows produce complete, stable issue ordering but never a partial accepted
  proposal.

### Purity and determinism tests

- Equal inputs produce equal accepted proposals and equal rejected issue lists.
- Input arrays and collections are defensively copied and remain unchanged.
- Snapshot iteration order does not change resolution, proposal ordering, or diagnostics.
- The engine package has no Spring component, repository, JPA entity, clock, random, filesystem, or
  network dependency.

Run focused engine tests during development, then the complete Maven test suite and `git diff --check`.
No PostgreSQL or Spring context is required for the engine tests; existing application tests provide
regression coverage for the domain semantics it mirrors.

## Documentation, Delivery, and Future Integration

This increment adds the engine, dependency, and tests only. Document the internal contract near the
package or in the README once a public import endpoint exists; do not document a user-facing workflow
that cannot yet be invoked.

The future imperative shell will be responsible for authorization, multipart limits, loading a
consistent snapshot, calling the engine, previewing issues/proposals, allocating IDs, applying one
accepted change set transactionally, protecting against concurrent changes, and translating issues
to an API response. That design may introduce snapshot/version checks, but none belong in this pure
engine increment.

Rollback is removal of the unused engine package, its tests, and the direct Commons CSV dependency.
Because this design changes no endpoint, schema, or persisted state, it needs no feature flag,
migration, backfill, staged rollout, or operational recovery procedure.

## Decisions Made During Design

- Existing-email conflicts use an explicit input strategy: `ERROR`, `REPLACE`, or `SKIP`.
- Duplicate normalized emails inside the CSV are always errors.
- `SKIP` evaluates only enough of a conflicting row to establish its email identity.
- Imports are additive/upsert-only; absent existing users are retained.
- Missing teams and job roles are proposed automatically; the first applicable CSV spelling wins.
- Missing teams use the existing white default, `#ffffff`.
- Templates use literal text and `{Header}` tokens; doubled braces escape literal braces.
- `isAdmin` remains a direct column and accepts only case-insensitive `true` or `false`.
- Blank manager output means no manager; nonblank values resolve by email against the complete
  proposed state regardless of row order.
- The selected architecture is an explicit staged functional pipeline.

## References

- [Apache Commons CSV project](https://commons.apache.org/proper/commons-csv/)
- [Apache Commons CSV 1.14.1 download](https://commons.apache.org/proper/commons-csv/download_csv.cgi)
- [Apache Commons CSV format documentation](https://commons.apache.org/proper/commons-csv/apidocs/org/apache/commons/csv/CSVFormat.html)

## Current disposition

The pure engine remains the functional core of the import feature. Its future imperative shell was subsequently delivered through the session-scoped preview, revision, atomic confirmation, draft workflow, review API, and browser wizard plans. The current authorized multipart, draft, preview, revalidation, confirmation, concurrency, and receipt-replay contracts are documented in the root [User Import API](../../../README.md#user-import-api); the future-work text above is retained as the boundary of the engine-only increment rather than an outstanding integration plan.
