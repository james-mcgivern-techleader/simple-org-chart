# User Import Wizard Upload and Map Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the frontend workflow foundation, authoritative Upload step, and resumable Map step through immutable preview generation.

**Architecture:** Create a dedicated `features/user-import` boundary with DTO decoders that strictly validate known contract fields while tolerating additive object fields, small API functions, and one workflow hook driven by server discovery. Upload and Map remain feature components until Plan 6 registers the route; this keeps an incomplete wizard out of navigation while producing independently tested UI and contracts.

**Tech Stack:** React 19.3.1, TypeScript 6.0.3, React Router 7.18.4, MUI 9.5.0, Vitest 5.0.5, Testing Library, existing `ApiRequest`

**Spec:** `docs/superpowers/specs/2026-10-31-manage-users-import-wizard-design.md`

**Plan set:** 4 of 6. Requires backend plans 1–3. Plans 5–6 consume the frontend model, API, and workflow hook produced here.

## Global Constraints

- Do not parse CSV or evaluate mapping expressions in the browser.
- Default Upload to Header row; support explicit First row is data.
- Start all mappings blank and conflict policy at Error from the server draft.
- Named tokens are `{Header}` and positional tokens are one-based `#{n}`.
- Administrator mapping supports one source column or one fixed boolean, never both. A headed direct-column value is the plain header name without expression braces; use the server-provided `#{n}` token when the column has no direct-safe header reference.
- Save incomplete settings with strong draft ETags; stale responses reload server truth.
- Serialize settings saves per draft: allow only one `PUT` in flight, coalesce intervening edits to the latest local settings snapshot, and flush that snapshot before preview generation.
- Preserve entered values during in-flight saves and expose failures accessibly.
- Validate every known response field and every array member, but tolerate unknown object fields for additive API compatibility.
- Send draft-to-preview, preview-to-draft, and revalidation requests with no body and no body `Content-Type`; the first two are enforced empty-body security boundaries.
- Treat Replace CSV as a temporary client-side Upload mode. Keep the current server draft/preview authoritative until a replacement upload succeeds, and let Cancel restore the exact originating Map or review step.
- After an indeterminate mutation result (transport failure, malformed success/error payload, or missing/contradictory required ETag), rediscover the workflow before enabling further mutation. Apply the discovered server state only when it still belongs to the active operation generation.

## Review Focus

- A malformed server payload must become a safe failure state, covered in Task 1 decoder/API tests.
- Upload parse rejection and preview-generation mapping rejection must remain distinct `422` results, covered in Task 1 API tests.
- A late settings response must not replace a newer upload/draft, covered in Task 2 hook tests.
- Edits made while a settings save is in flight must be coalesced and accepted before preview generation, covered in Tasks 2 and 4 tests.
- Header/data mode must display only server-provided tokens and samples, covered in Task 3 Upload/Map tests.
- Optional Not mapped must serialize null rather than an empty hidden expression, covered in Task 3 tests.
- Mapping generation `422` must keep the editable draft and diagnostics, covered in Task 4 integration tests.
- A deterministically rejected replacement upload must leave the prior workflow untouched while showing the error in replacement Upload; Cancel must restore the exact originating visual step, covered in Tasks 3–4 and consumed by Plans 5–6.
- A mutation whose outcome is indeterminate must reconcile through workflow discovery rather than continuing with a possibly obsolete ID or ETag, covered in Tasks 1–2 and 4.

---

### Task 1: Model and call the workflow APIs

**Files:**

- Create: `frontend/app/features/user-import/model.ts`
- Create: `frontend/app/features/user-import/model.test.ts`
- Create: `frontend/app/features/user-import/api.ts`
- Create: `frontend/app/features/user-import/api.test.ts`

**Interfaces:**

- Produces: discriminated `UserImportWorkflow = { kind: "empty" } | { kind: "draft"; draft: UserImportDraft } | { kind: "preview"; preview: UserImportPreview }`.
- Produces: draft types for columns, settings, mapping samples/errors, ETag, and cleared mappings; preview DTO fields required by Plans 5–6.
- Produces API functions `loadImportWorkflow`, `createImportDraft`, `updateImportDraftSettings`, `generateImportPreview`, `returnPreviewToDraft`, and `revalidateImportPreview` using `ApiRequest`.
- Produces result unions that distinguish success; upload rejection with structured file issues; mapping rejection with the retained draft; changed/stale; anonymous/access-denied passthrough; definitive generic failure; and indeterminate outcome requiring rediscovery, without throwing UI-facing exceptions.

- [ ] **Step 1: Write failing boundary decoder tests**

Cover empty/draft/preview discovery; UUID/ETag/enum validation; headed/positional columns; null optional mappings; fixed/column administrator modes; mapping diagnostics; upload issues; rows/issues/catalogues/summaries; tolerance of unknown object fields; rejection of invalid known fields/types; and defensive rejection of partially valid arrays.

- [ ] **Step 2: Write failing API request/response tests**

Assert exact paths; multipart `file` and JSON `settings` parts including the applicable inheritance ID; JSON settings bodies; `If-Match`; bodyless transition/revalidation requests without a body `Content-Type`; body/header ETag handling; discovery `204`; creation `201`; upload `422` issue decoding; mapping `422` retained-draft decoding; stale `409/412`; and malformed JSON fallback. Treat a missing, malformed, or contradictory required mutation ETag as an indeterminate outcome requiring rediscovery.

- [ ] **Step 3: Run frontend model/API tests and verify red**

Run: `cd frontend && npm test -- app/features/user-import/model.test.ts app/features/user-import/api.test.ts`

Expected: FAIL because the feature files do not exist.

- [ ] **Step 4: Implement boundary-validating decoders and narrow API functions**

Follow existing feature conventions: decode unknown JSON before use, keep `ApiRequest` injection explicit, and never duplicate session/CSRF behaviour.

- [ ] **Step 5: Run model/API tests**

Run: `cd frontend && npm test -- app/features/user-import/model.test.ts app/features/user-import/api.test.ts`

Expected: PASS.

- [ ] **Step 6: Commit the frontend contract**

```bash
git add frontend/app/features/user-import/model.ts \
  frontend/app/features/user-import/model.test.ts \
  frontend/app/features/user-import/api.ts \
  frontend/app/features/user-import/api.test.ts
git commit -m "feat: model user import workflow APIs"
```

### Task 2: Manage server-authoritative workflow state

**Files:**

- Create: `frontend/app/features/user-import/use-user-import-workflow.ts`
- Create: `frontend/app/features/user-import/use-user-import-workflow.test.tsx`

**Interfaces:**

- Consumes: Plan 4 Task 1 API functions.
- Produces: `useUserImportWorkflow()` with `{ state, upload, saveSettings, generatePreview, returnToMap, revalidate, reload }`.
- Produces state variants `loading`, `empty`, `draft`, `preview`, and `error`; mutation status is `idle | saving | generating | uploading | revalidating`.

- [ ] **Step 1: Write failing hook transition tests**

Test discovery empty/draft/preview, upload, settings save, mapping `422`, generation, preview-to-draft, revalidation, deterministic failure retaining the last safe state, changed responses reloading, indeterminate mutation results rediscovering server truth before further mutation, rediscovery failure retaining the last safe state in a non-mutable error condition, unmount safety, an older async response ignored after a newer draft ID becomes current, and multiple edits during one in-flight settings save coalescing into one subsequent save of the latest snapshot.

- [ ] **Step 2: Run the hook test and verify red**

Run: `cd frontend && npm test -- app/features/user-import/use-user-import-workflow.test.tsx`

Expected: FAIL because the hook does not exist.

- [ ] **Step 3: Implement reducer-style state transitions**

Use draft/preview IDs plus an operation generation as response guards. Keep unsaved form state in the Map component; the hook owns only accepted server representations and mutation errors. Serialize saves for each draft ETag: keep at most one request in flight, coalesce later edits to the latest settings snapshot, and expose a flush operation that resolves only after the latest snapshot has been accepted or has failed definitively. After an indeterminate mutation result, suspend further mutations and rediscover the workflow; if rediscovery also fails, retain the last safe representation but expose a retryable error rather than treating it as current server truth.

- [ ] **Step 4: Run hook and API tests**

Run: `cd frontend && npm test -- app/features/user-import/use-user-import-workflow.test.tsx app/features/user-import/api.test.ts`

Expected: PASS.

- [ ] **Step 5: Commit workflow state management**

```bash
git add frontend/app/features/user-import/use-user-import-workflow.ts \
  frontend/app/features/user-import/use-user-import-workflow.test.tsx
git commit -m "feat: manage user import workflow state"
```

### Task 3: Build Upload and Map components

**Files:**

- Create: `frontend/app/features/user-import/import-upload-step.tsx`
- Create: `frontend/app/features/user-import/import-upload-step.test.tsx`
- Create: `frontend/app/features/user-import/import-map-step.tsx`
- Create: `frontend/app/features/user-import/import-map-step.test.tsx`
- Create: `frontend/app/features/user-import/mapping-expression-field.tsx`
- Create: `frontend/app/features/user-import/mapping-expression-field.test.tsx`

**Interfaces:**

- Produces: `ImportUploadStep({ busy, replacement, onUpload, onCancel? })` with file, first-row choice, replacement warning, optional cancellation, and parse-error presentation. `replacement` identifies the current draft or preview inheritance source without copying its contents into form state.
- Produces: `MappingExpressionField({ destination, required, value, columns, samples, errors, onChange })` with token insertion and fixed text entry.
- Produces: `ImportMapStep({ draft, busy, onSave, onGenerate, onReplaceCsv })` for seven destinations, administrator mode, conflict policy, server samples, and diagnostics.

- [ ] **Step 1: Write failing Upload interaction tests**

Assert Header row default, Data alternative, one-file requirement, submit disable/busy state, exact file/mode callback, replacement warning, optional Cancel callback, parse-error focus/alert, and keyboard-labelled controls.

- [ ] **Step 2: Write failing expression and Map tests**

Assert all blank defaults, required/optional labels, Not mapped serializing null, named/positional expression-token buttons from server only, caret insertion, literal text preservation, backend sample display, server diagnostic association, administrator column/fixed modes, headed administrator selections serializing the plain header name, positional administrator selections serializing `#{n}`, Error/Skip/Replace policy, and generation disabled until the latest settings snapshot is accepted with all required mappings and no mapping errors.

- [ ] **Step 3: Run component tests and verify red**

Run: `cd frontend && npm test -- app/features/user-import/import-upload-step.test.tsx app/features/user-import/mapping-expression-field.test.tsx app/features/user-import/import-map-step.test.tsx`

Expected: FAIL because the components do not exist.

- [ ] **Step 4: Implement accessible MUI controls**

Use native file input, MUI radio/select/text controls, visible token buttons, `aria-describedby` for samples/errors, and an alert summary. Do not render or validate expressions locally beyond presence/mode invariants. The administrator selector may derive its direct reference only from a decoded server column: use its plain non-null header when its expression token is named, otherwise use its server-provided positional token.

- [ ] **Step 5: Run component tests**

Run: `cd frontend && npm test -- app/features/user-import/import-upload-step.test.tsx app/features/user-import/mapping-expression-field.test.tsx app/features/user-import/import-map-step.test.tsx`

Expected: PASS.

- [ ] **Step 6: Commit Upload and Map UI**

```bash
git add frontend/app/features/user-import/import-upload-step.tsx \
  frontend/app/features/user-import/import-upload-step.test.tsx \
  frontend/app/features/user-import/import-map-step.tsx \
  frontend/app/features/user-import/import-map-step.test.tsx \
  frontend/app/features/user-import/mapping-expression-field.tsx \
  frontend/app/features/user-import/mapping-expression-field.test.tsx
git commit -m "feat: add user import upload and mapping steps"
```

### Task 4: Compose draft setup through preview generation

**Files:**

- Create: `frontend/app/features/user-import/user-import-setup.tsx`
- Create: `frontend/app/features/user-import/user-import-setup.test.tsx`

**Interfaces:**

- Consumes: `useUserImportWorkflow`, `ImportUploadStep`, and `ImportMapStep`.
- Produces: `UserImportSetup({ workflow, replacementMode, onRequestReplace, onCancelReplacement })` rendering Upload for empty or temporary replacement mode and Map for an ordinary draft; calls `onPreview(UserImportPreview)` after generation for Plan 5 composition. The eventual page composer owns the replacement origin so a cancelled/failed replacement can restore the exact Map or review step.

- [ ] **Step 1: Write failing setup-flow tests**

Cover loading/error/empty/draft states, successful upload, saved draft resumption, 300 ms debounced settings saves, edits made while a save is in flight, a flush that waits for the latest coalesced snapshot before generation, validation `422` retaining Map and focusing its summary, successful preview callback, replacement mode entered from Map, Cancel restoring Map, deterministic replacement `422` retaining replacement Upload and its error without changing the prior workflow, indeterminate replacement recovery discovering either the accepted new draft or the still-current origin, successful replacement preserving/clearing mappings as returned by the server, and stale settings reload.

- [ ] **Step 2: Run setup integration tests and verify red**

Run: `cd frontend && npm test -- app/features/user-import/user-import-setup.test.tsx`

Expected: FAIL because the setup composer does not exist.

- [ ] **Step 3: Implement setup composition and save flushing**

Keep a local draft form keyed by draft ID. Apply server responses only when they match that ID; preserve local text while saving and reconcile accepted values after the response. Replacement mode is presentation state only: do not clear or synthesize workflow state before `createImportDraft` succeeds.

- [ ] **Step 4: Run the complete user-import frontend slice**

Run: `cd frontend && npm test -- app/features/user-import`

Expected: PASS.

- [ ] **Step 5: Run typecheck and lint**

Run: `cd frontend && npm run typecheck && npm run lint`

Expected: PASS.

- [ ] **Step 6: Commit the setup slice**

```bash
git add frontend/app/features/user-import/user-import-setup.tsx \
  frontend/app/features/user-import/user-import-setup.test.tsx
git commit -m "feat: compose user import setup flow"
```
