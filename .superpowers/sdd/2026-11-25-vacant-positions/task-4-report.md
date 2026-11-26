# Task 4 report: frontend occupancy workflows

Date: 2026-11-26

## Outcome

Implemented the Task 4 frontend position contract and moved People administration, self-service profile, first-login profile, and setup profile completion onto position identity.

- Added strict position, occupant, resolved-option, user, user-search, and profile decoding.
- Added the position list/get/create/replace/assign client and a shared abort-safe position catalogue/picker.
- People create now requires a vacant position. Occupied targets are disabled.
- People edit requires explicit confirmation before moving to a vacant position.
- Position occupancy is reloaded pessimistically only after confirmed create, update, or delete success.
- People table structure is resolved through the position, team, and job-role catalogues.
- Self-service manager choices show occupied occupant plus role, exclude the current position, and do not offer vacancies.
- Admin-facing manager labels can render `Vacant — <role>`.
- Profile and setup send `managerPositionId`; setup and position payloads whitelist exact contract fields.
- Removed the obsolete person-based manager search/picker implementation.

No backend API, dependency, version, Task 5/6 chart implementation, or Task 7 Manage Positions page was changed.

## TDD evidence

The Node 23.7 runtime does not expose `zlib.createZstdDecompress`, which the installed undici build references while Vitest starts. Test commands therefore used a temporary, uncommitted `/tmp/codex-task4-node-zstd-shim.cjs` preload. No dependency or repository runtime file was changed.

### Initial focused red

Command:

```text
cd frontend && NODE_OPTIONS=--require=/tmp/codex-task4-node-zstd-shim.cjs npm test -- app/features/positions app/features/users app/features/profile app/features/setup
```

Result against the legacy implementation: exit 1; 16 failed and 12 passed test files; 39 failed and 172 passed tests. The new position modules were missing and the legacy user/profile payloads failed the rewritten contract tests.

### Incremental reds proved during implementation and self-review

- `... npm test -- app/features/users/users-page.test.tsx`: 1 failed, 3 passed; deletion did not refresh newly vacant occupancy.
- `... npm test -- app/features/positions/position-picker.test.tsx`: 1 failed, 5 passed; the current position was offered as its own manager.
- `... npm test -- app/features/profile/model.test.ts`: 2 failed, 8 passed; empty roles and roles without `USER` were accepted.
- `... npm test -- app/features/setup/api.test.ts`: 1 failed, 15 passed; a legacy extra property leaked into the setup payload.
- `... npm test -- app/features/positions/api.test.ts`: 2 failed, 6 passed; legacy extra properties leaked into create/replace payloads.
- `... npm test -- app/features/profile/profile-page.test.tsx`: 1 failed, 3 passed; a profile whose position was missing from the catalogue could still save.
- `npm run lint`: 3 errors in the first position-catalogue hook implementation; the effect performed a synchronous state transition and React Compiler could not preserve its memoization.

Each red was followed by the smallest production correction and a focused green rerun.

## Final verification

Exact Task 4 focused command:

```text
cd frontend && NODE_OPTIONS=--require=/tmp/codex-task4-node-zstd-shim.cjs npm test -- app/features/positions app/features/users app/features/profile app/features/setup
```

Result: exit 0; 25 test files passed; 202 tests passed.

Additional checks:

```text
cd frontend && npm run typecheck
```

Result: exit 0; `react-router typegen && tsc --noEmit` completed without diagnostics.

```text
cd frontend && npm run lint
```

Result: exit 0; ESLint completed without diagnostics.

```text
cd frontend && npm run build
```

Result: exit 0; 2,339 client modules and 36 SSR modules transformed. The existing large-chunk and React Router future-flag warnings remain informational.

```text
cd frontend && NODE_OPTIONS=--require=/tmp/codex-task4-node-zstd-shim.cjs npm test -- app/auth/auth-boundary.test.tsx
```

Result: exit 0; 1 test file and 13 tests passed, covering the updated first-login/onboarding boundary fixture.

```text
cd frontend && NODE_OPTIONS=--require=/tmp/codex-task4-node-zstd-shim.cjs npm test -- --exclude app/features/org-chart/org-chart-page.test.tsx --exclude app/features/org-chart/org-chart-search.test.tsx
```

Result: exit 0; 101 non-chart test files and 914 tests passed.

The complete unexcluded frontend run was also executed. It reported 2 failed and 101 passed files, with 12 failed and 951 passed tests. Every failure is in the two Task 5/6 org-chart search suites, whose fixtures still return the legacy `jobRoleId`/`jobRoleName` user-search projection now intentionally rejected by Task 4's strict decoder. Chart production/tests were left for their approved tasks.

Backend compilation was not run because Task 4 made no backend change and consumed the Task 2/3 contracts without broadening them.

## Files

Created:

- `frontend/app/features/positions/model.ts` and `model.test.ts`
- `frontend/app/features/positions/api.ts` and `api.test.ts`
- `frontend/app/features/positions/position-picker.tsx` and `position-picker.test.tsx`

Modified:

- Position-backed models, APIs, hooks, dialogs, page, table, health-filter handling, and tests under `frontend/app/features/users/`
- Profile model/API/form/page/first-login/session integration and tests under `frontend/app/features/profile/`
- Setup profile payload, wizard integration, and tests under `frontend/app/features/setup/`
- `frontend/app/auth/auth-boundary.test.tsx` to keep the cross-feature onboarding fixture on the new strict profile/position contracts

Deleted as obsolete:

- `manager-picker.tsx` and its test
- `manager-search.ts` and its test
- `use-manager-search.ts` and its test

## Self-review

- External JSON boundaries use exact-key checks and reject missing, unknown, legacy structural, malformed UUID, malformed reference, and invalid nullability shapes.
- User and profile roles require a unique `USER` role set containing only supported roles.
- Mutation payloads explicitly whitelist contract fields; drafts retain position identity only.
- The catalogue loader tags request generations, aborts superseded work, ignores stale completions, and exposes loading immediately on pessimistic reload without effect-time synchronous state writes.
- Create/edit/delete refresh occupancy only after confirmed success; failures retain drafts and surface safe generic copy.
- Manager selection excludes the current position; occupied and vacant labels follow self-service/admin context rules.
- Missing catalogue references disable saving and provide accessible alerts.
- Existing administrator self-protection, CSRF/session request conventions, native required fields, saving locks, and safe error messages remain in place.
- `git diff --check` was clean before commit.

No material self-review finding remains within Task 4 scope. The requested external reviewer subagent was not used because the task explicitly prohibited spawning subagents; this review was performed directly against the brief, design clarification, diff, and verification evidence.

## Concerns and deviations

- `UserSearchOption.positionId` remains optional only until Task 5 converts legacy focused chart state from people to positions. Legacy `jobRoleId`/`jobRoleName` fields were removed entirely from shared search and focused chart option types during review fix round 1.
- The full frontend suite's 12 chart-search failures are the expected visible boundary above, not hidden or skipped. Review fix round 1 removed unused role properties from focused chart option construction but did not change chart runtime search behavior or perform its position-node migration.
- `frontend/app/auth/auth-boundary.test.tsx` is outside the brief's enumerated file list but was updated only as a required cross-feature onboarding fixture; production auth behavior was not changed.
- The temporary Node preload is an environment-only test-runner workaround and is not committed.

## Commit

Commit subject: `feat: manage people through positions`

The final commit hash is reported in the task handoff. A Git commit cannot embed its own final hash without changing that hash.

## Review fix round 1

Addressed both P2 findings from `task-4-review.md` on 2026-11-26.

### User-search presentation

The shared user autocomplete now renders only full name and email. It no longer reads or displays legacy role fields, so a valid non-null `positionId` cannot be mislabeled as **No job role**. Optional legacy role fields were removed entirely from `UserSearchOption` and the now-unused focused chart option construction.

Red command:

```text
cd frontend && NODE_OPTIONS=--require=/tmp/codex-task4-node-zstd-shim.cjs npm test -- app/features/users/user-search-autocomplete.test.tsx
```

Result before the correction: exit 1; 1 test file failed; 1 test failed and 4 passed. Both duplicate-name results rendered the unsupported **No job role** claim, including the non-null-position fixture.

### People sorting

The Full name and Email table headings again use `TableSortLabel`, preserve the active `aria-sort` direction, and call the existing sort callback. Page-level coverage proves the initial full-name ascending query, full-name descending reversal, email ascending selection, and email descending reversal. The new Position and Manager columns remain unchanged.

Red command:

```text
cd frontend && NODE_OPTIONS=--require=/tmp/codex-task4-node-zstd-shim.cjs npm test -- app/features/users/users-table.test.tsx app/features/users/users-page.test.tsx
```

Result before the correction: exit 1; 2 test files failed; 2 tests failed and 7 passed because neither heading exposed a sort button.

### Fix verification

```text
cd frontend && NODE_OPTIONS=--require=/tmp/codex-task4-node-zstd-shim.cjs npm test -- app/features/users/user-search-autocomplete.test.tsx app/features/users/user-search.test.ts app/features/users/users-table.test.tsx app/features/users/users-page.test.tsx
```

Result: exit 0; 4 test files and 24 tests passed.

```text
cd frontend && NODE_OPTIONS=--require=/tmp/codex-task4-node-zstd-shim.cjs npm test -- app/features/positions app/features/users app/features/profile app/features/setup
```

Result: exit 0; 25 test files and 205 tests passed.

```text
cd frontend && npm run typecheck
cd frontend && npm run lint
cd frontend && npm run build
```

Result: all exited 0 without diagnostics; the production build retained only the previously documented informational warnings.

```text
cd frontend && NODE_OPTIONS=--require=/tmp/codex-task4-node-zstd-shim.cjs npm test -- --exclude app/features/org-chart/org-chart-page.test.tsx --exclude app/features/org-chart/org-chart-search.test.tsx
```

Result: exit 0; 101 non-chart test files and 917 tests passed.

`git diff --check` was clean. No backend, dependency, version, chart runtime migration, Task 7 page, or Task 5/6 chart behavior was added.

Review fix commit subject: `fix: restore people search and sorting semantics`
