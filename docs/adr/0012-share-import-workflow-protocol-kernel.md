# ADR-0012 - Share the import workflow protocol kernel

  * Date: 2026-11-26
  * Status: ACCEPTED
  * Decision owner: James
  * Recorded retrospectively: 2026-11-27
  * Contributors: Codex (architecture advice, implementation planning, implementation, and drafting)

## Decision

Use one import-workflow protocol kernel for both user CSV and organisation JSON imports. The backend
`importworkflow` package owns canonical request identity, strong ETags, idempotency keys, confirmation
fingerprints, actor-bound session state, request-boundary validation, response envelopes, protocol errors,
and receipt-first confirmation coordination. Shared frontend code owns strict response decoding, ETag
attachment, the pending-confirmation storage primitive, and shared workflow model types. Each frontend
domain owns stale-response suppression, mutation locking, and proof-based transition reconciliation in a
concrete XState machine.

Expose both workflows through the same draft-first resource topology under `/api/imports/users` and
`/api/imports/organisation`. Workflow responses use the exact lowercase `empty`, `draft`, and `preview`
discriminators. The authoritative strong ETag appears only in the HTTP header. Every mutation of an
existing resource requires one exact strong `If-Match`, and confirmation additionally requires one
canonical UUID `Idempotency-Key`. Confirmation responses place each domain's result beneath `summary`.
Do not retain aliases for the former domain-specific routes or the direct user-preview creation endpoint.

Keep import meaning outside the kernel. CSV and JSON parsing, issue locations, settings and mappings,
evaluation and proposal models, review projections, confirmation application, colour decisions, and
wizard presentation remain in their respective domains. Keep the two receipt tables and domain-specific
result columns separate.

Treat a definitive transition failure as failure even when rediscovery finds a changed workflow. Treat an
indeterminate response as successful only when the current authoritative state proves the exact logical
transition. For confirmation, persist the exact `(previewId, ETag, idempotencyKey)` tuple before the
request and replay that tuple after an ambiguous result. Durable receipt lookup precedes session access so
replay remains possible after session loss without marking a replacement preview confirmed.

## Context

User and organisation imports had independently accumulated parallel ETag types, idempotency keys,
session stores, confirmation recovery, error decoding, response factories, API clients, and hook-level
orchestration. The implementations were close enough to duplicate safety fixes but different enough to
drift: response-envelope strictness, status handling, and the evidence accepted after ambiguous mutations
already differed.

The embedded frontend is the only client and the application has not been deployed to production. A
coordinated breaking cutover is therefore cheaper and safer than versioning or maintaining compatibility
routes. The duplicated domain engines are not evidence for a format-neutral import model: CSV mappings
and organisation colour/position decisions express different concepts and should continue to evolve
independently.

## Amendment: domain-specific frontend orchestration (2026-11-28)

The shared transport helpers, workflow model, and pending-confirmation tuple format remain authoritative
for both import domains. Organisation import and user import each express their domain-specific workflow
through a concrete XState v5 machine and the official React integration. The former generic callback
runner has been removed after its final consumer migrated.

This does not create a second protocol. It makes each domain's loading, mutation, reconciliation,
confirmation, and recovery lifecycle explicit while retaining the shared kernel at demonstrated protocol
and storage boundaries. CSV settings batching and organisation colour-resolution decisions remain inside
their respective machines. Do not recreate a generic callback-driven machine or extract speculative
proof predicates merely to remove similar-looking code.

## Options considered

### Option 1 (SELECTED): Share the protocol kernel and cut over both APIs atomically

Centralize transport, concurrency, recovery, and orchestration rules while retaining domain adapters.

#### Consequences

  * Adopted because: one implementation now carries protocol safety fixes for both import workflows.
  * Adopted because: the shared boundary is narrow enough to avoid leaking CSV mappings, JSON pointers,
    colour decisions, or domain proposal types into generic code.
  * Adopted because: a single route and envelope grammar makes the embedded frontend stricter and removes
    compatibility branches before any production adoption.
  * Adopted with: domain controllers and hooks adapt their settings, payloads, previews, summaries, and
    transition proofs to the shared contracts.
  * Adopted with: session-scoped drafts and previews remain intentionally ephemeral, while confirmation
    receipts remain durable and replayable.
  * Adopted despite: the atomic route change invalidates old local tabs and requires backend, frontend,
    tests, and documentation to ship together.

### Option 2: Keep two independent protocols and extract only identical value objects

#### Consequences

  * Rejected because: the highest-risk duplication was in state transitions, confirmation races, response
    decoding, and reconciliation rather than in the small wrapper types alone.
  * Rejected despite: it would reduce the size of the immediate change and preserve the existing routes.

### Option 3: Build one format-neutral import engine and one generic wizard

#### Consequences

  * Rejected because: CSV mapping and person-only replacement do not share a useful domain model with
    organisation documents, catalogue proposals, positions, vacancies, and team-colour decisions.
  * Rejected because: generic type parameters or conditionals for those concepts would couple the domains
    and make the safety kernel harder to understand.
  * Rejected despite: it could remove more superficially similar classes and UI code.

### Option 4: Introduce versioned routes and compatibility adapters

#### Consequences

  * Rejected because: there are no production clients, mixed-version deployments, or external consumers
    that justify dual contracts and their additional test matrix.
  * Rejected despite: versioning would be necessary if independent clients or a staged production rollout
    already existed.

## Advice

Codex recommended treating the absence of production deployments and external clients as an opportunity
to improve the API shape now, while preserving the stronger domain boundary between the two import
engines. James chose the native shared-kernel cutover without compatibility routes.

## Supporting material

  * [Shared protocol design](../superpowers/specs/2026-11-26-shared-import-workflow-protocol-kernel-design.md)
  * [Implementation plan](../superpowers/plans/2026-11-26-shared-import-workflow-protocol-kernel.md)
  * [Current import API](../../README.md#shared-import-workflow-protocol)
  * [Atomic import confirmation decision](0004-make-import-confirmation-atomic-and-retry-safe.md)
  * [Shared backend kernel](../../src/main/java/com/jm/simpleorgchart/importworkflow)
  * [Shared frontend kernel](../../frontend/app/features/import-workflow)
  * [Organisation XState design](../superpowers/specs/2026-11-27-frontend-import-state-machine-and-formatting-design.md)
  * [Organisation XState implementation plan](../superpowers/plans/2026-11-27-frontend-import-state-machine-and-formatting.md)
  * [User XState design](../superpowers/specs/2026-11-28-user-import-state-machine-design.md)
  * [User XState implementation plan](../superpowers/plans/2026-11-28-user-import-state-machine.md)
