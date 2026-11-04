# Org Chart User Search Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a URL-addressable user autocomplete to the org-chart page and a validated focused-tree API that shows one employee's complete management path and descendant subtree.

**Architecture:** Keep the existing full-forest path unchanged, and add a focused backend query assembled from one indexed catalogue snapshot. Drive frontend chart loading from the canonical `userId` URL parameter, reuse the existing user-search semantics through generic search primitives, and pass the focused ID into the pure graph adapter so initial expansion and selection are deterministic.

**Tech Stack:** Java 25, Spring Boot 4.1, Spring MVC Security, Spring Data JPA, PostgreSQL, React 19, TypeScript 6, React Router 7, Material UI 9, AntV G6 5.1.1, JUnit 5, Mockito, Testcontainers, Vitest 5, React Testing Library

**Spec:** `docs/superpowers/specs/2026-10-23-org-chart-user-search-design.md`

## Global Constraints

- Preserve `GET /api/org-chart` and its full-forest response and behaviour.
- Add `GET /api/org-chart/focused/{userId}` returning exactly one `OrgChartResponse` object and requiring the local `USER` role.
- Load users, teams, and job roles once per focused request; do not add recursive database queries, N+1 lookups, a migration, or a dependency.
- Return `404 USER_NOT_FOUND` for an unknown selected user and `409 ORG_CHART_INVALID` for a missing manager, repeated user, or cycle; never return a partial focused tree.
- Preserve the existing three-to-200-character, raw, case-insensitive literal full-name search semantics and deterministic ordering.
- Use `/org-chart?userId=<uuid>` as canonical committed state; keep autocomplete input and options out of the URL.
- Preserve unrelated URL query parameters when setting or clearing `userId`; Search creates a history entry and Reset search triggers a fresh full request.
- A focused chart expands every ancestor and the focused user, shows the focused user's direct reports, collapses deeper reporting branches progressively, and initially selects/details the focused user.
- Do not modify or commit the user's pre-existing changes in `frontend/app/components/app-shell.tsx`, `frontend/app/components/app-shell.test.tsx`, or `frontend/app/routes/home.test.tsx`.

## Review Focus

- A selected user inside an orphaned or cyclic manager structure must yield `409 ORG_CHART_INVALID` without recursion, partial JSON, or unrelated branches; pin this in Tasks 1 and 2.
- A focused response or search completion arriving after Reset, Back, Forward, or unmount must not replace the active URL state; pin this in Tasks 4 and 6.
- Typed text that is not a selected option must never enable Search or write `userId`, including after editing a previously selected label; pin this in Tasks 3 and 6.
- A direct focused URL must expand the exact ancestor path, show direct reports, and select/detail the focused node without first requesting the full forest; pin this in Tasks 4, 5, and 6.
- Extending the shared search projection must not regress manager resolution, manager candidate exclusion, local narrowing, or duplicate-name handling; pin this in Task 3.

---

### Task 1: Focused-tree domain construction

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/orgchart/InvalidOrgChartException.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgchart/OrgChartService.java`
- Modify: `src/test/java/com/jm/simpleorgchart/orgchart/OrgChartServiceTests.java`

**Interfaces:**
- Consumes: `UUID userId` plus the existing ordered `UserService.list()`, `TeamService.list()`, and `JobRoleService.list()` catalogues.
- Produces: `public OrgChartNode getFocusedOrgChart(UUID userId)`.
- Produces: `InvalidOrgChartException(String message)` for a present selection whose reporting structure cannot form a complete tree.
- Preserves: `public List<OrgChartNode> getOrgChart()` and `OrgChartNode` unchanged.

- [ ] **Step 1: Write failing service tests for the focused-tree contract**

Add focused tests named:

- `buildsRootSelectionWithItsCompleteDescendantSubtree`
- `wrapsSelectedSubtreeInAncestorsWithoutAncestorSiblingBranches`
- `loadsEachCatalogueOnceForAFocusedTree`
- `throwsUserNotFoundForAnUnknownSelection`
- `rejectsAMissingManagerInsteadOfReturningAPartialTree`
- `rejectsASelectedUserWhoseManagerChainCycles`

The deep-selection fixture must include an unrelated report at two ancestor levels and at least two descendant levels below the selection. Assert exact node IDs and report lists so only the management path and complete selected subtree remain.

- [ ] **Step 2: Run the focused service tests to verify RED**

Run: `./mvnw -Dtest=OrgChartServiceTests test`

Expected: FAIL because `getFocusedOrgChart(UUID)` and `InvalidOrgChartException` do not exist.

- [ ] **Step 3: Implement indexed focused-tree construction**

Implement `getFocusedOrgChart(UUID userId)` inside the existing read-only service transaction. Build deterministic user, report, team, and job-role maps from one load each. Walk the manager chain with a visited set until a null manager, reject a missing manager or repeated ID, recursively build the selected user's descendants with repeat detection, then wrap that subtree from the nearest ancestor to the topmost ancestor with one report per wrapper.

Keep enrichment in one shared private helper used by both full and focused construction; do not change the full-forest rules.

- [ ] **Step 4: Run service tests and refactor while GREEN**

Run: `./mvnw -Dtest=OrgChartServiceTests test`

Expected: all service tests PASS, including the unchanged full-forest test.

- [ ] **Step 5: Commit Task 1**

```bash
git add src/main/java/com/jm/simpleorgchart/orgchart/InvalidOrgChartException.java src/main/java/com/jm/simpleorgchart/orgchart/OrgChartService.java src/test/java/com/jm/simpleorgchart/orgchart/OrgChartServiceTests.java
git commit -m "feat: build focused organisation trees"
```

### Task 2: Focused REST endpoint, errors, and authorization

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/orgchart/OrgChartController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java`
- Modify: `src/test/java/com/jm/simpleorgchart/orgchart/OrgChartControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/orgchart/OrgChartApiComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/auth/SecurityComponentTests.java`

**Interfaces:**
- Consumes: `OrgChartService.getFocusedOrgChart(UUID)`.
- Produces: `GET /api/org-chart/focused/{userId}` → one `OrgChartResponse` JSON object.
- Produces: `409` `ApiError` with code `ORG_CHART_INVALID` for `InvalidOrgChartException`.
- Preserves: malformed UUID → established `400 INVALID_REQUEST`; unknown selected ID → established `404 USER_NOT_FOUND`.

- [ ] **Step 1: Write failing MVC and component tests**

Add tests that assert:

- the controller delegates the path UUID and returns one exact recursive object with sorted roles;
- the focused endpoint has an object at `$`, not a one-element array;
- a deep persisted hierarchy excludes ancestor siblings and includes all selected descendants;
- `InvalidOrgChartException` maps to `409 ORG_CHART_INVALID` and the focused request path;
- malformed UUID maps to `400 INVALID_REQUEST`;
- unknown user maps to `404 USER_NOT_FOUND`;
- a recognized `USER` and `ADMIN` can read, anonymous receives JSON `401`, and an unknown local principal receives JSON `403`.

- [ ] **Step 2: Run focused web tests to verify RED**

Run: `./mvnw -Dtest=OrgChartControllerTests,OrgChartApiComponentTests,SecurityComponentTests test`

Expected: FAIL because the route and exception mapping do not exist.

- [ ] **Step 3: Add the route and stable error mapping**

Add `OrgChartController.getFocusedOrgChart(@PathVariable UUID userId): OrgChartResponse` at `/focused/{userId}` with the same explicit `USER` pre-authorization as the full endpoint. Add a dedicated `ApiExceptionHandler` method returning `409 ORG_CHART_INVALID`; do not expose email, role, or stack details.

- [ ] **Step 4: Run focused backend tests to verify GREEN**

Run: `./mvnw -Dtest=OrgChartServiceTests,OrgChartControllerTests,OrgChartApiComponentTests,SecurityComponentTests test`

Expected: all selected tests PASS.

- [ ] **Step 5: Commit Task 2**

```bash
git add src/main/java/com/jm/simpleorgchart/orgchart/OrgChartController.java src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java src/test/java/com/jm/simpleorgchart/orgchart/OrgChartControllerTests.java src/test/java/com/jm/simpleorgchart/orgchart/OrgChartApiComponentTests.java src/test/java/com/jm/simpleorgchart/auth/SecurityComponentTests.java
git commit -m "feat: expose focused org chart endpoint"
```

### Task 3: Reusable user-search projection and autocomplete foundation

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserSearchResponse.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserApiComponentTests.java`
- Create: `frontend/app/features/users/user-search.ts`
- Create: `frontend/app/features/users/user-search.test.ts`
- Create: `frontend/app/features/users/use-user-search.ts`
- Create: `frontend/app/features/users/use-user-search.test.tsx`
- Create: `frontend/app/features/users/user-search-autocomplete.tsx`
- Create: `frontend/app/features/users/user-search-autocomplete.test.tsx`
- Modify: `frontend/app/features/users/model.ts`
- Modify: `frontend/app/features/users/api.ts`
- Modify: `frontend/app/features/users/api.test.ts`
- Modify: `frontend/app/features/users/manager-search.ts`
- Modify: `frontend/app/features/users/manager-search.test.ts`
- Modify: `frontend/app/features/users/use-manager-search.ts`
- Modify: `frontend/app/features/users/use-manager-search.test.tsx`
- Modify: `frontend/app/features/users/manager-picker.test.tsx`

**Interfaces:**
- Produces backend search JSON fields: `id`, `fullName`, `email`, nullable `jobRoleId`, nullable `jobRoleName`.
- Produces frontend `UserSearchOption = { id: string; fullName: string; email: string; jobRoleId: string | null; jobRoleName: string | null }`.
- Produces `decodeUserSearchOption(value)` and `decodeUserSearchOptions(value)`.
- Produces `UserSearchResult = { status: "success"; users: UserSearchOption[] } | { status: "failure" }` and `searchUsers(request: ApiRequest, query: string): Promise<UserSearchResult>`.
- Produces pure `userSearchIssue(query)`, `userSearchSeed(query)`, and `filterUserSearchOptions(options, query, excludedUserId?)`.
- Produces `useUserSearch({ request, value, onChange }): UserSearchController` and controlled `UserSearchAutocomplete({ disabled, onChange, request, value }): ReactElement`.
- Preserves manager resolution through `getUser`, self-exclusion, and the existing `ManagerPicker` public props.

- [ ] **Step 1: Write failing backend projection tests**

Update the exact search projection size from four to five and assert `jobRoleName` is null without a role and equals the role name when present. Retain assertions that manager, team, and roles are absent.

- [ ] **Step 2: Write failing frontend model, hook, and autocomplete tests**

Cover exact response decoding; three-character request seeding; raw trailing whitespace; case-normalized cache reuse; local narrowing after the seed; leading-space and overlength validation; empty results; retry; stale-response and unmount suppression; duplicate names with email/job-role text; controlled selection; editing selected text clearing the selection; and keyboard selection without implicit form submission.

Retain manager regression tests proving current-manager resolution, edited-user exclusion, explicit clear, and search retry still work.

- [ ] **Step 3: Run focused tests to verify RED**

Run: `./mvnw -Dtest=UserControllerTests,UserApiComponentTests test`

Expected: FAIL because `jobRoleName` is absent.

Run: `cd frontend && npm test -- app/features/users/api.test.ts app/features/users/user-search.test.ts app/features/users/use-user-search.test.tsx app/features/users/user-search-autocomplete.test.tsx app/features/users/manager-search.test.ts app/features/users/use-manager-search.test.tsx app/features/users/manager-picker.test.tsx`

Expected: FAIL because the generic user-search interfaces do not exist.

- [ ] **Step 4: Extend the search projection without breaking manager lookup**

Add `jobRoleName` to `UserSearchResponse.from(User)`. Keep `ManagerOption` and `decodeManagerOption` for `GET /api/users/{id}` resolution. Add separate search-result types and decoders requiring both nullable job-role fields, replace `searchManagers` with `searchUsers`, and adapt `useManagerSearch` by projecting generic search results to its existing option shape.

- [ ] **Step 5: Extract generic search rules and implement the controlled autocomplete**

Move the query rules and filtering into `user-search.ts`; make manager-specific filtering delegate with `editedUserId`. Implement `useUserSearch` with abort plus generation checks and a per-mounted-controller normalized-seed cache. Implement the MUI autocomplete using full name as the label and `email · jobRoleName` as secondary context, with `No job role` for null.

- [ ] **Step 6: Run backend, generic search, and manager regression tests to verify GREEN**

Run the two commands from Step 3.

Expected: all selected tests PASS; no manager-picker interaction or API request changes except the additive response field.

- [ ] **Step 7: Commit Task 3**

```bash
git add src/main/java/com/jm/simpleorgchart/user/UserSearchResponse.java src/test/java/com/jm/simpleorgchart/user/UserControllerTests.java src/test/java/com/jm/simpleorgchart/user/UserApiComponentTests.java frontend/app/features/users/user-search.ts frontend/app/features/users/user-search.test.ts frontend/app/features/users/use-user-search.ts frontend/app/features/users/use-user-search.test.tsx frontend/app/features/users/user-search-autocomplete.tsx frontend/app/features/users/user-search-autocomplete.test.tsx frontend/app/features/users/model.ts frontend/app/features/users/api.ts frontend/app/features/users/api.test.ts frontend/app/features/users/manager-search.ts frontend/app/features/users/manager-search.test.ts frontend/app/features/users/use-manager-search.ts frontend/app/features/users/use-manager-search.test.tsx frontend/app/features/users/manager-picker.test.tsx
git commit -m "refactor: share user autocomplete search"
```

### Task 4: URL-aware org-chart API and request controller

**Files:**
- Modify: `frontend/app/features/org-chart/api.ts`
- Modify: `frontend/app/features/org-chart/api.test.ts`
- Modify: `frontend/app/features/org-chart/use-org-chart.ts`
- Modify: `frontend/app/features/org-chart/use-org-chart.test.tsx`

**Interfaces:**
- Produces: `decodeFocusedUserTree(value: unknown): UserTreeNode | null` using the same recursive node decoder and requiring a real root with `managerId: null`.
- Produces: `loadFocusedOrgChart(request: ApiRequest, userId: string): Promise<LoadOrgChartResult>` returning `roots: [root]` on success.
- Changes: `useOrgChart(focusedUserId: string | null): OrgChartLoadState` chooses the full or focused loader and aborts whenever the committed ID changes.
- Preserves: `loadOrgChart(request)` for the full forest.

- [ ] **Step 1: Write failing API and hook tests**

Add tests that assert:

- a focused object is decoded and exposed as a one-root forest;
- a focused array, root with non-null manager, or malformed nested relationship fails atomically;
- `userId === null` requests only `/api/org-chart`;
- a present ID requests only `/api/org-chart/focused/{encodedId}`;
- changing full → focused → full aborts the previous request and starts a fresh request each time;
- stale focused completion after Reset cannot replace the new full state;
- focused `400`, `404`, `409`, invalid JSON, or malformed response yields the safe error state.

- [ ] **Step 2: Run API and hook tests to verify RED**

Run: `cd frontend && npm test -- app/features/org-chart/api.test.ts app/features/org-chart/use-org-chart.test.tsx`

Expected: FAIL because focused decoding/loading and the parameterized hook do not exist.

- [ ] **Step 3: Share recursive decoding and implement URL-derived loading**

Extract the private recursive decoder without weakening full-forest validation. Encode the path segment with `encodeURIComponent`. Update the hook effect dependency to the focused ID, wrap the session request with one `AbortController`, and ignore completions after abort.

- [ ] **Step 4: Run API and hook tests to verify GREEN**

Run the command from Step 2.

Expected: all selected tests PASS.

- [ ] **Step 5: Commit Task 4**

```bash
git add frontend/app/features/org-chart/api.ts frontend/app/features/org-chart/api.test.ts frontend/app/features/org-chart/use-org-chart.ts frontend/app/features/org-chart/use-org-chart.test.tsx
git commit -m "feat: load focused org charts"
```

### Task 5: Focus-aware graph model and initialization

**Files:**
- Modify: `frontend/app/features/org-chart/model.ts`
- Modify: `frontend/app/features/org-chart/model.test.ts`
- Modify: `frontend/app/features/org-chart/g6-contract.test.ts`
- Modify: `frontend/app/features/org-chart/graph.tsx`
- Modify: `frontend/app/features/org-chart/graph.test.tsx`

**Interfaces:**
- Changes: `flattenOrgChart(roots: UserTreeNode[], focusedUserId?: string | null): OrgChartGraphModel`.
- Changes: `OrgChartGraph({ roots, focusedUserId?, onRenderError }): ReactElement`.
- Guarantees: when focused, the ID occurs exactly once and is reachable; ancestors and focused user are initially expanded; managers strictly below the focused user are initially collapsed; `selectedId` starts as the focus.

- [ ] **Step 1: Write failing pure-model tests**

Add tests named:

- `expandsAncestorsAndFocusedUserWhileCollapsingReportingBranchesBelowFocus`
- `rejectsAMissingFocusedIdentifier`
- `rejectsADuplicateFocusedIdentifier`

Assert the exact collapsed booleans for root, ancestor, focused user, direct-report manager, and deeper manager. Retain all existing full-forest collapse assertions unchanged.

- [ ] **Step 2: Write failing graph lifecycle tests**

Add tests proving the graph initially sends `selected` and `detailed` states for the focused ID below the zoom threshold, applies collapse only below the focus, and reports a render error for an invalid focus. Assert normal click selection and report toggling continue after initialization.

- [ ] **Step 3: Run graph tests to verify RED**

Run: `cd frontend && npm test -- app/features/org-chart/model.test.ts app/features/org-chart/g6-contract.test.ts app/features/org-chart/graph.test.tsx`

Expected: FAIL because focused graph inputs are unsupported.

- [ ] **Step 4: Implement focused path validation and collapse policy**

During flattening, record parent/depth information and identify the unique focus. Full mode retains `depth >= 1` manager collapse. Focused mode leaves all nodes at or above the focus depth expanded and collapses every manager below it, which shows the focused user's direct reports while preserving progressive expansion below them.

Initialize the graph component's `selectedId` from the prop before the first post-render detail-state synchronization. Include `focusedUserId` in effect dependencies and preserve all existing async generation and cleanup guards.

- [ ] **Step 5: Run graph tests to verify GREEN**

Run the command from Step 3.

Expected: all selected tests PASS, including existing full-forest lifecycle tests.

- [ ] **Step 6: Commit Task 5**

```bash
git add frontend/app/features/org-chart/model.ts frontend/app/features/org-chart/model.test.ts frontend/app/features/org-chart/g6-contract.test.ts frontend/app/features/org-chart/graph.tsx frontend/app/features/org-chart/graph.test.tsx
git commit -m "feat: focus org chart graph on a user"
```

### Task 6: Search controls, URL navigation, and reset/error experience

**Files:**
- Create: `frontend/app/features/org-chart/org-chart-search.tsx`
- Create: `frontend/app/features/org-chart/org-chart-search.test.tsx`
- Modify: `frontend/app/features/org-chart/org-chart-page.tsx`
- Modify: `frontend/app/features/org-chart/org-chart-page.test.tsx`

**Interfaces:**
- Produces: `OrgChartSearch({ disabled, onSearch, request, value, onValueChange }): ReactElement`, where `onSearch(option: UserSearchOption): void` is invoked only by explicit submission.
- Consumes: React Router `useSearchParams`, `useSession().request`, `useOrgChart(userId)`, and `OrgChartGraph.focusedUserId`.
- URL action: Search sets `userId` while preserving other parameters and pushes history; Reset search removes only `userId` and pushes history.
- Page action: focused load/decode/render failure replaces graph and accessible hierarchy with an alert and **Reset search** link.

- [ ] **Step 1: Write failing search-control tests**

Assert Search is initially disabled, remains disabled for typed text, enables only after an option is selected, disables while chart navigation is loading, submits the selected ID exactly once, and editing/clearing the selected label disables it again. Assert Enter uses the same explicit submit path and selection alone does not submit.

- [ ] **Step 2: Extend page tests with URL-driven scenarios**

Use `MemoryRouter` initial entries and a small location observer. Add tests for:

- no parameter making one full request;
- direct `?userId=` making only the focused request and passing `focusedUserId` to the graph;
- successful direct focus hydrating the autocomplete value from the returned tree;
- Search preserving an unrelated query parameter and pushing `userId`;
- Back and Forward reloading the corresponding full/focused API;
- focused request and decoder failures replacing the chart and accessible hierarchy;
- focused graph failure using the same focused error;
- locally selected context remaining visible after focused failure;
- **Reset search** removing only `userId`, showing loading, and making a fresh full request before rendering;
- stale focused completion after Reset being ignored;
- successful focused accessibility containing the full focused response, including visually collapsed descendants.

Retain existing full loading, empty, request-error, graph-render-error, and accessible-forest tests.

- [ ] **Step 3: Run search and page tests to verify RED**

Run: `cd frontend && npm test -- app/features/org-chart/org-chart-search.test.tsx app/features/org-chart/org-chart-page.test.tsx`

Expected: FAIL because search controls and URL orchestration do not exist.

- [ ] **Step 4: Implement the search control and canonical URL actions**

Compose the controlled autocomplete with a labelled Search button. In the page, derive `userId` from `useSearchParams`, retain locally chosen option state across a failed focused load, and hydrate it from a successful focused tree by finding the URL ID exactly once. Use copied `URLSearchParams` values so unrelated keys survive.

- [ ] **Step 5: Implement focused page and Reset search states**

Pass `focusedUserId` only for focused loads. Distinguish full-load failure copy from focused failure copy. For a focused request/decoder/graph failure, omit both graph and hidden hierarchy and render the Reset link. Activating Reset clears the selected option, removes `userId`, and lets the URL-derived hook enter loading before the fresh full response.

- [ ] **Step 6: Run focused and complete frontend tests to verify GREEN**

Run: `cd frontend && npm test -- app/features/org-chart/org-chart-search.test.tsx app/features/org-chart/org-chart-page.test.tsx`

Expected: focused tests PASS.

Run: `cd frontend && npm test`

Expected: the complete frontend suite PASS, including manager-picker and existing org-chart behavior.

- [ ] **Step 7: Commit Task 6**

```bash
git add frontend/app/features/org-chart/org-chart-search.tsx frontend/app/features/org-chart/org-chart-search.test.tsx frontend/app/features/org-chart/org-chart-page.tsx frontend/app/features/org-chart/org-chart-page.test.tsx
git commit -m "feat: search and focus the org chart"
```

### Task 7: Documentation and full verification

**Files:**
- Modify: `README.md`
- Modify only if verification exposes a tested defect in files owned by Tasks 1–6.

**Interfaces:**
- Documents: focused endpoint method/path, one-object response, `USER` authorization, `404`/`409` semantics, `userId` URL behavior, and the additive `jobRoleName` search field.
- Produces: no new runtime interface.

- [ ] **Step 1: Update API documentation**

Add the focused endpoint to the Org Chart API section with a concise ancestor-path-plus-subtree example. Update the user-search projection example to include nullable `jobRoleName`. State that `ORG_CHART_INVALID` means a complete focused hierarchy could not be constructed.

- [ ] **Step 2: Audit the diff against the approved specification**

Check every Goal, Non-goal, Builder call, Global Constraint, and Review Focus item. Confirm no migration, dependency, full-endpoint contract change, ancestor sibling, transient URL state, or unrelated app-shell/home edit entered a feature commit.

- [ ] **Step 3: Run frontend verification and production build**

Run: `cd frontend && npm run verify`

Expected: lint, React Router type generation, TypeScript compilation, and all Vitest tests PASS.

Run: `cd frontend && npm run build`

Expected: production build exits 0 without browser-global, route, or G6 bundling errors.

- [ ] **Step 4: Run the complete backend and integrated test suite**

Run: `./mvnw test`

Expected: all Java, PostgreSQL component, security, and Maven-driven frontend verification tests PASS.

- [ ] **Step 5: Inspect dependency, whitespace, and workspace state**

Run: `git diff --check`

Expected: no whitespace errors.

Run: `git status --short`

Expected: only intentional feature work plus the preserved pre-existing modifications to `frontend/app/components/app-shell.tsx`, `frontend/app/components/app-shell.test.tsx`, and `frontend/app/routes/home.test.tsx` are present.

- [ ] **Step 6: Commit documentation or a verification-only correction**

Commit documentation alone:

```bash
git add README.md
git commit -m "docs: describe focused org chart search"
```

If verification exposes a defect, first add a failing regression test, verify RED, make the smallest fix, rerun the affected and full verification commands, and commit only those correction files separately.
