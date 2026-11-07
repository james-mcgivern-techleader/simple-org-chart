# Data Section Landing Page Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the Data tab's direct JSON workflow with an administrator-only landing page linking to CSV and JSON data workflows under one coherent route hierarchy.

**Architecture:** Keep the existing CSV and JSON workflow components intact and place each behind a new administrator-only route. A small presentational landing-page component owns the two link cards; route modules continue to own authorization boundaries.

**Tech Stack:** React 19, React Router 7, Material UI 9, TypeScript 6, Vitest, Testing Library

**Spec:** `docs/superpowers/specs/2026-11-07-data-section-landing-page-design.md`

## Global Constraints

- All `/organisation-data` routes remain administrator-only.
- CSV lives at `/organisation-data/csv`; JSON import/export lives at `/organisation-data/json`.
- Do not change import persistence, validation, recovery, or authorization behavior.
- Use accessible links that remain usable when the two choices stack on narrow screens.
- Add no dependency and no generic card abstraction.
- Preserve the existing uncommitted application-shell and homepage work.

## Review Focus

- A non-administrator opening any Data route sees Access denied and does not mount a workflow hook.
- Keyboard and assistive-technology users encounter two named links, not click-only containers.
- The Data navigation item stays current on both nested workflow URLs.
- Existing JSON draft/preview recovery still mounts directly at `/organisation-data/json` without being reset by the landing page.
- No rendered application link points to the removed `/users/import` URL.

---

### Task 1: Data landing page and route

**Files:**
- Create: `frontend/app/features/organisation-data/organisation-data-home-page.tsx`
- Create: `frontend/app/features/organisation-data/organisation-data-home-page.test.tsx`
- Modify: `frontend/app/routes/organisation-data.tsx`

**Interfaces:**
- Consumes: `PageHeader` and React Router `Link`.
- Produces: `OrganisationDataHomePage(): ReactElement`, with links to `/organisation-data/csv` and `/organisation-data/json`.

- [ ] **Step 1: Write failing landing-page tests**

Add tests named `shows CSV and JSON as prominent data choices` and `protects the landing page for administrators`. Assert the page has heading `Data`, links named `Import people from CSV` and `Import or export JSON` with the exact target URLs, card-sized full-area link presentation, and that a non-administrator route render shows `Access denied`.

- [ ] **Step 2: Run the focused test and verify RED**

Run: `cd frontend && npm test -- app/features/organisation-data/organisation-data-home-page.test.tsx`

Expected: FAIL because the landing component does not exist and the current route mounts the JSON workflow.

- [ ] **Step 3: Implement the landing component and switch the route**

Implement `OrganisationDataHomePage(): ReactElement` using `PageHeader`, a responsive two-column Material UI layout, and two `Paper`/link-card choices. Copy must distinguish the people-only CSV import from the combined whole-organisation JSON import/export workflow. Change `routes/organisation-data.tsx` to render the landing component inside the existing `AdminOnly` boundary.

- [ ] **Step 4: Run the focused test and verify GREEN**

Run: `cd frontend && npm test -- app/features/organisation-data/organisation-data-home-page.test.tsx`

Expected: PASS.

- [ ] **Step 5: Commit the landing page**

```bash
git add frontend/app/features/organisation-data/organisation-data-home-page.tsx frontend/app/features/organisation-data/organisation-data-home-page.test.tsx frontend/app/routes/organisation-data.tsx
git commit -m "feat: add data section landing page"
```

### Task 2: Re-home CSV and JSON workflows

**Files:**
- Create: `frontend/app/routes/organisation-data-csv.tsx`
- Create: `frontend/app/routes/organisation-data-json.tsx`
- Delete: `frontend/app/routes/user-import.tsx`
- Modify: `frontend/app/routes.ts`
- Modify: `frontend/app/routes.test.ts`
- Modify: `frontend/app/features/user-import/user-import-page.tsx`
- Modify: `frontend/app/features/user-import/user-import-page.test.tsx`
- Modify: `frontend/app/features/organisation-data/organisation-data-page.tsx`
- Modify: `frontend/app/features/organisation-data/organisation-data-page.test.tsx`
- Modify: `frontend/app/components/app-shell.test.tsx`

**Interfaces:**
- Consumes: existing `UserImportPage`, `OrganisationDataPage`, and `AdminOnly`.
- Produces: administrator-only `/organisation-data/csv` and `/organisation-data/json` routes; both workflow headers link back to `/organisation-data`.

- [ ] **Step 1: Write failing route and workflow-shell tests**

Update route expectations to require `organisation-data`, `organisation-data/csv`, and `organisation-data/json`, and to reject `users/import`. Update the CSV page test to render `OrganisationDataCsvRoute` and expect `Back to Data` with `href="/organisation-data"`. Update the JSON page test to render `OrganisationDataJsonRoute` and expect the same link while retaining `Download organisation JSON` and `Import organisation JSON`. For both route tests, assert a non-administrator sees `Access denied` without mounting the corresponding workflow hook. Add app-shell cases asserting Data has `aria-current="page"` at both nested URLs.

- [ ] **Step 2: Run focused tests and verify RED**

Run: `cd frontend && npm test -- app/routes.test.ts app/features/user-import/user-import-page.test.tsx app/features/organisation-data/organisation-data-page.test.tsx app/components/app-shell.test.tsx`

Expected: FAIL on missing routes, old back links, and nested-route coverage.

- [ ] **Step 3: Add the dedicated protected route modules**

Create `OrganisationDataCsvRoute(): ReactElement` and `OrganisationDataJsonRoute(): ReactElement`. Each must wrap the existing workflow page in `AdminOnly`; use resource names `user imports` and `organisation data`, respectively. Replace the route-table entry for `users/import` with the two nested Data entries and delete the obsolete `routes/user-import.tsx` module.

- [ ] **Step 4: Update both workflow headers**

Set `backLabel="Back to Data"` and `backTo="/organisation-data"` on `UserImportPage` and `OrganisationDataPage`. Leave workflow state and content untouched.

- [ ] **Step 5: Run focused tests and verify GREEN**

Run: `cd frontend && npm test -- app/routes.test.ts app/features/user-import/user-import-page.test.tsx app/features/organisation-data/organisation-data-page.test.tsx app/components/app-shell.test.tsx`

Expected: PASS, including direct-route authorization cases and existing recovery/workflow coverage.

- [ ] **Step 6: Commit the route migration**

```bash
git add frontend/app/routes.ts frontend/app/routes.test.ts frontend/app/routes/user-import.tsx frontend/app/routes/organisation-data-csv.tsx frontend/app/routes/organisation-data-json.tsx frontend/app/features/user-import/user-import-page.tsx frontend/app/features/user-import/user-import-page.test.tsx frontend/app/features/organisation-data/organisation-data-page.tsx frontend/app/features/organisation-data/organisation-data-page.test.tsx frontend/app/components/app-shell.test.tsx
git commit -m "refactor: group imports under data routes"
```

### Task 3: Remove obsolete entry points and document the new URLs

**Files:**
- Modify: `frontend/app/features/users/users-page.tsx`
- Modify: `frontend/app/features/users/users-page.test.tsx`
- Modify: `frontend/app/routes/home.tsx`
- Modify: `frontend/app/routes/home.test.tsx`
- Modify: `README.md`

**Interfaces:**
- Consumes: `/organisation-data/csv` created in Task 2.
- Produces: no CSV link on Manage Users; the homepage import action targets the Data CSV route; README documents the landing and child routes.

- [ ] **Step 1: Write failing navigation tests**

Replace the Manage Users `Import CSV` test with `does not show a CSV import action`, asserting no link named `Import CSV` while `Create user` remains present. Change the homepage test to expect its existing `Import people` link to have `href="/organisation-data/csv"`.

- [ ] **Step 2: Run focused tests and verify RED**

Run: `cd frontend && npm test -- app/features/users/users-page.test.tsx app/routes/home.test.tsx`

Expected: FAIL because Manage Users still exposes the old link and the homepage still targets `/users/import`.

- [ ] **Step 3: Update navigation entry points**

Remove the CSV `Button`/`Link` from the Manage Users `primaryAction`, leaving `Create user` as the sole primary action and removing imports made unused by that change. Point the homepage `Import people` action at `/organisation-data/csv` while preserving the user's current homepage edits.

- [ ] **Step 4: Update README route documentation**

Document `/organisation-data` as the Data landing page, `/organisation-data/csv` as people CSV import, and `/organisation-data/json` as portable organisation JSON import/export. Remove or replace any `/users/import` reference.

- [ ] **Step 5: Run focused tests and verify GREEN**

Run: `cd frontend && npm test -- app/features/users/users-page.test.tsx app/routes/home.test.tsx`

Expected: PASS.

- [ ] **Step 6: Verify no obsolete application links remain**

Run: `rg -n 'to="/users/import"|href="/users/import"|path: "users/import"' frontend/app README.md`

Expected: no matches.

- [ ] **Step 7: Commit entry-point updates**

```bash
git add frontend/app/features/users/users-page.tsx frontend/app/features/users/users-page.test.tsx frontend/app/routes/home.tsx frontend/app/routes/home.test.tsx README.md
git commit -m "refactor: direct data imports through data home"
```

### Task 4: Full frontend verification

**Files:**
- Modify only if verification exposes a defect in the files owned by Tasks 1–3.

**Interfaces:**
- Consumes: the complete route and navigation change.
- Produces: verified frontend behavior with no lint, type, test, or build regression.

- [ ] **Step 1: Run lint**

Run: `cd frontend && npm run lint`

Expected: exit 0.

- [ ] **Step 2: Run typecheck**

Run: `cd frontend && npm run typecheck`

Expected: exit 0.

- [ ] **Step 3: Run the full frontend test suite**

Run: `cd frontend && npm test`

Expected: exit 0 with all tests passing.

- [ ] **Step 4: Run the production build**

Run: `cd frontend && npm run build`

Expected: exit 0.

- [ ] **Step 5: Inspect the final diff**

Run: `git diff --check && git status --short && git diff --stat HEAD~3..HEAD`

Expected: no whitespace errors; only intended files plus the pre-existing user changes are present.
