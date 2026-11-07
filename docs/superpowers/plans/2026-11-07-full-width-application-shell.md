# Full-width Application Shell Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make the app-bar menu full width and single-row with a container-aware wordmark, while moving Profile and Log out into an accessible username menu and leaving the centred page body unchanged.

**Architecture:** Keep the change inside the existing `AppShell` component. Restructure its app bar into one full-width MUI `Toolbar`, use an inline-size container query for the optional wordmark, and use MUI `Menu` state for the account actions; preserve the existing React Router links and POST/CSRF logout contract.

**Tech Stack:** React 19, TypeScript, React Router 7, MUI 9, Vitest, Testing Library

**Spec:** `docs/superpowers/specs/2026-11-07-full-width-application-shell-design.md`

## Global Constraints

- Continue using the existing React, React Router, and MUI components and theme.
- Keep the main page body inside its current centred `lg` container with its current responsive vertical padding.
- Do not add a hamburger menu or change navigation labels, authentication, or authorization.
- Logout remains a POST containing the existing CSRF parameter and token.
- The account menu supports keyboard operation, Escape/click-away closing, and focus restoration through MUI's standard menu behavior.

## Review Focus

- A signed-in user without CSRF state must still see the primary navigation without an unusable account menu; cover this in the shell rendering test.
- An administrator must keep all administrator-only destinations and role badges; retain the administrator navigation assertions.
- A regular user must not gain administrator destinations; retain the regular-user assertions.
- The `/profile` route must be reachable from the account menu and no longer appear in primary navigation; cover both scopes explicitly.
- The logout action must remain bound to the correct form, method, endpoint, CSRF parameter, and token after moving into a portalled menu; assert the complete form contract.

---

### Task 1: Responsive app-bar and account menu

**Files:**
- Modify: `frontend/app/components/app-shell.test.tsx`
- Modify: `frontend/app/components/app-shell.tsx`
- Verify: `docs/superpowers/specs/2026-11-07-full-width-application-shell-design.md`

**Interfaces:**
- Consumes: existing `AppShellProps`, `AuthenticatedSession`, `CsrfState`, navigation routes, and MUI theme.
- Produces: unchanged `AppShell(props: AppShellProps): ReactElement` public interface; an internal username-triggered account menu linking to `/profile` and submitting the existing logout form.

- [ ] **Step 1: Write failing shell behavior tests**

Update `frontend/app/components/app-shell.test.tsx` with tests named to prove these user-visible contracts:

- `puts profile and logout in the username menu`: primary navigation has no Profile link; the username button exposes `aria-haspopup="menu"`; clicking it opens a menu containing a Profile link to `/profile` and a Log out submit button associated with a POST `/logout` form whose hidden input is `_csrf=csrf-value`.
- `keeps the application menu full width and the page body centred`: the banner has one toolbar containing the brand, primary navigation, and username trigger; the toolbar has `container-type: inline-size` and does not wrap; the main content remains within a MUI `maxWidth="lg"` container.
- Extend the existing no-CSRF rendering case to assert that primary navigation remains visible while the username menu trigger is absent.
- Retain administrator-role/current-route and regular-user authorization assertions, moving Profile expectations from primary navigation to the opened account menu where relevant.

The mutation each test catches is, respectively: leaving personal actions in primary navigation, restoring the constrained/two-row header or widening page content, hiding navigation when CSRF is unavailable, and leaking/removing role-gated destinations.

- [ ] **Step 2: Run the focused test and verify RED**

Run: `npm test -- app/components/app-shell.test.tsx` from `frontend/`.

Expected: FAIL because Profile is still in primary navigation, the username is not a menu trigger, Log out is outside a menu, and the app bar is still constrained/two-row.

- [ ] **Step 3: Implement the minimal responsive shell**

In `frontend/app/components/app-shell.tsx`:

- Remove Profile from `navigationItems`.
- Give the brand link an accessible name that remains meaningful when the visible wordmark is hidden.
- Put brand, `PrimaryNavigation`, role chips, and the account trigger inside one full-width `Toolbar` with responsive horizontal padding, `flexWrap: "nowrap"`, and `containerType: "inline-size"`.
- Make the middle navigation flexible with `minWidth: 0`, one-line items, and horizontal overflow as the final narrow-window fallback.
- Hide only the wordmark through a named container query at the smallest threshold that fits the current administrator navigation; keep the logo visible and linked to Home.
- Add internal anchor state using `useState<HTMLElement | null>` and a username `Button` with `aria-haspopup`, `aria-controls`, and `aria-expanded`.
- Add a MUI `Menu` containing a React Router Profile `MenuItem` and a Log out `MenuItem` that submits an associated `method="post" action="/logout"` form containing the existing CSRF hidden input.
- Render the username menu only when both `user` and `csrf` exist, while rendering primary navigation whenever `user` and router context exist.
- Leave the main `Container maxWidth="lg"` and its responsive vertical padding unchanged.

- [ ] **Step 4: Run the focused test and verify GREEN**

Run: `npm test -- app/components/app-shell.test.tsx` from `frontend/`.

Expected: all AppShell tests PASS with no warnings.

- [ ] **Step 5: Run frontend verification**

Run: `npm run verify` from `frontend/`.

Expected: lint, typecheck, and the complete Vitest suite PASS with no errors or warnings.

- [ ] **Step 6: Build the production frontend**

Run: `npm run build` from `frontend/`.

Expected: the React Router production build completes successfully.

- [ ] **Step 7: Commit the approved design, plan, tests, and implementation**

```bash
git add docs/superpowers/specs/2026-11-07-full-width-application-shell-design.md \
  docs/superpowers/plans/2026-11-07-full-width-application-shell.md \
  frontend/app/components/app-shell.test.tsx \
  frontend/app/components/app-shell.tsx
git commit -m "feat: modernise application menu"
```
