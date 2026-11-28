# Frontend Import State Machine and Formatting Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace organisation-import callback orchestration with a typed XState v5 machine and enforce Prettier plus production frontend complexity limits in normal verification.

**Architecture:** A domain-specific XState machine owns organisation-import states, guards, invoked API actors, reconciliation, confirmation recovery, and browser-storage actions. `useOrganisationImportWorkflow` becomes a compatibility adapter over the machine, while the user-import workflow continues using the shared runner. Prettier formats all tracked frontend sources, and ESLint establishes a global production-code complexity ratchet with narrow legacy suppressions.

**Tech Stack:** React 19.3.1, TypeScript 6.0.3, XState 5.33.4, `@xstate/react` 6.1.0, Prettier 3.10.1, ESLint 10.13.0, Vitest 5.0.5

**Spec:** `docs/superpowers/specs/2026-11-27-frontend-import-state-machine-and-formatting-design.md`

**Status:** Implemented and fully verified on 2026-11-28.

## Global Constraints

- Pin `xstate` exactly at `5.33.4`, `@xstate/react` exactly at `6.1.0`, and `prettier` exactly at `3.10.1`.
- Use XState v5 APIs only; do not adopt XState v6 prereleases.
- Preserve `UseOrganisationImportWorkflowResult` and all current observable organisation-import behaviour.
- Keep HTTP routes, payloads, status handling, ETag/idempotency semantics, and generated API contracts unchanged.
- Do not migrate user import to XState in this change.
- Do not put async work in XState actions; use invoked promise actors.
- Do not pass transition functions or API implementations in machine events.
- The machine, hook adapter, and refactored organisation-import API must meet the lint limits without suppressions.
- Production TypeScript/TSX limits are complexity 15, nesting depth 4, and 150 non-blank/non-comment lines per function.
- Generated API sources, dependencies, build output, and React Router output remain excluded from formatting.
- Full completion requires `npm run verify`, `npm run build`, and `./mvnw test -ntp`.

## Review Focus

- A definitive `changed` result must adopt server truth but never credit the attempted command; covered in Tasks 3-6.
- An indeterminate result must be credited only by the exact operation-specific proof, including duplicate colour-decision tuples; covered in Tasks 3-6.
- Reload, stop, and unmount must suppress late actor results and settle every public command exactly once; covered in Tasks 2 and 8.
- An indeterminate confirmation must retain and replay the exact `(previewId, etag, idempotencyKey)` tuple; covered in Task 7.
- Confirmation success must remain successful even if its follow-up rediscovery fails, while the UI enters its retryable error state; covered in Task 7.

---

### Task 1: Adopt Prettier, dependencies, and the complexity ratchet

**Files:**

- Create: `frontend/.prettierrc.json`
- Create: `frontend/.prettierignore`
- Modify: `frontend/package.json`
- Modify: `frontend/package-lock.json`
- Modify: `frontend/eslint.config.js`
- Modify mechanically: all tracked files under `frontend/` selected by `prettier --write .`
- Modify for narrow legacy suppressions: the production files reported by the new ESLint rules

**Interfaces:**

- Produces: `npm run format`, `npm run format:check`, exact XState/React/Prettier dependencies, and error-level production complexity rules.
- Produces: a formatted tree that later tasks must keep formatted.

- [ ] **Step 1: Prove formatting is not currently enforced**

Run:

```bash
cd frontend
npm run format:check
```

Expected: FAIL with `Missing script: "format:check"`.

- [ ] **Step 2: Install the exact dependencies**

Run:

```bash
cd frontend
npm install --save-exact xstate@5.33.4 @xstate/react@6.1.0
npm install --save-dev --save-exact prettier@3.10.1
```

Expected: `package.json` and `package-lock.json` record exact versions; no prerelease package is installed.

- [ ] **Step 3: Add formatter configuration and scripts**

Create `frontend/.prettierrc.json`:

```json
{
  "printWidth": 100
}
```

Create `frontend/.prettierignore`:

```text
node_modules/
build/
.react-router/
app/api/generated/
```

Add these scripts to `frontend/package.json`:

```json
"format": "prettier --write .",
"format:check": "prettier --check ."
```

Insert `npm run format:check` in `verify` after API generation/boundary checking and before ESLint.

- [ ] **Step 4: Format the frontend mechanically**

Run:

```bash
cd frontend
npm run format
npm run format:check
```

Expected: the first command rewrites tracked frontend files; the second reports that all matched files use Prettier style.

- [ ] **Step 5: Enable production-only complexity limits and observe the legacy baseline**

Add a flat-config block for `app/**/*.{ts,tsx}` excluding `**/*.test.{ts,tsx}` with:

```js
rules: {
  complexity: ["error", 15],
  "max-depth": ["error", 4],
  "max-lines-per-function": [
    "error",
    { max: 150, skipBlankLines: true, skipComments: true, IIFEs: true },
  ],
}
```

Run:

```bash
cd frontend
npm run generate:api
npm run lint:source
```

Expected: FAIL only on pre-existing production hotspots, including the current organisation hook and user-import hook.

- [ ] **Step 6: Add the narrow legacy suppressions**

Add line-local `eslint-disable-next-line` comments with `-- legacy complexity debt` descriptions immediately before each reported legacy function or depth-five block. Do not add file-wide disables or relaxed directory overrides. Mark the organisation hook's function-length suppression `-- removed by organisation XState migration` so Task 8 can delete it.

- [ ] **Step 7: Verify formatter, lint, types, and existing tests**

Run:

```bash
cd frontend
npm run format:check
npm run lint:source
npm run typecheck:source
npm run test:source
```

Expected: all commands PASS with no new warnings.

- [ ] **Step 8: Commit the mechanical/tooling stage**

```bash
git add frontend
git commit -m "chore: enforce frontend formatting and complexity limits"
```

---

### Task 2: Add the machine contract, discovery, reload, and selectors

**Files:**

- Create: `frontend/app/features/organisation-data/organisation-import-machine.ts`
- Create: `frontend/app/features/organisation-data/organisation-import-machine.test.ts`

**Interfaces:**

- Produces: `OrganisationImportMachineServices`, containing bound `load`, mutation, confirmation, storage, and ID-generation operations.
- Produces: `OrganisationImportCommand<T> = { id: number; complete: (value: T) => void }`.
- Produces: typed public events `RELOAD`, `UPLOAD`, `SAVE_RESOLUTIONS`, `GENERATE_PREVIEW`, `RETURN_TO_DRAFT`, `REVALIDATE`, `CONFIRM`, and `REPLAY_PENDING_CONFIRMATION`.
- Produces: `organisationImportMachine`, a base XState v5 machine whose implementations are supplied with `.provide(...)`.
- Produces: `provideOrganisationImportMachine(services: OrganisationImportMachineServices)`.
- Produces selectors `selectWorkflowState`, `selectMutation`, `selectError`, `selectUploadIssues`, and `selectConfirmationResult`.

- [ ] **Step 1: Write failing discovery and lifecycle tests**

Add focused tests with these observable assertions:

```ts
it("discovers empty, draft, and preview server workflows", async () => {
  // Start one actor per workflow and wait for idle.
  expect(selectWorkflowState(actor.getSnapshot())).toEqual(expectedState);
});

it("retains the last workflow in a retryable error and reloads", async () => {
  // Initial load succeeds, RELOAD fails, second RELOAD succeeds.
  expect(selectWorkflowState(failedSnapshot)).toEqual({
    status: "error",
    workflow,
  });
  expect(await reloadResult).toBe(true);
});

it("discards a superseded load result", async () => {
  // A second RELOAD completes before the first deferred load.
  expect(selectWorkflowState(actor.getSnapshot())).toEqual({
    status: "preview",
    preview,
  });
});

it("rejects mutation commands while loading and completes them once", async () => {
  expect(await uploadResult).toBe(false);
  expect(complete).toHaveBeenCalledTimes(1);
});
```

- [ ] **Step 2: Run the test and verify RED**

Run:

```bash
cd frontend
npm run test:source -- app/features/organisation-data/organisation-import-machine.test.ts
```

Expected: FAIL because `organisation-import-machine.ts` does not exist.

- [ ] **Step 3: Define the exact machine boundary**

Use these service signatures:

```ts
export type OrganisationImportMachineServices = {
  load: () => ReturnType<typeof loadOrganisationImportWorkflow>;
  upload: (
    file: File,
    strategy: OrganisationExistingEmailStrategy,
  ) => ReturnType<typeof createOrganisationImportDraft>;
  saveResolutions: (
    draft: OrganisationImportDraft,
    strategy: OrganisationExistingEmailStrategy,
    decisions: TeamColourDecision[],
  ) => ReturnType<typeof updateOrganisationImportResolutions>;
  generatePreview: (
    draft: OrganisationImportDraft,
  ) => ReturnType<typeof generateOrganisationImportPreview>;
  returnToDraft: (
    preview: OrganisationImportPreview,
  ) => ReturnType<typeof returnOrganisationPreviewToDraft>;
  revalidate: (
    preview: OrganisationImportPreview,
  ) => ReturnType<typeof revalidateOrganisationImportPreview>;
  confirm: (
    pending: PendingOrganisationImportConfirmation,
  ) => ReturnType<typeof confirmOrganisationImportPreview>;
  loadPendingConfirmation: () => PendingOrganisationImportConfirmation | null;
  savePendingConfirmation: (
    pending: PendingOrganisationImportConfirmation,
  ) => void;
  clearPendingConfirmation: () => void;
  loadConfirmationResult: () => OrganisationImportConfirmationResult | null;
  saveConfirmationResult: (
    result: OrganisationImportConfirmationResult,
  ) => void;
  clearConfirmationResult: () => void;
  createIdempotencyKey: () => string;
};

export type OrganisationImportCommand<T> = {
  id: number;
  complete: (value: T) => void;
};

export type OrganisationImportMachineEvent =
  | { type: "RELOAD"; command: OrganisationImportCommand<boolean> }
  | {
      type: "UPLOAD";
      file: File;
      strategy: OrganisationExistingEmailStrategy;
      command: OrganisationImportCommand<boolean>;
    }
  | {
      type: "SAVE_RESOLUTIONS";
      strategy: OrganisationExistingEmailStrategy;
      decisions: TeamColourDecision[];
      command: OrganisationImportCommand<boolean>;
    }
  | {
      type: "GENERATE_PREVIEW";
      command: OrganisationImportCommand<OrganisationImportPreview | null>;
    }
  | {
      type: "RETURN_TO_DRAFT";
      command: OrganisationImportCommand<OrganisationImportDraft | null>;
    }
  | {
      type: "REVALIDATE";
      command: OrganisationImportCommand<Exclude<
        OrganisationImportWorkflow,
        { kind: "empty" }
      > | null>;
    }
  | { type: "CONFIRM"; command: OrganisationImportCommand<boolean> }
  | {
      type: "REPLAY_PENDING_CONFIRMATION";
      command: OrganisationImportCommand<boolean>;
    };
```

The base machine context starts with `workflow: null`, `error: null`, empty issues, no result, the synchronously loaded pending tuple, and no active command/reconciliation. `loading` invokes the supplied load actor. `RELOAD` is accepted from every state, completes any superseded command with its failure value, and starts a new load. Other commands receive explicit unsuccessful completion while loading/error or when their source workflow is invalid.

- [ ] **Step 4: Implement loading, idle, error, command completion, and selectors**

Use `setup(...)`, `fromPromise(...)`, `assign(...)`, named guards/actions, and `.provide(...)`. Keep selectors pure. Do not implement mutation actors beyond explicit rejection until their task.

- [ ] **Step 5: Run focused and shared-runner tests**

Run:

```bash
cd frontend
npm run test:source -- app/features/organisation-data/organisation-import-machine.test.ts app/features/import-workflow/use-import-workflow-runner.test.tsx
```

Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add frontend/app/features/organisation-data/organisation-import-machine.ts frontend/app/features/organisation-data/organisation-import-machine.test.ts
git commit -m "feat: model organisation import discovery with XState"
```

---

### Task 3: Model upload and upload reconciliation

**Files:**

- Modify: `frontend/app/features/organisation-data/organisation-import-machine.ts`
- Modify: `frontend/app/features/organisation-data/organisation-import-machine.test.ts`

**Interfaces:**

- Consumes: `UPLOAD` event, `services.upload`, `services.load`, and boolean command completion from Task 2.
- Produces: `uploading` and `reconciling` transitions, authoritative workflow adoption, upload issues, and `upload-rejected`/`failure` errors.

- [ ] **Step 1: Write failing upload transition tests**

```ts
it("adopts a successful upload and clears earlier issues", async () => {
  expect(await upload(actor, file, "ERROR")).toBe(true);
  expect(selectWorkflowState(actor.getSnapshot())).toEqual({
    status: "draft",
    draft,
  });
  expect(selectUploadIssues(actor.getSnapshot())).toEqual([]);
});

it("retains upload issues when the server rejects the file", async () => {
  expect(await upload(actor, file, "ERROR")).toBe(false);
  expect(selectError(actor.getSnapshot())).toBe("upload-rejected");
  expect(selectUploadIssues(actor.getSnapshot())).toEqual(draft.issues);
});

it("credits only an indeterminate upload that rediscovery proves", async () => {
  // New draft after indeterminate => true; unchanged origin => false.
});

it("never credits a changed upload even when rediscovery finds a new draft", async () => {
  expect(await result).toBe(false);
  expect(selectWorkflowState(actor.getSnapshot())).toEqual({
    status: "draft",
    draft: replacement,
  });
});

it("blocks a second mutation and non-confirmation work with a pending tuple", async () => {
  expect(secondService).not.toHaveBeenCalled();
  expect(await secondResult).toBe(false);
});
```

- [ ] **Step 2: Run the focused test and verify RED**

Run the machine test and expect upload commands to be rejected by the Task 2 skeleton.

- [ ] **Step 3: Implement upload states and proof**

Capture the origin workflow and request before invoking upload. On success adopt the returned draft. On upload rejection keep the authoritative workflow, store exact issues, and set `upload-rejected`. On changed/indeterminate enter `reconciling`; adopt the loaded workflow, but credit only indeterminate with a new draft relative to a draft origin.

- [ ] **Step 4: Run focused tests**

```bash
cd frontend
npm run test:source -- app/features/organisation-data/organisation-import-machine.test.ts
```

Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add frontend/app/features/organisation-data/organisation-import-machine.ts frontend/app/features/organisation-data/organisation-import-machine.test.ts
git commit -m "feat: model organisation import uploads"
```

---

### Task 4: Model resolution saves and exact recovery proof

**Files:**

- Modify: `frontend/app/features/organisation-data/organisation-import-machine.ts`
- Modify: `frontend/app/features/organisation-data/organisation-import-machine.test.ts`

**Interfaces:**

- Consumes: `SAVE_RESOLUTIONS`, the current draft, and `services.saveResolutions`.
- Produces: `savingResolutions`, exact multiset comparison for `TeamColourDecision[]`, and save reconciliation.

- [ ] **Step 1: Write failing save tests**

```ts
it("adopts a directly saved draft", async () => {
  expect(await save(actor, "SKIP", decisions)).toBe(true);
  expect(selectWorkflowState(actor.getSnapshot())).toEqual({
    status: "draft",
    draft: saved,
  });
});

it("credits an indeterminate save only for the same draft, a new etag, and exact settings", async () => {
  expect(await exactRecovery).toBe(true);
  expect(await wrongStrategyRecovery).toBe(false);
  expect(await unchangedEtagRecovery).toBe(false);
});

it("compares duplicate decision tuples exactly and independent of order", async () => {
  // Reordering succeeds; dropping one duplicate or changing Unicode/resolution fails.
});

it("adopts but never credits a changed save", async () => {
  expect(await result).toBe(false);
  expect(selectError(actor.getSnapshot())).toBe("failure");
});
```

- [ ] **Step 2: Run the machine test and verify RED**

Expected: `SAVE_RESOLUTIONS` is rejected or does not reconcile.

- [ ] **Step 3: Implement the save actor and proof predicate**

Move the existing JSON-tuple tally comparison into a named pure function in the machine module. Preserve duplicate counts and exact string identity. Require same draft ID, changed ETag, exact strategy, and exact decision multiset.

- [ ] **Step 4: Run focused tests**

Run the machine test and expect PASS.

- [ ] **Step 5: Commit**

```bash
git add frontend/app/features/organisation-data/organisation-import-machine.ts frontend/app/features/organisation-data/organisation-import-machine.test.ts
git commit -m "feat: model organisation import resolution saves"
```

---

### Task 5: Model preview generation and draft-invalid recovery

**Files:**

- Modify: `frontend/app/features/organisation-data/organisation-import-machine.ts`
- Modify: `frontend/app/features/organisation-data/organisation-import-machine.test.ts`

**Interfaces:**

- Consumes: `GENERATE_PREVIEW`, current draft, and `services.generatePreview`.
- Produces: `OrganisationImportPreview | null` completion, `generatingPreview`, `draft-invalid`, and `draft-changed` handling.

- [ ] **Step 1: Write failing generation tests**

```ts
it("returns and adopts a generated preview", async () => {
  expect(await generate(actor)).toEqual(preview);
  expect(selectWorkflowState(actor.getSnapshot())).toEqual({
    status: "preview",
    preview,
  });
});

it("adopts the authoritative draft and reports draft-invalid", async () => {
  expect(await generate(actor)).toBeNull();
  expect(selectError(actor.getSnapshot())).toBe("draft-invalid");
});

it("credits indeterminate generation only when rediscovery finds a preview", async () => {
  expect(await generate(actor)).toEqual(recoveredPreview);
});

it("reports draft-changed when changed generation recovers the same draft origin", async () => {
  expect(await generate(actor)).toBeNull();
  expect(selectError(actor.getSnapshot())).toBe("draft-changed");
});

it("suppresses a late generation result after reload", async () => {
  expect(await generationResult).toBeNull();
  expect(selectWorkflowState(actor.getSnapshot())).toEqual({
    status: "draft",
    draft: reloaded,
  });
});
```

- [ ] **Step 2: Run the machine test and verify RED**

Expected: `GENERATE_PREVIEW` is rejected or lacks the required outcomes.

- [ ] **Step 3: Implement generation transitions**

Store the origin draft before invocation. Direct success completes with the preview. Draft-invalid adopts the returned draft. Indeterminate reconciliation credits any adopted preview. Changed reconciliation never credits; set `draft-changed` only when authoritative state is the exact origin draft, otherwise retain `failure`.

- [ ] **Step 4: Run focused tests and commit**

Run the machine test, expect PASS, then commit:

```bash
git add frontend/app/features/organisation-data/organisation-import-machine.ts frontend/app/features/organisation-data/organisation-import-machine.test.ts
git commit -m "feat: model organisation preview generation"
```

---

### Task 6: Model return-to-draft and revalidation

**Files:**

- Modify: `frontend/app/features/organisation-data/organisation-import-machine.ts`
- Modify: `frontend/app/features/organisation-data/organisation-import-machine.test.ts`

**Interfaces:**

- Consumes: `RETURN_TO_DRAFT`, `REVALIDATE`, current preview, and their bound services.
- Produces: `OrganisationImportDraft | null` and non-empty workflow/null completions.

- [ ] **Step 1: Write failing return/revalidation tests**

```ts
it("returns and adopts a draft", async () => {
  expect(await returnToDraft(actor)).toEqual(draft);
});

it("credits indeterminate return only when rediscovery finds a draft", async () => {
  expect(await returned).toEqual(replacementDraft);
  expect(await unchangedPreviewReturn).toBeNull();
});

it("adopts but never credits a changed return", async () => {
  expect(await returned).toBeNull();
  expect(selectWorkflowState(actor.getSnapshot())).toEqual({
    status: "draft",
    draft,
  });
});

it("accepts direct revalidation to either draft or preview", async () => {
  expect(await revalidated).toEqual(expectedNonEmptyWorkflow);
});

it("credits indeterminate revalidation only for a draft or different preview", async () => {
  expect(await samePreview).toBeNull();
  expect(await replacementPreview).toEqual({
    kind: "preview",
    preview: replacement,
  });
});
```

- [ ] **Step 2: Run the machine test and verify RED**

Expected: both events are rejected or lack reconciliation.

- [ ] **Step 3: Implement both mutation states and proofs**

Use the current preview as actor input. Preserve the current public mutation label `"generating"` for return-to-draft. Revalidation exposes `"revalidating"`. Changed results adopt but never credit.

- [ ] **Step 4: Run focused tests and commit**

Run the machine test, expect PASS, then commit:

```bash
git add frontend/app/features/organisation-data/organisation-import-machine.ts frontend/app/features/organisation-data/organisation-import-machine.test.ts
git commit -m "feat: model organisation preview revisions"
```

---

### Task 7: Model confirmation persistence, replay, and reconciliation

**Files:**

- Modify: `frontend/app/features/organisation-data/organisation-import-machine.ts`
- Modify: `frontend/app/features/organisation-data/organisation-import-machine.test.ts`

**Interfaces:**

- Consumes: `CONFIRM`, `REPLAY_PENDING_CONFIRMATION`, confirmation/storage services, and `createIdempotencyKey`.
- Produces: confirmation tuple lifecycle, receipt lifecycle, `confirming`, and boolean completion.

- [ ] **Step 1: Write failing confirmation tests**

```ts
it("creates and saves one tuple before confirming a valid preview", async () => {
  expect(savePendingConfirmation).toHaveBeenCalledWith({
    previewId: preview.id,
    etag: preview.etag,
    idempotencyKey: key,
  });
  expect(confirm).toHaveBeenCalledWith(theSameTuple);
});

it("retains and replays the exact tuple after an indeterminate failure", async () => {
  expect(await firstConfirm).toBe(false);
  expect(clearPendingConfirmation).not.toHaveBeenCalled();
  expect(await secondConfirm).toBe(true);
  expect(confirm.mock.calls.map(([pending]) => pending)).toEqual([
    theSameTuple,
    theSameTuple,
  ]);
});

it("clears pending state on success and definitive outcomes", async () => {
  // success, stale, not-confirmable, and key-reused clear; indeterminate does not.
});

it("stores a success receipt and reconciles without retracting success", async () => {
  expect(await result).toBe(true);
  expect(saveConfirmationResult).toHaveBeenCalledWith(summary);
  // Failed follow-up load enters error but result remains true.
});

it("does not replay during loading and never generates a replacement key", async () => {
  expect(await replayWhileLoading).toBe(false);
  expect(createIdempotencyKey).not.toHaveBeenCalled();
});

it("clears an obsolete confirmation result only when adopted workflow supersedes its preview", async () => {
  expect(clearConfirmationResult).toHaveBeenCalledTimes(1);
});
```

- [ ] **Step 2: Run the machine test and verify RED**

Expected: confirmation events are rejected by the current machine.

- [ ] **Step 3: Implement confirmation states and storage actions**

Guard new confirmation on a valid, non-stale, unconfirmed, confirmable preview and `confirmationResult === null`. Reuse pending state before creating a UUID. On success save receipt, clear pending state, and rediscover with unconditional confirmation credit. On indeterminate failure retain pending and set `failure`; on all definitive outcomes clear pending and preserve current reconciliation behaviour.

- [ ] **Step 4: Run focused tests and commit**

Run the machine test, expect PASS, then commit:

```bash
git add frontend/app/features/organisation-data/organisation-import-machine.ts frontend/app/features/organisation-data/organisation-import-machine.test.ts
git commit -m "feat: model organisation import confirmation"
```

---

### Task 8: Replace the organisation hook internals with the XState adapter

**Files:**

- Modify: `frontend/app/features/organisation-data/use-organisation-import-workflow.ts`
- Modify: `frontend/app/features/organisation-data/use-organisation-import-workflow.test.tsx`
- Modify: `frontend/app/features/organisation-data/organisation-import-machine.ts`

**Interfaces:**

- Consumes: machine/services/selectors from Tasks 2-7, existing API and storage functions, and `useSession().request`.
- Produces: the unchanged `UseOrganisationImportWorkflowResult` public interface.
- Produces: internal `sendCommand<T>(event, fallback): Promise<T>` behaviour that settles each command once and settles outstanding commands during unmount.

- [ ] **Step 1: Add failing hook compatibility tests for the adapter boundary**

Retain all existing tests and add:

```ts
it("settles an active command once when the hook unmounts", async () => {
  const completion = result.current.generatePreview();
  unmount();
  await expect(completion).resolves.toBeNull();
  late.resolve({ status: "success", preview });
  await expect(completion).resolves.toBeNull();
});

it("keeps the existing hook result shape while a machine actor is mutating", async () => {
  expect(result.current.state).toEqual({ status: "draft", draft });
  expect(result.current.mutation).toBe("generating");
});
```

- [ ] **Step 2: Run hook tests and verify RED**

Run:

```bash
cd frontend
npm run test:source -- app/features/organisation-data/use-organisation-import-workflow.test.tsx
```

Expected: the unmount completion test fails with the old callback runner.

- [ ] **Step 3: Bind services and use the machine actor**

Build the provided actor logic from the existing API/storage functions and current `request`. Use `useActorRef` for lifecycle and `useSelector` for public projections. Maintain a `Map<number, { fallback: unknown; complete: (value: unknown) => void }>` in the adapter; wrap completions so removal/resolution is idempotent, and resolve remaining entries with their fallback during cleanup.

Expose the same callbacks and return types:

```ts
reload(): Promise<boolean>
upload(file, strategy): Promise<boolean>
saveResolutions(strategy, decisions): Promise<boolean>
generatePreview(): Promise<OrganisationImportPreview | null>
returnToDraft(): Promise<OrganisationImportDraft | null>
revalidate(): Promise<Exclude<OrganisationImportWorkflow, { kind: "empty" }> | null>
confirm(): Promise<boolean>
replayPendingConfirmation(): Promise<boolean>
```

Delete the organisation hook's imports/use of `useImportWorkflowRunner`, manual `useState`/`useRef` transition coordination, `changedDraftOrigin`, and its temporary function-length suppression.

- [ ] **Step 4: Run machine, hook, recovery, and page tests**

```bash
cd frontend
npm run test:source -- \
  app/features/organisation-data/organisation-import-machine.test.ts \
  app/features/organisation-data/use-organisation-import-workflow.test.tsx \
  app/features/organisation-data/organisation-data-recovery.test.tsx \
  app/features/organisation-data/organisation-data-page.test.tsx
```

Expected: PASS.

- [ ] **Step 5: Run typecheck and lint**

```bash
cd frontend
npm run typecheck:source
npm run lint:source
```

Expected: PASS; the new machine and adapter have no suppressions.

- [ ] **Step 6: Commit**

```bash
git add frontend/app/features/organisation-data
git commit -m "refactor: run organisation imports through XState"
```

---

### Task 9: Extract named organisation API response handlers

**Files:**

- Create: `frontend/app/features/organisation-data/organisation-import-api-responses.ts`
- Modify: `frontend/app/features/organisation-data/api.ts`
- Modify: `frontend/app/features/organisation-data/api.test.ts`

**Interfaces:**

- Produces: named internal handlers for workflow load, draft creation, resolution update, preview generation, return-to-draft, and revalidation responses.
- Consumes: `ApiRequestResult`, generated Zod schemas, shared import protocol helpers, and existing result unions.
- Preserves: every exported function and result shape from `api.ts`.

- [ ] **Step 1: Establish the green characterization baseline**

Run:

```bash
cd frontend
npm run test:source -- app/features/organisation-data/api.test.ts
```

Expected: PASS before structural changes. These existing public-interface tests are the characterization suite for this behaviour-preserving refactor.

- [ ] **Step 2: Add any missing status-specific characterization before moving code**

If the suite does not separately cover malformed `201`, upload `422`, generation `422`, definitive changed, and `5xx`/thrown indeterminate outcomes, add the missing test first and temporarily mutate the relevant status branch to prove that test fails; restore it before extraction.

- [ ] **Step 3: Extract named response handlers**

Create functions with these responsibilities:

```ts
export type LoadResult =
  | { status: "success"; workflow: OrganisationImportWorkflow }
  | ImportRequestPassthrough
  | { status: "failure" };

export type CreateDraftResult =
  | { status: "success"; draft: OrganisationImportDraft }
  | { status: "upload-rejected"; issues: OrganisationImportIssue[] }
  | OrganisationMutationFailure;

export type UpdateResolutionsResult =
  | { status: "success"; draft: OrganisationImportDraft }
  | OrganisationMutationFailure;

export type GeneratePreviewResult =
  | { status: "success"; preview: OrganisationImportPreview }
  | { status: "draft-invalid"; draft: OrganisationImportDraft }
  | OrganisationMutationFailure;

export type ReturnToDraftResult = UpdateResolutionsResult;

export type RevalidateResult =
  | {
      status: "success";
      workflow: Exclude<OrganisationImportWorkflow, { kind: "empty" }>;
    }
  | OrganisationMutationFailure;

handleLoadWorkflowResult(result: ApiRequestResult): Promise<LoadResult>
handleCreateDraftResult(result: ApiRequestResult): Promise<CreateDraftResult>
handleUpdateResolutionsResult(result: ApiRequestResult): Promise<UpdateResolutionsResult>
handleGeneratePreviewResult(result: ApiRequestResult): Promise<GeneratePreviewResult>
handleReturnToDraftResult(result: ApiRequestResult): Promise<ReturnToDraftResult>
handleRevalidateResult(result: ApiRequestResult): Promise<RevalidateResult>
```

Export the result type aliases from the response module and re-export only the existing public aliases from `api.ts` where consumers need them. Keep request construction and network exception fallback in `api.ts`; keep decoding/status classification in the response module. Do not change confirmation, which already delegates to the shared protocol function.

- [ ] **Step 4: Run API tests, lint, and typecheck**

```bash
cd frontend
npm run test:source -- app/features/organisation-data/api.test.ts
npm run lint:source
npm run typecheck:source
```

Expected: PASS; no organisation API function needs a complexity suppression.

- [ ] **Step 5: Commit**

```bash
git add frontend/app/features/organisation-data/api.ts frontend/app/features/organisation-data/organisation-import-api-responses.ts frontend/app/features/organisation-data/api.test.ts
git commit -m "refactor: name organisation import response handling"
```

---

### Task 10: Document the decision and run full verification

**Files:**

- Modify: `README.md:655`
- Modify: `docs/adr/0012-share-import-workflow-protocol-kernel.md:9`
- Modify: `docs/superpowers/specs/2026-11-27-frontend-import-state-machine-and-formatting-design.md`
- Modify: `docs/superpowers/plans/2026-11-27-frontend-import-state-machine-and-formatting.md`

**Interfaces:**

- Produces: documented formatter commands, complexity policy, and the XState exception to the shared frontend-runner decision.

- [ ] **Step 1: Update developer documentation**

Add `npm run format` and `npm run format:check` to the frontend command block. Explain that `verify` enforces Prettier and production complexity limits, generated sources are excluded, and legacy suppressions are scoped debt rather than precedent.

- [ ] **Step 2: Amend ADR 0012**

Add a dated amendment stating:

- shared transport, storage tuple format, and proof rules remain authoritative;
- organisation import now uses XState v5 for domain-specific orchestration;
- user import retains the shared hook runner;
- concrete machines are preferred over a callback-driven generic state-machine abstraction.

Link the approved design and this plan from supporting material.

- [ ] **Step 3: Run frontend verification from a clean generated state**

Run:

```bash
cd frontend
npm run verify
npm run build
```

Expected: both commands exit 0; Prettier, boundary checking, ESLint, TypeScript, Vitest, and React Router build all pass.

- [ ] **Step 4: Run repository verification**

Run:

```bash
./mvnw test -ntp
```

Expected: exit 0 with the full Java suite and Maven-owned frontend verification passing.

- [ ] **Step 5: Verify requirements and diff hygiene**

Run:

```bash
git diff --check
git status --short
```

Confirm:

- XState and React integration are exact stable dependencies.
- The organisation hook no longer uses the generic callback runner.
- Public hook signatures are unchanged.
- New organisation files have no ESLint suppressions.
- `format:check` is part of `verify`.
- All legacy suppressions are line-local and described.
- Generated API files are not tracked.

- [ ] **Step 6: Commit documentation and final cleanup**

```bash
git add README.md docs frontend
git commit -m "docs: record frontend workflow quality controls"
```
