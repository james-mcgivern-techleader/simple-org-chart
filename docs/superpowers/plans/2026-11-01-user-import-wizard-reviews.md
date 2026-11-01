# User Import Wizard Reviews Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the conditional Teams, Job roles, and Users read-only review experience, including global errors, errors-only filtering, overwrite disclosure, and correction routes.

**Architecture:** Derive review navigation entirely from the immutable preview DTO and keep each review component presentation-only. A small review coordinator owns the current permitted step and delegates source replacement or preview-to-draft transitions to the workflow hook from Plan 4.

**Tech Stack:** React 19.3.1, TypeScript 6.0.3, React Router 7.18.4, MUI 9.5.0, Vitest 5.0.5, Testing Library

**Spec:** `docs/superpowers/specs/2026-10-31-manage-users-import-wizard-design.md`

**Plan set:** 5 of 6. Requires plans 1–4. Plan 6 composes these reviews with confirmation, summary, routing, and Manage users entry.

## Global Constraints

- Teams and Job roles are skipped when their corresponding new-item arrays are empty.
- Every safely interpretable user row is reachable; errors-only is a filter, never the initial complete data source.
- Reviews are read-only: no cell editing, row selection, or per-row policy.
- Error and overwrite meaning always includes text/icon/status, never colour alone.
- Red is reserved for invalid/error state; amber is used only when `REPLACE` has non-empty overwrite fields.
- Invalid previews may inspect reviews but may not enter Confirm.
- Back to Map replaces the preview with a new server draft; Replace CSV starts the server replacement-upload path.

## Review Focus

- A global-only error with zero invalid rows must remain visible in Errors only, covered in Task 2 tests.
- A REPLACE row with no effective changes must not receive amber treatment, covered in Task 2 tests.
- Conditional step removal must clamp saved navigation safely, covered in Task 3 coordinator tests.
- Catalogue counts on an overall invalid preview must say “would reference,” covered in Task 1 tests.
- A late back-to-map/re-upload response must not leave the old preview interactive, covered in Task 3 tests.

---

### Task 1: Render conditional catalogue reviews

**Files:**

- Create: `frontend/app/features/user-import/import-review-steps.ts`
- Create: `frontend/app/features/user-import/import-review-steps.test.ts`
- Create: `frontend/app/features/user-import/import-teams-step.tsx`
- Create: `frontend/app/features/user-import/import-teams-step.test.tsx`
- Create: `frontend/app/features/user-import/import-job-roles-step.tsx`
- Create: `frontend/app/features/user-import/import-job-roles-step.test.tsx`

**Interfaces:**

- Produces: `reviewSteps(preview: UserImportPreview) -> ("teams" | "jobRoles" | "users" | "confirm")[]`; `confirm` is included only when `preview.confirmable` or when the preview is valid but stale.
- Produces: `ImportTeamsStep({ teams, overallValid })` and `ImportJobRolesStep({ jobRoles, overallValid })`.
- Displays team name, `#ffffff` colour/default explanation, and referenced-row count; displays job-role name and count.

- [ ] **Step 1: Write failing step-derivation tests**

Assert both catalogue steps, either one omitted, both omitted, Users always present, Confirm excluded for invalid previews, and stale-valid previews retaining Confirm as a disabled destination for Plan 6's regeneration UI.

- [ ] **Step 2: Write failing catalogue component tests**

Assert deterministic server order, correct counts, singular/plural copy, white default disclosure, read-only absence of inputs/actions, and “would reference” wording when `overallValid` is false.

- [ ] **Step 3: Run focused tests and verify red**

Run: `cd frontend && npm test -- app/features/user-import/import-review-steps.test.ts app/features/user-import/import-teams-step.test.tsx app/features/user-import/import-job-roles-step.test.tsx`

Expected: FAIL because review derivation/components do not exist.

- [ ] **Step 4: Implement catalogue review presentation**

Use semantic lists or tables with headings and accessible count text. Do not add edit controls or fetch catalogue APIs.

- [ ] **Step 5: Run catalogue tests**

Run: `cd frontend && npm test -- app/features/user-import/import-review-steps.test.ts app/features/user-import/import-teams-step.test.tsx app/features/user-import/import-job-roles-step.test.tsx`

Expected: PASS.

- [ ] **Step 6: Commit catalogue reviews**

```bash
git add frontend/app/features/user-import/import-review-steps.ts \
  frontend/app/features/user-import/import-review-steps.test.ts \
  frontend/app/features/user-import/import-teams-step.tsx \
  frontend/app/features/user-import/import-teams-step.test.tsx \
  frontend/app/features/user-import/import-job-roles-step.tsx \
  frontend/app/features/user-import/import-job-roles-step.test.tsx
git commit -m "feat: review imported catalogues"
```

### Task 2: Render every user row and issue safely

**Files:**

- Create: `frontend/app/features/user-import/import-users-step.tsx`
- Create: `frontend/app/features/user-import/import-users-step.test.tsx`
- Create: `frontend/app/features/user-import/import-users-table.tsx`
- Create: `frontend/app/features/user-import/import-users-table.test.tsx`
- Create: `frontend/app/features/user-import/import-issue-copy.ts`
- Create: `frontend/app/features/user-import/import-issue-copy.test.ts`

**Interfaces:**

- Produces: `ImportUsersStep({ preview })` with All rows/Errors only controls, global issue summary, row totals, and `ImportUsersTable`.
- Produces: `ImportUsersTable({ rows, issues })` with source record, resolved values, action label, overwrite fields, and row issue messages.
- Produces: exhaustive `issueMessage(code, context) -> string` for server issue codes; unknown codes use one safe generic message and never expose raw values.

- [ ] **Step 1: Write failing issue-copy tests**

Pin clear copy for mapping, parsing, field, duplicate/conflict, manager, reporting-cycle, and administrator-policy codes currently emitted by `UserImportIssueCode`; assert unknown values remain sanitized.

- [ ] **Step 2: Write failing table/filter tests**

Cover create, skip, invalid, overwrite replacement, no-change replacement, all overwrite-field labels, null partial values, all rows reachable through pagination if used, errors-only row selection, global-only error retained with zero filtered rows, row-number association, red/amber semantic labels, and absence of editing/selection controls.

- [ ] **Step 3: Run Users review tests and verify red**

Run: `cd frontend && npm test -- app/features/user-import/import-issue-copy.test.ts app/features/user-import/import-users-table.test.tsx app/features/user-import/import-users-step.test.tsx`

Expected: FAIL because Users review components do not exist.

- [ ] **Step 4: Implement semantic status and responsive table behaviour**

Use MUI table semantics, visible status chips/text, issue lists, and row/cell background treatment from the theme's error/warning palettes. If paginating, default to 50 and provide controls that reach all rows; filtering applies before pagination.

- [ ] **Step 5: Run Users review tests**

Run: `cd frontend && npm test -- app/features/user-import/import-issue-copy.test.ts app/features/user-import/import-users-table.test.tsx app/features/user-import/import-users-step.test.tsx`

Expected: PASS.

- [ ] **Step 6: Commit Users review UI**

```bash
git add frontend/app/features/user-import/import-users-step.tsx \
  frontend/app/features/user-import/import-users-step.test.tsx \
  frontend/app/features/user-import/import-users-table.tsx \
  frontend/app/features/user-import/import-users-table.test.tsx \
  frontend/app/features/user-import/import-issue-copy.ts \
  frontend/app/features/user-import/import-issue-copy.test.ts
git commit -m "feat: review imported users"
```

### Task 3: Coordinate review navigation and correction paths

**Files:**

- Create: `frontend/app/features/user-import/user-import-review.tsx`
- Create: `frontend/app/features/user-import/user-import-review.test.tsx`
- Create: `frontend/app/features/user-import/import-stepper.tsx`
- Create: `frontend/app/features/user-import/import-stepper.test.tsx`

**Interfaces:**

- Consumes: `UserImportPreview`, Plan 4 workflow actions, and review components from Tasks 1–2.
- Produces: `UserImportReview({ preview, initialStep, busy, onBackToMap, onReplaceCsv, onReachConfirm })`.
- Produces: accessible `ImportStepper` for Upload, Map, conditional Teams, conditional Job roles, Users, Confirm, Summary; completed setup steps are non-editing history labels.

- [ ] **Step 1: Write failing coordinator tests**

Cover first applicable step, next/back across skipped catalogue steps, saved Teams/Job roles/Users step restoration, clamping an unavailable saved step, invalid preview stopping at Users, valid preview reaching `onReachConfirm`, Back to Map busy/success/failure, Replace CSV warning and transition, correction actions on every review, and focus moving to the new step heading.

- [ ] **Step 2: Write failing stepper accessibility tests**

Assert current/completed/upcoming semantics, conditional labels, no ability to jump past review, keyboard order, and status not conveyed by colour alone.

- [ ] **Step 3: Run coordinator tests and verify red**

Run: `cd frontend && npm test -- app/features/user-import/user-import-review.test.tsx app/features/user-import/import-stepper.test.tsx`

Expected: FAIL because coordinator/stepper do not exist.

- [ ] **Step 4: Implement derived navigation only**

Keep step IDs stable and derive permitted order on every preview change. Do not copy preview data into mutable component state; only current visual step and pending confirmation callbacks are local.

- [ ] **Step 5: Run all user-import frontend tests**

Run: `cd frontend && npm test -- app/features/user-import`

Expected: PASS.

- [ ] **Step 6: Run typecheck and lint**

Run: `cd frontend && npm run typecheck && npm run lint`

Expected: PASS.

- [ ] **Step 7: Commit review coordination**

```bash
git add frontend/app/features/user-import/user-import-review.tsx \
  frontend/app/features/user-import/user-import-review.test.tsx \
  frontend/app/features/user-import/import-stepper.tsx \
  frontend/app/features/user-import/import-stepper.test.tsx
git commit -m "feat: coordinate user import reviews"
```
