# Administrator User Deletion Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let administrators delete other users from the users table or edit dialog through one confirmed, failure-aware workflow while visibly disabling self-deletion.

**Architecture:** Extend the existing users API and hook with deletion result handling and immutable state reconciliation. Keep orchestration in `UsersPage`, use a focused `UserDeleteDialog` for confirmation and errors, and expose disabled delete controls from the table and edit dialog based on the authenticated user ID.

**Tech Stack:** React 19, TypeScript 6, Material UI 9, Vitest, Testing Library, Spring Boot backend already providing `DELETE /api/users/{id}`.

**Spec:** `docs/superpowers/specs/2026-10-26-admin-user-deletion-design.md`

## Global Constraints

- Both entry points use the same Material UI confirmation dialog with Cancel and Delete actions.
- Self-delete controls remain visible but disabled.
- The backend remains the authoritative authorization boundary.
- Add no dependencies and do not change the existing backend deletion behavior.

## Review Focus

- A malformed or unexpected conflict response must remain a generic failure rather than exposing server copy.
- A rejected/network deletion must leave the user collection unchanged and the confirmation dialog open.
- Repeated Delete clicks while a request is pending must issue only one request.
- Cancelling must issue no request and must preserve an open edit dialog.
- A successful delete initiated from edit mode must close both dialogs and remove only the deleted user.

---

### Task 1: Users deletion API and state reconciliation

**Files:**
- Modify: `frontend/app/features/users/api.ts`
- Modify: `frontend/app/features/users/api.test.ts`
- Modify: `frontend/app/features/users/use-users.ts`
- Modify: `frontend/app/features/users/use-users.test.tsx`

**Interfaces:**
- Produces: `DeleteUserResult = "deleted" | "in-use" | "administrator-required" | "self-delete" | "failure"`
- Produces: `deleteUser(request: ApiRequest, id: string): Promise<DeleteUserResult>`
- Produces: `UseUsersResult.remove(id: string): Promise<DeleteUserResult>`

- [ ] **Step 1: Write failing API tests**

Add tests proving `deleteUser` sends one `DELETE` to the encoded user resource path, returns `deleted` only for a successful `204`, maps exact `USER_IN_USE`, `ADMINISTRATOR_REQUIRED`, and `SELF_ADMIN_CHANGE_NOT_ALLOWED` 409 codes, and treats malformed, unknown, non-409, access-denied, and rejected responses as `failure`.

- [ ] **Step 2: Run the API test to verify RED**

Run: `npm test -- app/features/users/api.test.ts` from `frontend/`
Expected: FAIL because `deleteUser` and `DeleteUserResult` do not exist.

- [ ] **Step 3: Implement the deletion API**

Add the exact exported type and function above. Encode the ID with `encodeURIComponent`; trust only response status plus recognized structured error codes, never server message text.

- [ ] **Step 4: Run the API test to verify GREEN**

Run: `npm test -- app/features/users/api.test.ts` from `frontend/`
Expected: PASS.

- [ ] **Step 5: Write failing hook tests**

Add tests proving `remove` immutably removes only the matching user after `deleted`, preserves the same loaded state object for every failure result and rejected request, and does not update state after unmount.

- [ ] **Step 6: Run the hook test to verify RED**

Run: `npm test -- app/features/users/use-users.test.tsx` from `frontend/`
Expected: FAIL because `UseUsersResult.remove` does not exist.

- [ ] **Step 7: Implement hook reconciliation**

Expose `remove(id: string): Promise<DeleteUserResult>` from `useUsers`; call `deleteUser` and filter the loaded collection only when the result is `deleted` and the hook is still mounted.

- [ ] **Step 8: Run both focused tests to verify GREEN**

Run: `npm test -- app/features/users/api.test.ts app/features/users/use-users.test.tsx` from `frontend/`
Expected: PASS.

- [ ] **Step 9: Commit**

```bash
git add frontend/app/features/users/api.ts frontend/app/features/users/api.test.ts frontend/app/features/users/use-users.ts frontend/app/features/users/use-users.test.tsx
git commit -m "feat: add user deletion client"
```

### Task 2: Shared confirmation dialog

**Files:**
- Create: `frontend/app/features/users/user-delete-dialog.tsx`
- Create: `frontend/app/features/users/user-delete-dialog.test.tsx`

**Interfaces:**
- Consumes: `DeleteUserResult` from Task 1
- Produces: `UserDeleteDialog({ user, onClose, onDelete }): ReactElement`, where `user` is `User | null`, `onClose` is `() => void`, and `onDelete` is `(id: string) => Promise<DeleteUserResult>`

- [ ] **Step 1: Write failing dialog tests**

Add behavior tests proving the dialog names the target, Cancel closes without deletion, Delete submits the target ID once and disables both actions while pending, success closes, each recognized conflict renders its local message while staying open, and rejected/generic failures render a generic message while staying open.

- [ ] **Step 2: Run the dialog test to verify RED**

Run: `npm test -- app/features/users/user-delete-dialog.test.tsx` from `frontend/`
Expected: FAIL because the component does not exist.

- [ ] **Step 3: Implement `UserDeleteDialog`**

Follow the existing `JobRoleDeleteDialog` lifecycle pattern. Use local copy for direct-report, administrator-required, self-delete, and generic errors; reset dialog state by keying its content to the target ID.

- [ ] **Step 4: Run the dialog test to verify GREEN**

Run: `npm test -- app/features/users/user-delete-dialog.test.tsx` from `frontend/`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add frontend/app/features/users/user-delete-dialog.tsx frontend/app/features/users/user-delete-dialog.test.tsx
git commit -m "feat: add user deletion confirmation"
```

### Task 3: Wire both deletion entry points and self-delete affordances

**Files:**
- Modify: `frontend/app/features/users/users-table.tsx`
- Modify: `frontend/app/features/users/user-dialog.tsx`
- Modify: `frontend/app/features/users/users-page.tsx`
- Modify: `frontend/app/features/users/users-page.test.tsx`
- Modify: `frontend/app/features/users/user-dialog.test.tsx`

**Interfaces:**
- Consumes: `UseUsersResult.remove` and `UserDeleteDialog` from Tasks 1-2
- Adds: `UsersTable.currentUserId: string` and `UsersTable.onDelete(user: User): void`
- Adds: edit-mode `UserDialog.onDelete(): void`; create mode accepts no delete callback

- [ ] **Step 1: Write failing page and edit-dialog tests**

Add tests proving every table row has a trash icon beside edit, the signed-in row's icon is visible and disabled, another user's icon opens confirmation, edit mode shows Delete while create mode does not, the signed-in user's edit Delete is visible and disabled, and another user's edit Delete opens the same confirmation. Cover cancellation with no request, successful table deletion, successful edit deletion closing both dialogs, and failure leaving the target available for retry.

- [ ] **Step 2: Run the UI tests to verify RED**

Run: `npm test -- app/features/users/users-page.test.tsx app/features/users/user-dialog.test.tsx` from `frontend/`
Expected: FAIL because neither UI entry point exists.

- [ ] **Step 3: Add table and edit-dialog controls**

Render the existing trash SVG path after the pencil icon. Disable it when row ID equals `currentUserId`. In edit mode, render a left-aligned error-colored Delete button and disable it for the current user or while saving.

- [ ] **Step 4: Wire page orchestration**

Have `UsersPage` own `deleteTarget: User | null`, pass the authenticated user ID and callbacks to both entry points, render one `UserDeleteDialog`, and close the edit route after a successful deletion initiated for the edited user.

- [ ] **Step 5: Run focused UI tests to verify GREEN**

Run: `npm test -- app/features/users/users-page.test.tsx app/features/users/user-dialog.test.tsx app/features/users/user-delete-dialog.test.tsx` from `frontend/`
Expected: PASS.

- [ ] **Step 6: Run frontend verification**

Run: `npm run verify` from `frontend/`
Expected: lint, typecheck, and all Vitest tests PASS.

- [ ] **Step 7: Run backend regression verification**

Run: `./mvnw test` from the repository root.
Expected: all Maven tests PASS, including existing controller, service, component, security, and concurrency coverage for user deletion.

- [ ] **Step 8: Commit**

```bash
git add frontend/app/features/users/users-table.tsx frontend/app/features/users/user-dialog.tsx frontend/app/features/users/users-page.tsx frontend/app/features/users/users-page.test.tsx frontend/app/features/users/user-dialog.test.tsx docs/superpowers/specs/2026-10-26-admin-user-deletion-design.md docs/superpowers/plans/2026-10-26-admin-user-deletion.md
git commit -m "feat: let administrators delete users"
```
