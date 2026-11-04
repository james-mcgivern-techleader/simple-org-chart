# User Import Wizard Confirmation and Integration Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add stale-safe confirmation, recoverable summary, session resumption, the administrator route, and the Import CSV action that completes the Manage users wizard.

**Architecture:** Extend the frontend workflow hook with one idempotent confirmation operation and compose setup, review, confirm, and summary under an administrator-only page. Server workflow discovery determines the safe state; session storage records only navigation convenience and an indeterminate confirmation tuple needed to replay the durable receipt.

**Tech Stack:** React 19.3.1, TypeScript 6.0.3, React Router 7.18.4, MUI 9.5.0, Vitest 5.0.5, Testing Library, browser `crypto.randomUUID`, existing Spring confirmation API

**Spec:** `docs/superpowers/specs/2026-10-31-manage-users-import-wizard-design.md`

**Plan set:** 6 of 6. Requires plans 1–5 and completes the feature.

## Global Constraints

- Confirm only a current valid, unconfirmed, non-stale preview using its exact strong ETag.
- Generate one UUID idempotency key per logical confirmation and reuse it for every uncertain retry.
- Never persist CSV data, mapping values, or preview rows in browser storage.
- Stale regeneration retains server source/settings, creates a new preview, and restarts review.
- Confirmed Summary is not durable import history; session expiry may leave only receipt-replay counts.
- The route and entry action are administrator-only.
- New team colours remain white and Summary links to Manage teams for later changes.

## Review Focus

- A network failure after server commit must replay with the same key rather than double apply, covered in Task 1 API/hook tests.
- A confirmation `412`/stale response must disable confirmation and offer regeneration, covered in Task 2 tests.
- Refresh with a current preview must clamp a stored invalid step, covered in Task 3 page tests.
- Receipt replay after preview/session loss must still show durable counts, covered in Tasks 1 and 3 tests.
- Non-admin direct navigation and action visibility must remain blocked, covered in Task 4 route/page tests.

---

### Task 1: Add idempotent confirmation and pending replay

**Files:**

- Modify: `frontend/app/features/user-import/model.ts`
- Modify: `frontend/app/features/user-import/model.test.ts`
- Modify: `frontend/app/features/user-import/api.ts`
- Modify: `frontend/app/features/user-import/api.test.ts`
- Modify: `frontend/app/features/user-import/use-user-import-workflow.ts`
- Modify: `frontend/app/features/user-import/use-user-import-workflow.test.tsx`
- Create: `frontend/app/features/user-import/pending-confirmation.ts`
- Create: `frontend/app/features/user-import/pending-confirmation.test.ts`

**Interfaces:**

- Produces: `UserImportConfirmationResult { previewId, createdUsers, updatedUsers, createdJobRoles, createdTeams, organisationRevision }` decoder.
- Produces: `confirmImportPreview(request, previewId, etag, idempotencyKey) -> ConfirmResult` with `success | stale | notConfirmable | keyReused | failure`.
- Produces: `PendingImportConfirmation { previewId, etag, idempotencyKey }` stored under one fixed session-storage key, with strict UUID/strong-ETag decoding.
- Changes: workflow hook adds `confirm()` and `replayPendingConfirmation()` and exposes `confirmationResult` plus `confirming` state.

- [ ] **Step 1: Write failing confirmation API tests**

Assert exact POST path, empty body, `If-Match`, `Idempotency-Key`, decoded success, stale precondition, not-confirmable/key-reused conflicts, malformed response, and network failure.

- [ ] **Step 2: Write failing pending-storage and hook tests**

Assert key creation once, storage before request, retention on indeterminate failure, same-key retry, clearing on success/definitive rejection, strict corrupted-storage clearing, receipt replay when discovery has no preview, and no second concurrent confirm.

- [ ] **Step 3: Run focused tests and verify red**

Run: `cd frontend && npm test -- app/features/user-import/api.test.ts app/features/user-import/pending-confirmation.test.ts app/features/user-import/use-user-import-workflow.test.tsx`

Expected: FAIL because confirmation/replay support does not exist.

- [ ] **Step 4: Implement confirmation without weakening `ApiRequest`**

Use `crypto.randomUUID()` only when no pending tuple exists. Treat transport/generic 5xx as indeterminate and retain the tuple; reuse the exact tuple on explicit retry or page reload.

- [ ] **Step 5: Run confirmation tests**

Run: `cd frontend && npm test -- app/features/user-import/api.test.ts app/features/user-import/pending-confirmation.test.ts app/features/user-import/use-user-import-workflow.test.tsx`

Expected: PASS.

- [ ] **Step 6: Commit confirmation transport and recovery**

```bash
git add frontend/app/features/user-import/model.ts \
  frontend/app/features/user-import/model.test.ts \
  frontend/app/features/user-import/api.ts \
  frontend/app/features/user-import/api.test.ts \
  frontend/app/features/user-import/use-user-import-workflow.ts \
  frontend/app/features/user-import/use-user-import-workflow.test.tsx \
  frontend/app/features/user-import/pending-confirmation.ts \
  frontend/app/features/user-import/pending-confirmation.test.ts
git commit -m "feat: confirm user imports idempotently"
```

### Task 2: Build Confirm, stale, and Summary steps

**Files:**

- Create: `frontend/app/features/user-import/import-confirm-step.tsx`
- Create: `frontend/app/features/user-import/import-confirm-step.test.tsx`
- Create: `frontend/app/features/user-import/import-stale-alert.tsx`
- Create: `frontend/app/features/user-import/import-stale-alert.test.tsx`
- Create: `frontend/app/features/user-import/import-summary-step.tsx`
- Create: `frontend/app/features/user-import/import-summary-step.test.tsx`

**Interfaces:**

- Produces: `ImportConfirmStep({ preview, busy, onConfirm, onBack })` with consolidated counts, administrator/access warnings, and button `Import {createRows + overwriteRows} users`.
- Produces: `ImportStaleAlert({ busy, onRegenerate })` that disables confirmation and explains review restart.
- Produces: `ImportSummaryStep({ preview?, result })` using durable result counts first and confirmed-preview skip/no-change data when available.

- [ ] **Step 1: Write failing Confirm tests**

Cover all summary counts, Users with overwrites terminology, field-level details remaining in Users rather than duplicated, administrator total/new-access warning, valid enablement, stale/invalid/confirmed disablement, busy duplicate prevention, exact button count, and keyboard focus.

- [ ] **Step 2: Write failing stale and Summary tests**

Cover regeneration pending/error, no stale confirmation button, created/updated/team/role/revision results, skipped/no-change augmentation when preview exists, receipt-only summary when it does not, white-team explanation, and Manage users/Manage teams links.

- [ ] **Step 3: Run step tests and verify red**

Run: `cd frontend && npm test -- app/features/user-import/import-confirm-step.test.tsx app/features/user-import/import-stale-alert.test.tsx app/features/user-import/import-summary-step.test.tsx`

Expected: FAIL because the components do not exist.

- [ ] **Step 4: Implement read-only confirmation/summary presentation**

Do not add another acknowledgement checkbox; the dedicated Confirm step, explicit counts/warnings, and specific action label provide the confirmation boundary.

- [ ] **Step 5: Run step tests**

Run: `cd frontend && npm test -- app/features/user-import/import-confirm-step.test.tsx app/features/user-import/import-stale-alert.test.tsx app/features/user-import/import-summary-step.test.tsx`

Expected: PASS.

- [ ] **Step 6: Commit confirmation and summary UI**

```bash
git add frontend/app/features/user-import/import-confirm-step.tsx \
  frontend/app/features/user-import/import-confirm-step.test.tsx \
  frontend/app/features/user-import/import-stale-alert.tsx \
  frontend/app/features/user-import/import-stale-alert.test.tsx \
  frontend/app/features/user-import/import-summary-step.tsx \
  frontend/app/features/user-import/import-summary-step.test.tsx
git commit -m "feat: review and summarize user import confirmation"
```

### Task 3: Compose refresh-resumable wizard page

**Files:**

- Create: `frontend/app/features/user-import/user-import-page.tsx`
- Create: `frontend/app/features/user-import/user-import-page.test.tsx`
- Create: `frontend/app/features/user-import/import-navigation-state.ts`
- Create: `frontend/app/features/user-import/import-navigation-state.test.ts`

**Interfaces:**

- Consumes: setup, review, confirm, stale, summary components and the workflow hook.
- Produces: `UserImportPage` which discovers/resumes server state, replays pending confirmation before treating an empty workflow as Upload, and renders the seven-step experience.
- Produces: navigation storage keyed by preview UUID with only `teams | jobRoles | users | confirm`; no source/mapping/row data is stored.

- [ ] **Step 1: Write failing navigation-storage tests**

Assert strict step values, preview-ID scoping, corrupted value removal, clearing on new draft/preview/confirmation, and no personal data fields in serialized values.

- [ ] **Step 2: Write failing page state-machine tests**

Cover loading/error/empty Upload, draft Map resumption, valid/invalid/stale preview resumption, conditional step clamping, confirmed Summary, pending receipt replay with empty server workflow, Back to Map, Replace CSV, regenerated preview resetting to first applicable review, confirmation success, indeterminate retry, page refresh, and focus/announcement on each state transition.

- [ ] **Step 3: Run page tests and verify red**

Run: `cd frontend && npm test -- app/features/user-import/import-navigation-state.test.ts app/features/user-import/user-import-page.test.tsx`

Expected: FAIL because page composition/navigation storage do not exist.

- [ ] **Step 4: Implement the server-driven page state machine**

Never infer confirmability from client counts. Use preview flags, derive applicable visual steps, and store only the last permitted review step. Regeneration and replacement always clear navigation for the old ID.

- [ ] **Step 5: Run every user-import frontend test**

Run: `cd frontend && npm test -- app/features/user-import`

Expected: PASS.

- [ ] **Step 6: Commit the complete page composition**

```bash
git add frontend/app/features/user-import/user-import-page.tsx \
  frontend/app/features/user-import/user-import-page.test.tsx \
  frontend/app/features/user-import/import-navigation-state.ts \
  frontend/app/features/user-import/import-navigation-state.test.ts
git commit -m "feat: compose resumable user import wizard"
```

### Task 4: Register the route and Manage users entry point

**Files:**

- Create: `frontend/app/routes/user-import.tsx`
- Modify: `frontend/app/routes.ts`
- Modify: `frontend/app/features/users/users-page.tsx`
- Modify: `frontend/app/features/users/users-page.test.tsx`
- Test: `frontend/app/features/user-import/user-import-page.test.tsx`

**Interfaces:**

- Produces: administrator-only `/users/import` route rendering `UserImportPage` inside `AdminOnly`.
- Changes: Manage users header action group contains secondary **Import CSV** link to `/users/import` beside contained **Create user**.

- [ ] **Step 1: Write failing route and entry tests**

Assert administrator visibility and navigation, Create user remains primary, non-admin direct route denial, Back to Manage users navigation, narrow layout wrapping, authenticated session/CSRF use, and no import workflow fetch before authorization resolves.

- [ ] **Step 2: Run route/page tests and verify red**

Run: `cd frontend && npm test -- app/features/users/users-page.test.tsx app/features/user-import/user-import-page.test.tsx`

Expected: FAIL because the route/action are not registered.

- [ ] **Step 3: Register route and action without changing existing user CRUD state**

Use a responsive `Stack` as `PageHeader.primaryAction`; do not add import state to `useUsers` or load teams/job roles for the wizard.

- [ ] **Step 4: Run frontend verification**

Run: `cd frontend && npm run verify`

Expected: PASS.

- [ ] **Step 5: Run complete repository verification**

Run: `./mvnw test -ntp`

Expected: PASS, including frontend verification through Maven.

- [ ] **Step 6: Commit final integration**

```bash
git add frontend/app/routes/user-import.tsx \
  frontend/app/routes.ts \
  frontend/app/features/users/users-page.tsx \
  frontend/app/features/users/users-page.test.tsx \
  frontend/app/features/user-import
git commit -m "feat: add manage users import wizard"
```
