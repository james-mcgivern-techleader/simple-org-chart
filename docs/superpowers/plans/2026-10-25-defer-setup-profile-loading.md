# Deferred Setup Profile Loading Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Load fresh profile catalogues after the setup wizard advances past the optional Team step.

**Architecture:** Extract the profile-step rendering into a child component that owns `useProfile`, `useTeams`, and `useJobRoles`. Because the child is rendered only for `PROFILE`, its hooks first load after job-role and optional-team mutations have committed; setup APIs and backend behavior remain unchanged.

**Tech Stack:** React 19, TypeScript, Vitest, Testing Library, Maven frontend verification.

**Spec:** `docs/superpowers/specs/2026-10-25-defer-setup-profile-loading-design.md`

## Global Constraints

- Preserve the existing three-step workflow, setup API contracts, selected IDs, resume behavior, and error copy.
- Do not add refresh behavior to shared catalogue hooks or change backend endpoints.
- Keep profile fields and Team skip behavior unchanged.

## Review Focus

- Starting at `JOB_ROLE` must not invoke profile, team, or job-role catalogue hooks before they are needed.
- A successful Team skip must mount the profile child and load current catalogues once.
- A successful Team creation must mount the profile child and resolve both newly created selections without warning alerts.
- Resuming directly at `PROFILE` must still load and display the profile form.
- A failed Team mutation must remain on `TEAM` and must not load profile catalogues.

---

### Task 1: Defer profile data hooks until the Profile step

**Files:**
- Modify: `frontend/app/features/setup/setup-wizard.tsx`
- Test: `frontend/app/features/setup/setup-wizard.test.tsx`

**Interfaces:**
- Consumes: `SetupOwnerState`, the existing `completeSetupProfile(request, input)` mutation, and existing `useProfile()`, `useTeams("api")`, and `useJobRoles("api")` hooks.
- Produces: An internal `SetupProfileStep` component rendered only when `setup.step === "PROFILE"`; no exported or backend contract changes.

- [ ] **Step 1: Write failing lifecycle regression tests**

Turn the three hook mocks into spies. Add `does not load profile catalogues until the profile step` asserting zero hook calls at `JOB_ROLE` and `TEAM`, then asserting one call to each hook after successful Team skip. Extend the Team creation test to assert the same deferred calls and the absence of unresolved team/job-role alerts. Preserve the failed-mutation assertion that the hooks remain uncalled.

- [ ] **Step 2: Run the focused test and verify RED**

Run from `frontend`: `../target/node/node ./node_modules/vitest/vitest.mjs run app/features/setup/setup-wizard.test.tsx`

Expected: FAIL because `SetupWizard` currently invokes all three data hooks immediately at its top level.

- [ ] **Step 3: Implement the internal profile child**

In `setup-wizard.tsx`, define an internal `SetupProfileStep` component with props for the current `SetupOwnerState`, generic-error state, request function, and completion callback. Move the three profile/catalogue hooks and the existing profile loading/error/form JSX into that child. Render it only when `active === 2`; keep the parent's mutation and step state unchanged.

- [ ] **Step 4: Run focused setup tests and verify GREEN**

Run from `frontend`: `../target/node/node ./node_modules/vitest/vitest.mjs run app/features/setup/setup-wizard.test.tsx app/features/setup/api.test.ts`

Expected: both files pass with zero failures and no unresolved-selection alerts in successful transitions.

- [ ] **Step 5: Run the complete verification suite**

Run: `./mvnw test -ntp`

Expected: backend tests, frontend lint, type-check, and all frontend tests pass.

- [ ] **Step 6: Commit**

```shell
git add frontend/app/features/setup/setup-wizard.tsx frontend/app/features/setup/setup-wizard.test.tsx
git commit -m "fix: refresh setup profile catalogues"
```
