# Manage Users Import Wizard Design

## Intent

Add an administrator-only CSV import wizard to **Manage users** so an administrator can populate an
empty or nearly empty organisation without creating every person, team, and job role manually. The
workflow must make the complete proposed change understandable before it performs one atomic bulk
confirmation.

The feature is primarily an initial-population tool. It is not a recurring HR synchronisation system.
The uploaded CSV remains the source of truth: mapping changes happen in the wizard, while corrections
to individual values happen in the CSV and require a replacement upload and a new review.

## Product Bet and Evidence

The current hypothesis is that an administrator with an existing people spreadsheet can populate the
organisation more quickly and with fewer unintended changes when the product supports flexible mapping,
separate read-only catalogue and user reviews, conservative conflict handling, and atomic confirmation.

Known evidence is limited to the agreed product direction and the repository's already implemented
import engine, preview, staleness, and confirmation foundations. There is not yet behavioural customer
evidence that first-time administrators understand mapping expressions or that the seven-step review is
the right amount of assurance.

Before or alongside delivery, run a task-based prototype session with representative administrators:
give each person a realistic headed or headerless CSV, ask them to map it, identify an intentional error
and overwrite, and explain what confirmation will create. Invest when they can complete the task without
assistance and accurately predict the result. Reconsider the expression editor or review structure when
participants repeatedly mis-map fields, miss catalogue creation, or cannot distinguish errors from
overwrites. Production success signals are completed imports, time from upload to confirmation, mapping
and re-upload loops, abandonment by step, confirmation failures, and post-import catalogue corrections.

## Goals

- Add an **Import CSV** action beside **Create user** on Manage users.
- Guide the administrator through Upload, Map, Teams, Job roles, Users, Confirm, and Summary.
- Skip Teams or Job roles automatically when the preview creates none.
- Support headed and headerless CSVs, defaulting the first-row interpretation to `HEADER`.
- Start every field mapping blank and the import-wide existing-email strategy at `ERROR`.
- Support named and positional column references, combined columns, and fixed literal text.
- Let administrator status come from either one strict true/false source column or one fixed boolean.
- Create missing teams and job roles as part of the same final atomic import.
- Review all safely interpretable user rows, with an errors-only filter, red error treatment, and amber
  treatment only for effective overwrites.
- Keep Teams, Job roles, and Users review pages read-only.
- Preserve compatible mappings and the conflict policy when a corrected CSV is re-uploaded.
- Regenerate stale previews from the retained parsed source and mappings while the HTTP session is valid.
- Resume the current draft, preview, or confirmed summary after refresh while the session remains valid.

## Non-goals

- Do not add scheduled, recurring, or external-system synchronisation.
- Do not save reusable mapping templates or an import-history browser.
- Do not edit individual CSV-derived values, catalogue names, or team colours inside review pages.
- Do not partially apply valid rows from an invalid import.
- Do not introduce per-row existing-email policies; one policy applies to the whole import.
- Do not delete users, teams, or job roles absent from the CSV.
- Do not make workflow state survive logout, session expiry, application restart, or node loss.
- Do not retain uploaded raw CSV bytes after parsing.
- Do not expand the existing 5,000,000-byte and 1,000-data-row input limits.

## Anti-goals

- A technically successful import that surprises the administrator about catalogue creation, skipped
  users, administrator access, or overwritten fields is a failure.
- A convenient inline correction that causes the confirmed state to diverge from the corrected source
  CSV is a failure.
- Colour alone must never be the only way to identify an error, overwrite, skip, or create action.

## Existing Constraints and Foundations

- `UsersPage` is administrator-only and currently renders one **Create user** action through
  `PageHeader`.
- The pure import engine already parses bounded UTF-8 RFC-style CSV, accepts `HEADER` and `DATA` first-row
  modes, compiles `{Header name}` and `#{n}` template references, resolves complete proposed
  organisations, and supports `ERROR`, `REPLACE`, and `SKIP` existing-email strategies.
- The engine currently requires `isAdmin` to be a direct source-column mapping. It must be extended to
  accept a fixed boolean while preserving direct-column behaviour.
- Preview APIs already retain a parsed source and settings in one actor-bound, session-scoped immutable
  preview; expose rows, issues, overwrite fields, summary counts, staleness, and revalidation; and keep
  raw CSV bytes out of session state.
- Confirmation already uses a strong ETag, idempotency key, organisation lock, atomic application, and
  a durable receipt. It creates missing teams and job roles and applies user creates/replacements in one
  transaction.
- Newly proposed teams already use white (`#ffffff`). The wizard will disclose that default rather than
  adding colour mapping in V1.

## Approaches Considered

### Chosen: session-scoped import draft before the immutable preview

Upload the file and first-row mode to the server. Parse it once, discard the raw bytes, and retain a
session-scoped draft containing the parsed table, source-column metadata, samples, and incomplete wizard
settings. Map uses that authoritative representation. Generating the first preview evaluates the retained
source and replaces the draft with an immutable preview.

This keeps browser and server CSV semantics identical, supports refresh during Map, and gives `draft` and
`preview` distinct meanings. It adds a small state and API layer but builds directly on the existing
session-scoped preview model.

### Browser-side source inspection followed by the existing preview request

The frontend could inspect headings, column positions, and samples locally, then submit the original file
and completed settings to the existing multipart preview endpoint. This is the smallest backend change,
but it creates two CSV interpretations. Browser and Java handling of encoding, quoting, logical record
numbers, malformed input, and limits could disagree at the point where confidence matters most.

### Treat the unmapped upload as an invalid preview

The existing preview endpoint could accept blank mappings, return source metadata, and later replace the
invalid preview through a remapping operation. This reuses storage but conflates an incomplete setup draft
with a generated proposal. Missing mappings would appear as validation failures before the administrator
had attempted the task, and the immutable-preview contract would become harder to explain.

## Wizard Experience

### Entry, routing, and resumption

Render **Import CSV** as a secondary action beside the contained primary **Create user** action. It opens
an administrator-only `/users/import` route. On entry, the frontend asks for the current workflow state in
this actor's HTTP session:

- no state opens Upload;
- a draft resumes Map with the last saved incomplete settings;
- an unconfirmed preview resumes the most recently recorded review step when that step is still applicable,
  otherwise the first applicable review step;
- a confirmed preview opens Summary.

The server is authoritative about the workflow object and its safety state. The current visual step may be
stored in `sessionStorage` as a navigation convenience, but it must be clamped to a step permitted by the
server representation. Browser navigation away from the route does not discard the workflow. Starting a
new upload replaces the current draft or preview after an explicit warning.

### 1. Upload

- Accept one `.csv` file; the server remains authoritative regardless of browser filename or MIME type.
- Ask whether the first logical record is **Header row** or **First row is data**. Default to Header row.
- On success, create the session draft and proceed to Map.
- Show parsing, encoding, structural, size, and row-limit errors on Upload without creating or replacing a
  usable draft.
- A corrected re-upload inherits the current mapping settings and conflict policy before replacing the
  current workflow. Preserve every mapping whose referenced named or positional columns remain valid;
  clear and identify incompatible mappings. Always regenerate later review state.

### 2. Map

Show the available source columns with their identifiers and up to five source samples. Header mode uses
named reference tokens such as `{First name}`; data mode uses one-based positional tokens such as `#{1}`.
The UI inserts tokens so administrators do not need to memorise syntax.

Map these destinations:

| Destination | Requirement | Mapping behaviour |
|---|---|---|
| Full name | Required | Expression: source tokens plus fixed literal text |
| Email | Required | Expression: source tokens plus fixed literal text |
| Job role | Required | Expression: source tokens plus fixed literal text |
| Manager email | Optional | Expression: source tokens plus fixed literal text |
| Team | Optional | Expression: source tokens plus fixed literal text |
| Supplier | Optional | Expression: source tokens plus fixed literal text |
| Administrator | Required | Either one source column or fixed `true`/`false` |

All mappings start blank. Each expression shows rendered samples produced by the backend using the same
compiler and renderer as import evaluation; the frontend must not implement a second expression evaluator.
Draft-setting responses include per-field sample outputs and structured mapping diagnostics for up to five
sample rows. Unknown references, malformed expressions, over-complex templates, and an incomplete
administrator mapping are Map errors and prevent review generation. Optional fields use an explicit **Not
mapped** state; an empty expression is not a hidden mapping.

The existing-email policy is one Map control for the complete import:

- **Error** (default): existing emails become invalid rows and confirmation is blocked;
- **Skip**: existing users remain visible but are excluded from application;
- **Replace**: existing users are evaluated as replacements and effective changed fields are disclosed.

Changing any mapping, first-row mode, source file, or conflict policy invalidates all later review. The
frontend saves draft settings as they are committed and flushes the current settings before requesting a
preview.

### Preview generation and invalid results

Generating a preview evaluates the retained parsed source against a fresh organisation snapshot. Mapping
errors keep the workflow on Map. Once mappings compile safely, row and whole-organisation errors still
produce an immutable invalid preview so the administrator can inspect every safely interpretable row and
understand the complete problem set. An invalid preview can be converted back into a draft or replaced by
a corrected upload, but can never be confirmed.

Every successful preview or regeneration receives a new UUID and ETag and atomically replaces the previous
session state. Old IDs become inaccessible and non-confirmable.

### 3. Teams

Show every team that confirmation would create, its white default colour, and the count of applicable
import rows that reference it. This page is read-only. Existing teams may be summarised as reused but do
not need a second full catalogue table. Skip the step when no teams will be created.

Source corrections use **Replace CSV**. **Back to Map** atomically replaces the immutable preview with a new
draft containing the same parsed source and settings; subsequent edits are then saved and refresh-resumable
like the initial Map step. Generating review again creates a new immutable preview. After confirmation,
Summary links to Manage teams for optional colour changes.

### 4. Job roles

Show every job role that confirmation would create and the count of applicable import rows that reference
it. The page is read-only and is skipped when no roles will be created. Corrections follow the same source
or mapping paths as Teams.

### 5. Users

Show every safely interpretable data row, never a sample or only the rows that will be applied. Client-side
pagination or virtualisation is allowed for responsiveness, but all returned rows must be reachable and
the displayed totals must describe the complete preview.

Provide **All rows** and **Errors only** views. The table includes source record number, resolved user
values, action, and concise issue or overwrite details. Use text/icon labels as well as colour:

- invalid rows and their relevant cells use red error treatment and list structured error messages;
- replacement rows with a non-empty `overwriteFields` list use amber warning treatment and identify each
  field whose effective value will change;
- replacement rows with no effective changes are not amber and are labelled **No changes**;
- skipped rows are labelled **Skipped** with neutral treatment;
- created rows are labelled **Create**.

The page is read-only. It does not offer row selection, per-row conflict choices, inline value editing, or
partial import.

Show whole-organisation issues that have no source record in a persistent error summary above the table.
Errors only retains that summary even when no individual row matches the filter. Global issues are also
repeated on any attempted forward navigation so they cannot be mistaken for a successful row-only review.

An invalid preview may traverse Teams, Job roles, and Users so the administrator can inspect the complete
evaluation, but it cannot enter Confirm. Users becomes the terminal review step and offers **Back to Map**
and **Replace CSV** correction actions.

### 6. Confirm

Show a final consolidated summary: total source rows; creates, replacements, no-change replacements, skips,
and invalid rows; new teams and roles; effective overwrite count; and the number of administrators in the
proposed organisation. Repeat prominent warnings for replacements and new administrator access.

`overwriteRows` means the number of replacement users with at least one effectively changed field, not the
sum of changed fields. Label it **Users with overwrites**; field-level counts remain visible in row details.

Confirmation is enabled only when the current preview is valid, unconfirmed, and not stale. Use a specific
button label such as **Import 84 users** rather than a generic **Confirm**. Submit the preview's strong ETag
and one generated idempotency key through the existing atomic confirmation API. Disable duplicate submits
while the request is pending; retry an indeterminate request with the same key.

### Stale preview handling

If GET or confirmation discovers that the organisation revision changed, keep the stale review visible but
disable confirmation. Explain that the organisation changed and offer **Regenerate preview**. Revalidation
uses the existing retained parsed source, mappings, administrator mapping, and conflict policy. It creates a
new preview and returns the administrator to the first applicable review step, without asking for the CSV
again. A revalidation race must not overwrite a newer upload, preview-to-draft transition, or preview.

### 7. Summary

After confirmation, show the durable result counts returned by confirmation: created and updated users,
created teams, created job roles, and resulting organisation revision. Combine these with the confirmed
preview's skip/no-change counts. Offer links to Manage users and Manage teams; explain that new teams begin
white. Do not present the ephemeral preview as durable import history.

Refreshing while the confirmed preview remains in the session reopens Summary. Receipt replay remains the
authoritative recovery path for an indeterminate confirmation, including after session-preview loss.

## Backend Workflow Model

Replace the preview-only session holder with one actor-bound `UserImportWorkflowSession` that stores at
most one current sealed workflow value:

```text
empty
  -> StoredUserImportDraft
  -> StoredUserImportPreview
  -> StoredUserImportPreview(confirmed=true)
```

`StoredUserImportDraft` contains a draft UUID, actor UUID, parsed source, first-row mode, incomplete draft
settings, and a monotonically increasing draft version used for ETags. Draft settings contain nullable
mapping expressions, the administrator-mapping mode and value, and an `ERROR`-defaulted existing-email
strategy. They are bounded untrusted values but are not treated as a compilable import request until
preview generation.

`StoredUserImportPreview` remains immutable and continues to contain complete validated settings, parsed
source, captured organisation revision, rows, issues, proposed catalogues, optional accepted proposal, and
confirmed state. Extend its settings to represent either administrator source-column mapping or a fixed
boolean. Preserve the current actor checks and synchronized compare-and-replace behaviour.

Returning from a preview to Map creates a new `StoredUserImportDraft` from the preview's retained source and
settings and replaces the preview. There is never a mutable preview plus a parallel remapping draft in one
session. The abandoned preview ID and ETag immediately become non-current.

Draft setting updates and draft-to-preview conversion require the current draft ID and matching draft ETag,
so stale browser tabs cannot overwrite a newer file or settings. Preview-to-draft conversion and
revalidation likewise compare-and-replace the expected preview. Creating a deliberate replacement upload
may always replace the current workflow after the UI warning.

## API Shape

Keep every endpoint administrator-only, actor-bound, CSRF-protected where applicable, and scoped to the
ordinary HTTP session. Exact DTO class names are left to the builder; the external semantics are:

### Workflow discovery

```text
GET /api/user-import-workflow
```

Return `204 No Content` when empty. Otherwise return a discriminated `DRAFT` or `PREVIEW` representation.
The PREVIEW representation is the existing preview response, including `confirmed`; DRAFT includes the
fields below. This endpoint lets `/users/import` resume without relying on an ID stored only in the browser.

### Draft creation and retrieval

```text
POST /api/user-import-drafts
Content-Type: multipart/form-data
parts: file, settings={ firstRow }

GET /api/user-import-drafts/{draftId}
```

Successful creation returns `201`, `Location`, and an ETag. The response contains draft ID, first-row mode,
column descriptors (one-based position, nullable header, insertion token), no more than five sample rows,
parsed row count, and current draft settings. Parse rejection returns structured `422` issues and leaves the
previous current workflow unchanged. Raw bytes and `MultipartFile` never enter session state.

### Draft settings and first preview

```text
PUT  /api/user-import-drafts/{draftId}/settings
If-Match: <draft-etag>
body: complete current draft settings, including blanks

POST /api/user-import-drafts/{draftId}/previews
If-Match: <draft-etag>
empty body
```

Settings replacement returns the new draft representation and ETag, including backend-rendered sample
outputs and per-field mapping diagnostics. Preview generation rejects incomplete or uncompilable mapping
settings with structured mapping issues while retaining the draft. Once mappings compile, it evaluates
against a fresh organisation snapshot, creates an immutable preview even when row or whole-state issues
exist, replaces the draft, and returns the existing `201` preview contract.

### Preview response extensions and return to Map

Extend preview responses with the complete mappings, structured administrator mapping, and ordered catalogue
review entries:

```text
newTeams[]    = { name, colour, referencedRowCount }
newJobRoles[] = { name, referencedRowCount }
summary.proposedAdministratorCount
```

Counts include otherwise-applicable create/replace rows that resolve to the proposed catalogue item and
exclude skipped or row-invalid rows. They describe the evaluated proposal even when a separate
whole-organisation issue makes the complete preview non-confirmable; the UI labels them as rows that
**would reference** the catalogue item. Existing summary fields remain.

```text
POST /api/user-import-previews/{previewId}/drafts
If-Match: <preview-etag>
empty body
```

This operation converts the current preview back into a new draft containing its retained parsed source and
settings, atomically replaces the preview, and returns a new draft ID and ETag. Mapping edits then use the
ordinary draft settings endpoint, and generating review uses the ordinary draft-to-preview endpoint. Keep
the existing GET, revalidation, and confirmation endpoints and their precondition, idempotency, and receipt
semantics.

### Corrected re-upload

A new draft upload may include an `inheritFromPreviewId` or `inheritFromDraftId` referring to the current
workflow. The service carries forward the policy and mappings, then validates each reference against the new
source. Its response marks preserved and cleared mappings so the frontend can explain what needs attention.
The new draft atomically replaces the prior workflow only after the replacement file parses successfully.

## Administrator Mapping Domain Change

Preserve backward compatibility for direct source columns while adding a fixed value. At the API/domain
boundary represent administrator mapping as exactly one of:

```text
Column(reference = "Admin" or "#{4}")
Fixed(value = true or false)
```

An incomplete draft may have neither; preview settings must have exactly one. A column mapping retains the
existing case-insensitive strict `true`/`false` row grammar. A fixed mapping supplies the same boolean to
every applicable row and does not render or parse text. Both supplied simultaneously is a mapping error.

The direct multipart preview API already present in the repository remains supported. Extend its settings
contract compatibly by retaining `isAdminColumn` and adding a nullable fixed boolean; require exactly one
for preview evaluation. Internally compile both representations into one immutable administrator-value
source consumed by row processing.

## Error and Safety Behaviour

- Structural upload failures stay on Upload; mapping failures stay on Map; row and whole-state failures are
  inspectable in the read-only preview.
- Never expose raw exception messages, uploaded bytes, or unsanitized CSV values through error messages or
  logs. Source samples and resolved row values are returned only to the authenticated administrator who
  uploaded them.
- A foreign-session, non-current, or actor-mismatched draft/preview ID returns the existing non-disclosing
  not-found behaviour.
- Invalid or stale previews are never confirmable. Matching an old ID or ETag cannot restore eligibility.
- The existing final-administrator, administrator self-demotion, reporting-cycle, referential-integrity,
  and atomic transaction protections continue to apply.
- Error and overwrite styling meets contrast requirements and always includes text/icon/status semantics.

## Frontend Structure

Create a `features/user-import` feature boundary containing API/model parsing, workflow state, mapping
controls, and step components. The route module should only compose the feature page. Reuse the session
request/CSRF boundary and existing MUI theme; do not fold import-specific state into `useUsers`.

Model server DTOs as discriminated states and validate them at the API boundary consistently with existing
feature conventions. Keep navigation derived from server truth and available steps. Preserve unsaved input
locally while a settings save is in flight, handle ETag conflicts by reloading the current workflow, and do
not let a late response replace a newer upload or navigation state.

The exact component split, settings-save debounce, table pagination/virtualisation choice, and final copy are
builder decisions provided they preserve the behaviour and accessibility contract above.

## Testing and Acceptance

Backend tests must cover:

- headed and headerless draft creation, source descriptors, samples, limits, and raw-byte absence;
- actor/session isolation, workflow discovery, replacement upload, and draft ETag races;
- blank and partially saved draft mappings;
- expression mappings using named/positional tokens, combined columns, and fixed text;
- administrator mapping from a strict boolean column and from fixed true/false;
- import-wide Error, Skip, and Replace policies;
- catalogue review entries and reference counts;
- mapping failure without draft/preview replacement;
- invalid row previews, preview-to-draft replacement, regenerated previews, stale regeneration, and
  old-ID rejection;
- confirmation, retry/idempotency, final-administrator protection, and receipt behaviour after the session
  model refactor.

Frontend tests must cover:

- the Manage users actions and administrator-only import route;
- entry with empty, draft, preview, stale, and confirmed workflow states;
- default header mode, blank mappings, positional/named token insertion, sample rendering, and fixed admin;
- mapping/policy changes invalidating later review;
- conditional Teams/Job roles steps and white-team disclosure;
- all-row and errors-only user views, with semantic error/overwrite/skip/create labels;
- corrected re-upload with compatible mapping preservation and incompatible mapping clearing;
- refresh resumption, stale regeneration, confirmation retry with one idempotency key, and Summary links;
- keyboard operation, focus movement on step/error changes, accessible status announcements, and absence of
  colour-only meaning.

The feature is accepted when an administrator can upload either supported CSV form, build the agreed
mappings from blank, understand every catalogue and user change, correct source or mapping problems through
the defined regeneration paths, safely recover from refresh or staleness within the session, and atomically
confirm a valid initial population with no partial application.

## Builder Calls

- Choose the exact component boundaries and responsive table implementation.
- Choose a short settings-save debounce and final microcopy without changing the state transitions.
- Choose whether existing reused teams/job roles appear as compact counts or expandable secondary lists.
- Choose the precise telemetry names, avoiding personal data while measuring the product signals above.
