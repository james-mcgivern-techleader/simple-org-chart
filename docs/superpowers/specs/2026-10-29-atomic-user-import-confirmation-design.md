# Atomic User Import Confirmation Design

## Intent

Add an authenticated administrator API that confirms the current session-scoped user-import preview
and applies its immutable proposal as one PostgreSQL transaction. Confirmation rejects invalid or
stale previews, creates all referenced catalogue and user rows safely, validates the complete applied
organisation, advances the organisation revision once when organisation state changes, and returns
committed summary counts.

Every request carries an actor-scoped idempotency key. The application stores a minimal durable
receipt in the same transaction as the import so a client can recover the original successful result
after a lost response, session expiry, application restart, or preview replacement. Receipts are
retained indefinitely in this increment and contain no imported names, email addresses, mappings, or
row data.

## Goals

- Confirm only the current authenticated actor's current, valid, non-stale preview.
- Require both the preview's strong ETag and a client-generated idempotency key.
- Serialize confirmation with every other organisation mutation through the existing singleton row
  lock and compare the captured organisation revision while holding that lock.
- Apply new job roles, teams, users, replacements, roles, and reporting relationships atomically.
- Support forward manager references without exposing an incomplete organisation outside the
  transaction.
- Verify that the fully materialised organisation matches the accepted proposal and retains the
  reporting-graph and administrator invariants before commit.
- Advance the organisation revision exactly once for a changing import and not at all for a true
  no-op.
- Store the confirmation receipt in the same transaction as the organisation change.
- Replay the original success status and body for the same actor, key, preview ID, and ETag.
- Return committed counts for created users, updated users, created job roles, and created teams,
  plus the resulting organisation revision.
- Keep failure responses deterministic and free of imported personal data.

## Non-goals

- Do not add deletion semantics, catalogue renames, team recolouring, undo, or rollback after a
  committed import.
- Do not rerun CSV parsing, mapping compilation, or full preview evaluation during confirmation.
- Do not persist the proposal, parsed CSV source, row results, imported values, or complete import
  history in PostgreSQL.
- Do not expose a confirmation-receipt listing or retrieval API.
- Do not expire or clean up receipts in this increment. A future design may add retention and cleanup
  without changing confirmation semantics.
- Do not support confirmation by a different actor or HTTP session before the first successful
  application.
- Do not make idempotency keys global across administrators.
- Do not add a distributed lock, queue, background job, or new dependency.

## Prerequisite

This design builds on
`docs/superpowers/specs/2026-10-29-session-scoped-import-preview-apis-design.md` and its implementation
plan. In particular it requires the immutable stored preview, actor binding, captured organisation
revision, optional accepted `UserImportProposal`, current-revision ETag calculation, and session
lookup semantics defined there. The preview work landed before the confirmation implementation;
these contracts remain prerequisites for this design.

## Existing Foundations and Constraints

- `OrganisationWriteGuard` obtains a pessimistic lock on the `application_setup` singleton inside an
  existing transaction. Its `OrganisationWrite` advances the revision at most once per transaction.
- Every production user, team, and job-role mutation is required to use that guard, so equal captured
  and locked revisions mean no committed organisation write has occurred since preview evaluation.
- `UserImportProposal` already separates new job roles, new teams, new users, and replacements and
  contains the complete post-import `ProposedOrganisation`.
- Proposed catalogue references use normalized names; proposed user references use normalized email
  addresses. Persistent UUIDs are allocated only while applying the proposal.
- A profile-pending user must have a job role, but its manager is nullable. A manager foreign key
  references `app_user`, so new users can be inserted without manager links and linked after all new
  user rows exist.
- User entities have optimistic row versions. The organisation lock remains the cross-entity
  concurrency boundary; optimistic versions provide an additional failure rather than replacing it.
- Preview state is intentionally session-scoped and ephemeral. A durable receipt is therefore the
  only reliable way to answer a retry after successful commit when that preview is no longer present.

## Approaches Considered

### Chosen: actor-scoped durable receipt in the import transaction

Use `(actor_id, idempotency_key)` as the receipt's primary key. Store a fingerprint of the canonical
preview UUID and exact accepted ETag, the response counts, resulting organisation revision, and a
creation timestamp. Confirmation and receipt insertion share the organisation transaction.

This is the smallest design that makes a successful result recoverable after a lost response,
session loss, or process restart. Actor scoping prevents unrelated administrators from colliding on
ordinary client-generated keys, while the request fingerprint prevents one actor from reusing a key
for another confirmation.

### Rejected: globally unique idempotency key

A global key simplifies the database key but unnecessarily couples administrators. A collision from
another actor would become observable and would complicate authorization without improving safety.

### Rejected: session- or preview-scoped receipt

Keeping the result beside the preview avoids a table, but loses the result on session expiry,
application restart, or preview replacement. It does not solve the response-loss failure the key is
intended to address.

### Rejected: persist the complete proposal or import record

Persisting row data would enable audit and richer recovery, but it expands the privacy, retention,
schema, and product surface substantially. The client needs only the committed result, and the
organisation tables remain the source of truth.

## API Contract

Add:

```text
POST /api/user-import-previews/{previewId}/confirmation
X-XSRF-TOKEN: <current CSRF token>
If-Match: "<opaque strong preview ETag>"
Idempotency-Key: <canonical UUID>
```

The request has no body. The CSRF token is supplied in the `X-XSRF-TOKEN` header rather than in the
request body. `previewId` and `Idempotency-Key` use the lowercase, hyphenated canonical spelling
returned by `UUID.toString()`; the key may be UUIDv4, UUIDv7, or another standards-compliant UUID
version. Requiring a UUID gives the header a bounded, unambiguous representation without introducing
another public identifier grammar.

`If-Match` must contain exactly one strong entity tag. Wildcards, weak tags, lists, malformed values,
and an empty header are invalid requests. A missing `If-Match` returns `428 Precondition Required`.
A syntactically valid but nonmatching ETag returns `412 Precondition Failed`. A missing or malformed
`Idempotency-Key` returns `400 Bad Request`.

The initial successful confirmation and every successful replay return `200 OK` with the same body:

```json
{
  "previewId": "019...",
  "createdUsers": 12,
  "updatedUsers": 4,
  "createdJobRoles": 2,
  "createdTeams": 1,
  "organisationRevision": 43
}
```

`updatedUsers` counts replacements whose effective persisted fields actually changed. A `REPLACE`
row with no overwrite fields is not counted and is not dirtied. Counts are non-negative integers and
are stored on the receipt rather than recomputed during replay. Replays do not expose whether the
result came from the receipt; operational logs may record that distinction without recording actor,
preview, or key values.

The endpoint retains the preview after success. Its captured revision will normally make it stale
after a changing import. A no-op confirmation leaves the revision unchanged, but any later attempt
with a different idempotency key is rejected because the preview has already been confirmed in the
session. The session preview therefore tracks a non-persisted `confirmed` flag after a successful
initial response. Durable replay does not depend on that flag.

Extend the preview representation with `confirmed`. Before confirmation it is `false`; after the
session marks the current preview confirmed it is `true`, `confirmable` is false, and the preview ETag
changes even for a no-op import. The preview ETag therefore incorporates the confirmed flag in
addition to the inputs defined by the prerequisite preview design. This prevents a confirmed no-op
preview from continuing to appear actionable. A changing import is both confirmed and stale after
success. The confirmation response remains authoritative if the process commits but fails before it
can update the session representation.

### Errors

- `401`/`403`: existing authentication and administrator authorization behavior.
- `404 USER_IMPORT_PREVIEW_NOT_FOUND`: no current preview with that ID for the actor/session. This is
  evaluated only when no matching receipt can answer the request.
- `409 USER_IMPORT_PREVIEW_NOT_CONFIRMABLE`: the current preview has no accepted proposal or was
  already confirmed under another idempotency key.
- `409 IDEMPOTENCY_KEY_REUSED`: the actor and key already exist with a different request fingerprint.
- `412 USER_IMPORT_PREVIEW_PRECONDITION_FAILED`: the supplied ETag does not match the current preview
  representation, or the locked current revision differs from the captured revision.
- `428 IF_MATCH_REQUIRED`: `If-Match` is absent.
- `400 INVALID_REQUEST`: malformed or repeated preview/header values, noncanonical UUID spelling,
  invalid entity-tag syntax, or a nonempty request body.
- `500 USER_IMPORT_CONFIRMATION_FAILED`: a fixed safe envelope for unexpected confirmation failures.

Constraint, optimistic-lock, overflow, and unexpected persistence failures use the fixed safe
server-error envelope and roll back the complete transaction and receipt. They must not be translated
into a successful or partially successful confirmation.

## Idempotency Semantics

The idempotency identity is `(authenticated actor UUID, idempotency UUID)`. The request fingerprint is
SHA-256 over a versioned, length-framed encoding of:

1. the canonical preview UUID; and
2. the exact single strong ETag accepted from `If-Match`.

The version byte and length framing avoid ambiguous concatenation and leave room to extend the
fingerprint deliberately. The receipt stores the 32-byte digest, not raw headers.

Receipt lookup happens before session-preview lookup so a successful retry can be answered after
session loss. Authorization and actor extraction still happen first. If a receipt exists:

- equal fingerprint returns its stored `200` response without reading or mutating the preview or
  organisation;
- unequal fingerprint returns `409 IDEMPOTENCY_KEY_REUSED` without revealing the original request;
- no organisation revision or entity state is changed.

If no receipt exists, the service resolves and validates the current session preview, then enters the
transactional applier. The applier obtains the organisation lock and checks the receipt again before
doing any work. This second check closes concurrent same-key races. Because every first application
holds the same organisation lock, only one request can create the receipt; the later request observes
and replays it.

A failed transaction creates no receipt. The same request may be retried. Failures before the
transaction likewise do not reserve a key.

## Receipt Data Model

Add `user_import_confirmation_receipt`:

```text
actor_id                 UUID        not null
idempotency_key           UUID        not null
request_fingerprint       BYTEA       not null, exactly 32 bytes
preview_id                UUID        not null
created_users             INTEGER     not null, >= 0
updated_users             INTEGER     not null, >= 0
created_job_roles         INTEGER     not null, >= 0
created_teams             INTEGER     not null, >= 0
organisation_revision     BIGINT      not null, >= 0
created_at                TIMESTAMPTZ not null
primary key (actor_id, idempotency_key)
```

`actor_id` deliberately has no foreign key to `app_user`: an immutable receipt must not prevent later
user deletion, and a deleted actor cannot authenticate to retrieve it. `preview_id` also has no
foreign key because previews are not persisted. `created_at` is supplied by an injected application
clock in UTC for deterministic tests and future retention work; it is not returned by the API.

Add this table to the consolidated `V1__initialise_db.sql` baseline, matching the repository's current
fresh-database-only migration policy. No deployed upgrade path is introduced. Existing local
databases created from the earlier V1 checksum must be discarded and recreated; document that local
development impact alongside the feature.

Receipts are retained indefinitely. They contain identifiers, counts, a digest, revision, and time,
but no imported personal data. A future cleanup design may delete old receipts by `created_at`; it
must document how clients distinguish an expired key from a never-used key.

## Confirmation Orchestration

Keep HTTP/session orchestration separate from transactional persistence:

1. Parse the preview UUID, idempotency UUID, and exactly one strong `If-Match` value.
2. Authorize the authenticated administrator and derive the request fingerprint.
3. Query for an existing actor-scoped receipt. Replay or reject key reuse immediately when present.
4. Resolve the current stored preview from the actor's session. Require matching ID, actor, accepted
   proposal, confirmability, and an unconfirmed session state.
5. Pass an immutable confirmation command containing the actor, key, fingerprint, ETag, and stored
   preview to a separate transactional applier.
6. After a successful initial application, atomically mark that exact session preview confirmed if it
   is still current. A concurrent session replacement is not rolled back or overwritten; the durable
   receipt remains the authoritative retry result.

Step 6 is session bookkeeping, not part of the database transaction. If the process fails after the
database commits but before marking the session, the same key replays from the receipt. A different
key reaches the applier, which checks for an existing receipt by preview ID and rejects a second
application. The receipt table therefore also has a unique constraint on `preview_id`, ensuring one
committed application per immutable preview regardless of session races or keys.

## Transactional Application

The applier uses one Spring `@Transactional` boundary:

1. Acquire `OrganisationWriteGuard.lock()` and retain the returned `OrganisationWrite` without
   marking it changed.
2. Recheck `(actor, idempotency key)` and replay/reject if a concurrent request created the receipt.
3. Check `preview_id` uniqueness and reject a different-key attempt to reconfirm the preview.
4. Compare the locked organisation revision with the preview's captured revision, and recompute the
   expected preview ETag from the immutable preview plus that locked revision. Both revision and ETag
   must match before writes begin.
5. Validate the proposal's internal reference closure and expected complete graph without rerunning
   CSV evaluation.
6. Create proposed job roles and teams, mapping each proposed normalized reference to its allocated
   persistent UUID.
7. Create new users with all required scalar, role, team, and job-role values but a null manager.
   Record proposed-user-reference to UUID mappings and flush so every possible manager row exists.
8. Load replacement targets, skip replacements with no effective field difference, and apply every
   changed replacement. Resolve and apply manager relationships for both created and replaced users.
9. Flush, read a fresh complete persistence projection inside the transaction, and compare it with
   the proposal after substituting allocated UUIDs. Validate reference closure, exact relevant user
   fields, at least one administrator, and an acyclic reporting graph. Any mismatch is an internal
   application failure and rolls back.
10. If users or catalogues changed, call `OrganisationWrite.markChanged()` exactly once. Flush the
    revision update.
11. Insert and flush the immutable receipt using the resulting revision and committed-action counts.
12. Commit, then return the receipt-derived response.

The applier uses repositories and entity domain methods directly under the one guard. It does not
call the ordinary per-entity mutation services: those services validate intermediate single-user
states and cannot safely express a complete graph replacement with forward references.

## Validation Boundary

Confirmation trusts the server-created proposal as the decision about CSV meaning, but it does not
blindly trust the persistence translation. Validation is split deliberately:

- Preview evaluation proves field rules, manager resolution, administrator policy, and the complete
  proposed reporting graph against a coherent captured snapshot.
- Locked revision equality proves that snapshot is still current according to the application's
  organisation-write contract.
- Pre-write proposal-integrity validation rejects broken internal references before side effects.
- Post-write comparison proves the materialised database state matches the proposal and rechecks the
  complete graph before commit.

Confirmation never holds the organisation lock while parsing CSV or compiling mappings. It performs
only bounded mapping, persistence, and final verification work under the lock.

## No-op Semantics

An accepted proposal may contain only skipped rows or replacements whose effective fields are
unchanged. Confirmation still creates a durable receipt so retry behavior is deterministic, but it
does not dirty users or advance the organisation revision. Its response contains zero created and
updated counts and the unchanged revision.

The unique receipt `preview_id` still consumes that preview: confirmation is an explicit one-time
decision even when its organisation effect is empty.

## Concurrency and Failure Handling

- All first-time confirmations and organisation writers serialize on the existing singleton lock.
- Revision comparison occurs only after acquiring that lock, eliminating the preview-to-commit race.
- Same-key concurrent confirmations converge on one receipt and one result.
- Different-key concurrent confirmations of one preview converge on the unique `preview_id`; only one
  can apply.
- Confirmations of different previews from the same captured revision serialize; after the first
  changing commit, the second fails its revision precondition.
- A no-op confirmation does not invalidate a different preview because it does not advance the
  revision.
- Any exception before transaction commit rolls back catalogues, users, relationships, revision, and
  receipt together.
- A process crash after commit is recoverable through the durable receipt.
- Direct SQL writes that bypass the organisation guard remain outside the application concurrency
  contract, matching the existing revision design.

## Security and Privacy

- Existing administrator authorization applies before both initial application and receipt replay.
- Receipts are scoped by authenticated actor; callers cannot choose an actor ID.
- Preview lookup retains the existing indistinguishable not-found behavior across sessions and
  actors.
- Idempotency conflicts disclose only that the caller reused their own key, never the original
  preview, ETag, counts, or timestamp.
- Do not log idempotency keys, fingerprints, preview IDs, actor IDs, ETags, imported values, mappings,
  proposal contents, or persistence projections.
- Receipt storage contains no imported personal data. UUIDs and timestamps remain operational data
  and receive the same database access controls and backup handling as other application tables.

## Observability

Emit one sanitized structured event after each request outcome with:

- operation `user_import_confirmation`;
- outcome: `applied`, `replayed`, `precondition_failed`, `idempotency_conflict`, or `failed`;
- created/updated counts only for success;
- changing/no-op flag;
- elapsed milliseconds.

Do not emit identifiers, request contents, or exception details. Unexpected confirmation failures are
converted to the fixed safe envelope before reaching general exception logging. Metrics may aggregate
confirmation outcome, latency, changed-user count, and generated-catalogue count.

## Testing Strategy

Use test-first coverage at four levels:

### Value and repository tests

- canonical UUID idempotency-key parsing and rejection;
- exact-one-strong-ETag parsing, including weak/list/wildcard failures;
- stable versioned fingerprint vectors and separation between preview IDs/ETags;
- receipt round trip, composite identity, unique `preview_id`, non-negative checks, exact 32-byte
  fingerprint check, UTC timestamp, and absence of actor/preview foreign keys.

### Service tests

- matching receipt replay before session lookup;
- mismatched fingerprint conflict without leaking stored values;
- missing, invalid, stale, already-confirmed, and actor-mismatched previews;
- reference mapping for proposed catalogues and users;
- manager-forward-reference materialisation;
- changed versus identical replacement counting;
- no-op receipt with unchanged organisation revision;
- proposal-integrity and post-write mismatch rollback;
- final-administrator and cycle validation rollback.

### PostgreSQL concurrency and transaction tests

- organisation mutation between preview and confirmation causes precondition failure with no writes;
- two same-key requests produce one application and equal responses;
- two different keys for one preview produce one application and one already-confirmed conflict;
- a constraint, optimistic-lock, validation, revision-overflow, or receipt-insert failure rolls back
  users, catalogues, relationships, revision, and receipt;
- a committed result can be replayed after discarding the HTTP session and rebuilding the Spring
  application context against the same database.

### API and security tests

- required headers, malformed values, status/error codes, exact success body, and empty request body;
- administrator-only access and header-only CSRF behavior for confirmation;
- initial success and replay both return `200` with equal bodies;
- GET of a successfully confirmed preview reports `confirmed=true`, `confirmable=false`, and a new
  ETag even when confirmation was a no-op;
- foreign-session confirmation fails before commit, while the original actor can replay a committed
  receipt without the original session;
- logs and errors contain no imported values, identifiers, ETags, fingerprints, or keys.

## Documentation

Extend the README import-preview section with the confirmation endpoint, required headers, UUID key
format, status codes, response counts, stale behavior, and retry examples. State that receipts are
minimal, durable, actor-scoped, retained indefinitely for now, and are not import history. Document
that a client must reuse both the same key and the same preview/ETag request after an ambiguous
network outcome.

## Acceptance Criteria

- A valid current preview is applied exactly once as one database transaction.
- The database never exposes a committed partial import.
- A changing import advances the organisation revision once; a no-op does not advance it.
- A confirmed preview is no longer confirmable, and its session representation and ETag record that
  state even when the import was a no-op.
- The persisted complete organisation matches the accepted proposal and remains acyclic with at least
  one administrator.
- Retrying the same actor/key/preview/ETag returns the original success after session loss or process
  restart.
- Reusing the actor/key for another preview or ETag returns a conflict and changes nothing.
- A stale revision, ETag mismatch, invalid proposal, or persistence failure changes neither
  organisation state nor receipts.
- Successful responses contain only the preview ID, committed counts, and resulting revision.
- Durable receipts contain no imported personal data and are retained indefinitely.
