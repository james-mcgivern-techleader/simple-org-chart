# Org Chart Team Search Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a radio-controlled user/team search to the org chart, with a renamed focused-user API and a focused-team API that returns the selected team's induced reporting forest.

**Architecture:** Keep chart construction in `OrgChartService` over one indexed catalogue snapshot. Add an explicit team-search backend matching user-search rules, represent committed frontend focus as a user/team discriminated union, and keep transient radio/input state local until explicit submission writes a mutually exclusive URL parameter.

**Tech Stack:** Java 25, Spring Boot MVC/Security/Data JPA, PostgreSQL, React 19, TypeScript 6, Material UI 9, React Router 7, AntV G6 5, JUnit/MockMvc/Testcontainers, Vitest/Testing Library.

**Spec:** `docs/superpowers/specs/2026-10-24-org-chart-team-search-design.md`

## Global Constraints

- Preserve `GET /api/org-chart` and the existing focused-user tree semantics; rename its path outright to `/api/org-chart/focused-user/{userId}` with no old alias.
- `focused-team` returns an array whose top-level users may retain non-null real `managerId` values; nesting, not `managerId: null`, defines filtered roots.
- User and team autocomplete both use 3–200 UTF-16 code units, reject leading whitespace, preserve trailing whitespace, and perform literal case-insensitive substring matching.
- A radio change preserves visible text, clears the incompatible selection, resets a focused chart to a fresh full chart, and never commits the retained text automatically.
- `userId` and `teamId` are mutually exclusive; both present is an error and starts no chart request.
- Keep React, Material UI, React Router, G6, Spring Boot, JPA, and PostgreSQL versions unchanged; add no dependencies or schema migration.
- Preserve the existing uncommitted team-colour-key changes in `org-chart-page.tsx` and `org-chart-page.test.tsx`.

## Review Focus

- A URL with both `userId` and `teamId` must render a recoverable ambiguity error and make no full or focused chart request; Task 6 adds this page test.
- A radio change during an unresolved focused request must abort/ignore that response, load the full chart, preserve the visible text, and query only the new autocomplete domain; Task 6 adds this race test.
- A selected-team member whose real manager is outside the team must be a top-level response item while retaining that manager's ID; Tasks 2 and 5 pin the backend and decoder contracts.
- A direct link to a known empty team must hydrate the team name, return `200 []`, and show the named empty state rather than an error; Tasks 3 and 6 cover it end to end.
- Search strings containing trailing whitespace, `%`, `_`, `!`, or mixed-case seed reuse must remain literal and must not create stale/cross-mode results; Tasks 1 and 4 cover these inputs.

---

### Task 0: Preserve the completed team colour key baseline

**Files:**
- Existing user changes: `frontend/app/features/org-chart/org-chart-page.tsx`
- Existing user changes: `frontend/app/features/org-chart/org-chart-page.test.tsx`

**Interfaces:**
- Preserves: the approved static, alphabetical, deduplicated team colour key beneath every successfully rendered non-empty chart.
- Protects: Task 6 may edit the same files but must build on this baseline rather than overwrite it.

- [ ] **Step 1: Re-run the existing focused test and inspect the baseline diff**

Run: `cd frontend && PATH="../target/node:$PATH" npm test -- app/features/org-chart/org-chart-page.test.tsx`

Expected: all page tests PASS, including `shows an alphabetical team colour key beneath the chart without duplicate teams`.

Run: `git diff -- frontend/app/features/org-chart/org-chart-page.tsx frontend/app/features/org-chart/org-chart-page.test.tsx`

Expected: only the already approved colour-key implementation and test are present.

- [ ] **Step 2: Commit the completed baseline separately**

```bash
git add frontend/app/features/org-chart/org-chart-page.tsx frontend/app/features/org-chart/org-chart-page.test.tsx
git commit -m "feat: add team colour key to org chart"
```

### Task 1: Team search API

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/team/TeamSearchQuery.java`
- Create: `src/test/java/com/jm/simpleorgchart/team/TeamSearchQueryTests.java`
- Modify: `src/main/java/com/jm/simpleorgchart/team/TeamRepository.java`
- Modify: `src/main/java/com/jm/simpleorgchart/team/TeamService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/team/TeamController.java`
- Modify: `src/test/java/com/jm/simpleorgchart/team/TeamRepositoryTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/team/TeamControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/team/TeamApiComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/auth/SecurityComponentTests.java`

**Interfaces:**
- Produces: `TeamSearchQuery.of(String): TeamSearchQuery`, `value(): String`, and package-private `escapedLikeValue(): String`.
- Produces: `TeamRepository.searchByName(String escapedQuery): List<Team>`.
- Produces: `TeamService.search(TeamSearchQuery query): List<Team>`.
- Produces: `GET /api/teams/search?query=...` → `List<TeamResponse>` ordered by lowercased name then ID and authorized for local `USER`.

- [ ] **Step 1: Write failing query-value tests**

Add tests named `acceptsThreeToTwoHundredCharactersWithoutTrimming` and `rejectsNullShortLongLeadingAndAllWhitespaceQueries`. Assert `"Li "` is preserved and `"A%_! "` escapes to `"A!%!_!! "`; reject null, two characters, 201 characters, leading whitespace, and all-whitespace input.

- [ ] **Step 2: Run query tests to verify RED**

Run: `./mvnw -Dtest=TeamSearchQueryTests test`

Expected: FAIL because `TeamSearchQuery` does not exist.

- [ ] **Step 3: Implement `TeamSearchQuery`**

Mirror the public validation contract and literal SQL-LIKE escaping of `UserSearchQuery` without trimming or normalizing the stored raw value.

- [ ] **Step 4: Write failing repository, controller, component, and security tests**

Add tests proving case-insensitive contains matching; literal `%`, `_`, and `!`; deterministic `LOWER(name), id` order; the exact three-field response; empty results; invalid/missing query → `400 INVALID_REQUEST`; and `USER`/`ADMIN` success with anonymous `401` and unknown local principal `403`.

- [ ] **Step 5: Run focused backend tests to verify RED**

Run: `./mvnw -Dtest='TeamRepositoryTests,TeamControllerTests,TeamApiComponentTests,SecurityComponentTests' test`

Expected: FAIL because the search repository method, service method, and route do not exist.

- [ ] **Step 6: Implement the repository, service, and controller search path**

Place `@GetMapping("/search")` before conceptual UUID lookup, apply the same explicit `USER` authorization expression as user search, and use one escaped JPA query with `ORDER BY LOWER(t.name), t.id`.

- [ ] **Step 7: Run focused team-search tests to verify GREEN**

Run: `./mvnw -Dtest='TeamSearchQueryTests,TeamRepositoryTests,TeamControllerTests,TeamApiComponentTests,SecurityComponentTests' test`

Expected: all selected tests PASS.

- [ ] **Step 8: Commit Task 1**

```bash
git add src/main/java/com/jm/simpleorgchart/team src/test/java/com/jm/simpleorgchart/team src/test/java/com/jm/simpleorgchart/auth/SecurityComponentTests.java
git commit -m "feat: add team autocomplete search API"
```

### Task 2: Focused-team forest construction

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/orgchart/OrgChartService.java`
- Modify: `src/test/java/com/jm/simpleorgchart/orgchart/OrgChartServiceTests.java`

**Interfaces:**
- Consumes: `TeamService.list()` for a deterministic team catalogue and `TeamNotFoundException(UUID)` for an unknown selection.
- Produces: `OrgChartService.getFocusedTeamOrgChart(UUID teamId): List<OrgChartNode>`.
- Guarantees: every selected member appears once; only immediate same-team manager edges are nested; real `managerId` values remain unchanged; known empty team returns `List.of()`.

- [ ] **Step 1: Write failing induced-forest service tests**

Add tests named:

- `buildsInducedTeamForestWithOnlyImmediateSameTeamEdges`
- `keepsSeparatedTeamMembersAsRootsWithTheirRealManagerIds`
- `returnsEmptyForestForKnownTeamWithoutMembers`
- `throwsTeamNotFoundForUnknownSelection`
- `loadsEachCatalogueOnceForAFocusedTeamForest`

Use `Alice(A) → Bob(B) → Carol(A)` plus an adjacent `Alice(A) → Dana(A)` branch. Assert roots are Alice and Carol, Dana is nested under Alice, Bob is absent, and Carol's user still names Bob as manager.

- [ ] **Step 2: Write failing invalid-graph tests**

Add exact failure tests for duplicate user IDs, missing manager IDs, a self-cycle, a multi-user same-team cycle, a cross-team cycle, and a disconnected cycle outside the selected team. Add a valid fixture where siblings share one manager to prove a previously validated manager is not mistaken for a cycle. Each malformed graph must throw `InvalidOrgChartException` rather than return a plausible partial forest.

- [ ] **Step 3: Run service tests to verify RED**

Run: `./mvnw -Dtest=OrgChartServiceTests test`

Expected: FAIL because `getFocusedTeamOrgChart(UUID)` does not exist.

- [ ] **Step 4: Implement indexed team-forest construction**

Build duplicate-rejecting user/team/job-role indexes once and resolve the team from the team index. Validate the complete loaded reporting graph with an iterative `Map<UUID, VisitState>` whose states are `VISITING` and `VALIDATED` (absence means unseen): for each unseen user, follow `managerId` values while marking and recording the current path; reject a missing manager; reject encountering `VISITING`; stop at null or `VALIDATED`; then mark the recorded path `VALIDATED`. This is `O(users)` time and memory and is stack-safe. Only after validation, build selected-only children by immediate manager ID and recursively enrich roots in catalogue order. Do not rewrite entity fields or reconnect across omitted users.

- [ ] **Step 5: Run service tests and refactor while GREEN**

Run: `./mvnw -Dtest=OrgChartServiceTests test`

Expected: all full, focused-user, and focused-team service tests PASS.

- [ ] **Step 6: Commit Task 2**

```bash
git add src/main/java/com/jm/simpleorgchart/orgchart/OrgChartService.java src/test/java/com/jm/simpleorgchart/orgchart/OrgChartServiceTests.java
git commit -m "feat: build focused team forests"
```

### Task 3: Focused REST contracts and endpoint rename

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/orgchart/OrgChartController.java`
- Modify: `src/test/java/com/jm/simpleorgchart/orgchart/OrgChartControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/orgchart/OrgChartApiComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/auth/SecurityComponentTests.java`

**Interfaces:**
- Consumes: `getFocusedOrgChart(UUID)` and `getFocusedTeamOrgChart(UUID)`.
- Produces: `GET /api/org-chart/focused-user/{userId}` → one `OrgChartResponse`.
- Produces: `GET /api/org-chart/focused-team/{teamId}` → `List<OrgChartResponse>`.
- Removes: `/api/org-chart/focused/{userId}`.

- [ ] **Step 1: Write failing MVC contract tests**

Rename focused-user test requests and assert the old mapping is absent. Add a focused-team controller test with two roots, one retaining a non-null omitted-manager ID, exact recursive fields, and service delegation. Add malformed team UUID, unknown team `404 TEAM_NOT_FOUND`, and invalid chart `409 ORG_CHART_INVALID` path assertions.

- [ ] **Step 2: Write failing component and authorization tests**

Persist the Alice/Bob/Carol/Dana fixture and a known empty team. Assert the exact induced forest, `200 []` for the empty team, old focused path absence, `USER` and `ADMIN` access to both focused routes, anonymous JSON `401`, and unknown local principal JSON `403`.

- [ ] **Step 3: Run REST tests to verify RED**

Run: `./mvnw -Dtest='OrgChartControllerTests,OrgChartApiComponentTests,SecurityComponentTests' test`

Expected: FAIL on the new paths and old route removal.

- [ ] **Step 4: Replace the mapping and expose focused-team**

Rename the user method mapping to `/focused-user/{userId}` and add `/focused-team/{teamId}`. Apply the identical explicit local-`USER` authorization to both and map every node through `OrgChartResponse.from`.

- [ ] **Step 5: Run focused REST tests to verify GREEN**

Run: `./mvnw -Dtest='OrgChartServiceTests,OrgChartControllerTests,OrgChartApiComponentTests,SecurityComponentTests' test`

Expected: all selected tests PASS.

- [ ] **Step 6: Commit Task 3**

```bash
git add src/main/java/com/jm/simpleorgchart/orgchart/OrgChartController.java src/test/java/com/jm/simpleorgchart/orgchart/OrgChartControllerTests.java src/test/java/com/jm/simpleorgchart/orgchart/OrgChartApiComponentTests.java src/test/java/com/jm/simpleorgchart/auth/SecurityComponentTests.java
git commit -m "feat: expose focused user and team chart APIs"
```

### Task 4: Team autocomplete client and controller

**Files:**
- Create: `frontend/app/features/search/search-query.ts`
- Create: `frontend/app/features/search/search-query.test.ts`
- Create: `frontend/app/features/teams/team-search.ts`
- Create: `frontend/app/features/teams/team-search.test.ts`
- Create: `frontend/app/features/teams/use-team-search.ts`
- Create: `frontend/app/features/teams/use-team-search.test.tsx`
- Create: `frontend/app/features/teams/team-search-autocomplete.tsx`
- Create: `frontend/app/features/teams/team-search-autocomplete.test.tsx`
- Modify: `frontend/app/features/users/user-search.ts`
- Modify: `frontend/app/features/users/use-user-search.ts`
- Modify: `frontend/app/features/users/user-search-autocomplete.tsx`
- Modify: `frontend/app/features/users/user-search.test.ts`
- Modify: `frontend/app/features/users/use-user-search.test.tsx`
- Modify: `frontend/app/features/users/user-search-autocomplete.test.tsx`
- Modify: `frontend/app/features/teams/api.ts`
- Modify: `frontend/app/features/teams/api.test.ts`
- Modify: `frontend/app/features/teams/model.ts`
- Modify: `frontend/app/features/teams/model.test.ts`

**Interfaces:**
- Produces: shared `searchIssue(query)` and `searchSeed(query)` with the existing user rules; `user-search.ts` retains its public wrapper names.
- Produces: `TeamSearchOption = Team` and `filterTeamSearchOptions(options, query)`.
- Produces: `searchTeams(request, query)` and `getTeam(request, id)` result unions in `teams/api.ts`.
- Produces: `useTeamSearch({ request, value, onChange, initialInputValue?, onInputValueChange? })` matching user-controller semantics.
- Changes compatibly: user autocomplete/controller accept optional `initialInputValue` and `onInputValueChange` so the org-chart wrapper can transfer visible text across mode remounts; existing callers need no new props.

- [ ] **Step 1: Write failing shared-rule and team API tests**

Assert shared validation is byte-for-byte compatible with current user tests. Assert `searchTeams` sends the exact raw query to `/api/teams/search`, atomically decodes `id/name/colour`, `getTeam` encodes its path ID, and anonymous/non-OK/invalid JSON/malformed payloads return safe failures.

- [ ] **Step 2: Run rule and API tests to verify RED**

Run: `cd frontend && PATH="../target/node:$PATH" npm test -- app/features/search/search-query.test.ts app/features/teams/api.test.ts app/features/users/user-search.test.ts`

Expected: FAIL because shared rules and team search calls do not exist.

- [ ] **Step 3: Extract only the shared query rules and implement team API functions**

Keep domain-specific filtering in the user/team modules. Preserve the existing exported user function names through delegation so manager and user autocomplete callers do not change.

- [ ] **Step 4: Write failing team controller and autocomplete tests**

Cover 0–2 character suppression, raw three-character request, trailing whitespace, mixed-case cache reuse, local narrowing, empty results, validation, retry, stale response, unmount cancellation, controlled selection, editing selection, colour swatch rendering, and Enter selection without implicit submit. Add user regression tests for optional initial text and input-change reporting.

- [ ] **Step 5: Run controller tests to verify RED**

Run: `cd frontend && PATH="../target/node:$PATH" npm test -- app/features/teams/use-team-search.test.tsx app/features/teams/team-search-autocomplete.test.tsx app/features/users/use-user-search.test.tsx app/features/users/user-search-autocomplete.test.tsx`

Expected: FAIL because the team controller/autocomplete and transferable input props do not exist.

- [ ] **Step 6: Implement explicit team controller and autocomplete**

Follow the existing user controller's abort, generation, normalized-seed cache, retry, and controlled-selection structure. Show team name plus an accessible colour swatch; do not introduce a generic autocomplete framework.

- [ ] **Step 7: Run complete autocomplete regressions to verify GREEN**

Run: `cd frontend && PATH="../target/node:$PATH" npm test -- app/features/search app/features/teams app/features/users/user-search.test.ts app/features/users/use-user-search.test.tsx app/features/users/user-search-autocomplete.test.tsx app/features/users/use-manager-search.test.tsx app/features/users/manager-picker.test.tsx`

Expected: all selected tests PASS.

- [ ] **Step 8: Commit Task 4**

```bash
git add frontend/app/features/search frontend/app/features/teams frontend/app/features/users/user-search.ts frontend/app/features/users/use-user-search.ts frontend/app/features/users/user-search-autocomplete.tsx frontend/app/features/users/user-search.test.ts frontend/app/features/users/use-user-search.test.tsx frontend/app/features/users/user-search-autocomplete.test.tsx
git commit -m "feat: add team autocomplete controls"
```

### Task 5: Discriminated org-chart loading

**Files:**
- Modify: `frontend/app/features/org-chart/model.ts`
- Modify: `frontend/app/features/org-chart/api.ts`
- Modify: `frontend/app/features/org-chart/api.test.ts`
- Modify: `frontend/app/features/org-chart/use-org-chart.ts`
- Modify: `frontend/app/features/org-chart/use-org-chart.test.tsx`

**Interfaces:**
- Produces in `model.ts`: `OrgChartFocus = { kind: "user"; id: string } | { kind: "team"; id: string } | null`.
- Produces: `decodeFocusedTeamForest(value): UserTreeNode[] | null`, allowing non-null top-level manager IDs while enforcing nested manager relationships and globally unique returned IDs.
- Produces: `loadFocusedUserOrgChart(request, userId)` using `/focused-user/` and `loadFocusedTeamOrgChart(request, teamId)` using `/focused-team/`.
- Changes: `OrgChartLoadState` gains `{ status: "idle" }`; `useOrgChart(focus: OrgChartFocus, reloadGeneration?: number, enabled?: boolean): OrgChartLoadState`; `enabled === false` aborts/starts no request and returns idle for the page's ambiguity branch.

- [ ] **Step 1: Write failing decoder and loader tests**

Rename the focused-user path assertion. Add a team forest whose root has an external `managerId`; assert it decodes. Reject an object instead of an array, malformed nested relationship, duplicate ID across roots, duplicate descendant, and malformed node. Assert encoded request paths and safe failures for `400`, `404`, `409`, invalid JSON, and rejection.

- [ ] **Step 2: Run API tests to verify RED**

Run: `cd frontend && PATH="../target/node:$PATH" npm test -- app/features/org-chart/api.test.ts`

Expected: FAIL on the renamed loader and new team decoder/loader.

- [ ] **Step 3: Implement shape-specific decoders and loaders**

Share one recursive node decoder with a request-wide seen-ID set. Keep full and focused-user root rules strict; only focused-team permits a non-null top-level manager.

- [ ] **Step 4: Write failing focus-state hook tests**

Test null/user/team routing, same-focus retry generation, full→user→team→full aborts, stale completion suppression, disabled ambiguity mode making no request, and each response shape's error transition.

- [ ] **Step 5: Run hook tests to verify RED**

Run: `cd frontend && PATH="../target/node:$PATH" npm test -- app/features/org-chart/use-org-chart.test.tsx`

Expected: FAIL because the hook still accepts only a nullable user ID.

- [ ] **Step 6: Implement discriminated focus loading**

Key request state by `focus.kind`, `focus.id`, generation, and enabled state. Preserve immediate loading on committed changes, abort old requests, and ignore all completion after abort.

- [ ] **Step 7: Run API and hook tests to verify GREEN**

Run: `cd frontend && PATH="../target/node:$PATH" npm test -- app/features/org-chart/api.test.ts app/features/org-chart/use-org-chart.test.tsx`

Expected: all selected tests PASS.

- [ ] **Step 8: Commit Task 5**

```bash
git add frontend/app/features/org-chart/model.ts frontend/app/features/org-chart/api.ts frontend/app/features/org-chart/api.test.ts frontend/app/features/org-chart/use-org-chart.ts frontend/app/features/org-chart/use-org-chart.test.tsx
git commit -m "feat: load user and team chart focus"
```

### Task 6: Radio search orchestration, URLs, and page states

**Files:**
- Modify: `frontend/app/features/org-chart/org-chart-search.tsx`
- Modify: `frontend/app/features/org-chart/org-chart-search.test.tsx`
- Modify: `frontend/app/features/org-chart/org-chart-page.tsx`
- Modify: `frontend/app/features/org-chart/org-chart-page.test.tsx`

**Interfaces:**
- Produces: `OrgChartSearchMode = "user" | "team"`.
- Produces: `OrgChartSearchSelection = { kind: "user"; option: UserSearchOption } | { kind: "team"; option: TeamSearchOption }`.
- Changes: `OrgChartSearch` receives controlled `mode`, `value`, `onModeChange`, `onValueChange`, and `onSearch`; it owns the transferable raw text and composes the appropriate autocomplete.
- Consumes: `OrgChartFocus`, `useOrgChart`, `getTeam`, React Router search params, and the existing graph/accessible hierarchy/team colour key.

- [ ] **Step 1: Write failing search-control tests**

Assert an accessible radio group defaults to User; each mode renders the correct labelled combobox; selected suggestions alone do not submit; Search accepts only a same-mode selection; and switching with raw or selected text preserves that visible label, clears selection, reruns only the new domain search, and calls `onModeChange` once.

- [ ] **Step 2: Run search-control tests to verify RED**

Run: `cd frontend && PATH="../target/node:$PATH" npm test -- app/features/org-chart/org-chart-search.test.tsx`

Expected: FAIL because radio and team-mode props do not exist.

- [ ] **Step 3: Implement the dual-mode search control**

Use MUI `RadioGroup`/`FormControlLabel`. Before changing mode capture the current selected label or raw text, clear the discriminated selection, remount the new autocomplete with that initial text, and leave chart submission explicit.

- [ ] **Step 4: Add failing page URL and navigation tests**

Cover:

- no focus → User mode plus one full request;
- direct `userId` → User mode and only focused-user request;
- direct `teamId` → Team mode, team hydration, and only focused-team chart request;
- both parameters → ambiguity alert, no chart request, Reset preserving unrelated parameters;
- user/team submission deleting the other focus parameter and pushing history;
- radio change deleting both focus parameters, preserving unrelated parameters, and loading a fresh full chart;
- radio change during pending focus aborting/ignoring stale completion while retained text starts only the new autocomplete search;
- Back/Forward across full, user, and team states;
- same selected user/team resubmission after failure starting a fresh request.

- [ ] **Step 5: Add failing team result and recovery tests**

Assert exact separate roots for Alice and Carol, Carol's non-null manager ID in the hidden hierarchy, no focused user passed to G6, team colour key regression, named empty-team state with Reset, focused-team request/decode/render failures, direct hydration failure, and ordinary Reset retaining the valid current radio mode.

- [ ] **Step 6: Run page tests to verify RED**

Run: `cd frontend && PATH="../target/node:$PATH" npm test -- app/features/org-chart/org-chart-search.test.tsx app/features/org-chart/org-chart-page.test.tsx`

Expected: FAIL because the page only understands `userId` and user selection.

- [ ] **Step 7: Implement URL parsing and controlled page state**

Parse both parameters before starting the hook. Model local mode/selection by discriminated unions, canonicalize valid UUID case as today, retain malformed raw IDs for backend validation, and use copied `URLSearchParams` for every push. Pass `enabled=false` for ambiguity so no chart request starts.

- [ ] **Step 8: Implement switching, team hydration, and page states**

On radio change remove both focus parameters and reset focused chart state before accepting new search input. Resolve direct team display through encoded `GET /api/teams/{id}` with abort/stale guards. Keep graph focus only for user mode; render the team forest and accessible hierarchy unchanged; preserve the existing colour key code.

- [ ] **Step 9: Run focused page tests to verify GREEN**

Run: `cd frontend && PATH="../target/node:$PATH" npm test -- app/features/org-chart/org-chart-search.test.tsx app/features/org-chart/org-chart-page.test.tsx`

Expected: all selected tests PASS.

- [ ] **Step 10: Run complete frontend regressions**

Run: `cd frontend && PATH="../target/node:$PATH" npm run verify`

Expected: lint, typecheck, and every Vitest file PASS.

- [ ] **Step 11: Commit Task 6**

```bash
git add frontend/app/features/org-chart frontend/app/features/teams frontend/app/features/users/use-user-search.ts frontend/app/features/users/user-search-autocomplete.tsx
git commit -m "feat: search org chart by user or team"
```

### Task 7: Documentation and full verification

**Files:**
- Modify: `README.md`
- Verify: all files changed by Tasks 1–6

**Interfaces:**
- Documents: `/focused-user/{userId}`, `/focused-team/{teamId}`, `/api/teams/search`, filtered-root `managerId` semantics, errors, authorization, and `userId`/`teamId` URL behaviour.

- [ ] **Step 1: Update API and UI documentation**

Replace every old focused path. Add request/response examples showing Alice and Carol as separate roots with Carol's real manager ID, known-empty `[]`, team-search query rules, mutually exclusive browser parameters, radio reset behaviour, and backend/frontend co-deployment for the breaking route rename.

- [ ] **Step 2: Run stale-reference and diff checks**

Run: `rg -n '/api/org-chart/focused/' README.md src frontend || true`

Expected: no product, test, or README reference to the removed route. Historical design documents remain historical and are not rewritten.

Run: `git diff --check`

Expected: exit 0 with no whitespace errors.

- [ ] **Step 3: Run the complete backend suite**

Run: `./mvnw test`

Expected: BUILD SUCCESS with zero test failures/errors.

- [ ] **Step 4: Run complete frontend verification and production build**

Run: `cd frontend && PATH="../target/node:$PATH" npm run verify && PATH="../target/node:$PATH" npm run build`

Expected: lint, typecheck, all Vitest tests, and the production React Router build PASS.

- [ ] **Step 5: Review requirements against the approved spec**

Confirm the endpoint rename is complete, team forest membership/edges/manager IDs match the examples, radio switching resets and requeries correctly, ambiguous URLs make no chart request, empty teams are named, accessibility remains intact, and no dynamic expansion was added.

- [ ] **Step 6: Commit Task 7**

```bash
git add README.md docs/superpowers/specs/2026-10-24-org-chart-team-search-design.md docs/superpowers/plans/2026-10-24-org-chart-team-search.md
git commit -m "docs: describe org chart team search"
```
