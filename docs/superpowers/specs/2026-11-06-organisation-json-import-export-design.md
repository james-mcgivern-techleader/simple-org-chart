# Organisation JSON Import and Export Design

## Current disposition

The portable organisation document, non-destructive merge semantics, explicit colour decisions, domain
evaluation, and atomic confirmation engine remain current. As of 2026-11-27, the HTTP API shape,
workflow-session implementation, ETag and idempotency primitives, confirmation coordination, error
projection, and frontend transition orchestration described here have been superseded by the
[shared import workflow protocol design](2026-11-26-shared-import-workflow-protocol-kernel-design.md) and
[ADR-0012](../../adr/0012-share-import-workflow-protocol-kernel.md). The root
[README](../../../README.md#shared-import-workflow-protocol) is the source of truth for current routes and
wire behavior. The older route table below is retained only as implementation history.

## Intent

Add an administrator-only organisation JSON import/export capability to Simple Org Chart. The format is
a portable application-level representation of teams, job roles, and people. It extends the current safe
bulk-import experience beyond CSV without pretending to be a database backup or disaster-recovery
mechanism.

Export produces JSON that the same application can import. Import performs a non-destructive merge:
missing records are created, matching people may be handled using the existing email-conflict policy,
team colour conflicts are resolved explicitly by an administrator, and records omitted from the document
are never deleted.

This is a v1 design. It deliberately uses a dedicated organisation-import workflow alongside the current
CSV user-import workflow. Concrete safety infrastructure may be shared, but the two domain models do not
need to be unified before the feature has proved useful.

## Product Bet and Evidence

The hypothesis is that administrators can move or maintain complete organisation data more reliably when
the product provides one explicit, versioned JSON document for catalogues and people, validates the whole
document before mutation, and previews the complete merge before one atomic confirmation.

The repository already provides evidence for the interaction and safety model through the implemented CSV
import: administrators can work with session-scoped drafts, immutable previews, staleness detection,
review steps, and retry-safe confirmation. There is not yet customer evidence for the proposed JSON shape
or for how often administrators need portable organisation data.

Validate the feature with representative exports and hand-edited JSON. An administrator should be able to
explain what will be created, reused, replaced, skipped, or recoloured before confirmation. Production
signals should include export count, import completion and abandonment, validation failures by stable code,
team-colour decisions, stale-preview regeneration, confirmation failures, and no-op reimports. Telemetry
must contain counts and codes only, never names, email addresses, JSON values, or document contents.

For v1, use the application's existing structured audit logging style for server-observable events and do
not add an analytics dependency or frontend lifecycle beacon. Import abandonment is therefore a desired
future product signal, not a v1 acceptance measure; define it only if a privacy-reviewed product analytics
capability is introduced later.

## Goals

- Export the current teams, job roles, and eligible people as deterministic UTF-8 JSON.
- Accept that exported representation as valid import input.
- Give the document an explicit integer `orgVersion`, beginning with version `1`.
- Import unused teams and job roles as well as catalogue entries referenced by people.
- Carry team colours, which the CSV import cannot currently express.
- Match teams and job roles by case-insensitive name and people by normalized email.
- Resolve each differing team colour explicitly in the UI, with visible swatches and hex values.
- Retain the CSV import's global `ERROR`, `SKIP`, or `REPLACE` policy for existing people in v1.
- Never delete a team, job role, or person because it is absent from the document.
- Validate and review the complete proposed organisation before mutation.
- Apply all effective catalogue and people changes atomically under the organisation revision guard.
- Make confirmation retry-safe through actor-scoped idempotency receipts.
- Keep refresh/resumption and stale-preview behavior consistent with the existing import experience.

## Non-goals

- This is not a PostgreSQL backup, disaster-recovery mechanism, or exact database restore.
- Do not preserve database entity IDs, row versions, application setup state, confirmation receipts, or the
  current organisation revision in the portable document.
- Do not export or import OIDC issuers, subjects, identity-link IDs, tokens, sessions, or provider state.
- Do not preserve onboarding state. Newly created imported people follow the same profile-pending behavior
  as administrator-created and CSV-imported people.
- Do not delete records, implement an exact-sync mode, or replace a live organisation wholesale.
- Do not rename existing teams or job roles through import.
- Do not add per-person conflict decisions in v1.
- Do not turn JSON into synthetic CSV or expose CSV mapping expressions in this workflow.
- Do not add reusable import templates, scheduled synchronisation, remote URL imports, import history, or
  background jobs.
- Do not unify the CSV and JSON import implementations speculatively.

## Anti-goals

- A syntactically valid import that silently changes a team colour is a failure.
- A merge that removes data omitted from the document is a failure.
- An export that contains authentication identities or operational database state is a failure.
- A successful confirmation that applies only part of the reviewed change is a failure.
- A reimport of an unchanged export that dirties entities or advances the organisation revision is a
  failure.
- Colour alone must never communicate a team-colour decision or change.

## Existing Constraints and Foundations

- The application is a Spring Boot 4.1.1 service with a React 19 and Material UI frontend.
- Users, teams, and job roles are stored in PostgreSQL. Team and role names are unique ignoring case; user
  emails are normalized and unique.
- A user has one required job role outside the temporary provisioned onboarding state, an optional team,
  optional manager, optional supplier, and `USER` plus optional `ADMIN` roles.
- All supported organisation writes serialize through `OrganisationWriteGuard`. A changing transaction
  advances the organisation revision once; a no-op does not advance it.
- The current CSV import already supplies actor-bound session workflows, draft and preview ETags,
  organisation snapshots, proposal validation, staleness detection, atomic confirmation, idempotency
  receipts, and frontend review patterns.
- Existing safeguards reject reporting cycles, self-demotion by the acting administrator, and a proposed
  state with no administrator.
- The current CSV input limit is 5 MB and 1,000 data rows. JSON v1 should use similarly bounded resource
  usage.

## Approaches Considered

### Chosen: dedicated organisation import/export workflow with deliberate safety reuse

Create a new backend `orgimport` feature and matching frontend feature. It owns the versioned JSON
contract, parser, catalogue model, colour resolutions, proposal, API representations, and confirmation
receipt. Reuse or extract existing snapshot, revision, ETag, idempotency, audit, and UI primitives only
where the shared abstraction is already clear.

This keeps the mature CSV workflow stable and gives organisation JSON first-class catalogue semantics.
The implementations may be merged later if real duplication demonstrates the right common boundary.

### Generalise the current user-import engine around format adapters

Refactor `userimport` into a format-neutral bulk-change engine and feed it from CSV and JSON adapters. This
could reduce duplication eventually, but the current model is intentionally shaped around CSV records,
mapping expressions, source columns, and user-row actions. Refactoring it while introducing catalogue
updates materially increases scope and regression risk before the common abstraction is known.

### Translate JSON into synthetic CSV plus catalogue side data

Convert `people` to synthetic import rows and attach separate team/job-role data. This superficially
reuses more code, but unused catalogues, team colours, JSON pointer errors, and round-trip export do not
fit the CSV row model. It would produce misleading diagnostics and a split proposal, so it is rejected.

## Portable JSON Contract

### Shape

Version 1 uses product language and the following top-level representation:

```json
{
  "orgVersion": 1,
  "teams": [
    {
      "name": "Engineering",
      "colour": "#4f46e5"
    }
  ],
  "jobRoles": [
    {
      "name": "Software Engineer"
    }
  ],
  "people": [
    {
      "fullName": "Ada Lovelace",
      "email": "ada@example.com",
      "jobRole": "Software Engineer",
      "team": "Engineering",
      "managerEmail": null,
      "supplierName": null,
      "administrator": true
    }
  ]
}
```

`jobRoles` is preferred over `jobs` because it matches the product and API vocabulary. The contract is
JSON rather than JSON5: comments, trailing commas, non-string property names, and duplicate object keys
are invalid. Unknown properties at every level are rejected so misspellings cannot silently discard data.

### Required and optional values

- `orgVersion` is required and must equal integer `1`.
- `teams`, `jobRoles`, and `people` are required arrays; each may be empty.
- Team `name` and `colour` are required. Colour is canonical lowercase `#rrggbb` on export; import accepts
  case-insensitive hexadecimal and normalizes it to lowercase.
- Job-role `name` is required.
- Person `fullName`, `email`, `jobRole`, and `administrator` are required.
- Person `team`, `managerEmail`, and `supplierName` are required properties whose values may be `null`.
  Explicit nullability keeps omission from having an ambiguous "preserve current value" meaning under
  `REPLACE`.
- String values are stripped where the existing domain already strips them. Blank required values remain
  invalid; a blank optional string normalizes to `null` only where the existing domain does so.
- Existing domain maximum lengths remain authoritative: 200 characters for names and supplier, 320 for
  email, and seven characters for canonical colour.

### Keys and references

- Team and job-role document entries are unique by stripped, case-insensitive name.
- People are unique by normalized email.
- `person.team` resolves first against a declared team and then against an existing team by the same
  case-insensitive name. A missing match is invalid.
- `person.jobRole` resolves in the same way and is always required.
- `person.managerEmail` resolves against a person in the document or an existing user by normalized email.
  A missing match, self-management, or resulting reporting cycle is invalid.
- References never use database UUIDs. An export contains every current catalogue entry and eligible person,
  so it is self-contained; import also accepts partial documents whose references resolve against the
  target organisation.

### Excluded data

The document contains no user, team, role, or identity UUIDs; no onboarding state; no OIDC identity data;
no entity versions; no setup owner or setup step; no confirmation metadata; and no organisation revision.
The source installation and export timestamp are also omitted in v1 because they do not affect merge
semantics and can create false authority. The downloaded filename supplies a convenience timestamp.

### Input bounds

As a v1 builder call, cap the UTF-8 JSON body at 5,000,000 bytes, each array at 1,000 entries, nesting at
the fixed contract depth, and strings at their domain lengths during streaming parse where practical.
Reject invalid UTF-8, byte-order marks that the chosen parser cannot safely normalize, duplicate keys,
non-object roots, unsupported versions, and numerically ambiguous `orgVersion` values before building a
proposal. Do not log rejected source content.

## Export Behavior

### Eligibility

Export requires a known local administrator and completed application setup. The snapshot is read through
the same consistent organisation-snapshot boundary used by imports.

The portable contract requires a job role for every person. A temporarily provisioned user without a job
role cannot be represented without exposing internal onboarding state. As a v1 builder call, block export
with `409 ORGANISATION_EXPORT_INCOMPLETE_PROFILES` and a count when any user lacks a job role. Do not return
names or emails in that error. Users with a job role are exportable regardless of whether their current
profile completion flag has been persisted, because onboarding state is intentionally not portable.

### Representation and download

- `GET /api/organisation-export` returns `application/json; charset=UTF-8` and a safe attachment filename
  such as `simple-org-chart-2026-11-06T142530Z.json`.
- Order teams and job roles by case-insensitive name then name; order people by normalized email. Stable
  ordering makes diffs and no-op round trips understandable.
- Emit pretty-printed JSON with one trailing newline. Serialize normalized values from the domain snapshot,
  never JPA entities.
- Export is read-only and does not advance the organisation revision or create durable export history.
- Responses use `Cache-Control: no-store` and must not include personal data in access logs beyond the
  ordinary route and status information.

## Import Semantics

### Non-destructive merge

Import never deletes records. For each declared item:

- a team with no case-insensitive name match is created with its imported colour;
- a matching team with the same normalized colour is reused unchanged;
- a matching team with a different colour becomes an explicit conflict requiring a decision;
- a job role with no case-insensitive name match is created;
- a matching job role is reused, preserving its stored spelling because job roles have no other portable
  mutable field;
- a person with no email match is created;
- a matching person follows the selected import-wide `ERROR`, `SKIP`, or `REPLACE` policy.

Items absent from the document are untouched. A document may contain catalogues not referenced by any
person; they are still created or reviewed.

### Existing people

The upload step presents the existing-email strategy, defaulting to `ERROR`, with the same meaning as CSV:

- `ERROR`: every matching email is an error and blocks confirmation;
- `SKIP`: the existing person is shown but unchanged;
- `REPLACE`: the imported full name, team, job role, manager, supplier, and administrator flag become the
  proposed values.

Email is the match key and is not changed by `REPLACE`. Identity links are never read or mutated. Existing
self-administration and final-administrator safeguards apply to the complete proposed state. Effective
no-change replacements are labelled as such, do not dirty the entity, and do not contribute to update
counts.

### Team-colour decisions

Each matching team whose imported colour differs from the current colour has one resolution in the editable
draft:

- `KEEP_CURRENT`: reuse the current colour and perform no team update;
- `USE_IMPORTED`: update the existing team to the imported colour during confirmation.

There is no silent default. Every displayed conflict requires an explicit choice before preview generation.
The UI offers **Keep all current** and **Use all imported** convenience actions, but retains an individual
choice on every row. Each option shows a small colour swatch beside the hex value; the choice label and hex
text remain present so colour is not the sole signal.

Decisions are scoped to the exact current/imported colour pair captured by the draft. If the source file or
the current team colour changes, a prior decision for that pair is no longer accepted automatically.

## Administrator Experience

### Entry screen

Add an administrator-only `/organisation-data` route linked as **Organisation data** from the Home page's
Administration section. Avoid another permanent primary-navigation item in v1 because export/import is an
infrequent administrative workflow.

The screen contains two clear sections:

- **Download organisation JSON** explains the included organisation data and states that login identities
  are excluded. **Export JSON** starts the download.
- **Import organisation JSON** explains the non-destructive merge and that omitted records are not deleted.
  **Choose JSON file** starts or resumes the import workflow.

### Import flow and resumption

The wizard uses these conceptual steps:

1. Upload
2. Resolve team colours, only when conflicts exist
3. Review catalogues
4. Review people
5. Confirm
6. Summary

On entry, the frontend discovers the current actor-bound organisation-import workflow. No state opens
Upload; a draft resumes its unresolved colour step or proceeds to preview generation; an unconfirmed
preview resumes the last applicable review step; a confirmed preview opens Summary. Starting a new JSON
upload replaces the current organisation-import workflow only after an explicit warning. It does not affect
the separate CSV user-import workflow.

### Upload

- Accept one `.json` file in the browser, while the server remains authoritative regardless of extension or
  MIME type.
- Select the existing-email strategy, defaulting to `ERROR`.
- Parse and validate structure, version, values, uniqueness, references, and resource limits.
- Return stable issue codes plus JSON Pointer locations such as `/people/3/email`; never echo untrusted source
  values in generic error messages.
- Upload-fatal failures are excessive bytes or parser depth, invalid UTF-8, malformed JSON, duplicate object
  keys, a non-object root, a missing or unsupported `orgVersion`, unknown properties, wrong JSON value
  types, missing required top-level arrays, or excessive array counts. These remain on Upload and do not
  replace an existing usable workflow.
- A structurally readable v1 document creates a session draft even when individual entries have missing or
  invalid values, normalized duplicates, or unresolved references. Those semantic issues survive into an
  immutable invalid preview so the administrator can review the complete safely interpretable result.
- Discover colour conflicts only for safely interpretable team entries. Invalid team entries produce
  semantic issues and do not prevent valid team conflicts from being resolved.
- After a structurally readable upload creates the draft, raw JSON bytes are discarded.

### Resolve team colours

Show this step only when the draft contains unresolved conflicts. Each row contains the team name and two
radio choices, each showing a swatch and hex value. Bulk actions fill individual choices but do not hide
them. Continue is disabled until every conflict has a resolution.

Saving choices uses the current strong draft ETag. A stale or superseded draft cannot accept late choices.
After all choices are saved, **Review import** evaluates the complete proposal and creates an immutable
preview.

### Review catalogues

Use one read-only catalogue review rather than separate Teams and Job roles steps. Show:

- teams to create with their colour swatches and hex values;
- existing teams to recolour, including before and after swatches and values;
- matching teams kept unchanged;
- job roles to create and matching roles to reuse.

Skip the step only when the document has no catalogue declarations and no catalogue effects. Provide
**Replace JSON** and, when colour decisions exist, **Change colour decisions**. Returning to decisions
replaces the preview with an editable draft and invalidates later review state.

### Review people

Reuse the established read-only people-review language where it remains accurate. Show every interpretable
person with create, replace, no changes, skip, or invalid status; effective overwrite fields; resolved team,
job role, and manager; and structured issues. Provide All and Errors-only views. Whole-organisation errors
remain visible above the table.

Do not offer inline person edits or per-person policies. Corrections require replacing the JSON; policy
changes return to an editable draft.

### Confirm

Show total declared records and counts for new/reused/recoloured teams, new/reused job roles, created,
replaced, unchanged, skipped, and invalid people. Repeat administrator-role and overwrite warnings. Enable
confirmation only for a valid, current, unconfirmed preview.

Use a specific action label such as **Import organisation data**. Submit the current strong preview ETag and
a durable client-generated idempotency key. Disable duplicate submission and retry an indeterminate outcome
with the identical preview ID, ETag, and key.

### Staleness

Any committed user, team, or job-role change after evaluation makes the preview stale and non-confirmable.
Keep the stale review visible and offer **Regenerate comparison**.

Regeneration reparses nothing: it uses the retained parsed document and policy against a fresh snapshot.
Preserve a team-colour decision only when its team name, displayed current colour, and imported colour are
unchanged. If new or changed colour conflicts require input, regeneration returns to an editable draft;
otherwise it creates a replacement preview. In either case it receives a new UUID and ETag and supersedes
the old resource.

### Summary

After confirmation show committed counts for created and updated people, created teams, recoloured teams,
created job roles, and the resulting organisation revision, plus preview-derived skip and no-change counts.
Offer links to the org chart and administrative catalogue/people pages, plus **Import another JSON**.
Do not present the ephemeral workflow as durable import history.

## Backend Design

### Package boundary

Create `com.jm.simpleorgchart.orgimport` as a sibling of `userimport`. Keep JSON DTOs and parser concerns at
the boundary. Map the parsed document into immutable organisation-import domain records before evaluation.
Do not deserialize directly into JPA entities or expose JPA entities through export.

Candidate responsibilities include:

- export snapshot mapper and controller;
- bounded JSON parser and version dispatcher;
- immutable parsed organisation document;
- draft, colour-conflict, resolution, and preview domain values;
- pure proposal assembler and integrity validator;
- session workflow holder;
- response factories and ETag computation;
- confirmation service, transactional applier, receipt, and audit helper.

It is acceptable to extract a shared immutable organisation snapshot projection from `userimport` when both
features can use it without CSV terminology. Do not delay v1 for a larger generic import framework.

### Workflow state

Store at most one actor-bound organisation-import value per HTTP session:

```text
empty
  -> OrganisationImportDraft
  -> OrganisationImportPreview
  -> OrganisationImportPreview(confirmed=true)
```

The draft contains its UUID, actor UUID, parsed domain document, existing-email strategy, captured
organisation revision and snapshot, discovered colour conflicts, saved resolutions, and monotonically
increasing version for strong ETags. The preview contains an immutable evaluated proposal or validation
issues, review projections, captured revision, and confirmed state.

Raw JSON bytes are not retained after successful parsing. Draft and preview state disappear with session
loss. Durable receipts retain only request identity, committed counts, resulting revision, and timestamp.

### Evaluation pipeline

Keep proposal construction pure:

1. Carry forward entry-level shape and value issues from the structurally parsed document, then validate
   normalized uniqueness.
2. Resolve declared catalogues against the captured snapshot.
3. Require resolutions for every differing existing team colour.
4. Resolve people and the existing-email policy.
5. Resolve team, job-role, and manager references.
6. Build the complete proposed snapshot.
7. Validate reporting-line cycles, self-management, actor self-demotion, and administrator retention.
8. Compute effective actions and overwrite fields by comparison with the captured snapshot.

An invalid evaluation still produces a reviewable immutable preview when the document is structurally
interpretable. Missing colour decisions keep the workflow as a draft rather than appearing as proposal
errors.

### Confirmation transaction

Confirmation must run in one database transaction:

1. Look up an actor-scoped receipt by idempotency key before requiring session state.
2. Acquire `OrganisationWriteGuard`.
3. Verify actor, preview, captured revision, strong ETag, unconfirmed state, and request fingerprint.
4. Revalidate proposal integrity independently of the frontend response.
5. Create missing teams and job roles.
6. Apply approved colour changes to existing teams.
7. Create new people without managers, flush, then apply managers and effective replacements.
8. Project the actual persisted snapshot and verify it equals the approved proposal for all affected data
   while preserving omitted records.
9. Advance the organisation revision once only when at least one effective change occurred.
10. Persist the minimal confirmation receipt in the same transaction.

Any failure rolls back catalogue changes, people changes, revision advancement, and receipt. A no-op import
returns zero effective counts, leaves the revision unchanged, and still records the confirmation result so
an ambiguous retry is safe.

### Confirmation receipts

Use a dedicated `organisation_import_confirmation_receipt` table in v1 rather than changing the existing
CSV receipt contract. Scope uniqueness by actor and idempotency key and prevent a preview from being applied
under multiple keys. Fingerprint the versioned request identity, preview ID, and accepted ETag. Store no
document content, names, emails, colours, proposals, or identity links.

Receipt replay must work after session expiry or application restart. Receipt retention follows the current
indefinite v1 user-import policy until a separate lifecycle decision is made.

## HTTP API Shape

Use the existing import API conventions while keeping resource names distinct:

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/api/organisation-export` | Download the current portable JSON document |
| `GET` | `/api/organisation-import-workflow` | Discover the current session draft or preview |
| `POST` | `/api/organisation-import-drafts` | Upload JSON plus existing-email policy |
| `GET` | `/api/organisation-import-drafts/{draftId}` | Read the editable draft and colour conflicts |
| `PUT` | `/api/organisation-import-drafts/{draftId}/resolutions` | Save policy and team-colour decisions |
| `POST` | `/api/organisation-import-drafts/{draftId}/previews` | Evaluate a complete draft |
| `GET` | `/api/organisation-import-previews/{previewId}` | Read preview and current staleness state |
| `POST` | `/api/organisation-import-previews/{previewId}/drafts` | Return to editable decisions/policy |
| `POST` | `/api/organisation-import-previews/{previewId}/revalidations` | Re-evaluate against current organisation |
| `POST` | `/api/organisation-import-previews/{previewId}/confirmation` | Apply the current preview atomically |

Draft upload uses multipart form data with one `file` part and a small JSON `settings` part so the same
bounded upload conventions as CSV apply. Mutating requests require CSRF. Draft mutations and transitions
require the current strong ETag in `If-Match`; confirmation additionally requires a canonical UUID
`Idempotency-Key`. Empty transition bodies use the existing hardened empty-body boundary pattern.

Responses use discriminated `DRAFT` and `PREVIEW` representations for workflow discovery and revalidation,
because stale revalidation may need to return to unresolved decisions. Use stable error codes and the same
HTTP meanings already established by user import: `400` malformed requests, `404` missing/foreign/superseded
resources, `409` invalid transitions or non-confirmable states, `412` stale preconditions, `422` a complete
draft that cannot produce a valid proposal where appropriate, and `428` missing `If-Match`.

## Correctness and Security

- Every endpoint requires a known local administrator, including export.
- Treat files, filenames, property names, strings, and JSON pointer paths as untrusted.
- Bind all workflow resources to the authenticated local actor and return indistinguishable not-found
  responses for missing and foreign IDs.
- Never trust client-supplied action counts, resolved IDs, proposed UUIDs, or colour-conflict discovery.
- Normalize through the same domain rules used by ordinary writes before comparing keys.
- Validate the complete proposed reporting graph and administrator invariant before confirmation and again
  at the transactional integrity boundary.
- Do not read, export, delete, or update `user_identity` records.
- Use content-disposition filename sanitization and `Cache-Control: no-store` for export.
- Do not include document content or personal data in logs, metrics, exception messages, receipt rows, or
  generic API errors.
- Bound bytes, collection counts, strings, and parser depth. Reject compressed uploads in v1 to avoid
  decompression resource attacks.
- Retain ordinary CSRF, same-origin, session-cookie, and authorization controls.

## Reliability and Concurrency

- Evaluation is side-effect free and uses one revisioned snapshot.
- Strong ETags cover all draft settings/resolutions and all preview data relevant to confirmation.
- Session transitions are compare-and-replace operations so late upload, resolution, revalidation, or
  preview responses cannot overwrite newer state.
- The organisation revision makes any intervening supported write observable. Confirmation compares under
  the write lock and fails without partial mutation when stale.
- Idempotency replay precedes session lookup and returns the original result only for an identical request
  fingerprint.
- No retries are performed automatically for validation or precondition failures. The client only retries
  an indeterminate confirmation with its original durable tuple.
- Synchronous evaluation is acceptable within the 5 MB/1,000-entry-per-array v1 bounds. Measure before
  introducing background processing.

## Testing

### JSON contract and export

- Golden serialization test for the exact v1 field names, nulls, canonical colours, and deterministic order.
- Exported JSON parses as valid v1 input.
- Unsupported versions, unknown fields, duplicate keys, malformed UTF-8/JSON, excessive bytes/depth/counts,
  invalid colours, invalid emails, duplicates, and overlong values are rejected with stable locations.
- Identity links, UUIDs, onboarding state, revisions, and receipts never appear in export.
- Export is blocked with a count when a person lacks a job role.

### Pure merge evaluation

- Missing catalogues and people are created; omitted records remain unchanged.
- Existing names/emails match using current normalization rules.
- Existing job roles and same-colour teams are reused.
- Every differing team colour requires a resolution; both choices produce the expected proposal.
- Existing people exercise `ERROR`, `SKIP`, `REPLACE`, and effective no-change behavior.
- Partial documents resolve valid references against existing state and reject missing ones.
- Manager chains, imported-to-imported managers, existing managers, self-management, and cycles are covered.
- Acting-admin self-demotion and final-admin removal remain invalid.
- Reimporting an unchanged export evaluates to a complete no-op proposal.

### Workflow and API

- Authorization, actor isolation, CSRF, multipart boundaries, size limits, canonical UUIDs, ETags, stale
  transitions, superseded IDs, empty bodies, and session loss follow the established import contract.
- Colour choices survive refresh and bulk actions but are invalidated when either compared colour changes.
- Stale revalidation returns a draft when new decisions are needed and a preview otherwise.
- Export headers prevent caching and provide a safe filename.

### Transaction and idempotency

- Confirmation atomically creates catalogues, updates colours, creates/replaces people, assigns managers,
  advances the revision, and writes the receipt.
- Injected failures at each stage leave organisation state, revision, and receipts unchanged.
- A no-op confirmation leaves the revision unchanged.
- Same actor/key/fingerprint replays identically after session loss; conflicting reuse is rejected.
- Concurrent organisation mutation makes confirmation fail its precondition without partial application.
- Database constraints remain the final backstop for uniqueness and references.

### Frontend and accessibility

- Entry actions are administrator-only and explain inclusion, exclusion, and non-deletion.
- Conditional steps, refresh resumption, replace-file warnings, stale regeneration, and summary recovery work.
- Colour conflicts support keyboard selection; swatches accompany rather than replace labels and hex values.
- Bulk colour actions visibly populate each row.
- Review statuses use text/icons in addition to colour, headings receive focus on step changes, and dynamic
  errors are announced appropriately.

## Documentation and Rollout

- Document the v1 JSON contract, example, limits, merge semantics, identity exclusion, conflict policy,
  endpoints, confirmation recovery, and stable errors in the root README.
- Add a downloadable example only if it can be generated or contract-tested against the same DTOs; avoid a
  manually drifting fixture.
- Record an ADR only if implementation discovers a durable decision not already captured here, such as a
  shared import core or a changed receipt lifecycle.
- Deliver incrementally behind no new runtime dependency when Spring's configured Jackson support is
  sufficient. Keep schema/version dispatch explicit even with one version.
- Rollback is ordinary code rollback before users depend on newer document versions. Once a later
  `orgVersion` is emitted, exporters must not silently downgrade or reinterpret it.
- After deployment, smoke-test export, no-op reimport preview, one team-colour choice, one created catalogue,
  one created person, one replacement, stale regeneration, and idempotent retry.

## Builder Calls

The following are proposed implementation calls rather than user-specified requirements:

- Use `/organisation-data` and link it from the Home administration section rather than primary navigation.
- Name the arrays `jobRoles` and `people` to match product vocabulary.
- Reject unknown properties and duplicate JSON keys.
- Use 5,000,000 bytes and 1,000 entries per top-level array as v1 bounds.
- Block export while any user lacks a job role rather than exporting internal onboarding state.
- Combine team and job-role review into one catalogue step.
- Use a dedicated organisation-import confirmation receipt table in v1.
- Preserve colour decisions across regeneration only when both compared values are unchanged.
- Treat only document-level syntax, version, type, property, depth, byte, and collection-bound failures as
  upload-fatal; make entry-level value, duplicate, and reference issues reviewable.
- Use existing structured audit logging in v1 and defer abandonment analytics until the product has an
  explicit privacy-reviewed analytics capability.

These calls keep the contract explicit and the change bounded. They can be adjusted during design review
without changing the selected dedicated-workflow approach.
