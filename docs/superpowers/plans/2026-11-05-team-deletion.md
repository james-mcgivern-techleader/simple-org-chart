# Team Deletion Implementation Plan

> **Status:** Implemented on 2026-11-05. Verification evidence is recorded in the execution ledger
> generated for this plan.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add confirmed, failure-aware team deletion with pre-emptive in-use disabling backed by a reusable direct-assignment `teamSize`.

**Architecture:** Extend only the team-list read model with `teamSize`, calculated by one grouped persistence query, while leaving the core `Team` mutation representation unchanged. Reconcile successful deletes in the existing teams hook, orchestrate confirmation from `TeamsPage`, and retain the backend delete constraint as the authoritative race-safe boundary. Record the cross-product confirmation rule in ADR-0008.

**Tech Stack:** Java 25, Spring Boot 4, Spring Data JPA, PostgreSQL, React 19, TypeScript 6, Material UI 9, JUnit 5, Mockito, Vitest, Testing Library.

**Spec:** `docs/superpowers/specs/2026-11-05-team-deletion-design.md`

## Global Constraints

- `teamSize` counts only users whose `team_id` directly equals the team identifier; it never includes reporting-tree descendants.
- Fetch team sizes in bulk without an N+1 query pattern.
- A displayed count is advisory; `DELETE /api/teams/{id}` remains the authoritative integrity check.
- Every destructive UI action requires an explicit confirmation step that identifies its target and consequence.
- Preserve existing team ordering, create/edit behavior, authorization, and safe generic failure copy.
- Add no dependencies and do not modify the user's unrelated changes in `frontend/app/components/app-shell.test.tsx`, `frontend/app/components/app-shell.tsx`, or `frontend/app/routes/home.tsx`.

## Review Focus

- A team with no grouped count row must serialize with `teamSize: 0`, not disappear or produce null.
- A negative, fractional, missing, or non-numeric `teamSize` must fail frontend list decoding safely.
- Create and update responses do not carry `teamSize`; local reconciliation must initialize a created team to zero and preserve an updated team's existing count.
- A `TEAM_IN_USE` race after an initially enabled delete must keep the dialog and row present with local explanatory copy.
- Repeated confirmation clicks while deletion is pending must issue exactly one request.

---

### Task 1: Backend team-size list read model

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/team/TeamListItem.java`
- Create: `src/main/java/com/jm/simpleorgchart/team/TeamListResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/team/TeamRepository.java`
- Modify: `src/main/java/com/jm/simpleorgchart/team/TeamService.java`
- Modify: `src/main/java/com/jm/simpleorgchart/team/TeamController.java`
- Modify: `src/test/java/com/jm/simpleorgchart/team/TeamRepositoryTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/team/TeamServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/team/TeamControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/team/TeamApiComponentTests.java`

**Interfaces:**
- Produces: `TeamRepository.TeamSizeProjection#getTeam(): Team` and `getTeamSize(): long` from one ordered aggregate query.
- Produces: `TeamListItem(Team team, long teamSize)` rejecting null teams and negative sizes.
- Produces: `TeamService.listWithTeamSize(): List<TeamListItem>`.
- Produces: `TeamListResponse(UUID id, String name, String colour, long teamSize)` and `TeamListResponse.from(TeamListItem)`.
- Preserves: `TeamService.list(): List<Team>` and three-field `TeamResponse` for search, get, create, and update callers.

- [ ] **Step 1: Write failing repository and service tests**

Add `TeamRepositoryTests.listsTeamsWithDirectAssignmentCountsIncludingZero` with two teams, users directly assigned only to the first team, and assertions that the ID-ordered projection returns the correct team entities and counts `2` and `0`. Add `TeamServiceTests.listsTeamsWithTeamSize` asserting projection-to-`TeamListItem` mapping, order preservation, and no per-team `existsByTeamId` calls.

- [ ] **Step 2: Run the focused backend tests to verify RED**

Run: `./mvnw -Dtest='TeamRepositoryTests#listsTeamsWithDirectAssignmentCountsIncludingZero,TeamServiceTests#listsTeamsWithTeamSize' test`
Expected: FAIL because the aggregate repository method, projection, `TeamListItem`, and service method do not exist.

- [ ] **Step 3: Implement the aggregate read model**

Add a single JPQL aggregate query to `TeamRepository` that returns every team in identifier order with `COUNT(u)` where `u.teamId = t.id`, including zero-member teams via a left join. Add the exact interfaces above and have `TeamService.listWithTeamSize()` map the projection without changing `list()`.

- [ ] **Step 4: Run repository and service tests to verify GREEN**

Run: `./mvnw -Dtest='TeamRepositoryTests,TeamServiceTests' test`
Expected: PASS.

- [ ] **Step 5: Write failing controller and component tests**

Add a controller test proving `GET /api/teams` maps `TeamListItem` values to exact four-field responses with `teamSize`. Extend `TeamApiComponentTests.listsTeamsInIdentifierOrder` to create direct members and assert zero-filled and nonzero counts; keep the existing search exact-response assertion at three fields to pin the narrower search contract.

- [ ] **Step 6: Run API tests to verify RED**

Run: `./mvnw -Dtest='TeamControllerTests,TeamApiComponentTests' test`
Expected: FAIL because list still returns `TeamResponse` without `teamSize`.

- [ ] **Step 7: Implement the list-only response contract**

Change only `TeamController.list()` to return `List<TeamListResponse>` from `service.listWithTeamSize()`. Leave create, search, get, and replace on `TeamResponse`.

- [ ] **Step 8: Run all team backend tests to verify GREEN**

Run: `./mvnw -Dtest='TeamRepositoryTests,TeamServiceTests,TeamControllerTests,TeamApiComponentTests' test`
Expected: PASS.

- [ ] **Step 9: Commit the backend read model**

```bash
git add src/main/java/com/jm/simpleorgchart/team src/test/java/com/jm/simpleorgchart/team
git commit -m "feat: expose direct team sizes"
```

### Task 2: Frontend team-list and deletion client

**Files:**
- Modify: `frontend/app/features/teams/model.ts`
- Modify: `frontend/app/features/teams/model.test.ts`
- Modify: `frontend/app/features/teams/api.ts`
- Modify: `frontend/app/features/teams/api.test.ts`
- Modify: `frontend/app/features/teams/use-teams.ts`
- Modify: `frontend/app/features/teams/use-teams.test.tsx`
- Modify: `frontend/app/features/full-org-chart/full-org-chart-page.test.tsx`
- Modify: `frontend/app/features/users/users-page.test.tsx`

**Interfaces:**
- Consumes: list JSON `{ id: string; name: string; colour: string; teamSize: number }` from Task 1.
- Produces: `TeamListItem = Team & { teamSize: number }` and `decodeTeamListItem(value): TeamListItem | null`.
- Changes: `TeamListResult` success value to `teams: TeamListItem[]`; `TeamLoadState` loaded value to `teams: TeamListItem[]`.
- Produces: `DeleteTeamResult = "deleted" | "in-use" | "failure"`.
- Produces: `deleteTeam(request: ApiRequest, id: string): Promise<DeleteTeamResult>` and `UseTeamsResult.remove(id: string): Promise<DeleteTeamResult>`.

- [ ] **Step 1: Write failing model and API tests**

Add model tests accepting only non-negative integer `teamSize` values and rejecting missing, negative, fractional, and non-number values. Update list API success data to include `teamSize: 0`. Add delete API tests proving an encoded `DELETE` resource path, `deleted` only for a successful response, exact `TEAM_IN_USE` 409 classification, and `failure` for unknown/malformed conflicts, other statuses, non-success request kinds, invalid JSON, and rejection.

- [ ] **Step 2: Run model and API tests to verify RED**

Run: `npm test -- app/features/teams/model.test.ts app/features/teams/api.test.ts` from `frontend/`.
Expected: FAIL because list-item decoding and team deletion do not exist.

- [ ] **Step 3: Implement list decoding and deletion classification**

Keep `decodeTeam` unchanged for search/get/mutation responses. Have `decodeTeams` require `TeamListItem` values, export the exact types/functions above, encode delete IDs, and trust only the response status plus exact structured `TEAM_IN_USE` code.

- [ ] **Step 4: Run model and API tests to verify GREEN**

Run: `npm test -- app/features/teams/model.test.ts app/features/teams/api.test.ts` from `frontend/`.
Expected: PASS.

- [ ] **Step 5: Write failing hook tests**

Update list fixtures to include team sizes. Add tests proving create inserts `{ ...team, teamSize: 0 }`, update preserves the existing `teamSize`, `remove` filters only after `deleted`, all other outcomes preserve the loaded collection, and completion after unmount does not update state.

- [ ] **Step 6: Run hook tests to verify RED**

Run: `npm test -- app/features/teams/use-teams.test.tsx` from `frontend/`.
Expected: FAIL because list state and `remove` do not satisfy the new contract.

- [ ] **Step 7: Implement hook reconciliation**

Expose `remove`, initialize newly created teams with size zero, retain the matching list item's size on update, and filter the collection only after `deleted` while mounted.

- [ ] **Step 8: Update non-admin list fixtures and run focused tests**

Add `teamSize` to non-empty `/api/teams` list fixtures in `full-org-chart-page.test.tsx` and `users-page.test.tsx`; do not add it to search, get, create, or update fixtures. Run: `npm test -- app/features/teams app/features/full-org-chart/full-org-chart-page.test.tsx app/features/users/users-page.test.tsx` from `frontend/`.
Expected: PASS.

- [ ] **Step 9: Commit the frontend client**

```bash
git add frontend/app/features/teams frontend/app/features/full-org-chart/full-org-chart-page.test.tsx frontend/app/features/users/users-page.test.tsx
git commit -m "feat: add team size and deletion client"
```

### Task 3: Teams table affordance and confirmation workflow

**Files:**
- Modify: `frontend/app/features/teams/team-dialog.tsx`
- Modify: `frontend/app/features/teams/team-dialog.test.tsx`
- Modify: `frontend/app/features/teams/teams-page.tsx`
- Modify: `frontend/app/features/teams/teams-page.test.tsx`

**Interfaces:**
- Consumes: `TeamListItem`, `DeleteTeamResult`, and `UseTeamsResult.remove` from Task 2.
- Produces: `TeamDeleteDialog({ team, onClose, onDelete }): ReactElement`, where `team` is `TeamListItem | null`, `onClose` is `() => void`, and `onDelete` is `(id: string) => Promise<DeleteTeamResult>`.
- Adds: one Delete icon after Edit per team row; disabled iff `team.teamSize > 0`.

- [ ] **Step 1: Write failing confirmation-dialog tests**

Add tests proving the dialog names the team and irreversible consequence, Cancel closes without deletion, Delete submits the target ID once and disables both actions while pending, success closes, `in-use` shows `Reassign users from this team before deleting it.`, and rejected/generic failures show `We couldn’t delete this team. Please try again.` while remaining open.

- [ ] **Step 2: Run dialog tests to verify RED**

Run: `npm test -- app/features/teams/team-dialog.test.tsx` from `frontend/`.
Expected: FAIL because `TeamDeleteDialog` does not exist.

- [ ] **Step 3: Implement `TeamDeleteDialog`**

Follow the existing keyed Job Role/User delete-dialog lifecycle: target-specific local state, pending-button disabling, local safe copy, and no server message rendering.

- [ ] **Step 4: Run dialog tests to verify GREEN**

Run: `npm test -- app/features/teams/team-dialog.test.tsx` from `frontend/`.
Expected: PASS.

- [ ] **Step 5: Write failing Teams page tests**

Update page fixtures so Analytics has `teamSize: 2` and Platform has `teamSize: 0`. Assert each row has Delete after Edit, Analytics Delete is disabled, its tooltip reads `This team has 2 members. Reassign them before deleting the team.`, Platform Delete is enabled and opens confirmation, cancellation issues no delete, success removes Platform, and raced `TEAM_IN_USE` plus generic failures retain the row and dialog with safe copy. Add a one-member fixture assertion for singular `member` copy.

- [ ] **Step 6: Run Teams page tests to verify RED**

Run: `npm test -- app/features/teams/teams-page.test.tsx` from `frontend/`.
Expected: FAIL because the table has no delete affordance or orchestration.

- [ ] **Step 7: Implement the row action and page orchestration**

Store `deleteTarget: TeamListItem | null`, render the existing trash SVG path after Edit, and wrap disabled icon buttons in a `span` inside Material UI `Tooltip` so hover/focus explanation remains available. Use singular/plural member copy, open confirmation only for zero-sized teams, and render one `TeamDeleteDialog` connected to `teams.remove`.

- [ ] **Step 8: Run all focused Teams frontend tests to verify GREEN**

Run: `npm test -- app/features/teams` from `frontend/`.
Expected: PASS.

- [ ] **Step 9: Commit the Teams UI**

```bash
git add frontend/app/features/teams/team-dialog.tsx frontend/app/features/teams/team-dialog.test.tsx frontend/app/features/teams/teams-page.tsx frontend/app/features/teams/teams-page.test.tsx
git commit -m "feat: confirm team deletion"
```

### Task 4: Record and verify the UI deletion policy

**Files:**
- Create: `docs/adr/0008-require-confirmation-for-ui-deletions.md`
- Modify: `docs/adr/README.md`
- Modify: `docs/superpowers/specs/2026-11-05-team-deletion-design.md`
- Modify: `docs/superpowers/plans/2026-11-05-team-deletion.md`

**Interfaces:**
- Produces: accepted ADR-0008 dated `2026-11-05`, owned by James, with Codex listed as a contributor.
- Establishes: destructive UI actions require explicit target-specific confirmation; known blockers are explained before confirmation; backend authorization and integrity checks remain authoritative.

- [ ] **Step 1: Draft ADR-0008 in the established decision-first format**

Use sections `Decision`, `Context`, `Options considered`, `Advice`, and `Supporting material`. Compare the selected application confirmation dialog with immediate deletion plus undo, browser-native confirmation, and unconfirmed deletion. Record consequences for extra interaction cost, accessibility, reusable local error handling, and protection from accidental irreversible actions.

- [ ] **Step 2: Add ADR-0008 to the accepted-decision index**

Append the exact decision title and date without changing existing accepted records or the candidate inventory.

- [ ] **Step 3: Verify the ADR structure and uniqueness**

Run: `rg -n '^# ADR-0008|^  \* Date: 2026-11-05$|^  \* Status: ACCEPTED$|^  \* Decision owner: James$|^## (Decision|Context|Options considered|Advice|Supporting material)$' docs/adr/0008-require-confirmation-for-ui-deletions.md && test "$(rg -l '^# ADR-0008' docs/adr | wc -l | tr -d ' ')" = 1`
Expected: all metadata and section headings match, and ADR-0008 appears in exactly one numbered record.

- [ ] **Step 4: Run complete verification**

Run: `./mvnw test` from the repository root.
Expected: all Maven tests PASS.

Run: `npm run verify` from `frontend/`.
Expected: ESLint, TypeScript, and all Vitest tests PASS.

Run: `git diff --check` from the repository root.
Expected: no whitespace errors.

- [ ] **Step 5: Reconcile design and plan status, then commit documentation**

Add implemented-status notes to the design and plan without rewriting their historical decisions.

```bash
git add docs/adr/0008-require-confirmation-for-ui-deletions.md docs/adr/README.md docs/superpowers/specs/2026-11-05-team-deletion-design.md docs/superpowers/plans/2026-11-05-team-deletion.md
git commit -m "docs: record UI deletion confirmation policy"
```
