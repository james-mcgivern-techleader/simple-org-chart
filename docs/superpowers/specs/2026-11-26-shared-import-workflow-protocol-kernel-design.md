# Shared Import Workflow Protocol Kernel Design

## Intent

Replace the independently evolved user-import and organisation-import protocol implementations with one
small shared kernel. At the same time, make a deliberate breaking cleanup of the internal HTTP API because
Simple Org Chart is still local-development software and its embedded frontend is the only client.

Both imports will use one draft-first workflow, one resource topology, one concurrency and recovery model,
one error-envelope contract, and one frontend transition runner. CSV parsing, JSON parsing, evaluation,
proposal construction, confirmation application, review projections, and wizard screens remain owned by
their respective domains.

The purpose is not merely to reduce class count. The shared code must make protocol rules such as ETag
preconditions, actor isolation, idempotent confirmation, race recovery, and indeterminate-outcome
reconciliation difficult to implement differently by accident.

## Why Now

The original organisation JSON-import design deliberately deferred generalisation until duplication showed
the correct boundary. That evidence now exists:

- at least 43 directly suffix-matched `UserImport*` and `OrganisationImport*` backend types;
- identical or nearly identical idempotency keys, confirmation fingerprints, receipt IDs, JDBC diagnostic
  suppression, request-boundary checks, workflow-session compare-and-replace operations, and confirmation
  replay logic;
- parallel frontend API decoding, ETag agreement checks, pending-confirmation storage, late-response
  suppression, mutation locking, rediscovery, and reconciliation;
- observed drift in error-envelope strictness, confirmation recovery, status-code use, and whether a
  rediscovered workflow proves an attempted transition succeeded.

Continuing with two protocol implementations would make the next safety fix require two subtly different
changes. Generalising the domain engines would move in the opposite direction and couple unrelated CSV and
JSON concepts.

## Goals

- Give user and organisation imports the same draft-first resource lifecycle.
- Expose both workflows under one consistent `/api/imports/{type}` HTTP topology.
- Standardise workflow envelopes, ETag headers and preconditions, status codes, and error codes.
- Make actor isolation and workflow compare-and-replace semantics shared and testable once.
- Make confirmation receipt-first replay, key-conflict handling, race recovery, and confirmed-state updates
  follow one coordinator algorithm.
- Make frontend decoding, pending-confirmation persistence, stale-response suppression, mutation locking,
  and reconciliation follow one reusable implementation.
- Retain domain-specific request bodies, validation issues, previews, confirmation summaries, and UI flows.
- Remove obsolete duplicate types and the unused direct user-preview creation API.
- Keep the refactor incremental inside the branch, even though the resulting application contract is an
  atomic cutover.

## Non-goals

- Do not create a format-neutral parser, evaluator, proposal, or confirmation applier.
- Do not translate organisation JSON into CSV concepts or user CSV into organisation-document concepts.
- Do not merge the two confirmation receipt tables or their domain-specific result columns.
- Do not make issue locations share one artificial CSV/JSON model.
- Do not introduce import history, persistent drafts, background jobs, remote imports, or multiple concurrent
  workflows of one type.
- Do not add API versioning, deprecated route aliases, dual response shapes, or a production migration
  period.
- Do not add a new runtime dependency.

## Anti-goals

- A shared abstraction that needs CSV mappings or team-colour decisions in its type parameters is too broad.
- A generic hook that merely moves both existing hooks into one larger conditional file is not a useful
  kernel.
- A protocol refactor that weakens confirmation replay, actor privacy, ETag validation, or atomic application
  is a failure even if it removes code.
- Rediscovery alone must never turn a definitive precondition failure into a reported successful action.
- An indeterminate mutation must never be credited unless current server state proves that exact logical
  transition occurred.

## Constraints and Assumptions

- The application is a Spring Boot 4.1.1 monolith with a React 19 embedded frontend.
- The embedded frontend is the only API client.
- The application has not been deployed to production; no mixed-version, rolling-deployment, or old-tab
  compatibility period is required.
- Backend, frontend, tests, and documentation may change atomically in one release.
- Existing PostgreSQL confirmation receipt tables and their stored data shapes remain valid.
- Pending confirmation still stores the exact `{ previewId, etag, idempotencyKey }` tuple in
  `sessionStorage`; the storage keys may remain domain-specific.
- Existing authorization, CSRF, upload bounds, organisation write guard, transactional application, and
  privacy rules remain in force.

## Approaches Considered

### Chosen: contract-first protocol kernel with an atomic API cleanup

Define the common external contract first, then extract the backend and frontend machinery that enforces
it. Migrate both workflows to the new contract and delete the old routes and duplicate protocol types in
the same change set.

This approach is large enough to remove the demonstrated duplication while keeping domain algorithms
separate. The absence of production consumers makes the breaking cleanup cheaper and safer than carrying
compatibility adapters that would obscure whether the new kernel is actually authoritative.

### Preserve the current APIs and hide their differences behind adapters

This would reduce deployment risk for a public API, but there is no public client to protect. It would also
encode accidental differences such as `409` versus `412`, body/header ETag duplication, and incompatible
error decoders into permanent adapter policy. Rejected because it preserves the drift the work is intended
to remove.

### Generalise the entire import domain

Create generic draft, preview, issue, proposal, parser, engine, applier, and UI types. This could remove more
files, but CSV mappings, structural JSON, colour decisions, position import, and user mapping autosave do not
share a stable domain model. Rejected because it would replace duplication with a type-heavy framework and
increase regression risk.

### Add shared conformance tests but retain both implementations

This would slow future drift with little implementation risk. It does not address the duplicated safety
code or give future import workflows a single protocol implementation. Retained as a testing technique, not
as the architecture.

## Canonical HTTP Contract

### Resource topology

`{type}` is exactly `users` or `organisation`.

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/api/imports/{type}/workflow` | Discover the current actor-bound workflow |
| `POST` | `/api/imports/{type}/drafts` | Upload a file and create a draft |
| `GET` | `/api/imports/{type}/drafts/{draftId}` | Read the current draft |
| `PUT` | `/api/imports/{type}/drafts/{draftId}` | Replace editable draft settings or resolutions |
| `POST` | `/api/imports/{type}/drafts/{draftId}/previews` | Create a preview from the current draft |
| `GET` | `/api/imports/{type}/previews/{previewId}` | Read the current preview |
| `POST` | `/api/imports/{type}/previews/{previewId}/drafts` | Return the current preview to an editable draft |
| `POST` | `/api/imports/{type}/previews/{previewId}/revalidations` | Re-evaluate against current organisation state |
| `POST` | `/api/imports/{type}/previews/{previewId}/confirmations` | Confirm atomically and idempotently |

The existing `/api/user-import-*`, `/api/organisation-import-*`, and direct
`POST /api/user-import-previews` routes are removed. The embedded user-import UI already uses drafts, so
direct preview creation does not represent a needed product flow.

Organisation export remains at `/api/organisation-export`; it is not part of the import workflow protocol.

### Workflow envelope

Every endpoint that returns current draft or preview state uses the same discriminated envelope:

```json
{ "kind": "empty" }
```

```json
{ "kind": "draft", "draft": { "id": "..." } }
```

```json
{ "kind": "preview", "preview": { "id": "..." } }
```

The domain representation fills the remaining fields. JSON discriminator values are lowercase. Workflow
discovery returns `200 OK` with the empty envelope instead of `204 No Content`, so every successful discovery
has one decodable shape.

Successful upload and resource transitions return `201 Created`, the new workflow envelope, `Location`, and
`ETag`. Draft replacement returns `200 OK` and the draft envelope. Resource reads return `200 OK`, or
`304 Not Modified` for a matching `If-None-Match`.

Revalidation always returns a workflow envelope. User revalidation currently produces a preview;
organisation revalidation may produce either a draft or a preview when colour decisions must be revisited.

### ETags and preconditions

- The HTTP `ETag` header is the sole wire representation of the current validator. Domain JSON no longer
  contains a duplicate `etag` property.
- The frontend transport layer reads the header and associates it with its local workflow resource model.
- Every mutation of an existing draft or preview requires exactly one current strong `If-Match`, including
  user-preview revalidation.
- Missing `If-Match` returns `428 IF_MATCH_REQUIRED`.
- Weak, wildcard, blank, malformed, or repeated validators return `400 INVALID_REQUEST`.
- A current resource whose validator no longer matches returns `412 IMPORT_PRECONDITION_FAILED`.
- A missing, foreign, or superseded resource remains indistinguishable as `404`; the server does not reveal
  whether an ID belongs to another actor.
- Draft and preview ETag input data remain domain-specific. The kernel owns strict parsing and safe digest
  framing, not the choice of domain fields included in a validator.

### Request bodies

Draft upload remains multipart with exactly one `file` part and one JSON `settings` part. User upload
settings carry the first-row mode and optional draft/preview inheritance reference; organisation upload
settings carry the existing-email strategy. Inheritance remains user-domain behavior and must reference the
actor's current workflow.

`PUT` replaces the complete editable configuration for the current draft:

- user import supplies mappings and existing-email strategy;
- organisation import supplies existing-email strategy and team-colour decisions.

Draft-to-preview, preview-to-draft, revalidation, and confirmation requests have no body or body content
type. The shared request boundary rejects content-length bodies, unknown-length bodies, and multipart parts.

### Error envelope and codes

All API errors require these fields and may add operation-specific fields:

```json
{
  "status": 412,
  "code": "IMPORT_PRECONDITION_FAILED",
  "message": "Import resource changed",
  "path": "/api/imports/users/previews/.../revalidations"
}
```

The frontend validates the required fields and correct status but permits documented extensions. Domain
success representations remain strict decoders. This is the canonical resolution of the current frontend
error-envelope strictness drift.

Shared codes are:

| Status | Code | Meaning |
| --- | --- | --- |
| `400` | `INVALID_REQUEST` | Malformed ID, header, body, multipart request, or JSON request |
| `404` | `IMPORT_DRAFT_NOT_FOUND` | Draft is absent, foreign, or superseded |
| `404` | `IMPORT_PREVIEW_NOT_FOUND` | Preview is absent, foreign, or superseded |
| `409` | `IMPORT_WORKFLOW_CHANGED` | An unconditioned upload lost a concurrent session-workflow race |
| `409` | `IMPORT_PREVIEW_NOT_CONFIRMABLE` | Preview is invalid or already confirmed under another key |
| `409` | `IDEMPOTENCY_KEY_REUSED` | Actor/key is bound to another request fingerprint |
| `412` | `IMPORT_PRECONDITION_FAILED` | Current draft/preview or organisation state no longer matches |
| `422` | `IMPORT_DRAFT_INVALID` | Upload is structurally invalid or a draft cannot transition |
| `428` | `IF_MATCH_REQUIRED` | A required precondition header is absent |
| `500` | `IMPORT_CONFIRMATION_FAILED` | Confirmation outcome is unknown to the client |

An upload rejected before a draft can be created returns `422 IMPORT_DRAFT_INVALID` with domain issues and
does not replace the existing workflow. A draft-to-preview rejection returns the same code plus the
authoritative draft workflow and its `ETag`, allowing the frontend to adopt server truth without pretending
the transition succeeded.

### Confirmation

Confirmation requires exactly one strong `If-Match`, one lowercase canonical UUID `Idempotency-Key`, a
canonical preview ID, and an empty body.

Success returns `200 OK`:

```json
{
  "previewId": "...",
  "organisationRevision": 43,
  "summary": {}
}
```

`summary` is strict and domain-specific. User import reports its user/catalogue counts; organisation import
reports people, catalogue, colour, and position counts. The protocol kernel depends only on preview identity
and replayable result equality, not summary fields.

The durable tuple remains `{ previewId, etag, idempotencyKey }`. An indeterminate network or `5xx` result
retains that tuple and retries it unchanged, even if later discovery exposes a different confirmed-state
ETag. Definitive stale, non-confirmable, or key-reuse outcomes clear the tuple.

## Backend Protocol Kernel

Create a focused `com.jm.simpleorgchart.importworkflow` package. Exact class names may be adjusted during
planning, but responsibilities are fixed.

### Shared value and boundary primitives

- Canonical UUID parsing for resource IDs and idempotency keys.
- `ImportIdempotencyKey` shared by both confirmation commands and receipt entities.
- `StrongEtag` strict parser for precondition headers.
- Versioned confirmation fingerprint framing over preview ID and accepted ETag.
- Shared embeddable confirmation receipt key `(actorId, idempotencyKey)` while retaining separate receipt
  entities and tables.
- Safe SHA-256 framing/encoding helpers used by domain ETag factories.
- Actor extraction, exact multipart-part validation, exact single-header validation, and hardened empty-body
  validation.
- One shared JDBC diagnostic-suppression registration for expected receipt-uniqueness races.

### Workflow store

A generic actor-bound store owns the synchronized mechanics currently repeated by the two session beans:

- actor-filtered current lookup;
- unconditional replacement;
- opaque session-version replacement for long-running uploads;
- replacement by current workflow ID;
- draft replacement by ID and draft version;
- preview replacement by exact captured instance;
- executing a confirmation operation while the expected preview remains current.

Stored domain records implement small protocol interfaces exposing only `id`, `actorId`, and, for drafts,
`version`. Session-scoped user and organisation components remain thin typed wrappers so Spring injection and
domain service signatures stay clear. The store must not know mappings, documents, evaluations, proposals,
or review fields.

### Confirmation coordinator

One coordinator implements the safety algorithm through typed domain ports:

1. Build the versioned request fingerprint.
2. Look up the actor/idempotency receipt before consulting session state.
3. Replay an identical fingerprint or reject conflicting key reuse.
4. Claim the expected actor-bound preview through the workflow store.
5. Ask the domain port to validate confirmability.
6. Invoke the domain transactional applier with the exact validated preview and request identity.
7. Mark only that still-current preview confirmed, and only when the outcome represents an initial apply.
8. If the preview claim loses a race, recheck the durable receipt before deciding not-found or
   already-confirmed.
9. Convert unexpected runtime failures to the fixed confirmation failure without logging request or import
   data.

Domain adapters provide receipt lookup and result conversion, confirmability validation, confirmation
command construction, transactional application, immutable confirmed-preview replacement, and aggregate
audit reporting. The coordinator does not perform domain writes or interpret proposal contents.

The stronger existing behaviors are preserved: receipt-first replay works after session loss, a concurrent
receipt commit can recover a racing request, a replay outcome does not falsely mark unrelated session state,
and confirmed state is never applied to a replacement preview.

### Protocol failures and HTTP projection

Use shared protocol failure reasons with the import type and operation context needed for safe messages.
`ApiExceptionHandler` projects those reasons to the canonical status/code table. Domain validation errors
retain domain issue types and are added as extensions to the common envelope.

This replaces paired not-found, changed, If-Match, idempotency, precondition, already-confirmed, and
confirmation-failed exception classes where they contain no domain behavior.

## Frontend Protocol Kernel

Create a focused `frontend/app/features/import-workflow/` module.

### Transport and decoding

Shared functions own:

- safe JSON reading and record checks;
- authentication/access-denied passthrough;
- required-field error-envelope decoding;
- body/header workflow decoding and ETag attachment;
- generic changed, definitive failure, and indeterminate classification;
- empty-body transition requests;
- confirmation request construction and common outcome classification.

User and organisation API modules provide their base type, multipart settings, update body, strict domain
decoders, issue decoder, and confirmation-summary decoder. They remain thin and readable rather than being
generated from a large configuration object.

### Pending confirmation store

A factory owns strict decoding, loading, saving, and clearing of the exact confirmation tuple. Each workflow
supplies only its storage key. Corrupt data is removed and never sent. The tuple schema and recovery behavior
remain identical across imports.

### Transition and reconciliation runner

A reusable React hook owns:

- mounted-state tracking;
- monotonically increasing operation generations;
- late-response and post-unmount suppression;
- one transition at a time;
- mutation status start/finalization;
- initial discovery and explicit reload;
- adoption of authoritative workflow state;
- gating unrelated mutations while a confirmation tuple is pending;
- rediscovery and proof-based reconciliation.

The runner distinguishes two failure classes:

- A definitive `changed` or precondition response means the attempted mutation did not succeed. Rediscovery
  may update the UI, but the action returns failure even when recovered state resembles its target.
- An indeterminate network, malformed-success, or server outcome triggers rediscovery. The action returns
  success only when a domain-supplied predicate proves the exact transition occurred; otherwise it adopts
  server truth and reports failure.

Proof predicates compare resource identity and operation-specific state. Examples include a new preview ID
after generation, a new draft ID after upload, or the exact saved organisation decisions after a resolution
update. Merely finding any draft or preview is insufficient.

User mapping-save coalescing stays outside the runner because it is a domain interaction pattern. The runner
provides the transition gate and current workflow access it needs. Organisation confirmation-result display
and storage also remain domain-owned.

## Domain Ownership

The following remain in `userimport` and `features/user-import`:

- CSV parsing and limits;
- first-row and mapping expressions;
- mapping samples and queued autosave;
- user/team/job-role row evaluation and review;
- user proposal validation and confirmation application;
- user confirmation summary and review UI.

The following remain in `orgimport` and `features/organisation-data`:

- portable JSON parsing, schema version, and limits;
- catalogue merge planning;
- team-colour conflicts and decisions;
- people and position evaluation and review;
- organisation proposal validation and confirmation application;
- organisation confirmation summary, export, and review UI.

Neither domain imports the other's types. Both depend inward on the protocol kernel.

## Correctness, Security, and Privacy

- All endpoints remain administrator-only and use the existing CSRF policy.
- Missing and foreign resource IDs remain indistinguishable.
- External IDs, headers, multipart boundaries, JSON, CSV, and persisted browser state remain untrusted.
- Shared error and audit paths must not expose actor IDs, preview IDs, idempotency keys, ETags, fingerprints,
  imported values, mappings, JSON pointers containing values, proposals, or receipt contents.
- Confirmation remains one domain transaction under `OrganisationWriteGuard`; the coordinator does not add
  a second transaction boundary.
- Receipt lookup remains actor-scoped, preview IDs remain independently unique within each receipt table,
  and matching replay remains available after session loss or application restart.
- No receipt table or lifecycle migration is introduced.

## Test Strategy

### Shared backend contract tests

Run the same protocol cases for both import types:

- lowercase workflow envelopes including `empty`;
- route topology, authorization, CSRF, canonical IDs, and actor isolation;
- `ETag` header without a JSON `etag` property;
- `If-None-Match` reads and exact strong `If-Match` mutations;
- missing, repeated, weak, wildcard, malformed, and changed preconditions;
- empty-body rejection including unknown-length and multipart bodies;
- missing, foreign, superseded, and raced resources;
- upload race and compare-and-replace behavior;
- receipt-first replay, key reuse, session loss, concurrent commit, second-key preview reuse, and unexpected
  failure sanitization.

Domain API tests continue to assert exact draft, preview, issue, and confirmation-summary fields.

### Shared frontend contract tests

Test once for both configured import types:

- workflow discovery and ETag attachment;
- required-field error envelopes with permitted extensions;
- malformed success bodies and missing/mismatched ETag headers;
- exact confirmation request and result classification;
- confirmation tuple validation, corruption cleanup, persistence, replay, and clearing;
- late-response and unmount suppression;
- definitive changed outcomes never credited;
- indeterminate outcomes credited only with a passing proof predicate;
- recovery adopting server truth even when it cannot credit the attempted action.

Domain hook tests retain mapping-save coalescing, team-colour decision equality, domain error presentation,
navigation, and confirmation-summary behavior.

### End-to-end verification

Retain complete user and organisation import journeys covering upload, draft editing, preview, return to
draft, stale revalidation, confirmation, ambiguous retry, refresh recovery, and replacement import. Update
them to the new routes and envelopes rather than preserving old-contract assertions.

## Delivery and Rollback

Implementation should still proceed in reviewable internal stages:

1. Add shared contract tests and kernel primitives.
2. Add the workflow store and migrate session mechanics.
3. Add the confirmation coordinator and migrate both services.
4. Replace the controllers and error projection with the canonical routes and envelopes.
5. Add frontend transport, storage, and transition-runner primitives.
6. Migrate user import, including removal of direct preview creation.
7. Migrate organisation import.
8. Delete old routes, duplicate protocol classes, and obsolete tests.
9. Update the README, design history, and an ADR recording the shared-kernel boundary.

The branch is not expected to be usable between every internal stage, but each stage must have focused tests
before the next begins. Final integration is atomic because backend and embedded frontend ship together.

Before commit, rollback is ordinary file-level or commit-level reversion. After the local-development
cutover, rollback means reverting backend and frontend together; no database rollback is required because
receipt schemas are unchanged.

## Documentation Decisions

- Update the root README to describe only the new routes, envelopes, statuses, and confirmation recovery.
- Add an ADR for the protocol-kernel boundary because the earlier organisation-import design explicitly
  deferred this decision until evidence existed.
- Add a current-disposition note to the earlier organisation JSON-import design explaining that its
  deliberate duplication has now supplied that evidence and is superseded only for protocol machinery.
- Keep domain-specific CSV and JSON documentation separate.

## Builder Calls

The following are design calls inferred from the repository and confirmed local-development context:

- Use an atomic breaking cutover with no versioned or deprecated API.
- Use `users` and `organisation` as the two route type segments.
- Use lowercase workflow discriminator values.
- Return `200 {"kind":"empty"}` instead of `204` for workflow discovery.
- Make the `ETag` header authoritative and remove JSON `etag` fields.
- Normalize current-resource precondition failures to `412`.
- Permit extensions on the common error envelope while keeping success decoders strict.
- Remove direct user-preview creation and the structural-preview state it alone can create.
- Retain separate receipt tables and domain confirmation summaries.

No product decision remains open before implementation planning.
