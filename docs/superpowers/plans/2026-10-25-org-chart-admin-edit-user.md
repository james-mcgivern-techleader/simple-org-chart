# Org Chart Admin Edit User Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Give administrators a selected-node pencil that opens that employee's existing edit dialog on Manage Users through a URL deep link.

**Architecture:** Keep editing inside the users feature. The native G6 node emits an optional edit callback, `OrgChartPage` supplies it only for administrators and navigates, and `UsersPage` resolves `editUserId` against its existing loaded collection before rendering `UserDialog`.

**Tech Stack:** React 19, TypeScript 6, React Router 7, MUI 9, AntV G6 5.1.1 Canvas, Vitest, React Testing Library

**Spec:** `docs/superpowers/specs/2026-10-25-org-chart-admin-edit-user-design.md`

## Global Constraints

- Use a pencil icon in the top-right of a selected Canvas employee card; do not add a separate DOM edit action.
- Supply the edit action only when the signed-in user has the `ADMIN` role; retain existing server-side authorization as the security boundary.
- Navigate to `/users?editUserId=<encoded-user-id>` and preserve unrelated query parameters when updating URL state.
- After save or cancel, stay on Manage Users and remove `editUserId` with history replacement.
- A failed save keeps the dialog and URL open; a malformed or unknown ID is cleared and reports `User could not be found.`
- Add no dependencies and make no backend or database changes.

## Review Focus

- A rapid selection change before clicking must edit the employee whose visible pencil was clicked, never a previously selected employee; pin this in Task 1's callback test.
- Clicking the pencil must not also select the node or toggle reports; pin propagation and callback counts in Task 1.
- A direct deep link arriving before users, teams, and job roles finish loading must open exactly once with complete options; pin this in Task 3.
- An unknown or malformed `editUserId` must not leave a broken modal or repeated history entries; pin alert and replacement behavior in Task 3.
- A failed update must retain both the populated dialog and `editUserId` so retry remains possible; pin this in Task 3.

---

### Task 1: Native Canvas pencil affordance

**Files:**
- Modify: `frontend/app/features/org-chart/graph-node.ts`
- Test: `frontend/app/features/org-chart/graph-node.test.ts`

**Interfaces:**
- Consumes: existing `employeeId`, `selected`, `detailed`, and Canvas node rendering lifecycle.
- Produces: exported `EditUser = (id: string, event: ReportAffordanceEvent) => void` and optional node attribute `onEditUser?: EditUser`.

- [ ] **Step 1: Extend the node fake and write failing pencil tests**

Add tests named `renders the pencil only for a selected editable employee`, `invokes edit once for the clicked employee and stops propagation`, and `removes the pencil listener when its hit area is destroyed`. Assert the hit area is in the card's top-right, has a pointer cursor and at least a 36-by-36 Canvas target, and that changing the rendered employee ID sends the current ID rather than a stale one.

- [ ] **Step 2: Run the focused node tests and confirm failure**

Run: `cd frontend && npm test -- app/features/org-chart/graph-node.test.ts`

Expected: FAIL because `onEditUser` and the pencil shapes/listener do not exist.

- [ ] **Step 3: Add the optional edit control to `OrgChartEmployeeNode`**

Define `EditUser`, add `onEditUser?: EditUser` to `EmployeeNodeAttributes`, and add a bound `handleEditClick(event: FederatedPointerEvent): void`. Render a named transparent Canvas hit-area plus pencil glyph in the top-right only when `employee.selected && employee.onEditUser`; bind the click to the hit-area, call `stopPropagation()`, and remove the exact listener in `beforeDestroy`. Keep the report affordance unchanged and do not add a package.

- [ ] **Step 4: Run the focused node tests**

Run: `cd frontend && npm test -- app/features/org-chart/graph-node.test.ts`

Expected: PASS.

- [ ] **Step 5: Commit the Canvas affordance**

```bash
git add frontend/app/features/org-chart/graph-node.ts frontend/app/features/org-chart/graph-node.test.ts
git commit -m "feat: add org chart edit affordance"
```

### Task 2: Admin-gated chart navigation

**Files:**
- Modify: `frontend/app/features/org-chart/graph.tsx`
- Modify: `frontend/app/features/org-chart/org-chart-page.tsx`
- Test: `frontend/app/features/org-chart/graph.test.tsx`
- Test: `frontend/app/features/org-chart/org-chart-page.test.tsx`

**Interfaces:**
- Consumes: Task 1's `EditUser` node callback and `SessionState.user.roles`.
- Produces: optional `OrgChartGraphProps.onEditUser?: (userId: string) => void` and navigation to `/users?editUserId=<encoded-user-id>`.

- [ ] **Step 1: Write failing graph forwarding tests**

In `graph.test.tsx`, render with `onEditUser`, select one node through the fake G6 event, obtain that node's computed style, invoke its `onEditUser`, and assert the public callback receives that node ID once while the Canvas event propagation is stopped. Also assert a graph without `onEditUser` gives nodes no edit callback.

- [ ] **Step 2: Run the focused graph test and confirm failure**

Run: `cd frontend && npm test -- app/features/org-chart/graph.test.tsx`

Expected: FAIL because `OrgChartGraph` has no edit callback contract.

- [ ] **Step 3: Forward the optional graph callback into employee node styles**

Add `onEditUser?: (userId: string) => void` to `OrgChartGraphProps`. Pass an `EditUser` adapter in employee style only when the prop exists; the adapter stops propagation and forwards the current employee ID. Preserve existing selection, report toggle, graph lifecycle, and cleanup behavior.

- [ ] **Step 4: Run the focused graph tests**

Run: `cd frontend && npm test -- app/features/org-chart/graph.test.tsx`

Expected: PASS.

- [ ] **Step 5: Write failing page-level authorization and navigation tests**

Extend the mocked graph boundary to capture `onEditUser`. Add tests proving a `USER` session receives no callback, an `ADMIN` session receives one, and invoking it changes the observed URL to `/users?editUserId=root-1`. Include an employee ID containing URL-significant characters in the callback assertion so encoding is explicit.

- [ ] **Step 6: Run the focused org-chart page tests and confirm failure**

Run: `cd frontend && npm test -- app/features/org-chart/org-chart-page.test.tsx`

Expected: FAIL because the page neither gates nor navigates an edit action.

- [ ] **Step 7: Add the admin-only navigation callback in `OrgChartPage`**

Read `session` alongside `request`, obtain `navigate` from React Router, compute administrator status from the authenticated session, and create `handleEditUser(userId: string): void` with `useCallback`. Navigate to `/users?editUserId=${encodeURIComponent(userId)}` and pass the callback to `OrgChartGraph` only for administrators.

- [ ] **Step 8: Run both org-chart test files**

Run: `cd frontend && npm test -- app/features/org-chart/graph.test.tsx app/features/org-chart/org-chart-page.test.tsx`

Expected: PASS.

- [ ] **Step 9: Commit admin-gated navigation**

```bash
git add frontend/app/features/org-chart/graph.tsx frontend/app/features/org-chart/org-chart-page.tsx frontend/app/features/org-chart/graph.test.tsx frontend/app/features/org-chart/org-chart-page.test.tsx
git commit -m "feat: link org chart employees to user editing"
```

### Task 3: URL-driven Manage Users edit dialog

**Files:**
- Modify: `frontend/app/features/users/users-page.tsx`
- Test: `frontend/app/features/users/users-page.test.tsx`

**Interfaces:**
- Consumes: `editUserId` query parameter, `UserLoadState`, `TeamOptionsState`, `JobRoleOptionsState`, and the existing `UserDialog`/`useUsers.update` contracts.
- Produces: one URL-backed edit-dialog state path shared by chart deep links and table edit buttons; create-dialog state remains local.

- [ ] **Step 1: Make the users-page test renderer accept route entries and expose location**

Add an optional `initialEntry` to the test helpers and a small location observer that renders `pathname + search`. Preserve all existing callers through the `/users` default.

- [ ] **Step 2: Write failing direct-deep-link tests**

Add tests proving `/users?view=compact&editUserId=<Ada-id>` waits while each dependency is unresolved, then opens exactly one populated `Edit user` dialog when users, teams, and job roles are loaded. Assert `view=compact` remains in the URL.

- [ ] **Step 3: Write failing close, save, and failure tests**

Assert Cancel changes the URL to `/users?view=compact` and closes the dialog; successful Save changes the URL the same way, updates the table, and remains on Manage Users; failed Save keeps the dialog populated and leaves `editUserId` in the URL.

- [ ] **Step 4: Write failing invalid-target and table-edit tests**

For malformed and well-formed-but-unknown IDs, assert no dialog opens, `User could not be found.` appears, and the URL is replaced without `editUserId` while unrelated parameters remain. Assert clicking a table edit button sets `editUserId` and opens through the same URL-backed path rather than separate local edit state.

- [ ] **Step 5: Run the focused users-page tests and confirm failure**

Run: `cd frontend && npm test -- app/features/users/users-page.test.tsx`

Expected: FAIL because Manage Users ignores `editUserId`.

- [ ] **Step 6: Replace local edit state with URL-backed edit selection**

Use `useSearchParams` to read `editUserId`. Keep only create mode in local dialog state. Resolve the editable user from the loaded user collection and render `UserDialog` only after users, teams, and job roles are all loaded. Make table edit set `editUserId` with history replacement while preserving other parameters.

- [ ] **Step 7: Implement shared close and invalid-target behavior**

Add `closeEditDialog(): void` that removes only `editUserId` with `{ replace: true }`. Use it for Cancel and the existing successful-save close path. Once users have loaded, clear an unresolved target once and show the exact non-blocking alert `User could not be found.`; reset that alert when a later valid edit target is chosen.

- [ ] **Step 8: Run the focused users-page tests**

Run: `cd frontend && npm test -- app/features/users/users-page.test.tsx`

Expected: PASS.

- [ ] **Step 9: Commit URL-driven user editing**

```bash
git add frontend/app/features/users/users-page.tsx frontend/app/features/users/users-page.test.tsx
git commit -m "feat: open user editing from URL"
```

### Task 4: Full frontend verification

**Files:**
- Verify only; fix failures in the owning files from Tasks 1-3.

**Interfaces:**
- Consumes: completed feature from Tasks 1-3.
- Produces: verified lint, types, tests, and production bundle.

- [ ] **Step 1: Run the complete frontend verification suite**

Run: `cd frontend && npm run verify`

Expected: lint, typecheck, and all Vitest tests PASS.

- [ ] **Step 2: Build the production frontend**

Run: `cd frontend && npm run build`

Expected: React Router production build completes successfully.

- [ ] **Step 3: Inspect the final diff for scope and whitespace errors**

Run: `git diff --check && git status --short`

Expected: no whitespace errors; only the approved design, plan, Canvas graph, org-chart page, users page, and their tests are changed.

- [ ] **Step 4: Commit any verification-only corrections**

If verification required corrections, stage only the owning feature and test files and commit them with a focused `fix:` message. If no corrections were needed, do not create an empty commit.
