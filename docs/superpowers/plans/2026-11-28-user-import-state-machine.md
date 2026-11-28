# User Import State Machine Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the user-import callback runner with a domain-specific XState machine while preserving the
existing hook API, latest-settings-wins autosave, recovery proofs, confirmation replay, and UI behaviour.

**Architecture:** A concrete `user-import-machine.ts` owns all workflow and autosave lifecycle state. The
existing React hook becomes a thin `@xstate/react` adapter with exactly-once command completion, while the
shared import protocol and pending-confirmation store remain unchanged. The generic callback runner is
deleted only after the migrated hook and page compatibility suites pass.

**Tech Stack:** TypeScript 6.0.3, React 19.3.1, XState 5.33.4, `@xstate/react` 6.1.0, Vitest 5.0.5,
Testing Library, ESLint, Prettier.

**Spec:** `docs/superpowers/specs/2026-11-28-user-import-state-machine-design.md`

## Global Constraints

- Preserve `UseUserImportWorkflowResult`, visible UI behaviour, routes, payloads, result unions, ETags, and
  generated API contracts.
- Keep user and organisation orchestration as separate concrete machines; do not introduce a generic XState
  workflow configured with callbacks or proof predicates.
- Keep `frontend/app/features/import-workflow/model.ts`, `protocol.ts`, and `pending-confirmation.ts` as the
  shared protocol kernel.
- Preserve latest-settings-wins batching: intermediate queued settings may be dropped, but every joined save
  and flush command must receive the final batch result exactly once.
- The first upload or generation command waiting behind a save batch wins; additional flush-gated commands
  are rejected deterministically.
- Definitive `changed` results adopt server truth but never credit the command. Indeterminate results require
  their operation-specific proof.
- A new confirmation tuple must be durably stored before submission. Storage failure prevents the network
  call; cleanup failure after a known server outcome must not terminate the actor or retract success.
- No async API or fallible prerequisite storage work in unawaited XState actions; use invoked actors with
  explicit completion paths.
- Do not persist XState snapshots or add request cancellation in this change.
- New production code must satisfy complexity 15, nesting depth 4, 150 non-blank/non-comment lines per
  function, and Prettier without suppression.
- Direct frontend commands must use the project-pinned Node 24.21.0 runtime when the host Node version differs.
- Follow TDD: observe each focused test fail for the intended missing behaviour before implementation.

In command blocks, `npm` means the project-pinned invocation. If `node --version` is not `v24.21.0`, replace
`npm` with:

```bash
PATH=../target/node:$PATH ../target/node/node ../target/node/node_modules/npm/bin/npm-cli.js
```

## Review Focus

- A burst of three settings edits followed by both upload and generation must persist only the first active
  and latest queued settings, start only the first follow-up, reject the other, and settle every promise;
  pinned in Task 3.
- Reload or unmount during a save with queued settings, flush waiters, and a queued follow-up must settle all
  ports once and suppress every late actor result; pinned in Tasks 2 and 6.
- A definitive `changed` save with queued settings must adopt rediscovered server truth without sending the
  queued settings or crediting any batch waiter; pinned in Task 2.
- `sessionStorage` get, set, or remove failures must never crash render or terminate the actor, and no
  confirmation request may be sent without a stored tuple; pinned in Tasks 5 and 6.
- Replaying an exact pending tuple from an empty workflow must not generate a replacement key, and a failed
  cleanup after server success must still return and retain the success result; pinned in Task 5.

---

### Task 1: Establish the user-import machine contract and discovery lifecycle

**Files:**
- Create: `frontend/app/features/user-import/user-import-machine.ts`
- Create: `frontend/app/features/user-import/user-import-machine.test.ts`
- Reference: `frontend/app/features/organisation-data/organisation-import-machine.ts`
- Reference: `frontend/app/features/user-import/model.ts`
- Reference: `frontend/app/features/user-import/api.ts`

**Interfaces:**
- Consumes: existing user API result unions and `PendingImportConfirmation`.
- Produces: `UserImportMachineServices`, `UserImportCommand<T>`, `UserImportMachineEvent`,
  `provideUserImportMachine(services)`, and selectors `selectWorkflowState`, `selectMutation`, `selectError`,
  `selectUploadIssues`, `selectReconciliationKey`, and `selectConfirmationResult`.
- Produces machine input: `{ pendingConfirmation: PendingImportConfirmation | null }`.

Use these service signatures so later tasks do not redesign the dependency boundary:

```ts
export type UserImportMachineServices = {
  load: () => ReturnType<typeof loadImportWorkflow>;
  upload: (
    file: File,
    firstRow: FirstRow,
    inheritFrom?: ImportInheritance,
  ) => ReturnType<typeof createImportDraft>;
  saveSettings: (
    draft: UserImportDraft,
    settings: UserImportDraftSettings,
  ) => ReturnType<typeof updateImportDraftSettings>;
  generatePreview: (draft: UserImportDraft) => ReturnType<typeof generateImportPreview>;
  returnToMap: (preview: UserImportPreview) => ReturnType<typeof returnPreviewToDraft>;
  revalidate: (preview: UserImportPreview) => ReturnType<typeof revalidateImportPreview>;
  confirm: (pending: PendingImportConfirmation) => ReturnType<typeof confirmImportPreview>;
  savePendingConfirmation: (pending: PendingImportConfirmation) => void;
  clearPendingConfirmation: () => void;
  createIdempotencyKey: () => string;
};
```

- [ ] **Step 1: Write failing actor tests for discovery, retry, supersession, and selectors**

Add tests named:

```text
discovers empty, draft, and preview workflows
retains the last workflow in a retryable error and reloads
settles a superseded reload false and ignores its late result
projects loading, mutation, error, issues, reconciliation key, and confirmation result
```

Assert that every successful server load increments `reconciliationKey`, direct context initialization does
not, a second `RELOAD` completes the first command `false`, and only the second load may be adopted.

- [ ] **Step 2: Run the focused test and verify the machine is missing**

Run:

```bash
cd frontend && npm run test:source -- app/features/user-import/user-import-machine.test.ts
```

Expected: FAIL because `user-import-machine.ts` or its exports do not exist.

- [ ] **Step 3: Define the complete service, event, command, state, and selector types**

`UserImportMachineServices` must expose named services for load, settings update, upload, generation,
return-to-map, revalidation, confirmation preparation/storage, and confirmation submission. Define all public
event variants now so later tasks extend behavior without changing the hook-facing contract.

- [ ] **Step 4: Implement `loading`, `idle`, `error`, `RELOAD`, and the selectors**

Use an invoked `loadWorkflow` actor. Store the last authoritative workflow in context, retain it on load
failure, increment `reconciliationKey` only when a successful load is adopted, and complete reload ports on
every path.

- [ ] **Step 5: Run focused tests, formatting, lint, and type checking**

Run:

```bash
cd frontend && npm run test:source -- app/features/user-import/user-import-machine.test.ts && npm run format:check && npm run lint:source && npm run typecheck:source
```

Expected: machine tests PASS; formatting, ESLint, and TypeScript exit 0.

- [ ] **Step 6: Commit the discovery foundation**

```bash
git add frontend/app/features/user-import/user-import-machine.ts frontend/app/features/user-import/user-import-machine.test.ts
git commit -m "feat: model user import discovery with XState"
```

---

### Task 2: Model settings batching, flushing, and save reconciliation

**Files:**
- Modify: `frontend/app/features/user-import/user-import-machine.ts`
- Modify: `frontend/app/features/user-import/user-import-machine.test.ts`

**Interfaces:**
- Consumes Task 1's machine context, command ports, services, and selectors.
- Produces `SAVE_SETTINGS` and `FLUSH_SETTINGS` behavior, the `savingSettings` state, batch completion
  tracking, latest queued settings, and save-specific reconciliation proof.
- Produces the invariant that every save and flush port joined to one batch receives the same final boolean.

- [ ] **Step 1: Write failing tests for direct saves and latest-value batching**

Add tests named:

```text
saves settings against the current draft and adopts the returned ETag
coalesces in-flight edits to the latest settings and settles every batch waiter true
flush joins an active batch and resolves immediately when no batch exists
rejects settings outside an idle or saving draft without calling the API
```

For coalescing, send `SKIP`, then `ERROR`, then `REPLACE` while the first actor is pending. Assert two API
calls only: `SKIP` against ETag 0, then `REPLACE` against the returned ETag 1. Assert all three save ports and
the flush port complete once with `true`.

- [ ] **Step 2: Run the focused machine tests and verify the events are unimplemented**

Run:

```bash
cd frontend && npm run test:source -- app/features/user-import/user-import-machine.test.ts
```

Expected: FAIL on save/flush state and completion assertions.

- [ ] **Step 3: Implement `savingSettings` and batch completion policy**

The first save becomes active. Later saves replace only `queuedSettings` and append their completion ports to
the current batch. On direct success, adopt the returned draft and either reinvoke with the latest queued
settings or complete all batch/flush ports `true` and return idle.

- [ ] **Step 4: Write failing save-reconciliation and supersession tests**

Add tests named:

```text
credits indeterminate save only for the same draft with a different ETag
adopts definitive changed save truth but fails the batch and discards queued settings
fails the batch when rediscovery cannot prove the attempted save
reload settles active, queued, and flush ports once and suppresses late save results
```

The Review Focus `changed` test must queue a second settings value, return `{status: "changed"}`, rediscover a
new draft ETag, and assert the queued settings API call never occurs and every waiter completes `false`.

- [ ] **Step 5: Run tests and verify the new reconciliation cases fail**

Run the Task 2 focused command. Expected: new reconciliation tests FAIL before implementation.

- [ ] **Step 6: Implement save reconciliation and reload cleanup**

Record attempted draft ID and ETag. Only indeterminate plus same draft ID plus a different ETag credits the
active save. Proven recovery may continue the latest queued settings; changed, unproven, or failed discovery
clears the batch and completes all ports `false`.

- [ ] **Step 7: Run focused tests, lint, and type checking**

Run:

```bash
cd frontend && npm run test:source -- app/features/user-import/user-import-machine.test.ts && npm run lint:source && npm run typecheck:source
```

Expected: PASS with no suppressions in the new machine.

- [ ] **Step 8: Commit settings batching**

```bash
git add frontend/app/features/user-import/user-import-machine.ts frontend/app/features/user-import/user-import-machine.test.ts
git commit -m "feat: model user import settings batches"
```

---

### Task 3: Add uploads and their settings-flush barrier

**Files:**
- Modify: `frontend/app/features/user-import/user-import-machine.ts`
- Modify: `frontend/app/features/user-import/user-import-machine.test.ts`

**Interfaces:**
- Consumes Task 2's settings batch and flush completion policy.
- Produces `UPLOAD`, `uploading`, upload rejection/issues, upload reconciliation, and the first-wins queued
  follow-up slot shared later with generation.
- Produces successful/recovered upload invalidation of a previous confirmation result.

- [ ] **Step 1: Write failing tests for direct upload outcomes**

Add tests named:

```text
uploads into an authoritative draft and clears upload issues and obsolete confirmation result
retains upload rejection issues and exposes upload-rejected
credits indeterminate upload only when workflow identity differs from the origin
adopts definitive changed upload truth without crediting the command
```

Identity is `draft:<id>`, `preview:<id>`, or `empty`. A recovered origin identity must not prove an
indeterminate upload.

- [ ] **Step 2: Run the machine suite and verify upload tests fail**

Run the focused machine command. Expected: FAIL because upload behavior is not implemented.

- [ ] **Step 3: Implement upload actor, direct outcomes, and reconciliation proof**

Capture file, first-row mode, optional inheritance, and origin identity before invoking. Clear old upload
issues when upload starts. Clear confirmation result only after a successful or proven replacement workflow.

- [ ] **Step 4: Write failing tests for the autosave/upload boundary**

Add tests named:

```text
coalesces a burst of edits and starts only the first flush-gated follow-up
queues one upload behind a settings batch and keeps mutation saving until upload starts
does not invoke queued upload when its settings batch fails
rejects a second flush-gated command while upload already waits
settles a queued upload once when reload supersedes the save batch
```

The first test sends `SKIP`, `ERROR`, and `REPLACE`, then `UPLOAD`, then `GENERATE_PREVIEW` while the first save
is pending. Assert only `SKIP` and `REPLACE` are persisted, upload starts after `REPLACE`, generation completes
`null` without an API call, and every save/upload/generation port settles once. The fourth test covers the
same first-wins rule with the smallest setup.

- [ ] **Step 5: Run the boundary tests and verify they fail**

Run the focused machine command. Expected: FAIL on queued follow-up and mutation assertions.

- [ ] **Step 6: Implement the first-wins flush-gated follow-up slot**

Accept one upload while `savingSettings`; start it only after the complete batch succeeds. Reject subsequent
upload/generation follow-ups with their typed fallback. A failed or superseded batch settles the queued
follow-up without invoking its actor.

- [ ] **Step 7: Run focused tests and type checking**

Run:

```bash
cd frontend && npm run test:source -- app/features/user-import/user-import-machine.test.ts && npm run typecheck:source
```

Expected: PASS.

- [ ] **Step 8: Commit upload orchestration**

```bash
git add frontend/app/features/user-import/user-import-machine.ts frontend/app/features/user-import/user-import-machine.test.ts
git commit -m "feat: model user import uploads"
```

---

### Task 4: Model preview generation, return-to-map, and revalidation

**Files:**
- Modify: `frontend/app/features/user-import/user-import-machine.ts`
- Modify: `frontend/app/features/user-import/user-import-machine.test.ts`

**Interfaces:**
- Consumes Task 3's flush-gated follow-up slot and shared reconciliation state.
- Produces `GENERATE_PREVIEW`, `RETURN_TO_MAP`, and `REVALIDATE`, with typed preview/boolean completions.
- Produces mapping-rejected behavior and operation-specific reconciliation proofs.

- [ ] **Step 1: Write failing direct-outcome tests**

Add tests named:

```text
generates and returns an authoritative preview after draining settings
adopts a mapping-rejected draft and exposes mapping-rejected
returns a preview to an authoritative draft
revalidates to an authoritative preview
```

Generation queued during a save must begin with the final accepted draft ETag. Mapping rejection completes
generation with `null` while retaining its returned editable draft.

- [ ] **Step 2: Run focused tests and verify preview transitions fail**

Run the focused machine command. Expected: FAIL on generation, return, and revalidation assertions.

- [ ] **Step 3: Implement the three invoked actors and direct transitions**

Use named states `generatingPreview`, `returningToMap`, and `revalidatingPreview`. Guard their accepted source
workflow and preserve the established mutation projection (`generating` for generation/return,
`revalidating` for revalidation).

- [ ] **Step 4: Write failing reconciliation tests**

Add tests named:

```text
credits indeterminate generation only when a preview exists
credits indeterminate return only when a draft exists
credits indeterminate revalidation only for a different preview ID
adopts changed generation, return, and revalidation truth without credit
increments reconciliation key for rediscovery but not direct operation success
```

- [ ] **Step 5: Run tests and verify reconciliation assertions fail**

Run the focused machine command. Expected: FAIL before the proof predicates are implemented.

- [ ] **Step 6: Implement generation, return, and revalidation proofs**

Keep proof functions domain-specific and pure. Every successful rediscovery adopts server truth; changed
always completes unsuccessfully. Failed discovery enters retryable error with the last workflow.

- [ ] **Step 7: Run focused tests, lint, and type checking**

Run:

```bash
cd frontend && npm run test:source -- app/features/user-import/user-import-machine.test.ts && npm run lint:source && npm run typecheck:source
```

Expected: PASS.

- [ ] **Step 8: Commit preview transitions**

```bash
git add frontend/app/features/user-import/user-import-machine.ts frontend/app/features/user-import/user-import-machine.test.ts
git commit -m "feat: model user import preview transitions"
```

---

### Task 5: Model confirmation replay and storage failure boundaries

**Files:**
- Modify: `frontend/app/features/user-import/user-import-machine.ts`
- Modify: `frontend/app/features/user-import/user-import-machine.test.ts`
- Reference: `frontend/app/features/user-import/pending-confirmation.ts`

**Interfaces:**
- Consumes Task 1's pending tuple input and command completion contract.
- Produces `preparingConfirmation`, `confirming`, exact tuple replay, confirmation result projection, and
  safe storage boundaries.
- Produces `CONFIRM` and `REPLAY_PENDING_CONFIRMATION` behavior from stable workflow states.

- [ ] **Step 1: Write failing confirmation creation and replay tests**

Add tests named:

```text
stores one exact tuple before confirming a valid preview
retains and replays the exact tuple after an indeterminate result
replays a stored tuple from empty without generating a replacement key
blocks non-confirmation mutations while a pending tuple exists
rejects concurrent confirmation and settles both commands exactly once
```

- [ ] **Step 2: Run focused tests and verify confirmation states are missing**

Run the focused machine command. Expected: FAIL.

- [ ] **Step 3: Implement preparation, confirmation, and exact replay**

Create the idempotency key inside an invoked preparation actor, save the tuple, then enter `confirming` only
on preparation success. Reuse input tuples unchanged. Accept replay from stable empty, draft, or preview;
reject it during loading, error, or another mutation.

- [ ] **Step 4: Write failing definitive-outcome and rediscovery tests**

Add tests named:

```text
retains the tuple only for indeterminate confirmation
clears the tuple for stale, not-confirmable, key-reused, and definitive failure
rediscovers stale and not-confirmable truth without crediting confirmation
keeps successful confirmation in memory without an automatic rediscovery
clears confirmation result only after an accepted replacement upload
```

- [ ] **Step 5: Implement definitive confirmation transitions**

Success completes `true`, stores the result in context, and performs best-effort tuple cleanup. Stale and
not-confirmable enter rediscovery but always complete confirmation `false`; key reuse and definitive failure
return idle with `failure`. Do not add organisation-style post-success refresh.

- [ ] **Step 6: Write failing storage fault-injection tests**

Add tests named:

```text
rejects confirmation recoverably when pending tuple storage throws
retains and completes server success when pending cleanup throws
does not terminate after storage cleanup failure and accepts reload
```

Assert zero confirmation API calls after failed tuple persistence, actor snapshot status remains active, and
known success remains exposed when `clearPendingConfirmation` throws.

- [ ] **Step 7: Implement storage failure handling and rerun focused tests**

Preparation failure completes `false` and exposes `failure`. Post-outcome cleanup is best-effort and cannot
throw through the actor. Run:

```bash
cd frontend && npm run test:source -- app/features/user-import/user-import-machine.test.ts && npm run lint:source && npm run typecheck:source
```

Expected: PASS.

- [ ] **Step 8: Commit confirmation orchestration**

```bash
git add frontend/app/features/user-import/user-import-machine.ts frontend/app/features/user-import/user-import-machine.test.ts
git commit -m "feat: model user import confirmation"
```

---

### Task 6: Migrate the React hook and settle lifecycle commands

**Files:**
- Modify: `frontend/app/features/user-import/use-user-import-workflow.ts`
- Modify: `frontend/app/features/user-import/use-user-import-workflow.test.tsx`
- Test: `frontend/app/features/user-import/user-import-page.test.tsx`
- Test: `frontend/app/features/user-import/user-import-setup.test.tsx`
- Test: `frontend/app/features/user-import/user-import-review.test.tsx`

**Interfaces:**
- Consumes all machine services, selectors, events, and typed command ports from Tasks 1-5.
- Produces the unchanged `UseUserImportWorkflowResult` implemented through `useActorRef` and `useSelector`.
- Produces a command registry whose fallbacks are `false` for boolean commands and `null` for preview commands.

- [ ] **Step 1: Add failing hook lifecycle and storage-read tests**

Add tests named:

```text
settles active save, flush, and queued upload exactly once on unmount
settles an active preview command null on unmount and ignores its late result
renders and reloads when pending confirmation storage get throws
returns false without calling confirmation API when pending storage set throws
retains successful confirmation when pending storage remove throws
```

Use deferred API promises and `Storage.prototype` fault injection. Restore every storage spy in `finally` or
test cleanup so later tests cannot inherit it.

- [ ] **Step 2: Run hook tests and verify current orchestration fails the new lifecycle contract**

Run:

```bash
cd frontend && npm run test:source -- app/features/user-import/use-user-import-workflow.test.tsx
```

Expected: at least the active-command unmount and storage-failure tests FAIL against the callback runner.

- [ ] **Step 3: Replace hook-local orchestration with the machine adapter**

Provide API and storage services with `useMemo`, safely load the initial pending tuple, create the actor with
`useActorRef`, and project all public fields through selectors. Implement one generic internal
`sendCommand<T>(eventFactory, fallback)` registry as in the organisation adapter; keep all domain decisions
inside the machine.

- [ ] **Step 4: Remove hook refs, save loops, direct result branching, and lint suppression**

Delete `latestSettings`, `saveWaiters`, `saveRunning`, runner imports, `drainSaves`, and all API/storage
transition logic from the hook. The hook may provide dependencies and create command promises only.

- [ ] **Step 5: Run machine, hook, and page compatibility suites**

Run:

```bash
cd frontend && npm run test:source -- app/features/user-import/user-import-machine.test.ts app/features/user-import/use-user-import-workflow.test.tsx app/features/user-import/user-import-page.test.tsx app/features/user-import/user-import-setup.test.tsx app/features/user-import/user-import-review.test.tsx
```

Expected: all existing and new tests PASS without changing the exported hook type or page behavior.

- [ ] **Step 6: Run formatting, lint, and type checking**

Run:

```bash
cd frontend && npm run format:check && npm run lint:source && npm run typecheck:source
```

Expected: PASS; `use-user-import-workflow.ts` has no ESLint suppression.

- [ ] **Step 7: Commit the hook migration**

```bash
git add frontend/app/features/user-import/user-import-machine.ts frontend/app/features/user-import/user-import-machine.test.ts frontend/app/features/user-import/use-user-import-workflow.ts frontend/app/features/user-import/use-user-import-workflow.test.tsx
git commit -m "refactor: run user imports through XState"
```

---

### Task 7: Remove the callback runner, update architecture records, and verify the repository

**Files:**
- Delete: `frontend/app/features/import-workflow/use-import-workflow-runner.ts`
- Delete: `frontend/app/features/import-workflow/use-import-workflow-runner.test.tsx`
- Modify: `docs/adr/0012-share-import-workflow-protocol-kernel.md`
- Modify: `docs/superpowers/specs/2026-11-28-user-import-state-machine-design.md`
- Modify: `docs/superpowers/specs/2026-11-27-frontend-import-state-machine-and-formatting-design.md`
- Reference: `README.md`

**Interfaces:**
- Consumes Task 6's complete hook migration and zero remaining runner imports.
- Produces no generic orchestration runner, an updated ADR boundary, implementation-status documentation,
  and a fully verified repository.

- [ ] **Step 1: Prove the callback runner has no production consumers**

Run:

```bash
rg -n "useImportWorkflowRunner" frontend/app --glob '!**/*.test.*'
```

Expected: no matches.

- [ ] **Step 2: Delete the runner and its isolated tests**

Remove both files. Do not delete shared `model.ts`, `protocol.ts`, `pending-confirmation.ts`, or their tests.

- [ ] **Step 3: Run all import-focused frontend tests**

Run:

```bash
cd frontend && npm run test:source -- app/features/import-workflow app/features/user-import app/features/organisation-data
```

Expected: PASS with no missing runner imports.

- [ ] **Step 4: Update architecture documentation**

Amend ADR 0012 to state that both domains use concrete XState machines over the shared protocol kernel and
that only demonstrated protocol/storage primitives remain shared. Mark the user design implemented with the
exact existing dependency versions. Add a historical cross-reference from the organisation design without
rewriting its original non-goal. Change README only if it currently claims the callback runner is shared.

- [ ] **Step 5: Run the full frontend quality gate**

Run:

```bash
cd frontend && npm run verify
```

Expected: generated API boundary check, Prettier, ESLint, TypeScript, and all frontend tests PASS.

- [ ] **Step 6: Run the production build**

Run:

```bash
cd frontend && npm run build
```

Expected: React Router/Vite production build exits 0; existing dependency annotation and chunk-size warnings
are non-fatal.

- [ ] **Step 7: Run repository-level verification**

Run:

```bash
./mvnw test -ntp
```

Expected: Maven `BUILD SUCCESS`, all Java tests PASS, and the embedded frontend verification PASS.

- [ ] **Step 8: Audit requirements and diff hygiene**

Run:

```bash
rg -n "useImportWorkflowRunner|max-lines-per-function -- legacy complexity debt" frontend/app/features/user-import frontend/app/features/import-workflow
git diff --check
git status --short
```

Expected: no runner or user-hook suppression matches; no whitespace errors; only intended implementation and
documentation changes remain.

- [ ] **Step 9: Commit cleanup and documentation**

```bash
git add frontend/app/features/import-workflow docs/adr/0012-share-import-workflow-protocol-kernel.md docs/superpowers/specs/2026-11-28-user-import-state-machine-design.md docs/superpowers/specs/2026-11-27-frontend-import-state-machine-and-formatting-design.md README.md
git commit -m "docs: record user import state machine"
```

---

## Final Review

Review the complete implementation range against the spec, with particular attention to the five Review
Focus cases. Re-run focused fault-injection tests if storage or command-settlement code changed during review.
Critical and Important findings must be fixed and verified before completion; Minor findings may be recorded
for later only when they do not weaken the approved behavior or quality gates.
