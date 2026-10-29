# Session-Scoped Import Preview APIs Design

## Intent

Add authenticated administrator APIs that turn an uploaded CSV and import settings into one
immutable, session-scoped preview. A preview explains what every safely interpretable row would do,
which existing fields would be overwritten, and why the import cannot be confirmed when it is
invalid or stale. It is ephemeral workflow state, not import history.

The server retains a parsed table and the submitted settings so a stale preview can be revalidated
against the latest organisation. It never retains the uploaded raw CSV bytes after parsing.

## Goals

- Let an administrator declare whether the first CSV record is a header or data record with
  `FirstRow.HEADER` or `FirstRow.DATA`.
- Let mappings reference a normalized header by `{Header name}` or a one-based column position by
  `#{n}`. A header literally named `#2` remains addressable as `{#2}`.
- Create and retain invalid previews, including useful row results whenever parsing and mapping made
  row interpretation safe.
- Return a preview ID, HTTP ETag, row results, structured errors, field-level overwrite markers,
  confirmability, revalidatability, and deterministic summary counts.
- Keep at most one preview per authenticated HTTP session. Upload or revalidation atomically replaces
  the previous preview, and old IDs become unavailable.
- Capture a coherent organisation snapshot and revision without holding the global organisation lock
  during CSV evaluation.
- Keep a stale preview viewable but non-confirmable, and let the administrator revalidate it into a
  new preview against the latest organisation state.
- Preserve the pure, deterministic character of the existing import engine.

## Non-goals

- Do not add confirmation or persistence of an accepted proposal in this increment.
- Do not add a frontend import workflow.
- Do not retain import history, raw CSV bytes, multipart bodies, or uploaded filenames.
- Do not persist previews in PostgreSQL or share them between application nodes.
- Do not make previews survive logout, HTTP-session expiry, application restart, or node loss.
- Do not make revalidation mutate a preview or reuse its ID or ETag.
- Do not infer delimiters, encodings, header presence, or zero-based column positions.
- Do not expose preview existence across sessions or users.

## Existing Foundations and Constraints

- `UserImportEngine` already implements the pure import semantics, but it accepts raw bytes and
  returns either a complete `UserImportProposal` or issues. It does not retain row classifications
  for skipped or invalid rows.
- `CsvImportParser` enforces strict UTF-8, comma-delimited RFC-style CSV, a 5,000,000-byte maximum,
  and at most 1,000 data records. It currently always consumes the first record as a header.
- Mapping templates currently support named `{Header}` references only, and `isAdminColumn` is a
  direct named-header mapping.
- The `application_setup` singleton owns a monotonically increasing `organisation_revision`.
  Production organisation writes serialize through its pessimistic lock and advance the revision
  once per changing transaction.
- Preview evaluation can contain personal data, so logs and error messages must not contain raw cell
  values, names, email addresses, templates, or parsed rows.
- The application uses servlet-backed OIDC authentication and ordinary in-memory HTTP sessions in v1.

## Agreed Input Semantics

### First record mode

Add:

```java
public enum FirstRowType {
    HEADER,
    DATA
}
```

`HEADER` consumes the first logical CSV record as the header record. Data record numbers retain the
existing Commons CSV logical record numbers, so the first data record is record `2`. Headers are
stripped, must be nonblank, and must be unique under the existing case-insensitive normalized-header
rules.

`DATA` treats the first logical record as data. Its width establishes the table's column count, every
following record must have the same width, and the first data record is record `1`. Header-specific
blank and duplicate checks do not apply. An empty file and a file with no data records remain invalid.
Rename the existing empty-file message to the mode-neutral `CSV file must contain at least one record`;
`NO_DATA_ROWS` continues to describe a `HEADER` file containing only its header.

The 1,000-record limit counts data records in both modes. In `HEADER` mode it excludes the header; in
`DATA` mode it includes the first record.

### Mapping reference grammar

Templates support both reference forms:

- `{Email}`: a named reference resolved case-insensitively against normalized headers;
- `#{2}`: a one-based positional reference to the second column.

The existing `{{` and `}}` literal-brace escapes remain unchanged. `#{` begins a positional token only
when it occurs outside a named-reference token; `{#2}` is therefore the named header `#2`, not a
positional reference. A positional token must contain only the canonical decimal spelling of a
positive integer: no sign, whitespace, leading zero, decimal point, or overflow is accepted.
`#{1}` is the first column. A syntactically valid position beyond the parsed table width produces a
structured mapping issue.

In `HEADER` mode, named and positional references may be mixed in one template. In `DATA` mode, every
named reference is rejected as a mapping issue; only positional references are valid.

The direct `isAdminColumn` setting accepts either a normalized header name in `HEADER` mode or one
complete positional reference such as `#{7}` in either mode. It is not a general template. In
`DATA` mode a non-positional value is a mapping issue.

Add distinct issue codes for invalid positional syntax, an out-of-range position, and a named
reference in `DATA` mode. Issues continue to use fixed sanitized messages.

## Approaches Considered

### Chosen: extend the pure staged pipeline and store an immutable session value

Separate structural parsing from organisation-dependent evaluation. Parsing yields an immutable
`ParsedImportSource` containing `FirstRow`, the optional normalized headers, the table width, and
immutable data rows. Mapping compilation and evaluation consume that source and return a richer
preview evaluation containing all safe row results, issues, and an optional complete proposal.

The web application stores one immutable preview value in the HTTP session. It contains the parsed
source when parsing succeeded, the submitted mappings and conflict policy, the captured organisation
revision, the evaluation, and generated preview identity. Revalidation uses the stored source and
settings with a fresh snapshot and creates a completely new stored value.

This approach keeps one source of truth for import semantics, supports revalidation without raw bytes,
and retains the side-effect-free engine boundary.

### Keep the engine unchanged and reconstruct preview details in a web adapter

This would minimize changes to `UserImportEngine`, but the adapter would need to repeat conflict
classification, skipped-row tracking, overwrite comparison, and partial-error behavior hidden inside
the engine. Confirmation could then disagree with preview. The duplication is not justified.

### Persist previews in PostgreSQL

Database persistence would support restarts and multiple nodes, but requires a schema, retention and
cleanup rules, data-at-rest decisions, and multi-session behavior. Those costs work against the agreed
ephemeral v1 lifecycle and can be revisited if deployment topology requires them.

## Pure Import Pipeline

Refactor the existing boundary into two commands:

```java
public ImportParsingResult parse(byte[] csvBytes, FirstRow firstRow);

public UserImportPreviewEvaluation evaluate(
        ParsedImportSource source,
        UserImportMappings mappings,
        ExistingEmailStrategy existingEmailStrategy,
        UUID actorId,
        UserImportSnapshot snapshot);
```

The exact class split may follow current package conventions, but parsing must no longer be hidden
inside the organisation-dependent evaluation. The byte-array parameter remains defensively copied or
consumed only within the parsing call; neither result type contains it.

`ImportParsingResult` has:

- `Parsed(ParsedImportSource source)`; or
- `Rejected(List<UserImportIssue> issues)`.

`UserImportPreviewEvaluation` contains:

- deterministic row results in input record order;
- all deterministic issues in `UserImportIssue.ORDER`;
- proposed new teams and job roles derived from safe applicable rows;
- an optional complete `UserImportProposal`, present only when there are no issues; and
- summary data derived from the preceding values rather than independently accumulated counters.

Evaluation must continue after independent row errors. An unsafe row is excluded from catalogue and
whole-state construction, while other safe rows continue through resolution. Whole-state errors such
as reporting cycles or administrator retention invalidate the preview without discarding the safe row
projections. File-level parsing rejection and mapping-compilation rejection return no row results,
because the server cannot safely interpret row meaning. A parsed source may still be retained after a
mapping rejection, so the preview remains revalidatable even though revalidation will reproduce the
mapping error until a new upload/settings submission is made.

### Row results

Each safely interpreted data record produces exactly one row result with:

- logical `recordNumber`;
- `action`: `CREATE`, `REPLACE`, `SKIP`, or `INVALID`;
- normalized submitted values for fields that were successfully interpreted;
- the existing user ID for `REPLACE` or `SKIP`, when applicable;
- field-level `overwriteFields` for `REPLACE`; and
- the issue codes associated with that record, while the complete issue objects remain in the
  response's top-level error list.

The public row shape is:

```text
recordNumber
action
existingUserId
values {
  fullName
  email
  managerEmail
  teamName
  jobRoleName
  supplierName
  isAdmin
}
overwriteFields[]
errorCodes[]
```

The values are normalized submitted projections, not resolved database IDs or catalogue objects.
Nullable optional fields and unsuccessfully interpreted fields are JSON `null`. For a fully evaluated
`CREATE` or `REPLACE`, all required values are present. For a field-invalid row, successfully
interpreted sibling fields remain visible and failed fields are null. `errorCodes` uses the same
deterministic relative ordering as the corresponding top-level issues.

Preserve the existing conflict-classification short circuits. After a valid identifying email:

- `SKIP` does not render or validate any remaining mapped field, returns `SKIP`, the matching
  `existingUserId`, and only the normalized email in `values`;
- `ERROR` does not render or validate remaining fields, returns `INVALID`, the matching
  `existingUserId`, normalized email, and `EXISTING_EMAIL_CONFLICT`; and
- every row in a duplicate-email group returns `INVALID` with normalized email and
  `DUPLICATE_CSV_EMAIL`; no remaining field is rendered and no existing-user classification is
  exposed for that row.

Thus an invalid administrator cell on a `SKIP` row is deliberately ignored, matching the import
engine's existing meaning of `SKIP` rather than turning that row invalid.

`SKIP` is a successful classification, not an error. `ERROR` conflict policy produces an `INVALID`
row with `EXISTING_EMAIL_CONFLICT`. A row with any field or row issue is `INVALID`. A later
whole-state error marks the entire preview non-confirmable; only a row named by that issue is changed
to `INVALID`. A global issue with no record leaves row actions intact while still invalidating the
preview.

### Overwrite fields

For a `REPLACE` row, compare the normalized proposed user with the matching snapshot user and return
only fields whose effective values differ. The public enum is:

```text
FULL_NAME, EMAIL, MANAGER, TEAM, JOB_ROLE, SUPPLIER_NAME, ADMINISTRATOR
```

`ADMINISTRATOR` compares effective membership of the `ADMIN` role; the mandatory `USER` role is not
presented as an overwrite field. References compare by resolved identity, not display spelling. A
replacement with an empty overwrite list remains `REPLACE`, because the selected policy still targets
the existing record.

## Coherent Organisation Snapshots

Add a repository-backed snapshot reader. In one short transaction it:

1. obtains a shared/pessimistic read lock on the `application_setup` singleton that conflicts with
   the exclusive lock used by organisation writers;
2. reads the current non-negative organisation revision;
3. reads users, teams, and job roles into immutable import projections; and
4. releases the transaction and lock.

Because every organisation writer takes the singleton's exclusive lock before mutation, the copied
entities and captured revision describe one coherent committed state. Pure CSV evaluation occurs only
after this transaction ends, so parsing and evaluation never hold the global organisation lock.

If the local JPA/PostgreSQL combination cannot express a suitable shared lock consistently, using the
existing exclusive singleton lock for this brief snapshot-copy transaction is acceptable. Do not hold
it during template compilation or row evaluation.

## Session Model and Lifecycle

Use Spring MVC's standard servlet-session integration and the container-provided `HttpSession`. Spring
Security and the servlet container continue to own session creation, `JSESSIONID`, expiry, logout
invalidation, and request-to-session isolation. Do not introduce a custom session identifier, cookie,
registry, expiry scheduler, or lifecycle implementation.

Use a Spring `@SessionScope` component as the small application wrapper around one private, namespaced
session attribute. It performs only typed current-preview lookup and atomic replacement; it is not a
session manager, and Spring creates and destroys its scoped target with the standard `HttpSession`.
This keeps servlet details out of the import orchestration code. Do not put preview fields into the
authentication principal. The stored immutable value includes:

- preview UUID;
- parsed source when structural parsing succeeded;
- `FirstRow`, mappings, and conflict policy;
- actor user ID;
- captured organisation revision when a snapshot was required;
- evaluation or structural parsing errors; and
- creation time only if needed for diagnostics or response metadata.

Preview IDs use the existing UUIDv7 generator. The session attribute is replaced only after the new
preview has been fully constructed, so a failed server operation does not leave a partial value. A
new upload or successful revalidation replaces the old value. Once replaced, the old ID returns the
same not-found response as a random or foreign ID.

The servlet container removes the value on logout/session invalidation and ordinary session expiry.
No independent cleanup scheduler is required. Two sessions belonging to the same administrator are
independent. A preview is never looked up globally by UUID.

The preview is bound both to the HTTP session and to the actor ID stored at creation. Retrieval and
revalidation require the current authenticated local user ID to match, protecting against any future
session-authentication replacement behavior.

## API Contract

All endpoints require an authenticated `ADMIN` and normal completed-setup mutation access. CSRF
protection applies to both POST endpoints.

### Create preview

```http
POST /api/user-import-previews
Content-Type: multipart/form-data
```

The multipart request has exactly:

- `file`: one CSV file part; and
- `settings`: one `application/json` part containing `firstRow`, `mappings`, and
  `existingEmailStrategy`.

Reject missing, duplicate, or unexpected parts and invalid JSON with the application's normal
bad-request envelope. Configure multipart request/file limits consistently with the engine's exact
5,000,000-byte CSV limit, while keeping engine validation authoritative and returning its structured
`FILE_TOO_LARGE` issue whenever the application receives the part. Do not retain or return the client
filename or part content type.

Both valid and invalid evaluations create a preview resource and return `201 Created`, a `Location`
header for the preview, an `ETag` header, and the complete response body. Validation errors do not use
HTTP 4xx because the requested preview was successfully created.

### Retrieve preview

```http
GET /api/user-import-previews/{previewId}
```

Return `200 OK` only when the ID is the current preview in this session and belongs to the current
actor. Otherwise return the same `404 Not Found` envelope. Retrieval reads the current organisation
revision to compute staleness and current confirmability; it never reevaluates or mutates the stored
preview.

### Revalidate preview

```http
POST /api/user-import-previews/{previewId}/revalidations
```

Require the ID to identify the current preview in this session. If the preview has no parsed source,
return `409 Conflict` with a fixed code explaining that another upload is required. Otherwise read a
fresh coherent snapshot, rerun evaluation with the stored source and settings, and return a new
preview as `201 Created` with its own ID, `Location`, ETag, and body. Atomically replace the session
attribute only after evaluation succeeds at the server level. Validation issues are a successful
revalidation result, not a server failure.

Concurrent requests within one HTTP session use synchronized compare-and-replace methods on that
session-scoped component rather than a custom global lock registry. A revalidation replaces the
preview only if the source preview is still current; otherwise it returns `409 Conflict` and cannot
overwrite a newer upload or revalidation. A create request may always replace whichever preview is
current when it commits its completed result.

## Preview Response

The JSON response contains:

```text
id
etag
firstRow
existingEmailStrategy
capturedOrganisationRevision
currentOrganisationRevision
valid
stale
confirmable
revalidatable
rows[]
errors[]
summary
```

`valid` means the evaluation has no issues and contains a complete proposal. `stale` means the
captured organisation revision differs from the current revision. `confirmable` is `valid && !stale`.
Because confirmation is not part of this increment, it is descriptive but must use the same rule the
later confirmation service will enforce under the organisation write lock. `revalidatable` is true
only when a parsed source is retained.

After structural parsing rejection, no organisation snapshot is read:
`capturedOrganisationRevision` and `currentOrganisationRevision` are null, `stale` is false, and
`valid`, `confirmable`, and `revalidatable` are false. The ETag uses an explicit no-revision sentinel
internally. After parsing succeeds, take a coherent organisation snapshot before mapping compilation.
Mapping-rejected previews therefore have non-null captured/current revisions and retain their parsed
source. Revalidating one captures the latest revision even when the unchanged mapping is rejected
again.

`errors` use the existing structured code, phase, record number, field, source header, and fixed
message. In `DATA` mode `sourceHeader` is null; positional source information is represented by a
dedicated one-based `sourceColumn` when relevant rather than inventing a header. Extend the issue
model in one backwards-compatible internal change so APIs never encode a position as a fake header.

`summary` is derived and contains:

```text
totalRows
createRows
replaceRows
skipRows
invalidRows
errorCount
overwriteRows
newTeams
newJobRoles
```

For structural or mapping failures with no row results, action counts are zero. `totalRows` is the
parsed data-row count when parsing succeeded and zero when it did not. `overwriteRows` counts
replacement rows with at least one overwrite field. All arrays have deterministic order.

Do not expose the complete proposed organisation graph or retained unchanged users. Row projections
and new-catalogue counts provide the preview while keeping the API proportional to uploaded rows.

## ETag and Staleness

Return the ETag both as the HTTP `ETag` header and as the body's `etag` field for clients that keep the
preview as JSON state. It is an opaque, quoted strong validator derived from the preview ID, captured
organisation revision (when present), current organisation revision, and the immutable evaluation
identity. Do not document or accept a client-constructed format.

The ETag can change on GET when the organisation revision changes because `currentOrganisationRevision`,
`stale`, and `confirmable` are part of the representation. The stored proposal remains immutable.
Support `If-None-Match` on GET and return `304 Not Modified` when the current representation matches.

A later confirmation API must require both the preview ID and `If-Match`, then acquire the exclusive
organisation lock and independently verify that the current revision equals the captured revision.
Matching an ETag alone will never make a stale or invalid preview confirmable.

## Errors and Failure Modes

- Authentication and role failures use the existing `401`/`403` behavior.
- A non-current, foreign-session, or actor-mismatched preview ID returns `404` without revealing which
  condition applied.
- Malformed multipart or settings input returns `400` and does not replace the current preview.
- CSV, mapping, row, and proposed-state validation creates an invalid preview with `201`.
- Revalidation without parsed source returns `409` and leaves the current preview unchanged.
- A revalidation race with a newer session preview returns `409` and leaves the newer preview intact.
- Snapshot read or unexpected evaluation failure returns the existing safe `5xx` response, logs only
  technical context and correlation identifiers, and leaves the session preview unchanged.

## Security, Privacy, and Resource Bounds

- Method-level authorization explicitly requires `ADMIN`; do not rely only on broad `/api/**` rules.
- Never log multipart bodies, raw bytes, parsed cells, submitted mappings, row response values, or
  stored previews.
- Preserve the 5,000,000-byte, 1,000-data-row, template-size, token-count, and rendered-field limits.
- Bound positional parsing before integer conversion and reject overflow as a mapping issue.
- Store immutable defensive copies in the session; never store `MultipartFile`, servlet request,
  JPA entity, lazy collection, or mutable byte array.
- Response values pass through the normal JSON encoder. Spreadsheet-formula concerns belong to any
  future CSV export, not this JSON-only API.

## Testing Strategy

### Pure parser and mapping tests

- `HEADER` preserves current header behavior and record numbering.
- `DATA` imports record 1 as data, derives width, and applies the same row and byte limits.
- `#{1}` and the maximum in-range position work; `#{0}`, signs, whitespace, leading zeros, overflow,
  malformed delimiters, and out-of-range positions produce fixed mapping issues.
- `{#2}` resolves a literal header while `#{2}` resolves the second column.
- Header and positional references mix in `HEADER`; any named reference fails in `DATA`.
- Direct `isAdminColumn` accepts the agreed named/positional forms only.

### Evaluation tests

- Valid create, replace, skip, and no-op replacement rows produce deterministic actions and summaries.
- Invalid rows coexist with independently valid row results.
- File and mapping failures produce no row results.
- Field-level overwrite markers compare normalized effective values and references.
- Whole-state and global errors invalidate the preview without discarding safe row projections.
- Equal inputs and snapshots produce equal evaluation values.

### Session service and API tests

- A valid and invalid upload each return `201`, `Location`, ETag, and the specified body.
- Creating a second preview removes access to the first ID.
- Sessions and actors cannot retrieve or revalidate one another's preview.
- Logout/session invalidation removes preview access through the session lifecycle.
- GET becomes stale/non-confirmable after an organisation revision change without changing stored rows.
- GET honors `If-None-Match` for the current dynamic representation.
- Revalidation creates a new ID and uses the latest snapshot; the old ID becomes unavailable.
- Structurally unparsed previews cannot be revalidated.
- Concurrent revalidation cannot overwrite a newer create/revalidation.
- Raw CSV bytes and multipart objects are absent from stored session state.
- Authorization, CSRF, malformed multipart, limits, and safe error envelopes match existing API behavior.

## Operability and Rollout

Emit one structured operational log event for each preview creation and revalidation with operation,
valid/invalid outcome, stale-at-response flag, parsed row count, and bounded evaluation duration.
Do not add Micrometer or Actuator solely for this increment; the deployment log platform can aggregate
these events into counts and latency distributions. Do not include row data, submitted mappings,
user-supplied labels, actor IDs, or preview IDs. A later observability increment may promote the same
low-cardinality fields to metrics if the application adopts a metrics stack.

This is additive API work with no database migration. Rollback removes the new endpoints and session
attribute; existing import engine callers remain supported during the refactor through a compatibility
facade until all tests and callers use the split parsing/evaluation boundary.

V1 assumes sticky, node-local servlet sessions. If deployment later introduces non-sticky load
balancing, restart continuity, or distributed sessions, revisit preview storage and serialization as
a separate design rather than silently changing this lifecycle.

## Success Criteria

- An administrator can create, retrieve, and revalidate one session preview using either header names
  or one-based `#{n}` mappings under the agreed `FirstRow` rules.
- Every safely interpretable record has one deterministic result, invalid previews remain useful and
  viewable, and overwrite markers identify exact changed fields.
- A changing organisation makes an existing preview stale and non-confirmable without mutating it.
- Revalidation creates a replacement preview from stored parsed data and the latest coherent snapshot.
- No raw CSV bytes survive parsing, no preview crosses a session or actor boundary, and existing import
  validation semantics remain covered by tests.
