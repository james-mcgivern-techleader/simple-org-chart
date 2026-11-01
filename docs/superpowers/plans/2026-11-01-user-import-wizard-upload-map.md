# User Import Wizard Upload and Map Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the frontend workflow foundation, authoritative Upload step, and resumable Map step through immutable preview generation.

**Architecture:** Create a dedicated `features/user-import` boundary with strict DTO decoders, small API functions, and one workflow hook driven by server discovery. Upload and Map remain feature components until Plan 6 registers the route; this keeps an incomplete wizard out of navigation while producing independently tested UI and contracts.

**Tech Stack:** React 19.3.1, TypeScript 6.0.3, React Router 7.18.4, MUI 9.5.0, Vitest 5.0.5, Testing Library, existing `ApiRequest`

**Spec:** `docs/superpowers/specs/2026-10-31-manage-users-import-wizard-design.md`

**Plan set:** 4 of 6. Requires backend plans 1–3. Plans 5–6 consume the frontend model, API, and workflow hook produced here.

## Global Constraints

- Do not parse CSV or evaluate mapping expressions in the browser.
- Default Upload to Header row; support explicit First row is data.
- Start all mappings blank and conflict policy at Error from the server draft.
- Named tokens are `{Header}` and positional tokens are one-based `#{n}`.
- Administrator mapping supports one source column or one fixed boolean, never both.
- Save incomplete settings with strong draft ETags; stale responses reload server truth.
- Preserve entered values during in-flight saves and expose failures accessibly.

## Review Focus

- A malformed server payload must become a safe failure state, covered in Task 1 decoder/API tests.
- A late settings response must not replace a newer upload/draft, covered in Task 2 hook tests.
- Header/data mode must display only server-provided tokens and samples, covered in Task 3 Upload/Map tests.
- Optional Not mapped must serialize null rather than an empty hidden expression, covered in Task 3 tests.
- Mapping generation `422` must keep the editable draft and diagnostics, covered in Task 4 integration tests.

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
- Produces result unions that distinguish success, validation, changed/stale, anonymous/access-denied passthrough, and generic failure without throwing UI-facing exceptions.

- [ ] **Step 1: Write failing strict decoder tests**

Cover empty/draft/preview discovery; UUID/ETag/enum validation; headed/positional columns; null optional mappings; fixed/column administrator modes; mapping diagnostics; rows/issues/catalogues/summaries; unknown keys/types; and defensive rejection of partially valid arrays.

- [ ] **Step 2: Write failing API request/response tests**

Assert exact paths, multipart parts, JSON bodies, `If-Match`, empty preview-generation body, ETag extraction, `204`, `201`, mapping `422`, stale `409/412`, and malformed JSON fallback.

- [ ] **Step 3: Run frontend model/API tests and verify red**

Run: `cd frontend && npm test -- app/features/user-import/model.test.ts app/features/user-import/api.test.ts`

Expected: FAIL because the feature files do not exist.

- [ ] **Step 4: Implement strict decoders and narrow API functions**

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

Test discovery empty/draft/preview, upload, settings save, mapping `422`, generation, preview-to-draft, revalidation, generic failure retaining last safe state, changed response reloading, unmount safety, and an older async response ignored after a newer draft ID becomes current.

- [ ] **Step 2: Run the hook test and verify red**

Run: `cd frontend && npm test -- app/features/user-import/use-user-import-workflow.test.tsx`

Expected: FAIL because the hook does not exist.

- [ ] **Step 3: Implement reducer-style state transitions**

Use draft/preview IDs as response-generation guards. Keep unsaved form state in the Map component; the hook owns only accepted server representations and mutation errors.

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

- Produces: `ImportUploadStep({ busy, currentWorkflow, onUpload })` with file, first-row choice, replacement warning, and parse-error presentation.
- Produces: `MappingExpressionField({ destination, required, value, columns, samples, errors, onChange })` with token insertion and fixed text entry.
- Produces: `ImportMapStep({ draft, busy, onSave, onGenerate, onReplaceCsv })` for seven destinations, administrator mode, conflict policy, server samples, and diagnostics.

- [ ] **Step 1: Write failing Upload interaction tests**

Assert Header row default, Data alternative, one-file requirement, submit disable/busy state, exact file/mode callback, replacement warning, parse-error focus/alert, and keyboard-labelled controls.

- [ ] **Step 2: Write failing expression and Map tests**

Assert all blank defaults, required/optional labels, Not mapped serializing null, named/positional token buttons from server only, caret insertion, literal text preservation, backend sample display, server diagnostic association, administrator column/fixed modes, Error/Skip/Replace policy, and generation disabled until required settings have no mapping errors.

- [ ] **Step 3: Run component tests and verify red**

Run: `cd frontend && npm test -- app/features/user-import/import-upload-step.test.tsx app/features/user-import/mapping-expression-field.test.tsx app/features/user-import/import-map-step.test.tsx`

Expected: FAIL because the components do not exist.

- [ ] **Step 4: Implement accessible MUI controls**

Use native file input, MUI radio/select/text controls, visible token buttons, `aria-describedby` for samples/errors, and an alert summary. Do not render or validate expressions locally beyond presence/mode invariants.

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
- Produces: `UserImportSetup({ workflow })` rendering Upload for empty and Map for draft; calls `onPreview(UserImportPreview)` after generation for Plan 5 composition.

- [ ] **Step 1: Write failing setup-flow tests**

Cover loading/error/empty/draft states, successful upload, saved draft resumption, 300 ms debounced settings saves with a flush before generation, validation `422` retaining Map and focusing its summary, successful preview callback, replacement CSV preserving/clearing mappings as returned by the server, and stale settings reload.

- [ ] **Step 2: Run setup integration tests and verify red**

Run: `cd frontend && npm test -- app/features/user-import/user-import-setup.test.tsx`

Expected: FAIL because the setup composer does not exist.

- [ ] **Step 3: Implement setup composition and save flushing**

Keep a local draft form keyed by draft ID. Apply server responses only when they match that ID; preserve local text while saving and reconcile accepted values after the response.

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
