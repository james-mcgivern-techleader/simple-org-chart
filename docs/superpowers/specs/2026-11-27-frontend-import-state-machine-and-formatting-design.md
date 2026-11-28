# Frontend Import State Machine and Formatting Design

## Intent

Replace the organisation-import workflow's hand-built asynchronous transition orchestration with an
explicit, typed XState machine, and make frontend formatting and complexity limits part of normal
verification.

**Implementation status:** Completed on 2026-11-28. The shipped implementation uses XState 5.33.4,
`@xstate/react` 6.1.0, and Prettier 3.10.1 with the verification and complexity controls described below.

The current organisation-import API and workflow hook preserve important concurrency and recovery
behaviour, but their compact formatting and nested callbacks make that behaviour difficult to review. The
workflow hook coordinates discovery, mutation locking, stale-response suppression, optimistic-concurrency
recovery, confirmation replay, browser storage, and UI state through `useState`, `useRef`, and callbacks.
Those responsibilities already form a state machine; this change will make the states and transitions
executable and testable as such.

## Goals

- Add stable XState v5 and its official React integration as pinned frontend dependencies.
- Model organisation-import loading, stable workflow phases, mutations, reconciliation, confirmation, and
  retryable failure as explicit typed states and events.
- Preserve the existing `UseOrganisationImportWorkflowResult` interface so pages and components do not need
  to change.
- Preserve all current HTTP, ETag, idempotency, pending-confirmation, reconciliation, and late-response
  semantics.
- Make transition guards and outcomes independently testable without rendering React.
- Keep network and browser-storage side effects at named actor/action boundaries.
- Make `api.ts` readable by formatting it and extracting response classification where needed to meet the
  new complexity limits.
- Add Prettier as a direct pinned dependency, format tracked frontend sources, and enforce formatting in
  `npm run verify` and therefore Maven verification.
- Enforce production-source complexity limits through ESLint, with narrow documented suppressions for
  pre-existing unrelated hotspots.

## Non-goals

- Do not change organisation-import product behaviour, HTTP routes, payloads, status handling, or generated
  API contracts.
- Do not migrate the user-import workflow to XState in this change.
- Do not replace the existing shared transport/protocol helpers.
- Do not introduce a global application store or expose the machine outside the organisation-import
  feature.
- Do not adopt XState v6 while it is pre-release.
- Do not refactor unrelated legacy components merely to remove their initial lint suppressions.
- Do not persist XState snapshots; the server workflow and the exact pending-confirmation tuple remain the
  sources used for recovery.

The user-import non-goal records the scope of this historical change, not a permanent architecture
constraint. User import was migrated separately in the
[user-import state-machine design](2026-11-28-user-import-state-machine-design.md).

## Anti-goals

- A machine whose events contain arbitrary transition callbacks is only the current runner hidden behind a
  library and is not acceptable.
- A single generic machine parameterised over both import domains would couple CSV mapping/autosave rules
  to organisation JSON colour-resolution rules and is not acceptable.
- Async work must not be placed in unawaited XState actions. Network operations belong in invoked actors
  with explicit completion paths.
- A formatting check that is not part of aggregate verification, or complexity rules that do not fail the
  build, does not satisfy the feedback.
- Reconciliation must never report a definitive `changed` result as success merely because rediscovery
  resembles the requested destination.

## Constraints and Assumptions

- React remains at 19.3.1 and TypeScript at 6.0.3.
- XState v5 and the compatible stable `@xstate/react` major will be installed at exact versions resolved at
  implementation time and committed in `package-lock.json`.
- Prettier will be installed at the current stable exact version and committed in `package-lock.json`.
- The generated `frontend/app/api/generated/` tree remains ignored and machine-owned.
- Existing component and hook tests define the observable compatibility contract.
- The recently introduced shared import protocol remains authoritative; this design supersedes only the
  organisation frontend runner implementation described in the shared-kernel design and ADR 0012.
- Formatting-only changes will be kept mechanically separate from semantic state-machine changes so review
  and rollback remain practical.

## Approaches Considered

### Chosen: domain-specific XState machine plus a compatibility hook

Create an organisation-import machine whose named states, events, guards, actors, and actions encode the
workflow. Use `@xstate/react` to own the actor lifecycle. Keep `useOrganisationImportWorkflow` as a thin
adapter that selects the existing public view and exposes promise-returning commands.

This approach makes invalid transitions unrepresentable at runtime, gives async operations a lifecycle,
and turns the current implicit protocol into a model that can be tested without React. It adds a dependency,
but the workflow's guarded and recoverable async behaviour is substantial enough to justify it.

### React `useReducer` inside the shared runner

Consolidate the existing runner's `useState` calls into a reducer and continue executing async callbacks in
the domain hooks. This would add no dependency and would improve atomic state updates, but it would leave
operation lifecycle, invocation, cancellation, and reconciliation distributed across callbacks. Rejected
because it addresses state storage more than workflow orchestration.

### Generic XState machine for both import domains

Replace `useImportWorkflowRunner` with one generic XState machine and pass operation-specific functions in
events or configuration. This appears to preserve reuse, but the two workflows have different autosave,
validation, revalidation, result-storage, and confirmation behaviours. A useful machine would either expose
arbitrary callbacks or grow domain conditionals. Rejected for this change. A later user-import migration may
share small actors or predicates only after two concrete machines expose a stable common boundary.

### Robot3 or another smaller finite-state-machine library

Robot3 is open source and smaller, but XState has stronger TypeScript inference, official React lifecycle
support, invoked promise actors, guards, selectors, inspection, and broader maintenance/tooling support.
The organisation workflow benefits directly from those capabilities, so XState is preferred over minimum
package size.

## Architecture

### File responsibilities

- `frontend/app/features/organisation-data/organisation-import-machine.ts` owns machine types, state
  topology, guards, pure assignments, and operation-specific reconciliation predicates.
- `frontend/app/features/organisation-data/organisation-import-machine.test.ts` tests transitions through the
  machine actor without React.
- `frontend/app/features/organisation-data/use-organisation-import-workflow.ts` provides dependencies to the
  machine, adapts snapshots to the established hook result, and converts command completion into the
  existing promise-returning API.
- `frontend/app/features/organisation-data/api.ts` remains the public organisation-import transport module.
  Named response handlers may move to
  `frontend/app/features/organisation-data/organisation-import-api-responses.ts` if formatting alone does not
  bring individual functions under the lint thresholds.
- At completion of this organisation-only change,
  `frontend/app/features/import-workflow/use-import-workflow-runner.ts` remained for user import. It was
  removed by the later user-import state-machine migration linked above.
- `frontend/.prettierrc.json` defines the repository frontend format, including a 100-column print width.
- `frontend/.prettierignore` excludes dependencies, build output, React Router output, and generated API
  sources.
- `frontend/eslint.config.js` owns production-source complexity limits and documented legacy exceptions.

### Machine context

The context contains only data required to make or expose transitions:

- the last authoritative `OrganisationImportWorkflow`, or `null` before successful discovery;
- the current UI error and upload issues;
- the current confirmation result;
- the exact pending confirmation tuple, loaded from browser storage at actor creation;
- the active command input and a monotonically increasing command identifier;
- operation-specific origin data needed to prove an indeterminate transition;
- a completion channel for the one active public command.

The API request function and browser-storage implementations are machine input/provided implementations,
not mutable domain context. Full response bodies and employee data must not be logged or placed in
inspection metadata.

### State topology

The machine uses explicit top-level lifecycle states:

- `loading`: invokes authoritative workflow discovery for initial load and explicit reload;
- `idle`: exposes the authoritative `empty`, `draft`, or `preview` projection held in context;
- `uploading`;
- `savingResolutions`;
- `generatingPreview`;
- `returningToDraft`;
- `revalidatingPreview`;
- `confirming`;
- `reconciling`: rediscovers server truth after a changed or indeterminate operation and evaluates the
  operation-specific proof;
- `error`: retains the last workflow for the existing retry UI and accepts reload.

Mutation states retain the last authoritative workflow in context, so the existing page remains visible
while `mutation` reports work in progress. Each mutation state invokes one named promise actor. A second
mutation event is ignored until the active command completes. Non-confirmation mutations are also guarded
while a pending confirmation tuple exists.

The UI projection remains the existing discriminated union: loading, empty, draft, preview, or error.
Machine states are not leaked through the public hook.

### Events and commands

Public command events are named for user intent: `RELOAD`, `UPLOAD`, `SAVE_RESOLUTIONS`, `GENERATE_PREVIEW`,
`RETURN_TO_DRAFT`, `REVALIDATE`, `CONFIRM`, and `REPLAY_PENDING_CONFIRMATION`.

Events carry only the command's typed input and an internal command identity/completion port created by the
hook adapter. They do not carry transition functions, API implementations, or predicates. The adapter
resolves each command exactly once when the machine reaches its operation-specific terminal outcome. A
reload or unmount that supersedes a command resolves it with the existing unsuccessful/null result rather
than leaving a promise pending.

Machine-only actor completion events remain XState-generated events and are handled within the machine
configuration.

### Actors and side effects

Each API operation is a named `fromPromise` actor provided to the machine. Browser-storage writes and
clears are named actions provided at machine creation. Pure context assignments and proof predicates remain
in the machine module.

Invoked actor results are accepted only while their owning state is active. Leaving a state because of
reload or unmount causes later results to be discarded by the actor lifecycle. This replaces the
organisation hook's manual generation/ref suppression while preserving its observable behaviour. The
underlying browser request need not be aborted for correctness; adding `AbortSignal` support is outside this
change.

### Reconciliation rules

The machine records the attempted operation and origin before entering `reconciling`. Rediscovery always
adopts authoritative server state when successful. It credits the command only when the original result was
indeterminate and the operation-specific predicate proves the requested transition:

- upload: a draft exists and is different from the origin draft;
- resolution save: the same draft has a new ETag and exactly the requested strategy and colour decisions;
- preview generation: a preview exists;
- return to draft: a draft exists;
- revalidation: a draft exists or a different preview exists;
- confirmation success: remains successful once the receipt has been returned; reconciliation refreshes
  the visible workflow but cannot retract the receipt.

A definitive `changed` result adopts rediscovered state but resolves the command unsuccessfully. Failed
rediscovery enters `error`. The existing special `draft-changed` projection after a generation conflict is
preserved as an explicit guard/action rather than a post-render effect.

### Confirmation and browser storage

The machine loads the pending confirmation tuple synchronously when created. `CONFIRM` reuses that tuple
when present; otherwise it creates and saves one only for a valid, non-stale, unconfirmed, confirmable
preview. `REPLAY_PENDING_CONFIRMATION` is rejected during initial loading and otherwise uses the stored
tuple unchanged.

An indeterminate confirmation failure retains the tuple. Success and definitive stale/non-confirmable/key
reuse outcomes clear it according to current behaviour. A successful receipt is saved and exposed through
the existing hook result. Adoption of a draft or a different preview clears an obsolete in-memory or stored
confirmation result.

## API Readability

Prettier will expand imports, option objects, unions, and conditional expressions in `api.ts`. The transport
functions will continue to express one request each. Any function still exceeding the production limits or
mixing request construction with several response policies will delegate to a named response handler such
as `handleCreateDraftResponse` or `handleGeneratePreviewResponse`.

Response handlers receive a `Response`, decode only documented status-specific bodies with generated Zod
schemas, attach ETags through the shared protocol helper, and return the existing result union. No API
result shape or failure classification changes.

## Formatting and Complexity Enforcement

Prettier is the sole formatter. The frontend package gains:

- `format`: write formatting for tracked frontend source and configuration files;
- `format:check`: verify formatting without modifying files;
- `verify`: run generation, API-boundary checks, `format:check`, ESLint, type checking, and tests.

The generated API directory and build outputs are ignored by Prettier. Existing tracked frontend files are
formatted once as a mechanical adoption change. Future verification fails on drift.

ESLint applies the following error-level rules to production TypeScript/TSX, excluding tests and generated
sources:

- cyclomatic complexity: maximum 15;
- block nesting depth: maximum 4;
- function length: maximum 150 non-blank, non-comment lines.

The new machine, hook adapter, and refactored API must satisfy these limits without suppression. Existing
unrelated violations are grandfathered with the narrowest line-local suppression and a description that it
is legacy debt; file-wide disables and relaxed directory-wide overrides are not allowed. This establishes a
ratchet without turning this focused change into a rewrite of the chart, pages, and user-import workflow.

Prettier's `printWidth` is a formatting target rather than a hard semantic maximum. Generated values, URLs,
and indivisible strings may exceed it; handwritten structural code should not.

## Testing

Development follows test-first migration:

1. Add machine tests for the current observable transition contract and watch them fail before the machine
   exists.
2. Implement the minimum machine topology and actors to satisfy each transition group.
3. Move the hook to the machine only after machine tests cover that operation.
4. Keep the existing hook tests as integration/compatibility tests; update mocking boundaries only where the
   dependency injection surface changes.

Machine tests will cover at least:

- initial discovery of empty, draft, and preview workflows;
- failed discovery and reload recovery;
- one-operation-at-a-time and pending-confirmation guards;
- every direct success transition;
- upload rejection and draft-invalid generation;
- definitive changed versus indeterminate proof-based reconciliation for every mutation kind;
- exact order-independent colour-decision comparison;
- stale actor result suppression after reload and stop;
- pending confirmation creation, replay, retention, and clearing;
- confirmation receipt storage and post-success reconciliation;
- confirmation result invalidation when a new workflow supersedes its preview.

Formatter enforcement is verified by a focused check that intentionally runs `format:check`; lint rule
configuration is proven by ESLint itself and the aggregate frontend verification. Completion requires
`npm run verify`, `npm run build`, and the repository-level `./mvnw test` because Maven owns the shipped
frontend integration.

## Delivery and Review Strategy

The implementation will be split into independently reviewable stages:

1. Add formatter configuration/scripts, complexity rules, exact dependencies, and mechanical formatting.
2. Add the tested organisation-import machine without connecting the UI.
3. Move the hook behind the machine while preserving its public contract and integration tests.
4. Refactor API response handling only as required by the new limits.
5. Update architecture documentation, remove organisation-only dead runner code/imports, and run full
   verification.

Mechanical formatting must not be mixed with state-machine logic in the same review unit. No database,
backend, or wire migration is involved. Rollback is code-only: revert the hook adapter and machine while
retaining or independently reverting formatter adoption.

## Documentation

- Update README frontend commands to describe `format`, `format:check`, and verification enforcement.
- Update ADR 0012 to record that the shared protocol remains common while organisation workflow
  orchestration now uses a domain-specific XState machine.
- Record XState v5, `@xstate/react`, Prettier, the selected limits, and the reason for legacy suppressions in
  the implementation plan and dependency diff.
