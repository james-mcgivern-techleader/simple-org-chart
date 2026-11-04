# Show Full Org Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a “Show full org” link that replaces any current org-chart view with the complete organisation and expands every reporting line.

**Architecture:** Add a full-forest API loader, route it through the existing `useOrgChart` request lifecycle behind a URL-addressable full-org mode, and let `OrgChartPage` render that result with the graph’s existing `"all"` expansion mode. The page owns navigation and the below-viewport key/link layout; the API and hook retain decoding, cancellation, stale-response, loading, and failure responsibilities.

**Tech Stack:** React 19, React Router 7, TypeScript 6, Material UI 9, Vitest, Testing Library

**Spec:** `docs/superpowers/specs/2026-10-24-show-full-org-design.md`

## Global Constraints

- Reuse the authenticated request layer and existing `GET /api/org-chart` endpoint.
- Use the exact link text `Show full org`.
- Preserve unrelated URL parameters and current search mode while clearing `userId` and `teamId`.
- Do not change backend code or address full-org performance.
- Preserve all unrelated working-tree changes, especially existing edits in `frontend/app/features/org-chart/org-chart-page.test.tsx`.

## Review Focus

- A focused URL containing unrelated query parameters must retain those parameters after selecting the link.
- A search selection made from full-org mode must remove `full=true` so focus can take effect.
- A stale default or focused response must not replace a newer full-org response.
- A failed full-org request must use the existing unfocused org-chart error treatment rather than leave the previous graph visible.
- A full forest with no teams must still place the link at the right edge before activation and hide it afterwards.

---

### Task 1: Complete-org API loader

**Files:**
- Modify: `frontend/app/features/org-chart/api.ts`
- Test: `frontend/app/features/org-chart/api.test.ts`

**Interfaces:**
- Consumes: existing `ApiRequest`, `LoadOrgChartResult`, and `decodeUserTree(value)`.
- Produces: `loadFullOrgChart(request: ApiRequest): Promise<LoadOrgChartResult>`.

- [ ] **Step 1: Write the failing API tests**

Add `loads the complete reporting forest using GET` asserting `loadFullOrgChart(request)` returns the decoded roots and calls `request("/api/org-chart", { method: "GET" })`. Add table-driven failure coverage for rejected requests, non-success request results, non-OK responses, invalid JSON, and malformed forests.

- [ ] **Step 2: Run the focused test and verify RED**

Run: `cd frontend && npm test -- app/features/org-chart/api.test.ts`

Expected: FAIL because `loadFullOrgChart` is not exported.

- [ ] **Step 3: Implement the minimal loader**

Add `loadFullOrgChart(request: ApiRequest): Promise<LoadOrgChartResult>` to `api.ts`, following the existing safe loader contract while calling exactly `/api/org-chart`.

- [ ] **Step 4: Run the focused test and verify GREEN**

Run: `cd frontend && npm test -- app/features/org-chart/api.test.ts`

Expected: PASS.

- [ ] **Step 5: Commit the API slice**

```bash
git add frontend/app/features/org-chart/api.ts frontend/app/features/org-chart/api.test.ts
git commit -m "feat: load complete org chart"
```

### Task 2: Full-org request lifecycle

**Files:**
- Modify: `frontend/app/features/org-chart/use-org-chart.ts`
- Test: `frontend/app/features/org-chart/use-org-chart.test.tsx`

**Interfaces:**
- Consumes: `loadFullOrgChart(request)` from Task 1.
- Produces: `useOrgChart(focus, reloadGeneration, enabled, fullOrg = false): OrgChartLoadState`.

- [ ] **Step 1: Write the failing hook tests**

Add tests proving `fullOrg=true` calls `/api/org-chart` instead of `/api/org-chart/default`, returns the complete roots, exposes the existing error state on failure, and ignores a late default/focused result after switching to full-org mode.

- [ ] **Step 2: Run the focused test and verify RED**

Run: `cd frontend && npm test -- app/features/org-chart/use-org-chart.test.tsx`

Expected: FAIL because the fourth argument does not affect endpoint selection or request identity.

- [ ] **Step 3: Implement full-org mode in the hook**

Extend the request-state identity with `fullOrg: boolean`; choose `loadFullOrgChart(abortableRequest)` before the existing focus/default branches when true; include `fullOrg` in stale-state reconciliation and effect dependencies.

- [ ] **Step 4: Run the focused test and verify GREEN**

Run: `cd frontend && npm test -- app/features/org-chart/use-org-chart.test.tsx`

Expected: PASS.

- [ ] **Step 5: Commit the hook slice**

```bash
git add frontend/app/features/org-chart/use-org-chart.ts frontend/app/features/org-chart/use-org-chart.test.tsx
git commit -m "feat: support full org loading mode"
```

### Task 3: Show-full-org navigation and layout

**Files:**
- Modify: `frontend/app/features/org-chart/org-chart-page.tsx`
- Test: `frontend/app/features/org-chart/org-chart-page.test.tsx`

**Interfaces:**
- Consumes: `useOrgChart(focus, reloadGeneration, enabled, fullOrg)` and `OrgChartGraph`'s existing `initialExpansion: "progressive" | "all"`.
- Produces: URL mode `full=true` and accessible link named `Show full org`.

- [ ] **Step 1: Write failing page tests for navigation and rendering**

Add tests proving the link appears below a default or focused graph, retains an unrelated `view=compact` parameter while removing `userId`/`teamId`, causes exactly one `/api/org-chart` request, passes `initialExpansion="all"`, and disappears after the full graph renders. Assert selecting a user from a `?full=true` view removes the full flag and uses the focused endpoint.

- [ ] **Step 2: Write the failing no-team layout test**

Render roots without teams and assert the link is still present in a below-viewport actions region whose layout sends the link to the right; retain the existing team-key assertions for the keyed case.

- [ ] **Step 3: Run the focused page test and verify RED**

Run: `cd frontend && npm test -- app/features/org-chart/org-chart-page.test.tsx`

Expected: FAIL because the link, full URL mode, endpoint selection, and actions row do not exist.

- [ ] **Step 4: Implement URL-derived full-org mode and navigation**

Treat `searchParams.get("full") === "true"` as full-org mode only when no user/team focus is active, pass it to `useOrgChart`, and make search selection delete `full`. Build the link destination by deleting `userId` and `teamId`, retaining all other parameters, and setting `full=true`; preserve `{ orgChartSearchMode: mode }` in navigation state.

- [ ] **Step 5: Implement the below-viewport actions row**

Wrap `TeamColourKey` and the link in a flex container with wrapping and spacing. Keep the key on the left, apply `marginLeft: "auto"` to the link container, and omit the link when full-org mode is active. Pass `initialExpansion="all"` when full-org mode or focused-team mode is active.

- [ ] **Step 6: Run the focused page test and verify GREEN**

Run: `cd frontend && npm test -- app/features/org-chart/org-chart-page.test.tsx`

Expected: PASS.

- [ ] **Step 7: Run full frontend verification**

Run: `cd frontend && npm run verify && npm run build`

Expected: lint, typecheck, all Vitest tests, and the production build exit successfully with no errors.

- [ ] **Step 8: Inspect the final diff for scope and working-tree preservation**

Run: `git diff --check && git status --short && git diff -- frontend/app/features/org-chart/api.ts frontend/app/features/org-chart/api.test.ts frontend/app/features/org-chart/use-org-chart.ts frontend/app/features/org-chart/use-org-chart.test.tsx frontend/app/features/org-chart/org-chart-page.tsx frontend/app/features/org-chart/org-chart-page.test.tsx`

Expected: no whitespace errors; only the planned org-chart changes appear in the feature diff; pre-existing unrelated edits remain present.

- [ ] **Step 9: Commit the page slice**

```bash
git add frontend/app/features/org-chart/org-chart-page.tsx frontend/app/features/org-chart/org-chart-page.test.tsx
git commit -m "feat: add show full org link"
```
