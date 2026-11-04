# Org Chart Select-to-Focus Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Focus the org chart immediately when a user or team autocomplete option is selected, with no separate Search button.

**Architecture:** Keep navigation ownership in `OrgChartPage` through the existing `onSearch(selection)` callback. Move the trigger to each autocomplete's non-null `onChange` branch inside `OrgChartSearch`, while null changes only update controlled selection; remove the obsolete form and submit UI.

**Tech Stack:** React 19, TypeScript, Material UI, React Router, Vitest, Testing Library

**Spec:** `docs/superpowers/specs/2026-10-24-org-chart-select-to-focus-design.md`

## Global Constraints

- Preserve URL-addressable focus, focused-chart reloads, browser history, and loading/error behavior.
- Do not change autocomplete query, validation, filtering, or result display behavior.
- Do not add dependencies or redesign the search controls.
- Preserve unrelated working-tree changes.

## Review Focus

- Pointer selection of a user commits once and removes the Search button.
- Keyboard selection commits once through the same autocomplete change path.
- Team selection commits the discriminated team value once.
- Editing, clearing, or switching modes never commits free text or null.
- Disabled autocomplete controls cannot commit a focus change.

---

### Task 1: Commit Focus from Autocomplete Selection

**Files:**
- Modify: `frontend/app/features/org-chart/org-chart-search.tsx`
- Test: `frontend/app/features/org-chart/org-chart-search.test.tsx`
- Test: `frontend/app/features/org-chart/org-chart-page.test.tsx`

**Interfaces:**
- Consumes: `onSearch(selection: OrgChartSearchSelection): void`, the existing page-owned navigation callback.
- Produces: autocomplete selection handlers that call `onValueChange(selection)` and `onSearch(selection)` for non-null options; null options call only `onValueChange(null)`.

- [ ] **Step 1: Write failing component behavior tests**

Update `OrgChartSearch` tests to assert that clicking a user option immediately calls `onSearch` exactly once and that no Search button exists. Assert keyboard option selection does the same without a subsequent Enter. Retain or adapt coverage proving editing, clearing, mode changes, and disabled controls do not call `onSearch`. Update the team test to assert selection alone calls `onSearch` with `{ kind: "team", option: teamOption }`.

- [ ] **Step 2: Run component tests to verify RED**

Run: `npm test -- app/features/org-chart/org-chart-search.test.tsx`

Expected: FAIL because option selection does not call `onSearch` and the Search button still exists.

- [ ] **Step 3: Implement immediate selection commit**

In `OrgChartSearch`, replace each autocomplete `onChange` callback with a small branch that always forwards the controlled value and invokes `onSearch` only for a non-null option. Remove the `Button` import, form wrapper, submit handler, keydown submit handler, and Search button. Retain layout and mode switching behavior.

- [ ] **Step 4: Run component tests to verify GREEN**

Run: `npm test -- app/features/org-chart/org-chart-search.test.tsx`

Expected: PASS.

- [ ] **Step 5: Update page integration tests**

Replace every Search-button click or enabled/disabled assertion in `OrgChartPage` tests with the corresponding autocomplete-selection outcome. Preserve assertions for exact URL changes, one focused request, reload of an already-focused selection, reset behavior, history, mode changes, stale selection handling, and failures.

- [ ] **Step 6: Run focused page tests**

Run: `npm test -- app/features/org-chart/org-chart-page.test.tsx`

Expected: PASS.

- [ ] **Step 7: Run complete frontend verification**

Run: `npm run verify`

Expected: lint, typecheck, and all Vitest tests PASS with no errors.

- [ ] **Step 8: Review the diff**

Run: `git diff --check` and inspect `git diff -- frontend/app/features/org-chart/org-chart-search.tsx frontend/app/features/org-chart/org-chart-search.test.tsx frontend/app/features/org-chart/org-chart-page.test.tsx docs/superpowers/specs/2026-10-24-org-chart-select-to-focus-design.md docs/superpowers/plans/2026-10-24-org-chart-select-to-focus.md`.

Expected: no whitespace errors, no unrelated edits, and existing unrelated working-tree changes remain intact.
