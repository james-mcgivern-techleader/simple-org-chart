# Logged-in Home Launchpad Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the authenticated marketing-style home page with the approved role-aware launchpad and remove profile navigation from the application header.

**Architecture:** Keep the redesign local to the existing `HomeRoute` and `AppShell`. `HomeRoute` derives the greeting and admin visibility from `useSession`, renders React Router links as MUI card-like buttons, and relies on responsive MUI `sx` grids; `AppShell` keeps account identity, roles, and logout but drops the redundant profile link.

**Tech Stack:** React 19, TypeScript 6, React Router 7, Material UI 9, Vitest, Testing Library

**Spec:** `docs/superpowers/specs/2026-10-23-logged-in-home-launchpad-design.md`

## Global Constraints

- Preserve `/org-chart`, `/profile`, `/users`, `/teams`, and `/job-roles` route paths.
- Preserve session-driven `ADMIN` visibility and do not change backend permissions.
- Preserve the CSRF-protected logout form and existing account/role display.
- Add no new UI dependency; use existing Material UI components and theme tokens.
- Preserve semantic links, heading structure, keyboard focus visibility, and responsive mobile stacking.

## Review Focus

- A `USER` without `ADMIN` must see only org chart and profile destinations, with no administration heading or cards; Task 2 pins this.
- An `ADMIN` must see all five destinations in the approved order; Task 2 pins this.
- A multi-word or whitespace-padded full name must yield a stable first-name greeting rather than malformed copy; Task 2 pins this.
- Removing Profile from the header must not remove user identity, role chips, or the CSRF-protected logout form; Task 1 pins this.
- Every launchpad destination must remain a real link with the approved route, so keyboard and browser navigation continue to work; Task 2 pins this.

---

### Task 1: Simplify authenticated header actions

**Files:**
- Create: `frontend/app/components/app-shell.test.tsx`
- Modify: `frontend/app/components/app-shell.tsx`

**Interfaces:**
- Consumes: existing `AppShellProps` with `user?: AuthenticatedSession["user"]` and `csrf?: CsrfState | null`
- Produces: the same `AppShell` interface, with authenticated identity, roles, and logout but no header profile link

- [ ] **Step 1: Write the failing authenticated-header test**

Create `app-shell.test.tsx` with a test named `keeps account controls but omits profile navigation`. Render `AppShell` with Ada Lovelace, roles `USER` and `ADMIN`, a CSRF state, and simple child content inside `MemoryRouter`. Assert that the banner contains the product name, full name, and both role labels; that `queryByRole("link", { name: "Profile" })` is null; and that the logout form contains a hidden `_csrf` input with `csrf-value` plus the `Log out` submit button.

- [ ] **Step 2: Run the focused test to verify it fails**

Run: `cd frontend && npm test -- app/components/app-shell.test.tsx`

Expected: FAIL because the header still renders a `Profile` link.

- [ ] **Step 3: Remove the Profile button from `AppShell`**

Delete only the `Button` with `href="/profile"`. Retain the existing user name, mapped role chips, hidden CSRF field, logout button, and responsive stack.

- [ ] **Step 4: Run the focused test to verify it passes**

Run: `cd frontend && npm test -- app/components/app-shell.test.tsx`

Expected: PASS.

- [ ] **Step 5: Commit the header change**

```bash
git add frontend/app/components/app-shell.tsx frontend/app/components/app-shell.test.tsx
git commit -m "feat: simplify authenticated header actions"
```

### Task 2: Build the role-aware home launchpad

**Files:**
- Modify: `frontend/app/routes/home.tsx`
- Modify: `frontend/app/routes/home.test.tsx`

**Interfaces:**
- Consumes: `useSession()` and `session.user.fullName` / `session.user.roles`; `RouterLink` destinations already registered in `frontend/app/routes.ts`
- Produces: `HomeRoute(): ReactElement` with two core destination links and three conditional admin links

- [ ] **Step 1: Rewrite the non-admin route test for the core launchpad**

In the existing non-admin test, assert:

- heading `What would you like to do?`
- text `Welcome back, Ada`
- links appear in document order as `View org chart` then `Edit my profile`
- their `href` values are `/org-chart` and `/profile`
- there is no `Administration` heading or text
- no `Manage people`, `Manage teams`, or `Manage job roles` links exist
- the old `People`, `Teams`, and `Structure` concept-panel copy does not exist

Use a full name with surrounding and repeated whitespace (`"  Ada   Lovelace  "`) in this test to pin first-name extraction.

- [ ] **Step 2: Rewrite the admin route test for the complete ordered launchpad**

Assert an admin sees the `Administration` label and five links in this exact order: `View org chart`, `Edit my profile`, `Manage people`, `Manage teams`, `Manage job roles`. Assert the three admin routes remain `/users`, `/teams`, and `/job-roles`.

- [ ] **Step 3: Run the focused home tests to verify they fail**

Run: `cd frontend && npm test -- app/routes/home.test.tsx`

Expected: FAIL because the old hero, concept panel, button labels, and header profile navigation are still represented in the component/tests.

- [ ] **Step 4: Add first-name derivation inside `HomeRoute`**

Derive `firstName: string` from authenticated `session.user.fullName` by trimming it and splitting on one-or-more whitespace characters. Use it only in the eyebrow copy `Welcome back, {firstName}`; keep account identity elsewhere unchanged.

- [ ] **Step 5: Replace the home hero and right panel with responsive core cards**

Render one introductory stack followed by a two-column MUI grid at `sm` and above, collapsing to one column on smaller screens. Add card-like `Button` or `Paper`-backed `RouterLink` controls for `View org chart` and `Edit my profile`; style the org-chart card as primary and the profile card as secondary. Preserve DOM and keyboard order.

- [ ] **Step 6: Add the conditional administration row**

When `isAdmin` is true, render an `Administration` label and a three-column grid at `md` and above that collapses responsively. Add `Manage people`, `Manage teams`, and `Manage job roles` links in that order with lighter visual weight than the two core cards.

- [ ] **Step 7: Run focused route and shell tests**

Run: `cd frontend && npm test -- app/routes/home.test.tsx app/components/app-shell.test.tsx`

Expected: both test files PASS.

- [ ] **Step 8: Run complete frontend verification**

Run: `cd frontend && npm run verify`

Expected: ESLint, React Router type generation, TypeScript, and all Vitest tests PASS.

- [ ] **Step 9: Commit the launchpad**

```bash
git add frontend/app/routes/home.tsx frontend/app/routes/home.test.tsx docs/superpowers/specs/2026-10-23-logged-in-home-launchpad-design.md docs/superpowers/plans/2026-10-23-logged-in-home-launchpad.md
git commit -m "feat: redesign authenticated home as launchpad"
```
