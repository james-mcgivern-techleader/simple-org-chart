# User Import State Machine Design

## Intent

Replace the user-import workflow's callback-driven React orchestration with a concrete, typed XState v5
machine while preserving its public hook contract, product behaviour, autosave semantics, API contract, and
recovery guarantees.

**Implementation status:** Completed on 2026-11-28 with the existing XState 5.33.4 and `@xstate/react`
6.1.0 dependencies. The generic callback runner and its isolated test were removed after the compatibility
hook and page suites passed.

The user workflow is the only remaining production consumer of `useImportWorkflowRunner`. Its hook still
coordinates discovery, mutation exclusion, coalesced settings saves, flush barriers, optimistic-concurrency
recovery, confirmation replay, browser storage, and stale-response suppression through `useState`, `useRef`,
and nested callbacks. Those responsibilities form a domain state machine and should be executable and
testable independently of React.

This is a frontend orchestration refactor. It does not change the user-import wizard, backend, HTTP API, or
domain rules.

## Goals

- Model user-import discovery, settings autosave, upload, preview generation and revision, reconciliation,
  confirmation, and retryable failure as explicit typed states and events.
- Preserve `UseUserImportWorkflowResult` so pages and components require no product-facing migration.
- Preserve the current latest-settings-wins autosave contract and its shared completion/flush semantics.
- Preserve current HTTP, ETag, idempotency, pending-confirmation, reconciliation, and late-response rules.
- Settle every active, queued, or flush-waiting public command exactly once after success, failure, reload,
  supersession, or unmount.
- Treat browser-storage failures as modeled recoverable outcomes rather than uncaught exceptions.
- Keep domain transitions and proof predicates testable without rendering React.
- Remove the generic callback runner after its final production consumer has migrated.
- Keep the shared import protocol, response classification, model, and pending-confirmation formats common
  to both import domains.
- Remove the user hook's `max-lines-per-function` suppression without weakening the frontend quality limits.

## Non-goals

- Do not change user-import screens, navigation, validation, mappings, summaries, or visible messages.
- Do not change routes, payloads, response unions, status handling, ETags, or generated API contracts.
- Do not build one generic XState machine for user and organisation imports.
- Do not move CSV mapping or settings concepts into the organisation workflow.
- Do not replace the shared protocol, pending-confirmation store, or import workflow model.
- Do not persist XState snapshots. Server workflow discovery and the exact pending-confirmation tuple remain
  the recovery sources.
- Do not add request cancellation or change `ApiRequest` to accept `AbortSignal` in this refactor.
- Do not refactor `user-import/api.ts` unless a directly touched function must be extracted to satisfy the
  existing lint limits.
- Do not change the organisation-import machine except for a demonstrated, tiny shared primitive that
  makes both machines simpler without introducing domain callbacks.

## Anti-goals

- A machine configured with arbitrary transition callbacks or proof predicates would only rename the
  existing runner and is not acceptable.
- Autosave coordination must not remain as a second hidden state machine in the React hook.
- A single machine parameterised over both import domains must not couple CSV settings to organisation
  colour decisions and position rules.
- Async API or storage work must not run as unawaited XState actions. Fallible prerequisite work belongs in
  invoked actors with explicit success and failure transitions.
- Definitive `changed` outcomes must adopt rediscovered server truth but never credit the attempted command.
- Indeterminate outcomes must not be credited without their operation-specific proof.
- Confirmation must never be submitted with a newly generated key when an exact pending tuple exists.

## Constraints and Assumptions

- The frontend already pins XState 5.33.4 and `@xstate/react` 6.1.0; no dependency change is required.
- Prettier and the ESLint limits are already enforced by `npm run verify` and Maven.
- Existing hook, page, component, API, and protocol tests define the observable compatibility contract.
- The user workflow has at most one authoritative server draft or preview for the current actor.
- Settings autosave is intentionally latest-value-wins, not a durable audit log of every intermediate edit.
- An upload or preview generation requested during autosave waits for the current save batch to drain; a
  settings save requested during another mutation is rejected.
- The shared protocol kernel remains authoritative. This design replaces only user-domain frontend
  orchestration and supersedes the user-runner part of ADR 0012.

## Approaches Considered

### Chosen: domain-specific user-import XState machine plus compatibility hook

Create `user-import-machine.ts` with user-domain states, events, guards, actors, actions, selectors, and
reconciliation proofs. Keep `useUserImportWorkflow` as a thin `@xstate/react` adapter that supplies API and
storage services, projects selectors, and converts typed command completion ports into the established
promise-returning interface.

This makes the autosave queue and operation lifecycle explicit, reuses the dependency already justified by
organisation import, and permits deletion of the generic callback runner.

### Keep the runner and extract only an autosave coordinator

This would reduce the hook's size, but operation ownership, reconciliation, stale results, confirmation,
and error transitions would remain distributed between the runner, coordinator, and hook. It would create
three cooperating state holders rather than one explicit model. Rejected because it reduces line count
without resolving lifecycle ownership.

### One generic XState machine for both import domains

This could superficially remove duplication, but user import has latest-settings-wins autosave, flush
barriers, mapping rejection, and navigation reconciliation that organisation import does not. A generic
machine would require arbitrary callbacks, domain conditionals, or an oversized configuration language.
Rejected in favour of two concrete machines sharing only their stable protocol boundary.

## Architecture

### File responsibilities

- `frontend/app/features/user-import/user-import-machine.ts` owns machine types, topology, guards, context
  assignments, settings-queue policy, and operation-specific reconciliation predicates.
- `frontend/app/features/user-import/user-import-machine.test.ts` drives the actor directly and verifies the
  transition contract without React.
- `frontend/app/features/user-import/use-user-import-workflow.ts` provides services, selects the existing
  public view, and creates exactly-once promise completion ports.
- `frontend/app/features/user-import/use-user-import-workflow.test.tsx` remains the hook compatibility and
  React-lifecycle suite.
- `frontend/app/features/import-workflow/model.ts`, `protocol.ts`, and `pending-confirmation.ts` remain the
  shared frontend protocol kernel.
- `frontend/app/features/import-workflow/use-import-workflow-runner.ts` and its test are deleted after the
  hook migration because no production consumer remains.

The new machine and hook must pass the existing complexity limits without suppressions.

### Machine context

Context contains only state required to decide or expose transitions:

- the last authoritative `UserImportWorkflow`, or `null` before successful discovery;
- current workflow error, upload issues, confirmation result, and reconciliation key;
- the exact pending confirmation tuple loaded at actor creation;
- the active public command and operation-specific origin used for reconciliation;
- active settings, the latest queued settings, and all completion ports joined to the current save batch;
- an optional flush-gated follow-up command waiting for the settings batch;
- inputs needed by the active invoked actor.

The API request function and storage implementations are provided services, not mutable context. CSV rows,
mapping samples, email addresses, and other imported personal data must not appear in inspection metadata or
logs beyond the workflow data already needed by the UI.

### State topology

Top-level states are:

- `loading`: initial discovery and explicit reload;
- `idle`: stable empty, draft, or preview workflow held in context;
- `savingSettings`: one settings update is in flight, with an optional latest queued replacement;
- `uploading`;
- `generatingPreview`;
- `returningToMap`;
- `revalidatingPreview`;
- `preparingConfirmation`: creates and durably stores a new confirmation tuple before network submission;
- `confirming`;
- `reconciling`: rediscovers server truth and evaluates the active operation's proof;
- `error`: retains the last workflow and accepts reload.

Mutation states retain the last authoritative workflow in context so existing UI projections remain stable
while `mutation` reports progress. Invoked actor results are accepted only while their owning state is
active. Reload or actor stop leaves that state, suppressing late results.

The public state remains exactly `loading`, `empty`, `draft`, `preview`, or `error`; machine topology is not
leaked through the hook.

### Public events and command completion

Intent events are:

- `RELOAD`;
- `UPLOAD` with file, first-row mode, and optional inheritance;
- `SAVE_SETTINGS` with a complete settings value;
- `FLUSH_SETTINGS`;
- `GENERATE_PREVIEW`;
- `RETURN_TO_MAP`;
- `REVALIDATE`;
- `CONFIRM`;
- `REPLAY_PENDING_CONFIRMATION`.

Events carry typed inputs and an internal identity/completion port. They do not carry service functions,
settlers, or reconciliation predicates. The hook adapter registers each completion before sending its event,
resolves it at most once, and settles all remaining ports with their operation-specific fallback during
unmount.

Reload supersedes active mutations, queued settings, flush waiters, and a queued follow-up command. Each is
completed unsuccessfully before discovery begins. A late invoked result cannot complete a superseded port.

### Settings autosave and flush barriers

Settings autosave is a machine-owned batch:

1. `SAVE_SETTINGS` in an idle draft enters `savingSettings`, records the settings as active, and joins its
   completion to the batch.
2. Further `SAVE_SETTINGS` events while the update is in flight replace `queuedSettings` with their latest
   value and join their completions to the same batch. Intermediate queued values are deliberately dropped.
3. A successful save adopts the returned authoritative draft. If `queuedSettings` exists, the machine
   immediately invokes another save using the returned draft ID and ETag. Otherwise it completes every
   batch waiter `true` and returns to idle or starts the queued follow-up.
4. A failed or unproven save clears queued settings and completes every batch and flush waiter `false`.
5. An indeterminate save may continue only when rediscovery proves the same draft ID has a different ETag.
   A definitive `changed` result adopts server truth but fails the batch.

`FLUSH_SETTINGS` completes immediately with `true` when no save is active or queued. During a batch it joins
that batch and receives the final batch result.

`UPLOAD` and `GENERATE_PREVIEW` are flush-gated. If received during a settings batch, the first such command
is stored as the follow-up and begins only after the complete batch succeeds. Additional flush-gated commands
are rejected while one is queued. If the batch fails, the follow-up completes with its unsuccessful/null
result without invoking its API actor. This deterministically preserves the current effective behaviour
where the first continuation to acquire the mutation slot wins.

Settings events received during upload, generation, preview revision, revalidation, confirmation,
reconciliation, loading, or error are rejected without an API call.

### API actors and direct outcomes

Named promise actors provide discovery, settings update, upload, preview generation, return-to-map,
revalidation, confirmation preparation, and confirmation submission. Direct successes adopt the returned
authoritative resource and complete with the existing value:

- settings and upload return `boolean`;
- generation and revalidation return the authoritative preview or `null`;
- return-to-map and confirmation return `boolean`.

Upload rejection stores issues and exposes `upload-rejected`. Mapping rejection adopts the returned editable
draft and exposes `mapping-rejected`. Other definitive failures preserve the last workflow and expose the
existing `failure` result.

### Reconciliation rules

The machine records the attempted operation and origin before entering `reconciling`. Successful discovery
always adopts authoritative server truth and increments `reconciliationKey`, because the current hook uses
that key to reset navigation after any server load.

The attempted command is credited only for an indeterminate result with its operation-specific proof:

- settings save: the same draft ID has a different ETag from the attempted version;
- upload: discovered workflow identity differs from the origin identity;
- preview generation: a preview exists;
- return to map: a draft exists;
- revalidation: a preview with a different ID exists.

A definitive `changed` result adopts discovery but fails the command. Successful discovery that does not
prove an indeterminate operation also fails it. Failed discovery enters `error`, retains the last workflow,
and completes the operation unsuccessfully.

For a reconciled settings batch, a proven active save may proceed to the latest queued settings using the
rediscovered draft and ETag. Unproven or definitive outcomes fail the entire batch and its follow-up.

### Confirmation and browser storage

The hook safely loads the pending tuple at actor creation. A storage read failure is treated as no recoverable
tuple; it must not crash render.

`CONFIRM` reuses an existing tuple. Otherwise it is accepted only for a valid, non-stale, unconfirmed,
confirmable preview with no confirmation result. `preparingConfirmation` creates one idempotency key and
stores the exact `{previewId, etag, idempotencyKey}` tuple before `confirming` begins. If storage fails, the
command completes `false`, no confirmation request is sent, and the machine remains recoverable with
`failure` exposed.

`REPLAY_PENDING_CONFIRMATION` uses the stored tuple unchanged and may run from a stable empty, draft, or
preview state. It is rejected during loading, error, or another mutation. This preserves recovery when
workflow discovery no longer exposes the original preview.

An indeterminate result retains the tuple and exposes `failure`. Success stores the result in memory and
completes `true`. Stale, not-confirmable, key-reused, and definitive failure outcomes clear the tuple and
complete `false`; stale and not-confirmable outcomes rediscover authoritative state as they do today.

Storage cleanup after a server outcome is best-effort. A failure to clear the tuple cannot terminate the
actor or retract a known success. Replaying a tuple left behind by failed cleanup remains safe because the
server confirmation endpoint is idempotent.

The current user workflow does not persist confirmation results separately and does not refresh after a
successful confirmation. Both behaviours remain unchanged. A later accepted replacement upload clears the
in-memory confirmation result.

### Hook compatibility

`useUserImportWorkflow` continues to expose the same type and function names. It uses `useActorRef` and
selectors for state, mutation, error, issues, reconciliation key, and confirmation result. Command methods
send typed events and return promises through the completion-port registry.

The hook contains no domain transition policy, autosave queue, direct API-result branching, or storage
mutation. Its lifecycle cleanup settles all outstanding promises before the actor is stopped by React.

## Testing

Development follows test-first migration. Machine tests are added in transition groups before implementation;
existing hook and page tests remain compatibility coverage.

Machine tests cover at least:

- discovery of empty, draft, and preview workflows, failed discovery, and reload recovery;
- exactly-once completion and late-result suppression after reload and stop;
- one-mutation-at-a-time and pending-confirmation guards;
- settings coalescing, latest-value replacement, accepted-ETag chaining, and shared batch completion;
- flush completion, upload/generation barriers, follow-up ordering, batch failure, and unmount settlement;
- every direct success, upload rejection, and mapping rejection;
- definitive changed versus indeterminate proof-based reconciliation for every mutation;
- reconciliation-key increments only for adopted server loads;
- exact confirmation tuple creation, replay, retention, and clearing;
- pending-storage failure before submission and cleanup failure after a known server result;
- confirmation replay from empty state without generating a replacement key;
- confirmation-result invalidation only after an accepted replacement workflow.

Hook tests prove the unchanged public interface, React selector updates, promise settlement on unmount, and
storage fault behaviour. Existing page, setup, review, navigation, and component tests must pass unchanged.

Completion requires:

- focused machine and hook suites;
- `npm run verify`;
- `npm run build`;
- `./mvnw test -ntp`.

## Delivery and rollback

Implementation is divided into reviewable stages:

1. Add the machine contract, discovery, selectors, and machine-only tests without connecting React.
2. Add settings batching, flush barriers, and their reconciliation tests.
3. Add upload, generation, return, and revalidation transitions.
4. Add confirmation preparation, replay, storage-failure boundaries, and confirmation tests.
5. Move the hook behind the machine while preserving all compatibility tests.
6. Delete the unused generic runner and update ADR 0012 and related documentation.
7. Run focused and aggregate verification.

No backend, database, or wire migration is involved. Rollback is code-only: restore the hook and runner and
remove the user machine. The organisation machine and shared protocol kernel remain independently usable.

## Documentation

- Amend ADR 0012 to record two domain-specific frontend machines over one shared protocol kernel.
- Update the earlier organisation state-machine design's user-import non-goal only by cross-reference; do
  not rewrite the historical decision.
- Record removal of the generic callback runner and the retained shared-kernel boundary.
- Keep README product behaviour unchanged unless developer workflow documentation needs a machine-test
  reference.
