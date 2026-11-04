# User Import Wizard Reviews Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the conditional Teams, Job roles, and Users read-only review experience, including global errors, errors-only filtering, overwrite disclosure, accessible progress, and correction routes.

**Architecture:** Derive permitted review navigation from the immutable `UserImportPreview` already decoded at the API boundary. Catalogue and user components remain presentation-only; `UserImportReview` owns only the current visual review step and delegates preview-to-draft and replacement-mode transitions to the Plan 6 page composer, which uses the implemented Plan 4 workflow hook.

**Tech Stack:** React 19.3.1, TypeScript 6.0.3, React Router 7.18.4, MUI 9.5.0, Vitest 5.0.5, Testing Library, Maven-managed Node 24.21.0

**Spec:** `docs/superpowers/specs/2026-10-31-manage-users-import-wizard-design.md`

**Plan set:** 5 of 6. Requires the implemented plans 1–4. Plan 6 composes these reviews with confirmation, summary, routing, resumption, and the Manage users entry.

## Global Constraints

- Run frontend commands from the repository root with `PATH="$PWD/target/node:$PATH"`; the repository pins Node 24.21.0 in `pom.xml`, while the current system Node 23.7.0 cannot load the installed `undici` because it lacks `zlib.createZstdDecompress`.
- Teams and Job roles are skipped when `preview.newTeams` or `preview.newJobRoles` is empty; Users is always present for an unconfirmed preview.
- Confirm is a permitted destination only for an unconfirmed preview when `preview.confirmable` is true or when `preview.valid && preview.stale`; invalid previews stop at Users, while stale-valid previews may reach Plan 6's disabled stale state.
- Every row returned in `preview.rows` is reachable; Errors only is a client-side filter over the complete decoded array, never the initial data source.
- Reviews are read-only: no cell editing, row selection, catalogue fetch, or per-row policy.
- Render only decoded `UserImportIssue.message` values. The server's `UserImportIssueCode` owns sanitized copy, and `decodeUserImportPreview` already rejects unknown issue codes.
- Error and overwrite meaning always includes text/status, never colour alone. Red is reserved for invalid/error state; amber is used only for `REPLACE` rows whose `overwriteFields` is non-empty.
- Back to Map delegates to `workflow.returnToMap()`. Replace CSV only asks the Plan 6 composer to enter the existing `UserImportSetup` replacement mode; it does not upload or mutate preview state itself.
- Do not add dependencies, browser persistence, API calls, or changes to the preview DTO in this plan.

## Review Focus

- A global-only error with zero invalid rows remains visible in Errors only and is focused again after an invalid forward attempt, covered in Task 2 and Task 3 tests.
- A `REPLACE` row with no effective changes is neutral and labelled **No changes**, never amber, covered in Task 2 tests.
- A saved or current catalogue step removed by a new preview clamps to the first permitted review step, covered in Task 1 and Task 3 tests.
- Catalogue counts on an overall invalid preview use conditional “would reference” wording, covered in Task 1 tests.
- While Back to Map is pending, review navigation and both correction actions are disabled so the old preview cannot be acted on twice; the implemented workflow hook remains responsible for rejecting late non-current responses, covered in Task 3 tests and existing hook tests.

---

### Task 1: Derive review steps and render conditional catalogue reviews

**Files:**

- Create: `frontend/app/features/user-import/import-review-steps.ts`
- Create: `frontend/app/features/user-import/import-review-steps.test.ts`
- Create: `frontend/app/features/user-import/import-teams-step.tsx`
- Create: `frontend/app/features/user-import/import-teams-step.test.tsx`
- Create: `frontend/app/features/user-import/import-job-roles-step.tsx`
- Create: `frontend/app/features/user-import/import-job-roles-step.test.tsx`

**Interfaces:**

- Produces: `UserImportReviewStep = "teams" | "jobRoles" | "users" | "confirm"`.
- Produces: `reviewSteps(preview: UserImportPreview): UserImportReviewStep[]` in catalogue/users/confirm order.
- Produces: `firstReviewStep(preview: UserImportPreview): Exclude<UserImportReviewStep, "confirm">`.
- Produces: `clampReviewStep(preview: UserImportPreview, requested: UserImportReviewStep | null): UserImportReviewStep`, returning `requested` only when permitted and otherwise the first permitted review step.
- Produces: `ImportTeamsStep({ teams, overallValid })` and `ImportJobRolesStep({ jobRoles, overallValid })`, using the exact `UserImportPreview` catalogue entry types.

- [ ] **Step 1: Write failing step-derivation tests**

Assert exact arrays for both catalogue steps, either one omitted, both omitted, invalid previews ending at `users`, current valid previews including `confirm`, stale-valid unconfirmed previews including `confirm`, and confirmed or stale-invalid previews excluding `confirm`. Assert `clampReviewStep` preserves an available request and otherwise returns `teams`, `jobRoles`, or `users` as the first available step.

- [ ] **Step 2: Run step-derivation tests and verify red**

Run: `PATH="$PWD/target/node:$PATH" npm --prefix frontend test -- app/features/user-import/import-review-steps.test.ts`

Expected: FAIL because `import-review-steps.ts` does not exist.

- [ ] **Step 3: Implement the pure derivation helpers**

Read only `newTeams.length`, `newJobRoles.length`, `valid`, `stale`, `confirmed`, and `confirmable`. Do not infer validity or confirmability from summary counts.

- [ ] **Step 4: Write failing catalogue component tests**

For Teams, assert server order, name, `#ffffff` swatch plus text explaining the white default, singular/plural referenced-row copy, conditional “would reference” copy when `overallValid` is false, and no input/button/selection controls. For Job roles, assert the same order/count/read-only behaviour without colour UI.

- [ ] **Step 5: Implement catalogue review presentation**

Use an `h2` and semantic list or table. Preserve server order and consume the supplied catalogue arrays directly; do not sort, fetch, or copy them into state.

- [ ] **Step 6: Run catalogue review tests**

Run: `PATH="$PWD/target/node:$PATH" npm --prefix frontend test -- app/features/user-import/import-review-steps.test.ts app/features/user-import/import-teams-step.test.tsx app/features/user-import/import-job-roles-step.test.tsx`

Expected: PASS.

- [ ] **Step 7: Commit catalogue reviews**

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

**Interfaces:**

- Produces: `ImportUsersStep({ preview, issueFocusKey = 0 })` with All rows/Errors only controls, complete/filtered totals, persistent issue summary, and `ImportUsersTable`.
- Produces: `ImportUsersTable({ rows, issues })` where `rows` is the already filtered `UserImportPreviewRow[]` and `issues` is `UserImportIssue[]`; the table associates row issues by `recordNumber` and renders decoded `issue.message`.
- Displays: record number; full name; email; manager email; team; job role; supplier; administrator value; action/status; overwrite-field labels; and row issue messages. Null resolved values render as an em dash, not an empty or invented value.
- Pagination decision: use MUI `TablePagination`, default 50 rows, options 25/50/100, apply filtering before pagination, and clamp/reset the current page when the filtered row count changes.

- [ ] **Step 1: Write failing Users table tests**

Assert the exact columns and null rendering; `CREATE` → **Create**, `SKIP` → **Skipped**, `INVALID` → **Error**, `REPLACE` plus fields → **Replace — overwrite**, and `REPLACE` with no fields → **No changes**. Assert all seven overwrite labels (`FULL_NAME`, `EMAIL`, `MANAGER`, `TEAM`, `JOB_ROLE`, `SUPPLIER_NAME`, `ADMINISTRATOR`), row issue association by source record, red/amber plus visible status text, and absence of textbox/checkbox/row-action controls.

- [ ] **Step 2: Write failing Users step/filter tests**

Assert All rows is the default, Errors only selects rows with non-empty `errorCodes`, totals continue to describe the complete preview, pagination can reach a row after the first 50, switching filters resets/clamps pagination, and server row order is preserved. Assert a `recordNumber: null` issue remains in an alert when Errors only has zero matching rows, uses its decoded message, and receives focus whenever `issueFocusKey` increments.

- [ ] **Step 3: Run Users review tests and verify red**

Run: `PATH="$PWD/target/node:$PATH" npm --prefix frontend test -- app/features/user-import/import-users-table.test.tsx app/features/user-import/import-users-step.test.tsx`

Expected: FAIL because the Users review components do not exist.

- [ ] **Step 4: Implement the read-only Users review**

Keep filter state in `ImportUsersStep` and pagination state in `ImportUsersTable`. Derive global issues with `recordNumber === null`; pass all decoded issues to the table so it can associate record-scoped messages. Use MUI table semantics, status chips/text, issue lists, and theme `error`/`warning` palette values; never render raw `errorCodes` as user copy.

- [ ] **Step 5: Run Users review tests**

Run: `PATH="$PWD/target/node:$PATH" npm --prefix frontend test -- app/features/user-import/import-users-table.test.tsx app/features/user-import/import-users-step.test.tsx`

Expected: PASS.

- [ ] **Step 6: Commit Users review UI**

```bash
git add frontend/app/features/user-import/import-users-step.tsx \
  frontend/app/features/user-import/import-users-step.test.tsx \
  frontend/app/features/user-import/import-users-table.tsx \
  frontend/app/features/user-import/import-users-table.test.tsx
git commit -m "feat: review imported users"
```

### Task 3: Coordinate review navigation and correction paths

**Files:**

- Create: `frontend/app/features/user-import/user-import-review.tsx`
- Create: `frontend/app/features/user-import/user-import-review.test.tsx`
- Create: `frontend/app/features/user-import/import-stepper.tsx`
- Create: `frontend/app/features/user-import/import-stepper.test.tsx`

**Interfaces:**

- Produces: `UserImportReview({ preview, initialStep, busy, onBackToMap, onReplaceCsv, onReachConfirm, onStepChange })`.
- `initialStep` accepts `"teams" | "jobRoles" | "users" | null`; it is clamped with Task 1 helpers. `onStepChange(step)` reports each accepted review-step change to the Plan 6 navigation store.
- `onBackToMap(): Promise<boolean>` delegates to `workflow.returnToMap()`. `onReplaceCsv(): void` enters `UserImportSetup` replacement mode. `onReachConfirm(): void` hands a permitted Confirm destination to Plan 6.
- Produces: `ImportStepper({ currentStep, includeTeams, includeJobRoles, confirmAvailable })` for Upload, Map, conditional Teams, conditional Job roles, Users, Confirm, and Summary. It is an ordered, non-interactive progress indicator; invalid previews retain a visible but textually unavailable Confirm step.

- [ ] **Step 1: Write failing stepper accessibility tests**

Assert Upload/Map/Users/Confirm/Summary are always labelled, Teams and Job roles are conditional, exactly one item has `aria-current="step"`, each item exposes current/completed/upcoming/unavailable text, invalid Confirm is marked unavailable without colour-only meaning, and the stepper contains no link or button that can jump ahead.

- [ ] **Step 2: Write failing coordinator navigation tests**

Assert first applicable step, next/back across skipped catalogue steps, restoration of each available review step, clamping an unavailable initial/current step after preview ID or catalogue changes, `onStepChange` only for accepted steps, and focus moving to the newly rendered `h2`. Assert current valid and stale-valid previews call `onReachConfirm` from Users, while an invalid preview stays on Users, increments `issueFocusKey`, refocuses the issue summary, and never calls `onReachConfirm`.

- [ ] **Step 3: Write failing correction and concurrency tests**

Assert Back to Map and Replace CSV are visible on Teams, Job roles, and Users; Back to Map invokes the supplied async callback once; local pending state immediately disables Back, Next, Back to Map, and Replace CSV; and a second click cannot start another transition before the parent reports the workflow mutation as busy. Assert a `false` result or rejected callback clears local pending state and leaves the same review visible for the Plan 6 composer to display the workflow error.

- [ ] **Step 4: Run coordinator tests and verify red**

Run: `PATH="$PWD/target/node:$PATH" npm --prefix frontend test -- app/features/user-import/user-import-review.test.tsx app/features/user-import/import-stepper.test.tsx`

Expected: FAIL because the coordinator and stepper do not exist.

- [ ] **Step 5: Implement derived review navigation only**

Key local visual state by `preview.id` and store only the current review step, issue-focus counter, and pending Back-to-Map flag. Recompute permitted steps for every preview render, clamp before displaying or reporting a step, catch Back-to-Map rejection so it does not become an unhandled promise, and leave workflow mutation truth, replacement origin, stale regeneration, persistence, Confirm, and Summary to Plan 6.

- [ ] **Step 6: Run every user-import frontend test**

Run: `PATH="$PWD/target/node:$PATH" npm --prefix frontend test -- app/features/user-import`

Expected: PASS, including the current baseline of 76 Plan 1–4 tests plus the new review tests.

- [ ] **Step 7: Run typecheck and lint**

Run: `PATH="$PWD/target/node:$PATH" npm --prefix frontend run typecheck`

Expected: PASS.

Run: `PATH="$PWD/target/node:$PATH" npm --prefix frontend run lint`

Expected: PASS.

Run: `git diff --check`

Expected: no output.

- [ ] **Step 8: Commit review coordination**

```bash
git add frontend/app/features/user-import/user-import-review.tsx \
  frontend/app/features/user-import/user-import-review.test.tsx \
  frontend/app/features/user-import/import-stepper.tsx \
  frontend/app/features/user-import/import-stepper.test.tsx
git commit -m "feat: coordinate user import reviews"
```
