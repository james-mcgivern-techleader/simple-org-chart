# Organisation Change History Design

## Intent

Add an administrator-only, human-readable history of every successful transaction that advances the
organisation revision. The history must explain who changed what and when, preserve previous and new
values, distinguish imports from manual and self-service edits, retain a snapshot before every bulk
import, support a strict global undo/redo stack, and compare the organisation at two dates using
side-by-side org charts.

Keep the existing relational model as the live source of truth. Add a transactional, append-only event
ledger and CQRS-style history projections beside it. Events must be semantic, versioned, complete, and
deterministically replayable so this work narrows a possible future move to event-sourced writes without
requiring that rewrite now.

This application is still in development. Incorporate the feature into the consolidated V1 schema and
assume fresh databases. Do not add a backfill, compatibility migration, or synthetic history for an
existing installation.

## Decisions from discovery

- After the revision-0 baseline, every transaction that advances the organisation revision belongs to the
  same history, including structural administration, catalogue edits, user administration, self-service
  profiles, profile photos, custom fields, CSV user imports, and organisation JSON imports.
- The complete ledger, comparisons, retained historical values, and undo/redo controls are available to
  administrators only.
- Initial provisioning and setup are folded into one permanent revision-0 baseline when setup first reaches
  `COMPLETE`. The baseline is visible but is not an undo/redo stack entry. Authentication-driven changes
  after that baseline are ordinary changes with an explicit authentication source. Attribute them to the
  local user resolved or created by the verified login, even though the `LocalOidcUser` principal does not
  exist until provisioning completes.
- Authentication identity links remain outside organisation history. Undoing a local-user deletion restores
  organisation/profile state but not the cascaded issuer/subject link; a later verified login may relink the
  restored user through the application's normal unique-email and conflict policy.
- Undo uses one strict global last-in-first-out stack across all revision-producing features. An older
  change cannot be undone until every later active change has been undone, even when later changes are
  unrelated.
- Administrators may select a contiguous range from the top of the undo or redo stack. The server
  executes the range serially, one independent transaction per selected change, newest-first for undo and
  original-order for redo. The range is intentionally not atomic.
- A failed item stops range processing. Earlier successful items remain committed and visible; unstarted
  items remain available after the administrator refreshes and confirms again.
- Successfully undone changes remain redoable until any successful ordinary change occurs. An ordinary
  change clears the redo path. Failed and no-op requests do not.
- Replaced and deleted profile-photo bytes are retained so photo revisions remain undoable and redoable.
  Future administrator database-cleanup work is outside this design.
- Date comparison uses two complete org charts side by side. Changed nodes and before/after values are
  highlighted. Changes that do not render naturally in an org-chart node appear in an accompanying
  human-readable change list.
- The chosen architecture is a transactional event ledger with semantic events. Full event sourcing is
  explicitly deferred.
- Revision 0 is the immutable completed-setup baseline and the floor of historical replay. The first
  ordinary post-setup change is revision 1; undo can never move below revision 0.

## Goals

- Persist one immutable completed-setup baseline at revision 0 and exactly one immutable change set for
  every effective post-baseline organisation revision.
- Identify the actor, event time, source, revision, and correlation or receipt identifiers for each
  change set.
- Record ordered semantic events with complete previous and new state sufficient for deterministic replay
  and inverse application.
- Produce stable, human-readable ledger entries without deriving their meaning from mutable live data.
- Preserve import provenance and a full pre-import history snapshot in the same transaction as a
  successful bulk import.
- Reconstruct the historical organisation at any recorded revision and map a requested instant to the
  last committed revision at or before that instant.
- Reverse and reapply complete change sets while preserving domain invariants, existing optimistic
  locking, import idempotency, and organisation revision serialization.
- Retain historical photo content required by undo, redo, and historical state reconstruction.
- Make the event contracts useful as a future event-sourcing boundary without making the ledger the live
  source of truth now.
- Keep no-op and rolled-back work out of the ledger and revision sequence.

## Non-goals

- Do not replace the current JPA entities and relational tables with event-sourced aggregates.
- Do not introduce a broker, asynchronous event bus, distributed projection service, or eventual
  consistency inside this monolith.
- Do not preserve or migrate history from a database created before this V1 design.
- Do not allow non-administrators to browse history, compare dates, or perform undo/redo.
- Do not support selective events within a change set, non-contiguous ranges, or undoing an older change
  while a newer active change remains.
- Do not expose or reverse pre-completion setup steps as history; revision 0 is a permanent floor.
- Do not make a selected undo/redo range atomic.
- Do not add scheduled cleanup, retention controls, historical blob deletion, ledger export, or legal-hold
  workflows.
- Do not add cryptographic hash chains, external notarisation, or claim compliance-grade tamper evidence.
- Do not replay authentication identities, sessions, OIDC links, import workflow drafts, previews, or
  confirmation receipts as organisation state.

## Anti-goals

- Advancing the organisation revision without a committed semantic change set is a failure.
- Committing ledger events for a transaction whose organisation mutation rolls back is a failure.
- A human-readable entry that depends on a later rename or deletion to remain understandable is a
  failure.
- An undo that silently skips part of a change set or violates reporting-line, occupancy, administrator,
  profile, or catalogue invariants is a failure.
- Clearing redo after a failed request or no-op is a failure.
- Continuing a range after one item fails is a failure.
- Exposing historical profile values or photo bytes to a non-administrator is a failure.
- Treating generic row or JSON diffs as the authoritative event contract is a failure.

## Existing foundations and constraints

- `OrganisationWriteGuard` locks the singleton `application_setup` row for every supported organisation
  mutation. `OrganisationWrite` advances the revision once per effective transaction, even when nested
  services share the transaction.
- Optimistic entity versions, ETags, import preview revisions, and reporting/occupancy constraints already
  protect normal writes.
- CSV and organisation JSON confirmation paths already carry actor IDs, stable preview IDs, idempotency
  keys, durable confirmation receipts, captured organisation revisions, and reviewed proposals.
- Manual and self-service controllers do not consistently pass an actor and source to service methods.
  Attribution must become an explicit command boundary rather than being inferred deep inside domain
  services from a global security context.
- The current revision covers users, positions, teams, job roles, setup, standard and custom profile data,
  field definitions and options, field visibility, and profile photos.
- During initial setup, the organisation revision remains 0 and no ordinary history is created. Completing
  setup persists the revision-0 baseline from the resulting complete state. Every later effective change
  follows normal event-ledger rules.
- Profile photos are processed JPEG blobs in PostgreSQL. Replacement currently overwrites the prior bytes
  and deletion removes them.
- PostgreSQL and the Spring transaction remain the atomic boundary. History must commit with live state,
  not through an after-commit callback.
- The current frontend is React Router, React, TypeScript, Material UI, generated OpenAPI contracts, and
  administrator-gated navigation.

## Approaches considered

### Chosen: transactional semantic event ledger with CQRS-style reads

Keep the current relational tables as the source of live organisation state. Every effective write records
one change set and one or more versioned semantic events in the same database transaction that advances
the organisation revision. Synchronous projections support ledger queries, the logical undo/redo cursor,
and checkpoints; deterministic replay supports historical comparison.

This preserves the established domain, import, concurrency, and relational integrity model while adding
the history boundary the product needs. Complete semantic payloads and pure event appliers deliberately
reduce a future event-sourcing migration, although the current JPA write path would still need replacing
before events could become authoritative.

### Rejected: full event sourcing and CQRS now

Make the event stream authoritative and rebuild current state through projections. This produces the
cleanest theoretical replay model but requires replacing all existing JPA mutation paths, both import
appliers, projection lifecycle and rebuild operations, and much of the concurrency and recovery test
surface. It is estimated at roughly 450–670 idealised person-hours versus 240–360 for the chosen approach.
The additional risk does not buy required product behaviour now.

### Rejected: complete snapshot after every revision

Persist the whole organisation for each revision and generate differences between adjacent snapshots.
This simplifies point-in-time reads but duplicates photo and profile state aggressively and loses domain
intent: a reporting reassignment becomes a collection of row differences instead of a stable semantic
event. Human text and future event-sourcing compatibility would require a second event model anyway.

### Rejected: database triggers or temporal row auditing

Database-level capture can detect low-level mutations but does not naturally carry the authenticated
actor, import receipt, source, command intent, or ordered domain semantics. It would create a second place
to understand invariants and would make safe inverse commands harder rather than easier.

## Domain model

### Change set

A change set is the immutable envelope for one effective post-baseline transaction and one resulting
organisation revision. Store at least:

- UUIDv7 change-set ID.
- Non-negative unique organisation revision.
- committed-at `Instant` supplied by the application `Clock` and rendered in the viewer's local time.
- Acting local-user UUID and a denormalised display-name snapshot. Do not require a live foreign key: an
  actor may later be renamed or deleted. For authentication provisioning, bind the context to the local
  user as soon as that user is resolved or created and before the first semantic event is recorded.
- Source enum with explicit values for authentication, administrator edit, self-service edit, CSV user
  import, organisation JSON import, undo, and redo. The separate baseline kind records completed setup.
- Optional correlation identifiers: HTTP command/idempotency ID, import preview ID, and durable receipt ID.
- Optional `undoesChangeSetId` or `redoesChangeSetId`; exactly one is present for control change sets and
  neither is present for ordinary change sets.
- Parent ordinary change-set ID for the logical active stack. This is separate from monotonically
  increasing organisation revision because undo and redo also create new revisions.
- Human summary inputs that cannot safely be recovered from mutable state. The formatted prose itself may
  be projected, but its arguments must be immutable.

The change-set row and event rows are append-only through application repositories. There is no update or
delete API. Mutable stack and query projections are explicitly derived data, not part of the ledger.

### Revision-0 baseline

While setup is `UNCLAIMED`, `JOB_ROLE`, `TEAM`, or `PROFILE`, keep `organisation_revision` at 0 and do not
create ordinary ledger entries. When the owner completes the profile and setup first reaches `COMPLETE`,
persist one immutable baseline record and a complete `OrganisationHistoryState` checkpoint in that same
transaction. Record the owner as the establishing actor and the completion time as the baseline time.

The baseline is visible as “Initial organisation established,” has revision 0 and kind `BASELINE`, and is
never an ordinary stack action. It has no inverse, cannot be selected for undo or redo, and remains the
parent/floor for the first ordinary change. A failed setup-completion transaction creates no baseline.
Restarting or retrying completed setup cannot create a second baseline.

Historical comparison has no state before the baseline time. Revision 0 means the completed baseline, not
the empty unclaimed database seed.

### Event envelope

Each change set owns one or more ordered event envelopes. Store:

- Change-set ID and zero-based sequence, unique together.
- Stable semantic event type and positive integer schema version.
- Primary aggregate/entity type and stable UUID where one exists.
- Versioned JSONB payload.
- Optional content-addressed blob references for large binary values.

Do not put Java class names in persisted event types. Use stable names such as
`position.manager-changed`, `person.profile-changed`, and `profile.photo-replaced`. Deserialisation must
dispatch by the stable type plus schema version. Old readers remain available when a payload evolves; do
not rewrite historical payloads in place.

### Semantic event requirements

Every event must:

- Describe domain intent rather than table operations or arbitrary field patches.
- Carry all previous and new values needed to render, replay, undo, and redo the event without consulting
  mutable live state for interpretation.
- Use stable identifiers plus display snapshots where human text must survive later rename/deletion.
- Normalize values exactly as the live domain does before persistence.
- Apply deterministically through a pure history-state reducer.
- Define its inverse operation or explicitly declare why it cannot be inverted.
- Remain ordered within its change set so multi-entity imports and inverse application are deterministic.

The initial catalogue should cover every post-baseline revision-producing service path. Expected families
include:

- Person created, administrative/person details changed, position assigned or vacated, roles changed, and
  person deleted.
- Position created, manager changed, team changed, job role changed, details replaced, and position
  deleted.
- Team created, renamed, recoloured, details replaced, and deleted.
- Job role created, renamed, and deleted.
- Standard profile changed and standard field visibility changed.
- Custom profile value set, replaced, cleared, or made visible/hidden.
- Custom profile-field definition and option created, changed, reordered, activated/deactivated, or
  deleted.
- Profile photo added, replaced, or deleted, referencing retained blob digests.

The implementation plan must map every current `markChanged()` call site to this catalogue and fail the
build if any revision-producing path remains on the old unstructured API.

### History state and appliers

Define an immutable, persistence-neutral `OrganisationHistoryState` containing all revisioned product
state needed to replay events: completed setup; people and their roles/onboarding state; positions and occupancy;
teams; job roles; standard profiles and links; custom definitions, options and values; visibility; and
photo blob references.

Each event version has a pure applier from one valid history state to the next. Appliers may validate
event-shape preconditions but perform no repository, clock, security-context, network, or filesystem I/O.
Projection tests must prove that loading the revision-0 baseline and replaying committed events produces
the same logical state as reading the current relational tables.

## Transactional write boundary

### Change context

Introduce an explicit `OrganisationChangeContext` at every outer command boundary. It contains the actor,
denormalised actor display name, source, correlation metadata, and application clock. Controllers and
import confirmation ports construct it from the authenticated local principal and request metadata, then
pass it into the application service command. Domain services must not look up the current principal from
`SecurityContextHolder`.

Authentication provisioning is the one boundary before a local principal exists. After the baseline
exists, build its context from the already validated OIDC claims with source `AUTHENTICATION`, then bind it
exactly once to the local user resolved or created by that transaction before recording provisioning or
email-synchronisation events. Before setup completion these mutations are represented only by the eventual
revision-0 baseline. Persist no issuer, subject, token, or raw claims in the ledger.

Nested services in one transaction may acquire the existing write guard repeatedly. The guard binds one
transaction-scoped recorder. Every acquisition must use the same compatible context; a conflicting actor,
source, or correlation ID fails the transaction rather than misattributes it.

### Recording and revision advancement

Replace the public unstructured `markChanged()` capability with semantic `record(event)` operations after
the revision-0 baseline exists. Recording the first effective event:

1. Locks the existing organisation-write boundary.
2. Advances the organisation revision exactly once.
3. Creates the immutable change-set envelope with that revision.
4. Persists events in call order in the same transaction.
5. Updates synchronous derived projections needed for stack commands and history queries.

Additional events in the transaction append to the same change set. A no-op records nothing and does not
advance the revision. Constraint failure, optimistic-lock failure, event persistence failure, or any later
exception rolls back both current-state mutations and history.

Do not depend on a transaction-after-commit listener for correctness. After-commit hooks may emit
non-authoritative metrics only.

### Completeness guard

All post-baseline mutation paths must migrate from `markChanged()` to typed semantic recording. Initial
setup paths use a restricted baseline builder that cannot advance beyond revision 0. Remove or make the old
method inaccessible so a supported post-baseline write cannot consciously advance the revision without an
event. Add architecture tests that reject production calls to the retired API and component tests that
pair observable relational changes, revisions, and change sets.

This does not attempt Hibernate dirty-check interception. Writes outside supported services remain a
programming error and database administration remains outside product history.

## Imports and checkpoints

CSV user import and organisation JSON import remain atomic ordinary change sets. Their source and receipt
metadata identify the import; their ordered semantic events describe every created or changed entity, not
merely summary counts.

Before applying an accepted bulk import, persist a complete `OrganisationHistoryState` checkpoint at the
captured pre-import revision. Persist the checkpoint and successful import change set in the same
transaction. A failed or stale import writes neither.

Also checkpoint after every 100 ordinary change sets as an initial builder call, measured from the most
recent checkpoint. Checkpoints are performance aids and may be rebuilt from the revision-0 baseline plus
events; they are not human ledger entries. Store a checkpoint schema version and deterministic JSON
representation. Measure replay time before changing the interval.

Historical reconstruction loads the latest compatible checkpoint at or before the requested revision and
applies subsequent semantic events in revision and sequence order. If a later checkpoint is missing or
corrupt, the system can rebuild from the immutable revision-0 baseline checkpoint and must emit an
actionable administrative error and structured diagnostic without personal values. Loss or corruption of
the baseline itself is an integrity failure that blocks historical operations.

## Historical photo retention

Introduce an immutable, content-addressed history-blob store for processed profile photos. Key blobs by
the same cryptographic digest used by current photos, verify digest and size on insertion, and deduplicate
identical processed bytes. Photo events reference previous and new digests; current `person_photo` remains
the live representation.

When replacing or deleting a photo, copy any previously live bytes into the history store before mutation
and retain the new processed bytes as required for later redo. These writes share the organisation
transaction. Historical blobs are administrator-only internal data and are never returned by ordinary
directory or profile-photo endpoints.

No blob is purged in this feature. A future cleanup design must explain how purging affects replay,
comparison, and a strict undo stack; until then every recorded photo change remains reversible.

## Strict undo/redo model

### Logical stack and cursor

Ordinary change sets form a parent-linked action chain rooted at the permanent revision-0 baseline.
Maintain a small synchronous, rebuildable cursor projection containing the active ordinary head and the
next redo action, protected by the same organisation write lock.

- A new ordinary change points to the current active head, becomes the new head, and clears the redo
  pointer. The previously undone branch stays visible in the immutable ledger but is marked non-redoable
  by derived history state.
- Undo of the active head applies that change set's inverse semantic events in reverse sequence, appends a
  new control change set with source `UNDO`, moves the active head to the original action's parent, and
  points redo to the undone action.
- Redo applies the next redo action's original semantic events in forward sequence, appends a new control
  change set with source `REDO`, moves the active head to that ordinary action, and advances redo to its
  next child on the preserved branch.
- Undo and redo control change sets advance the numeric organisation revision and appear in the human
  ledger, but they are not themselves entries on the logical ordinary-action stack.
- When the active ordinary head reaches revision 0, undo is unavailable. No command may inverse or replace
  the baseline.

Each undo or redo control change set persists the concrete inverse or reapplied semantic events that
actually mutated live state, in addition to referencing the original ordinary change set. Historical
replay applies the control change set's own versioned events; it never reinterprets the referenced event
through a newer reader at replay time. This keeps replay durable across event evolution and makes every
numeric revision self-describing.

The cursor is derived and may be rebuilt by replaying ordinary, undo, and redo change-set relationships.
The ledger remains authoritative for history even though live relational tables remain authoritative for
current organisation state.

### Range execution

An administrator may select only a contiguous suffix beginning at the active undo head, or a contiguous
prefix beginning at the next redo action. Reject duplicates, gaps, stale heads, reordered IDs, and ranges
over a bounded request limit chosen consistently with the UI.

The backend owns orchestration. It accepts one idempotent range command, then delegates each requested
change set to a separate transactional component. Before each item it reacquires the organisation write
lock, revalidates the expected cursor and authorization, applies one inverse or forward action, commits,
and records a durable per-item result. It stops on the first failure or mismatch. The response distinguishes
completed, failed, and unstarted items.

Use an actor-scoped idempotency key and durable range receipt so retry after a lost response cannot repeat
an already committed item. A retry resumes reporting from the receipt and may continue only while the
cursor still matches the next expected item; otherwise it returns a stale-range result requiring a fresh
review.

### Safety checks

Strict ordering removes most overlap ambiguity but does not bypass domain validation. Before each undo or
redo:

- Confirm it is exactly the current active or redo head.
- Confirm the current relational values match the expected event-applied state.
- Apply events through application/domain commands that preserve reporting, occupancy, uniqueness,
  administrator, setup, and profile invariants.
- Preserve original stable entity IDs when recreating deleted entities.
- Verify every required event version and historical blob is available before mutating live state.
- Reject the complete item if any inverse cannot be safely applied; never skip an event.

An unrecoverable or deliberately cleaned historical payload blocks the strict stack at that item and is
shown to administrators with an actionable reason. Cleanup capable of causing that state is not part of
this feature.

## Read side and API

### Ledger projection

Project immutable event arguments into human-readable entries. One change-set summary contains actor,
localised time, source, revision, undo/redo relationship, stack status, and a concise count/summary. Detail
rows use product vocabulary and explicit before/after values, for example:

- “Alex Morgan's manager changed from Maya Chen to Sam Okafor.”
- “Maya Chen moved from Product to Platform.”
- “Jordan Patel replaced the organisation using an approved organisation import: 4 people created, 8
  positions changed, and 2 teams recoloured.”

Persist stable display arguments, not only entity IDs. Formatting may evolve, but history must remain
understandable when referenced entities or actors are later renamed or deleted.

Expose administrator-only endpoints for keyset-paginated change sets, one change-set detail, available
comparison boundaries, historical comparison, undo range, redo range, and range-receipt retrieval. Use
strong ETags or explicit expected-head tokens for stack commands, `Cache-Control: no-store` for personal
history responses, generated OpenAPI contracts, stable error codes, and bounded page/range sizes.

### Date comparison

Treat an entered date/time as an instant in the administrator's browser time zone and resolve it to the
latest committed change set at or before that instant. Show the resolved revision and timestamp so date
selection is not falsely precise. Revision zero resolves to the immutable completed-setup baseline; times
before the baseline are unavailable rather than showing an empty organisation.

Reconstruct both states from checkpoints plus events and compute a typed semantic difference. The selected
UI is two complete org charts side by side:

- Preserve the current org-chart navigation, layout conventions, vacant positions, and node semantics.
- Use matching node positions where practical so movement is readable.
- Highlight changed nodes and pair colour with explicit “previous” and “new” labels.
- Show previous/new manager, team, role, and occupant values in or beside affected nodes.
- List changes outside the structural chart—profile fields, visibility, photos, field definitions, user
  roles, names, emails, and catalogue details—in an adjacent human-readable section.
- Support keyboard navigation and screen-reader descriptions; colour alone never communicates a change.

The compare endpoint returns logical state/diff DTOs, never ledger persistence entities or photo bytes.
For photos it reports presence or digest change and authorised historical metadata, not the image unless a
later design explicitly adds secure historical-photo viewing.

## Administrator UI

Add an administrator-only “History” navigation item and route with Ledger and Compare views.

The Ledger view:

- Lists newest change sets first with actor, time, source, summary, revision, and status.
- Expands a change set into semantic before/after details.
- Clearly labels ordinary, import, undo, redo, non-redoable branch, and blocked entries.
- Allows selection only from the current undo or redo head and automatically constrains the selection to
  one contiguous range.
- Reviews the exact order and partial-completion semantics before confirmation.
- Shows serial progress and, after failure, completed, failed, and unstarted items without implying
  rollback.
- Refreshes against the returned head token before another operation.

The Compare view uses the selected side-by-side design described above. It initially selects the current
state and a useful earlier boundary without hiding the resolved revisions. Administrators may swap the
dates. Empty, same-revision, loading, replay-failure, and inaccessible-history states must be explicit.

All destructive controls use ordinary accessible buttons and confirmation dialogs. Do not make ledger
rows themselves ambiguous action targets.

## Security and privacy

- Require a known local administrator at the server boundary for every history, compare, retained-blob,
  undo, redo, and receipt operation.
- Do not rely on frontend administrator gating for authorization.
- Never log event payloads, names, emails, profile values, imported documents, snapshots, or photo bytes.
  Operational logs may include change-set IDs, revisions, event types, counts, stable error codes, and
  durations.
- Keep historical endpoints out of shared/public caches and apply existing CSRF protection to commands.
- Validate event type, schema version, JSON shape, payload bounds, blob digest, and uncompressed size at
  every deserialisation boundary.
- Store actor display snapshots and historical personal values because the product explicitly requires
  durable administrator history and reversal. Document this retention in administrator-facing privacy
  guidance before production use.
- Do not introduce application-level encryption or new key management in this feature; database, backup,
  and infrastructure encryption remain deployment responsibilities.

## Reliability and operability

- Ordinary writes, events, projections required for command safety, checkpoints required by imports, and
  retained photo blobs commit or roll back together.
- Use the current organisation write lock as the serialization boundary. Do not add a second independent
  lock order that can deadlock with it.
- Record structured metrics for change-set commits, events per set, replay duration and event count,
  checkpoint creation, compare duration, undo/redo success/failure, partial range completion, and blocked
  stack items. Metrics contain no personal values.
- Bound replay work and return an actionable administrative failure rather than exhausting memory or
  request time. The periodic checkpoint threshold is the initial bound, not a substitute for measuring.
- Provide a projection/checkpoint verification command or startup diagnostic that can detect cursor or
  replay divergence without mutating the ledger. Automatic destructive repair is not part of v1.
- No background queue is required. If historical reconstruction later exceeds interactive latency goals,
  measure before adding asynchronous projections or more frequent checkpoints.

## Testing strategy

### Event contracts and reducers

- Contract-test every event type/version for canonical serialisation, strict parsing, normalization,
  before/after completeness, forward application, inverse application, and stable human arguments.
- Prove reducer determinism and round trips: apply then inverse returns the prior state; inverse then redo
  returns the changed state.
- Use property-based tests for ordered change sequences, reporting structures, occupancy, stack cursor
  transitions, and undo/redo round trips where useful.

### Transaction and persistence

- Verify one effective transaction creates one revision and one change set with ordered events.
- Verify nested services share the same compatible context and revision.
- Verify no-op, validation failure, optimistic conflict, persistence failure, and rolled-back import create
  neither revision nor ledger data.
- Verify event persistence failure rolls back live state.
- Verify every former `markChanged()` path produces the expected semantic event family.
- Verify pre-import checkpoints and confirmation receipts commit consistently and retry idempotently.
- Verify photo replacement/deletion retains deduplicated bytes and survives undo/redo.

### Replay and parity

- Build representative state through public commands, replay from the revision-0 baseline and from each checkpoint,
  and compare with the logical relational snapshot.
- Rebuild cursor and query projections from the immutable ledger and compare with synchronous projections.
- Test old event versions alongside newer readers; never require rewriting fixtures to the latest version.
- Test large bounded organisations and event streams against explicit compare/replay latency and memory
  budgets established during implementation.

### Undo/redo

- Cover strict global ordering across unrelated structural, self-service profile, photo, and import changes.
- Verify setup leaves the revision at 0, completion writes exactly one immutable baseline, and undo cannot
  move below it.
- Cover contiguous validation, gaps, stale heads, concurrent ordinary writes, duplicate/retried commands,
  partial range completion, restart between items, redo clearing, and preserved invalidated branches.
- Verify each successful undo/redo is a new numeric revision and immutable control change set.
- Verify control change sets contain their actual inverse/reapplied semantic events and can replay without
  dereferencing the original payload.
- Verify one unsafe inverse blocks that item and every older undo without partial mutation.

### API and UI

- Component-test administrator authorization, CSRF, no-store caching, pagination, ETags/head tokens,
  redaction, stable errors, and OpenAPI boundaries.
- Test ledger rendering, expanded before/after values, contiguous range selection, confirmation, serial
  progress, partial failure, retry receipts, redo invalidation, and browser-local time formatting.
- Test side-by-side comparison for structural and non-structural changes, same-date and empty states,
  keyboard navigation, accessible names, and non-colour indicators.
- Add focused real-browser journeys for history browsing, import snapshot visibility, undo/redo range
  behaviour, and date comparison after the generated-client and route-unit layers are stable.

## Documentation

- Add an ADR recording why current relational tables remain authoritative while semantic events are made
  replayable and versioned.
- Document the event envelope, versioning rules, event catalogue, change context, stack/cursor semantics,
  replay/checkpoint format, and projection rebuild procedure.
- Update administrator guidance with history visibility, strict global ordering, serial partial completion,
  redo invalidation, retained personal/photo data, and the absence of cleanup controls.
- Update import documentation to distinguish confirmation receipts, change sets, and pre-import
  checkpoints.

## Delivery and rollback

Deliver in independently reviewable increments: event kernel and schema; ordinary-write instrumentation;
import/checkpoint integration; replay and read APIs; ledger UI; undo/redo commands and receipts; comparison
API and side-by-side UI; then operability and documentation hardening. The implementation plan will define
the exact test-first slices after this design is approved.

Because development uses fresh V1 databases, schema rollback is a database reset. During implementation,
do not leave a mixed mode where some supported revision-producing writes create semantic events and others
only call the old revision API. Keep incomplete UI/routes unavailable until their server contracts are
complete.

## Success measures

- Initial setup produces exactly one completed-state baseline at revision 0. Every effective supported
  post-baseline organisation mutation has exactly one matching change set at the resulting revision, and
  no no-op or failed mutation has one.
- An administrator can identify actor, source, time, and meaningful previous/new values for every event.
- Replay from the revision-0 baseline or a compatible later checkpoint matches current logical relational state.
- A selected contiguous undo/redo range executes serially with durable, accurate partial results.
- Any ordinary change clears redo and leaves the invalidated branch visible.
- Historical photo changes remain replayable and reversible.
- Two selected instants render side-by-side organisation states with clear structural and non-structural
  differences.
- No non-administrator can access history data or commands.

## Builder calls left intentionally open

- Exact Java package/class names, table/index names, and DTO names, provided the boundaries above remain
  explicit.
- The concrete JSON serialisation mechanism for versioned payloads, provided event types are stable,
  parsing is strict and bounded, and old readers remain available.
- The exact bounded history page and range-selection limits, aligned between API and UI and covered by
  tests.
- The visual polish of highlights and responsive chart layout, preserving the selected side-by-side
  structure and accessibility requirements.
- Performance budgets and any checkpoint-interval adjustment after representative measurement; 100
  ordinary change sets is the initial implementation value.
