# Progressive Org Chart Loading Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Serve a shallow default org chart and load each deeper reporting level when “Show reports” is selected.

**Architecture:** Spring Data supplies deterministic root/direct-report queries and grouped report counts; `OrgChartService` composes enriched shallow nodes behind two org-chart endpoints. The React API layer validates `reportCount`, while the G6 graph fetches, validates, merges, and caches missing child nodes before using its existing expansion flow.

**Tech Stack:** Java 25, Spring Boot 4, Spring MVC/Security/Data JPA, JUnit 5/Mockito/Testcontainers, React 19, TypeScript 6, Vitest, AntV G6 5.

**Spec:** `docs/superpowers/specs/2026-10-24-progressive-org-chart-loading-design.md`

## Global Constraints

- Preserve the current focused-user and focused-team behavior.
- Preserve all existing uncommitted changes in `frontend/app/features/org-chart/`.
- Both new endpoints require the existing `USER` authorization rule.
- `GET /api/org-chart/managers/{managerId}/reports` returns `404 USER_NOT_FOUND` for an unknown manager, `400 INVALID_REQUEST` for a malformed UUID, and `200 []` for a known leaf manager.
- A mounted default graph fetches a manager's direct reports at most once after a successful response; focused graphs remain fully hydrated and make no dynamic report request.

## Review Focus

- A child whose descendants are not loaded must still render “Show N reports”; covered by model and graph-node tests in Task 2.
- A stale `reportCount` must not introduce duplicate graph nodes or leave the control permanently loading; covered by merge and graph tests in Task 3.
- An unknown manager and a known leaf manager must remain distinguishable as `404` versus `200 []`; covered by service/controller/component tests in Task 1.
- Rapid clicks on different managers must remain serialized and must not issue duplicate requests for the same manager; covered by graph tests in Task 3.
- A request completing after unmount must not mutate or reveal the destroyed graph; covered by graph cleanup tests in Task 3.

---

### Task 1: Shallow and direct-report backend APIs

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserRepository.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgchart/OrgChartNode.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgchart/OrgChartResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgchart/OrgChartService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgchart/OrgChartController.java`
- Test: `src/test/java/com/jm/simpleorgchart/user/UserRepositoryTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/user/UserServiceTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgchart/OrgChartServiceTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgchart/OrgChartControllerTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgchart/OrgChartApiComponentTests.java`

**Interfaces:**
- Produces: `List<OrgChartNode> OrgChartService.getDefaultOrgChart()`.
- Produces: `List<OrgChartNode> OrgChartService.findUsersByManagerId(UUID managerId)`.
- Produces: `GET /api/org-chart/default` and `GET /api/org-chart/managers/{managerId}/reports`.
- Produces: `OrgChartResponse.reportCount`, the total number of direct reports independently of the embedded `reports` list.

- [ ] **Step 1: Write failing repository and user-service tests**

Add tests proving deterministic root/direct-report lookup, grouped direct-report counts for a set of visible user IDs, and manager existence validation before returning direct reports.

- [ ] **Step 2: Run the new data-access tests and verify RED**

Run: `./mvnw -Dtest='UserRepositoryTests,UserServiceTests' test`

Expected: compilation or assertion failures because the query/service methods do not exist.

- [ ] **Step 3: Implement the minimal repository and user-service queries**

Add explicit ordered queries for roots and users by manager plus one grouped count query for a supplied set of manager IDs. Keep the grouped projection internal to the user package and expose domain-oriented service methods without moving org-chart composition into `UserService`.

- [ ] **Step 4: Run the data-access tests and verify GREEN**

Run: `./mvnw -Dtest='UserRepositoryTests,UserServiceTests' test`

Expected: PASS.

- [ ] **Step 5: Write failing org-chart service tests**

Add tests proving:

- `getDefaultOrgChart()` returns all roots, embeds exactly their direct reports, leaves grandchildren unembedded, and reports accurate counts for every returned node.
- `findUsersByManagerId(UUID)` returns enriched direct reports with empty embedded `reports` and accurate `reportCount` values.
- An unknown manager throws `UserNotFoundException`; a known leaf returns an empty list.
- Existing full/focused tree methods serialize counts equal to their direct child totals.

- [ ] **Step 6: Run the service tests and verify RED**

Run: `./mvnw -Dtest=OrgChartServiceTests test`

Expected: compilation or assertion failures for the missing methods/count field.

- [ ] **Step 7: Implement shallow composition and report counts**

Extend `OrgChartNode` and `OrgChartResponse` with `reportCount`. Implement shallow node construction using the ordered user queries and grouped counts, while retaining recursive construction for existing full/focused endpoints.

- [ ] **Step 8: Run the service tests and verify GREEN**

Run: `./mvnw -Dtest=OrgChartServiceTests test`

Expected: PASS.

- [ ] **Step 9: Write failing controller and component tests**

Test exact ten-field response shapes, one-level default depth, direct-report responses, USER authorization, malformed IDs, `USER_NOT_FOUND`, and the known-leaf empty response.

- [ ] **Step 10: Run the HTTP tests and verify RED**

Run: `./mvnw -Dtest='OrgChartControllerTests,OrgChartApiComponentTests' test`

Expected: 404/compilation failures because the new routes are absent and existing responses lack `reportCount`.

- [ ] **Step 11: Add `getDefaultOrgChart` and `findUsersByManagerId` controller methods**

Map the exact routes from the approved design, use the existing USER-role expression, convert nodes with `OrgChartResponse.from`, and rely on the established exception handler for UUID and missing-user errors.

- [ ] **Step 12: Run all backend tests for this task**

Run: `./mvnw test`

Expected: PASS.

### Task 2: Frontend shallow-response contract

**Files:**
- Modify: `frontend/app/features/org-chart/model.ts`
- Modify: `frontend/app/features/org-chart/model.test.ts`
- Modify: `frontend/app/features/org-chart/api.ts`
- Modify: `frontend/app/features/org-chart/api.test.ts`
- Modify: `frontend/app/features/org-chart/use-org-chart.ts`
- Modify: `frontend/app/features/org-chart/use-org-chart.test.tsx`
- Modify: `frontend/app/features/org-chart/graph-node.test.ts`

**Interfaces:**
- Consumes: backend `OrgChartResponse.reportCount` and the two new routes from Task 1.
- Produces: `UserTreeNode.reportCount: number`.
- Produces: `loadReportsByManagerId(request: ApiRequest, managerId: string, signal?: AbortSignal): Promise<LoadOrgChartResult>`.
- Produces: default `loadOrgChart` calling `/api/org-chart/default`.

- [ ] **Step 1: Write failing decoder and loader tests**

Add tests that require a non-negative integer `reportCount`, reject a count smaller than embedded reports, accept shallow children with positive counts and no embedded reports, call `/api/org-chart/default`, encode manager IDs, accept `200 []`, and convert request/HTTP/JSON/shape failures into `{ status: "failure" }`.

- [ ] **Step 2: Run API tests and verify RED**

Run: `cd frontend && npm test -- app/features/org-chart/api.test.ts`

Expected: failures because `reportCount`, the default path, and the direct-report loader are absent.

- [ ] **Step 3: Implement the frontend API contract**

Add `reportCount` to the decoder/model and implement a direct-report forest decoder that requires every returned node's `managerId` to equal the requested manager and every returned node's embedded `reports` to be empty.

- [ ] **Step 4: Run API tests and verify GREEN**

Run: `cd frontend && npm test -- app/features/org-chart/api.test.ts`

Expected: PASS.

- [ ] **Step 5: Write failing hook/model/node tests**

Update fixtures to carry `reportCount`; assert the default hook uses `/api/org-chart/default`; assert `flattenOrgChart` derives the affordance count and initial collapsed state from `reportCount`, not from the currently loaded child array; retain the existing team `initialExpansion="all"` behavior from the uncommitted work.

- [ ] **Step 6: Run the focused frontend tests and verify RED**

Run: `cd frontend && npm test -- app/features/org-chart/model.test.ts app/features/org-chart/graph-node.test.ts app/features/org-chart/use-org-chart.test.tsx`

Expected: failures where the graph currently derives counts/collapse state from `reports.length` and the hook still calls `/api/org-chart`.

- [ ] **Step 7: Implement count-aware graph modeling and the new default path**

Use `UserTreeNode.reportCount` for `OrgChartEmployeeNodeData.reportCount` and progressive collapse decisions, leaving loaded child IDs derived from `reports`. Update the hook expectation through the changed API loader.

- [ ] **Step 8: Run the focused frontend tests and verify GREEN**

Run: `cd frontend && npm test -- app/features/org-chart/model.test.ts app/features/org-chart/graph-node.test.ts app/features/org-chart/use-org-chart.test.tsx`

Expected: PASS.

### Task 3: Fetch and merge reports on expansion

**Files:**
- Modify: `frontend/app/features/org-chart/model.ts`
- Modify: `frontend/app/features/org-chart/model.test.ts`
- Modify: `frontend/app/features/org-chart/graph.tsx`
- Modify: `frontend/app/features/org-chart/graph.test.tsx`
- Modify: `frontend/app/features/org-chart/org-chart-page.tsx`
- Modify: `frontend/app/features/org-chart/org-chart-page.test.tsx`

**Interfaces:**
- Consumes: `loadReportsByManagerId` and `UserTreeNode.reportCount` from Task 2.
- Produces: pure `mergeDirectReports(model, managerId, reports)` behavior that adds validated child nodes/edges exactly once and updates the manager's loaded children.
- Produces: `OrgChartGraph.loadReports?: (managerId: string, signal: AbortSignal) => Promise<LoadOrgChartResult>`; omitted for focused user/team graphs.

- [ ] **Step 1: Write failing pure merge tests**

Test successful insertion with inherited depth and correct edges, an empty result after a stale positive count, duplicate IDs, a missing manager, mismatched `managerId`, and a second merge of the same manager.

- [ ] **Step 2: Run model tests and verify RED**

Run: `cd frontend && npm test -- app/features/org-chart/model.test.ts`

Expected: compilation failure because `mergeDirectReports` does not exist.

- [ ] **Step 3: Implement the immutable graph-model merge**

Return a new graph model, update the manager's `children` and effective `reportCount` from the successful response, create child nodes collapsed when their own count is positive, and reject graph-contract violations before mutating G6 state.

- [ ] **Step 4: Run model tests and verify GREEN**

Run: `cd frontend && npm test -- app/features/org-chart/model.test.ts`

Expected: PASS.

- [ ] **Step 5: Write failing graph interaction tests**

Extend `FakeGraph` only with the G6 data/draw calls used by production. Add tests proving first expansion loads and merges children before reveal, collapse/re-expansion does not refetch, successful empty results remove the stale affordance, request/decoding failures call `onRenderError`, rapid operations remain serialized, and cleanup aborts/ignores an in-flight request.

- [ ] **Step 6: Run graph tests and verify RED**

Run: `cd frontend && npm test -- app/features/org-chart/graph.test.tsx`

Expected: failures because expansion currently assumes every child already exists.

- [ ] **Step 7: Implement dynamic expansion in `OrgChartGraph`**

On expansion, compare loaded child IDs with `reportCount`; when incomplete, call `loadReports`, merge the validated model, update G6 data, draw/layout, then expand and synchronize visibility. Cache successful loads by the merged child state, keep the viewport hidden during the operation, preserve generation guards, and abort outstanding loading on cleanup.

- [ ] **Step 8: Run graph tests and verify GREEN**

Run: `cd frontend && npm test -- app/features/org-chart/graph.test.tsx`

Expected: PASS.

- [ ] **Step 9: Write failing page wiring tests**

Assert that only the default view supplies the encoded manager loader to `OrgChartGraph`; focused user and focused team views keep their current fully hydrated behavior and `initialExpansion` values.

- [ ] **Step 10: Run page tests and verify RED**

Run: `cd frontend && npm test -- app/features/org-chart/org-chart-page.test.tsx`

Expected: failure because no report loader is wired.

- [ ] **Step 11: Wire the authenticated direct-report loader**

Create a stable callback around the page's authenticated `request`, pass it only for `focus === null`, and retain the existing graph error path so expansion failures produce the current safe visual-chart error state.

- [ ] **Step 12: Run the complete frontend verification**

Run: `cd frontend && npm run verify`

Expected: lint, typecheck, and all Vitest tests PASS.

### Task 4: Whole-change verification

**Files:**
- Verify only; do not modify unrelated files to silence failures.

**Interfaces:**
- Consumes: all deliverables from Tasks 1–3.
- Produces: verification evidence for the complete feature.

- [ ] **Step 1: Run backend verification**

Run: `./mvnw test`

Expected: PASS.

- [ ] **Step 2: Run frontend verification**

Run: `cd frontend && npm run verify`

Expected: PASS.

- [ ] **Step 3: Inspect the final diff and whitespace**

Run: `git diff --check`

Expected: no output.

Run: `git status --short`

Expected: only the approved feature files, the design/plan, and the pre-existing uncommitted org-chart files are modified; no unrelated files appear.

- [ ] **Step 4: Report preserved pre-existing changes and verification results**

Do not create a commit unless the user explicitly requests one, because this checkout already contains overlapping uncommitted user changes.
