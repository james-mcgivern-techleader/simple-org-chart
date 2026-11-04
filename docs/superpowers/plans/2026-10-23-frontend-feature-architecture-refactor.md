# Frontend Feature Architecture Refactor Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace route-local API, state, and component monoliths with cohesive frontend feature modules while preserving every current user-visible behaviour and backend contract.

**Architecture:** Keep `SessionProvider` and `useSession().request` as the authentication/CSRF boundary. Each vertical feature owns its runtime models, typed API functions, remote-state hooks, components, and tests; React Router route files become thin adapters, while transient UI state remains local to the owning page or component.

**Tech Stack:** React 19, TypeScript 6, React Router 7 client-only Framework Mode, Material UI 9, Vitest 5, React Testing Library, Maven-managed Node 24.21.0.

**Spec:** `docs/superpowers/specs/2026-10-23-frontend-feature-architecture-design.md`

## Global Constraints

- Preserve all backend endpoints, payloads, validation, authorization, error contracts, UI copy, navigation, accessibility semantics, and visual behaviour.
- Add no Redux, Zustand, React Query, loader/action migration, or other production/development dependency.
- Keep session, CSRF, `401`, and `403` handling in `SessionProvider`; feature APIs receive an explicit `ApiRequest` dependency.
- Validate every successful API JSON payload atomically before exposing typed values.
- Keep mutations pessimistic and preserve drafts/dialogs and loaded lists on failure.
- Protect every asynchronous hook from unmount updates and stale overlapping completions.
- Do not modify or stage the unrelated `src/main/java/com/jm/simpleorgchart/devdata/DevDataSeeder.java` worktree change.
- Use the Maven-managed Node 24.21.0 runtime for authoritative frontend verification.

## Review Focus

- A malformed item in an otherwise valid API array must reject the entire response and show the existing safe error state; Tasks 1, 2, 3, 5, and 7 pin this at model/API or page boundaries.
- A request completing after unmount, or an older manager search completing after a newer one, must not update visible state; Tasks 2, 4, 5, 6, and 7 cover cleanup or generation behaviour.
- `401` and `403` results must continue through `SessionProvider` without feature code inventing alternate authentication state; Tasks 2, 3, 5, 6, and 7 retain route integration coverage.
- Existing non-null team, job-role, and manager identifiers that cannot be resolved must remain preserved until explicitly cleared; Tasks 4, 5, and 6 retain these tests.
- A failed create, edit, save, or delete must leave the loaded collection unchanged and keep the user's actionable UI state available; Tasks 2, 3, 5, and 6 assert this through feature components.

---

### Task 1: Establish the request contract and catalogue model/API boundaries

**Files:**
- Modify: `frontend/app/auth/session.ts`
- Create: `frontend/app/features/teams/model.ts`
- Create: `frontend/app/features/teams/api.ts`
- Create: `frontend/app/features/teams/model.test.ts`
- Create: `frontend/app/features/teams/api.test.ts`
- Create: `frontend/app/features/job-roles/model.ts`
- Create: `frontend/app/features/job-roles/api.ts`
- Create: `frontend/app/features/job-roles/model.test.ts`
- Create: `frontend/app/features/job-roles/api.test.ts`

**Interfaces:**
- Produces: `ApiRequest = (input: RequestInfo | URL, init?: RequestInit) => Promise<ApiRequestResult>` from `auth/session.ts`.
- Produces: `Team`, `TeamOption`, `TeamInput`, `decodeTeam`, `decodeTeams`, and `toTeamOption` from `features/teams/model.ts`.
- Produces: `listTeams(request)`, `createTeam(request, input)`, and `updateTeam(request, id, input)` with explicit success/failure result unions from `features/teams/api.ts`.
- Produces: `JobRole`, `JobRoleOption`, `JobRoleInput`, `decodeJobRole`, `decodeJobRoles`, and `toJobRoleOption` from `features/job-roles/model.ts`.
- Produces: `listJobRoles(request)`, `createJobRole(request, input)`, `updateJobRole(request, id, input)`, and `deleteJobRole(request, id)`; deletion returns `"deleted" | "in-use" | "failure"`.

- [ ] **Step 1: Write failing model and API boundary tests**

Add tests that import the new modules and assert valid decoding, atomic array rejection, strict team colour validation, exact paths/methods/bodies, decoded success values, safe malformed-response failure, and `JOB_ROLE_IN_USE` interpretation.

- [ ] **Step 2: Run the new tests and verify the modules are missing**

Run: `npm test -- app/features/teams/model.test.ts app/features/teams/api.test.ts app/features/job-roles/model.test.ts app/features/job-roles/api.test.ts`

Expected: FAIL because the feature modules do not exist.

- [ ] **Step 3: Export `ApiRequest` and implement the catalogue models**

Implement the signatures listed under Interfaces. Keep colour patterns and domain constants in the owning model, and make list decoders reject the complete list when any item is invalid.

- [ ] **Step 4: Implement the catalogue API functions**

Use only the injected `ApiRequest`; do not import React context or call global `fetch`. Convert non-success request kinds, non-OK responses, rejected JSON parsing, and invalid decoded bodies to the feature's failure result without exposing raw errors.

- [ ] **Step 5: Run focused tests, lint, and typecheck**

Run: `npm test -- app/features/teams app/features/job-roles && npm run lint && npm run typecheck`

Expected: all new tests pass; lint and typecheck exit 0.

- [ ] **Step 6: Commit the boundary**

```bash
git add frontend/app/auth/session.ts frontend/app/features/teams frontend/app/features/job-roles
git commit -m "refactor: add typed catalogue API boundaries"
```

### Task 2: Refactor teams into a vertical feature

**Files:**
- Create: `frontend/app/features/teams/use-teams.ts`
- Create: `frontend/app/features/teams/use-teams.test.tsx`
- Create: `frontend/app/features/teams/team-dialog.tsx`
- Create: `frontend/app/features/teams/team-dialog.test.tsx`
- Create: `frontend/app/features/teams/team-picker.tsx`
- Create: `frontend/app/features/teams/team-picker.test.tsx`
- Create: `frontend/app/features/teams/teams-page.tsx`
- Move/modify: `frontend/app/routes/teams.test.tsx` into `frontend/app/features/teams/teams-page.test.tsx`
- Replace: `frontend/app/routes/teams.tsx`
- Delete: `frontend/app/routes/team-picker.tsx`

**Interfaces:**
- Consumes: Task 1's `Team`, `TeamInput`, API functions, and `ApiRequest`.
- Produces: `useTeams(): { state: TeamLoadState; create(input: TeamInput): Promise<boolean>; update(id: string, input: TeamInput): Promise<boolean> }`.
- Produces: `TeamPicker` with the current controlled `teamId`, `teamsState`, disabled, and change-callback contract.
- Produces: `TeamDialog` with controlled open mode/initial value and an async submit callback; it owns draft colour/name, saving, and safe save-error UI.
- Produces: `TeamsPage`; `routes/teams.tsx` only re-exports/renders it as the default route component.

- [ ] **Step 1: Write failing hook and dialog tests**

Test independent initial loading, sorted success, malformed/failure state, unmount cleanup, create/update reconciliation, failed mutation list preservation, exact colour validation, disabled submission, draft retention, and safe failure copy.

- [ ] **Step 2: Run focused tests and verify the new interfaces are absent**

Run: `npm test -- app/features/teams/use-teams.test.tsx app/features/teams/team-dialog.test.tsx`

Expected: FAIL because the hook and dialog modules do not exist.

- [ ] **Step 3: Implement `useTeams` and `TeamDialog`**

Use an abortable effect for list loading. Keep mutation-in-flight UI state in `TeamDialog`; the hook applies only successfully decoded results to its collection.

- [ ] **Step 4: Move the picker and write the thin teams page/route**

Move tests before deleting the old picker. Preserve every current teams-page assertion, including non-admin behaviour, loading, empty/error/malformed states, sorting, create/edit flows, CSRF-through-request behaviour, colour interaction, and failure retention.

- [ ] **Step 5: Run all teams and route tests**

Run: `npm test -- app/features/teams`

Expected: PASS; all former route behaviours now live under the feature and the thin route is covered there.

- [ ] **Step 6: Run lint and typecheck**

Run: `npm run lint && npm run typecheck`

Expected: exit 0 with no route-local team types or decoder.

- [ ] **Step 7: Commit the teams slice**

```bash
git add -A frontend/app/features/teams frontend/app/routes/teams.tsx frontend/app/routes/teams.test.tsx frontend/app/routes/team-picker.tsx
git commit -m "refactor: extract teams frontend feature"
```

### Task 3: Refactor job roles into a vertical feature

**Files:**
- Create: `frontend/app/features/job-roles/use-job-roles.ts`
- Create: `frontend/app/features/job-roles/use-job-roles.test.tsx`
- Create: `frontend/app/features/job-roles/job-role-dialog.tsx`
- Create: `frontend/app/features/job-roles/job-role-dialog.test.tsx`
- Create: `frontend/app/features/job-roles/job-role-picker.tsx`
- Move/modify: `frontend/app/routes/job-role-picker.test.tsx` into `frontend/app/features/job-roles/job-role-picker.test.tsx`
- Create: `frontend/app/features/job-roles/job-roles-page.tsx`
- Move/modify: `frontend/app/routes/job-roles.test.tsx` into `frontend/app/features/job-roles/job-roles-page.test.tsx`
- Replace: `frontend/app/routes/job-roles.tsx`
- Delete: `frontend/app/routes/job-role-picker.tsx`

**Interfaces:**
- Consumes: Task 1's job-role model/API and `ApiRequest`.
- Produces: `useJobRoles(): { state: JobRoleLoadState; create(input): Promise<boolean>; update(id, input): Promise<boolean>; remove(id): Promise<"deleted" | "in-use" | "failure"> }`.
- Produces: the current controlled `JobRolePicker` contract from its feature-owned module.
- Produces: `JobRoleDialog` for create/edit plus a focused delete-confirmation component that preserves the existing in-use/generic distinction.
- Produces: `JobRolesPage` and a thin default-exporting route adapter.

- [ ] **Step 1: Write failing hook and dialog tests**

Cover sorted loading, atomic malformed failure, unmount cleanup, successful create/update/delete reconciliation, failed mutation preservation, the in-use result, required-name validation, failure draft retention, and delete confirmation states.

- [ ] **Step 2: Run focused tests and confirm failure**

Run: `npm test -- app/features/job-roles/use-job-roles.test.tsx app/features/job-roles/job-role-dialog.test.tsx`

Expected: FAIL because the new modules do not exist.

- [ ] **Step 3: Implement the hook and dialogs**

Keep feature-specific deletion interpretation in the API/hook boundary. Do not create a generic CRUD hook or dialog abstraction.

- [ ] **Step 4: Move the picker and page behaviour behind the feature route**

Preserve all existing job-role route and picker behaviour and accessible names. Delete route-local decoders, state types, and components only after their feature tests pass.

- [ ] **Step 5: Verify the job-role slice**

Run: `npm test -- app/features/job-roles && npm run lint && npm run typecheck`

Expected: all job-role tests pass; lint and typecheck exit 0.

- [ ] **Step 6: Commit the job-role slice**

```bash
git add frontend/app/features/job-roles frontend/app/routes/job-roles.tsx frontend/app/routes/job-roles.test.tsx frontend/app/routes/job-role-picker.tsx frontend/app/routes/job-role-picker.test.tsx
git commit -m "refactor: extract job roles frontend feature"
```

### Task 4: Extract manager-search state from the picker

**Files:**
- Create: `frontend/app/features/users/model.ts`
- Move/modify: `frontend/app/routes/manager-search.ts` into `frontend/app/features/users/manager-search.ts`
- Move/modify: `frontend/app/routes/manager-search.test.ts` into `frontend/app/features/users/manager-search.test.ts`
- Create: `frontend/app/features/users/api.ts`
- Create: `frontend/app/features/users/api.test.ts`
- Create: `frontend/app/features/users/use-manager-search.ts`
- Create: `frontend/app/features/users/use-manager-search.test.tsx`
- Move/modify: `frontend/app/routes/manager-picker.tsx` into `frontend/app/features/users/manager-picker.tsx`
- Move/modify: `frontend/app/routes/manager-picker.test.tsx` into `frontend/app/features/users/manager-picker.test.tsx`

**Interfaces:**
- Consumes: Task 1's `ApiRequest`, `JobRoleOption`, and job-role name map.
- Produces: `User`, `UserInput`, `UserDraft`, `ManagerOption`, `decodeUser`, `decodeUsers`, `decodeManagerOption`, and `decodeManagerOptions` from the users feature.
- Produces: `getUser(request, id)` and `searchManagers(request, query)` from `users/api.ts`.
- Produces: `useManagerSearch({ editedUserId, initialManagerId, onManagerIdChange, request }): ManagerSearchController`, where the controller exposes selected option, input value, visible options, resolution/search states, validation text, and explicit input/change/clear/retry commands consumed by `ManagerPicker`.

- [ ] **Step 1: Write failing users-model/API and hook tests**

Cover atomic decoding, nullable references, exact encoded user lookup, exact raw search query, initial resolution, no request for a null manager, seeded search, cache reuse, retry, clear, validation, self-exclusion, unmount cleanup, and stale-generation rejection.

- [ ] **Step 2: Run the new tests and verify failure**

Run: `npm test -- app/features/users/api.test.ts app/features/users/use-manager-search.test.tsx`

Expected: FAIL because the new feature boundary does not exist.

- [ ] **Step 3: Move pure search logic and implement users model/API**

Preserve the raw three-character seed, leading-whitespace, trailing-whitespace, 200-character, case-insensitive filtering, and source-order semantics exactly.

- [ ] **Step 4: Implement `useManagerSearch`**

Move request generations, abort controllers, cache, raw seeds, retry version, resolution/search states, and transition commands out of the picker. Keep the hook independent of Material UI and job-role display names.

- [ ] **Step 5: Reduce `ManagerPicker` to rendering and controller delegation**

Retain the existing controlled callback, option rendering, loading indicators, safe errors, retry action, keyboard selection, unresolved manager preservation, and explicit clear behaviour.

- [ ] **Step 6: Verify manager-search and picker behaviour**

Run: `npm test -- app/features/users/manager-search.test.ts app/features/users/use-manager-search.test.tsx app/features/users/manager-picker.test.tsx && npm run lint && npm run typecheck`

Expected: all tests pass; the picker no longer contains request effects, caches, or generation counters.

- [ ] **Step 7: Commit manager search extraction**

```bash
git add frontend/app/features/users frontend/app/routes/manager-search.ts frontend/app/routes/manager-search.test.ts frontend/app/routes/manager-picker.tsx frontend/app/routes/manager-picker.test.tsx
git commit -m "refactor: isolate manager search workflow"
```

### Task 5: Refactor users into API, hook, table, dialog, and thin route

**Files:**
- Modify: `frontend/app/features/users/api.ts`
- Modify: `frontend/app/features/users/api.test.ts`
- Create: `frontend/app/features/users/use-users.ts`
- Create: `frontend/app/features/users/use-users.test.tsx`
- Create: `frontend/app/features/users/users-table.tsx`
- Create: `frontend/app/features/users/users-table.test.tsx`
- Create: `frontend/app/features/users/user-dialog.tsx`
- Create: `frontend/app/features/users/user-dialog.test.tsx`
- Create: `frontend/app/features/users/users-page.tsx`
- Move/modify: `frontend/app/routes/users.test.tsx` into `frontend/app/features/users/users-page.test.tsx`
- Replace: `frontend/app/routes/users.tsx`

**Interfaces:**
- Consumes: Tasks 1-4 catalogue hooks/pickers, users models, manager picker, and `ApiRequest`.
- Produces: `listUsers(request)`, `createUser(request, input)`, and `updateUser(request, id, input)` from `users/api.ts`.
- Produces: `useUsers(): { state: UserLoadState; create(input: UserInput): Promise<boolean>; update(id: string, input: UserInput): Promise<boolean> }`.
- Produces: `UsersTable` with users, catalogue-name maps, search/sort state and callbacks, and an edit callback.
- Produces: `UserDialog` with mode, initial user, catalogue states, async submit callback, and manager request dependency.
- Produces: `UsersPage` and a thin default-exporting route adapter.

- [ ] **Step 1: Extend API tests and write failing hook/table/dialog tests**

Cover exact list/create/update requests, atomic decoding, independent loading, unmount cleanup, successful reconciliation, failure preservation, default and reverse sorting, field-specific search, missing catalogue values last, empty filtering, dialog population, role invariant, unresolved-reference preservation, save disabling, and failed-save draft retention.

- [ ] **Step 2: Run focused tests and verify failure**

Run: `npm test -- app/features/users/api.test.ts app/features/users/use-users.test.tsx app/features/users/users-table.test.tsx app/features/users/user-dialog.test.tsx`

Expected: FAIL because the new users interfaces are incomplete.

- [ ] **Step 3: Implement list/mutation API functions and `useUsers`**

Keep the `USER` role invariant, nullable manager/team/job-role IDs, immutable collection reconciliation, and independent users/catalogue loading.

- [ ] **Step 4: Extract pure search/sort logic and implement `UsersTable`**

Keep `Intl.Collator` behaviour, current column labels, missing team/job-role ordering, unknown-label copy, and semantic sortable table controls.

- [ ] **Step 5: Implement `UserDialog`**

Own its draft and mutation UI state. Preserve create/edit email rules, manager picker key/reset behaviour, team/job-role resolution guards, roles UI, exact payload meaning, and close prevention while saving.

- [ ] **Step 6: Compose `UsersPage` and replace the route monolith**

Use `useUsers`, `useTeams`, and `useJobRoles`; start them independently. Move all existing route behaviours to the feature page tests, then leave `routes/users.tsx` as a thin adapter.

- [ ] **Step 7: Verify the complete users feature**

Run: `npm test -- app/features/users && npm run lint && npm run typecheck`

Expected: all users tests pass; `routes/users.tsx` contains no domain model, decoder, request effect, sorting function, dialog implementation, or table implementation.

- [ ] **Step 8: Commit the users slice**

```bash
git add frontend/app/features/users frontend/app/routes/users.tsx frontend/app/routes/users.test.tsx
git commit -m "refactor: extract users frontend feature"
```

### Task 6: Refactor profile around shared feature catalogues

**Files:**
- Create: `frontend/app/features/profile/model.ts`
- Create: `frontend/app/features/profile/model.test.ts`
- Create: `frontend/app/features/profile/api.ts`
- Create: `frontend/app/features/profile/api.test.ts`
- Create: `frontend/app/features/profile/use-profile.ts`
- Create: `frontend/app/features/profile/use-profile.test.tsx`
- Create: `frontend/app/features/profile/profile-page.tsx`
- Move/modify: `frontend/app/routes/profile.test.tsx` into `frontend/app/features/profile/profile-page.test.tsx`
- Replace: `frontend/app/routes/profile.tsx`

**Interfaces:**
- Consumes: `LocalRole`, `ApiRequest`, team/job-role hooks and pickers, and the users manager picker.
- Produces: `Profile`, `ProfileInput`, `decodeProfile`, `loadProfile(request)`, and `saveProfile(request, input)`.
- Produces: `useProfile(): { state: ProfileLoadState; save(input: ProfileInput): Promise<boolean> }`; successful save calls `SessionContext.refresh()` before reporting saved state.
- Produces: `ProfilePage` and a thin default-exporting route adapter.

- [ ] **Step 1: Write failing model/API/hook tests**

Cover valid and malformed profiles, nullable catalogue IDs, exact editable-only PUT payload, safe failures, unmount cleanup, successful session refresh, and no success state before refresh completes.

- [ ] **Step 2: Run focused tests and verify failure**

Run: `npm test -- app/features/profile/model.test.ts app/features/profile/api.test.ts app/features/profile/use-profile.test.tsx`

Expected: FAIL because the profile feature modules do not exist.

- [ ] **Step 3: Implement the profile model, API, and hook**

Reuse `LocalRole` and catalogue option types rather than redeclaring them. Keep email read-only and omit it and roles from the update payload.

- [ ] **Step 4: Compose the profile page from shared feature components**

Use `useProfile`, `useTeams`, and `useJobRoles`; keep independent loading and current catalogue failure/unresolved-reference behaviour. Preserve manager resolution and the success/error alerts.

- [ ] **Step 5: Verify profile and all reused pickers**

Run: `npm test -- app/features/profile app/features/teams/team-picker.test.tsx app/features/job-roles/job-role-picker.test.tsx app/features/users/manager-picker.test.tsx && npm run lint && npm run typecheck`

Expected: all tests pass and `routes/profile.tsx` is a thin adapter.

- [ ] **Step 6: Commit the profile slice**

```bash
git add frontend/app/features/profile frontend/app/routes/profile.tsx frontend/app/routes/profile.test.tsx
git commit -m "refactor: extract profile frontend feature"
```

### Task 7: Move the org chart into its feature boundary

**Files:**
- Create: `frontend/app/features/org-chart/api.ts`
- Create: `frontend/app/features/org-chart/api.test.ts`
- Create: `frontend/app/features/org-chart/use-org-chart.ts`
- Create: `frontend/app/features/org-chart/use-org-chart.test.tsx`
- Move/modify: `frontend/app/routes/org-chart-model.ts` into `frontend/app/features/org-chart/model.ts`
- Move/modify: `frontend/app/routes/org-chart-model.test.ts` into `frontend/app/features/org-chart/model.test.ts`
- Move/modify: `frontend/app/routes/org-chart-node.ts` into `frontend/app/features/org-chart/graph-node.ts`
- Move/modify: `frontend/app/routes/org-chart-graph.tsx` into `frontend/app/features/org-chart/graph.tsx`
- Move/modify: `frontend/app/routes/org-chart-graph.test.tsx` into `frontend/app/features/org-chart/graph.test.tsx`
- Move/modify: `frontend/app/routes/org-chart-g6-contract.test.ts` into `frontend/app/features/org-chart/g6-contract.test.ts`
- Create: `frontend/app/features/org-chart/org-chart-page.tsx`
- Move/modify: `frontend/app/routes/org-chart.test.tsx` into `frontend/app/features/org-chart/org-chart-page.test.tsx`
- Replace: `frontend/app/routes/org-chart.tsx`

**Interfaces:**
- Consumes: `ApiRequest` and existing `LocalRole`.
- Produces: `decodeUserTree(value): UserTreeNode[] | null` and `loadOrgChart(request)` in the feature boundary.
- Produces: `useOrgChart(): OrgChartLoadState` with abort/unmount safety.
- Preserves: all existing model constants, `flattenOrgChart`, `OrgChartGraph`, custom node registration, lifecycle callbacks, and graph data types under feature-owned import paths.
- Produces: `OrgChartPage` and a thin default-exporting route adapter.

- [ ] **Step 1: Write failing API and hook tests**

Move recursive decoder cases out of the route test and cover malformed nested nodes, invalid team colours, broken manager relationships, invalid roots, safe request failure, and unmount cleanup.

- [ ] **Step 2: Run focused tests and verify failure**

Run: `npm test -- app/features/org-chart/api.test.ts app/features/org-chart/use-org-chart.test.tsx`

Expected: FAIL because the new modules do not exist.

- [ ] **Step 3: Implement the API/hook boundary**

Move recursive validation unchanged into `api.ts`; keep `model.ts` pure and graph-facing. Return the existing safe load-state variants.

- [ ] **Step 4: Move graph modules and tests without semantic changes**

Update imports only. Preserve synthetic-root rules, colours, collapse policy, Canvas lifecycle, resizing, selection, expansion, async generation safety, listener cleanup, and G6 contract coverage.

- [ ] **Step 5: Compose `OrgChartPage` and preserve accessibility**

Retain the complete visually hidden hierarchy, visual-render-failure fallback, page loading/empty/error states, instructions, and one-forest request behaviour.

- [ ] **Step 6: Verify the complete org-chart feature**

Run: `npm test -- app/features/org-chart && npm run lint && npm run typecheck && npm run build`

Expected: all org-chart tests pass; lint/typecheck/build exit 0; `routes/org-chart.tsx` is a thin adapter.

- [ ] **Step 7: Commit the org-chart move**

```bash
git add frontend/app/features/org-chart frontend/app/routes/org-chart.tsx frontend/app/routes/org-chart.test.tsx frontend/app/routes/org-chart-model.ts frontend/app/routes/org-chart-model.test.ts frontend/app/routes/org-chart-node.ts frontend/app/routes/org-chart-graph.tsx frontend/app/routes/org-chart-graph.test.tsx frontend/app/routes/org-chart-g6-contract.test.ts
git commit -m "refactor: extract org chart frontend feature"
```

### Task 8: Consolidate justified shared page UI and complete verification

**Files:**
- Create: `frontend/app/components/admin-only.tsx`
- Create: `frontend/app/components/admin-only.test.tsx`
- Optionally create if all three extracted usages remain identical: `frontend/app/components/page-header.tsx`
- Optionally create with its tests if introduced: `frontend/app/components/page-header.test.tsx`
- Modify: `frontend/app/features/users/users-page.tsx`
- Modify: `frontend/app/features/teams/teams-page.tsx`
- Modify: `frontend/app/features/job-roles/job-roles-page.tsx`
- Modify: `frontend/app/features/profile/profile-page.tsx`
- Modify: `frontend/app/features/org-chart/org-chart-page.tsx`
- Modify as required: feature and route test imports
- Delete: obsolete route-local implementation/test files left by compatibility moves
- Modify: `README.md` only if its frontend source-structure guidance describes the old route-owned structure

**Interfaces:**
- Produces: `AdminOnly({ resourceName, children })`, which uses the current session, renders children only for an authenticated `ADMIN`, and otherwise preserves the current access-denied heading, feature-specific explanation, and back link.
- Optionally produces: `PageHeader({ title, description, primaryAction? })` only if it can preserve the existing markup/accessibility without conditional feature knowledge.

- [ ] **Step 1: Write failing `AdminOnly` tests**

Cover authenticated admin content, authenticated non-admin denial, no child side effects for denied users, feature-specific copy, and the home link.

- [ ] **Step 2: Run the component test and verify failure**

Run: `npm test -- app/components/admin-only.test.tsx`

Expected: FAIL because `AdminOnly` does not exist.

- [ ] **Step 3: Implement `AdminOnly` and adopt it in the three admin features**

Keep this as a presentation guard; do not move backend authorization or global access-denied handling into it.

- [ ] **Step 4: Decide `PageHeader` from the extracted call sites**

If users, teams, and job roles still share identical structure, write its failing semantic-render test, implement the exact props above, and adopt it. Otherwise record no new abstraction and keep their explicit headings.

- [ ] **Step 5: Remove compatibility files and audit boundaries**

Run: `rg -n "function (decodeTeams|decodeJobRoles|decodeUsers|decodeProfile|decodeUserTree)|useEffect\(|/api/" frontend/app/routes`

Expected: route adapters contain no feature decoder, request effect, or API path; only route-specific framework code remains.

- [ ] **Step 6: Run authoritative frontend verification with pinned Node**

Run: `env PATH="$PWD/target/node:$PATH" target/node/npm --prefix frontend run lint`

Run: `env PATH="$PWD/target/node:$PATH" target/node/npm --prefix frontend run typecheck`

Run: `env PATH="$PWD/target/node:$PATH" target/node/npm --prefix frontend run test`

Run: `env PATH="$PWD/target/node:$PATH" target/node/npm --prefix frontend run build`

Expected: lint and typecheck exit 0; all test files/tests pass; production build exits 0.

- [ ] **Step 7: Verify no unintended files are staged and review the complete diff**

Run: `git status --short && git diff --check && git diff --stat`

Expected: `DevDataSeeder.java` remains an unrelated unstaged user change; no generated assets, `node_modules`, build output, or obsolete route implementation is added.

- [ ] **Step 8: Commit final consolidation**

```bash
git add frontend/app/components frontend/app/features frontend/app/routes README.md
git commit -m "refactor: complete frontend feature architecture"
```

