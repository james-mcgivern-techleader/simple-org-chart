# Manage Users Server Pagination Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add database-backed page-number pagination to Manage Users without weakening its existing sorting, searching, filtering, or deep-linked editing behaviour.

**Architecture:** A validated `UserListQuery` crosses the controller/service boundary, and a focused repository fragment runs a PostgreSQL page-ID query plus a count query before hydrating users in page order. The HTTP API returns a metadata envelope; the React page owns query state, while the users hook cancels stale requests, reloads after mutations, and corrects an out-of-range page.

**Tech Stack:** Java 25, Spring Boot 4.1, Spring Data JPA, PostgreSQL, React 19, TypeScript 6, MUI 9, Vitest, Testing Library

**Spec:** `docs/superpowers/specs/2026-11-10-manage-users-server-pagination-design.md`

## Global Constraints

- Default to 25 rows and allow exactly 25, 50, or 100 rows per page.
- Apply search, sorting, and health filters in PostgreSQL before pagination.
- Support full-name, email, team, job-role, and supplier search and sorting; text matching is case-insensitive and treats `%`, `_`, and `!` literally.
- Keep missing team, job-role, and supplier values last in both sort directions, then use full name and user ID as deterministic tie-breakers.
- Preserve unpaged internal user reads and `/api/users/search`; only the HTTP collection and Manage Users hook use the new contract.
- Keep pagination state local; retain only the existing `healthFilter` and `editUserId` URL parameters.

## Review Focus

- A page request racing with a newer sort/search request must not overwrite the newer results; cover this with an abort/stale-response test in Task 4.
- Deleting the only row on the last page must navigate to and fetch the new last page; cover this in Task 4.
- A deep-linked edit target outside the current page or active filter must still open; cover this in Task 5.
- Literal `%`, `_`, and `!` search values must not act as SQL wildcards; cover this in Task 2.
- Invalid or inconsistent query parameters must return `INVALID_REQUEST`, not a server error or silent fallback; cover this in Task 3.

---

### Task 1: Define and validate the backend page query

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/user/UserListQuery.java`
- Create: `src/main/java/com/jm/simpleorgchart/user/UserListPage.java`
- Test: `src/test/java/com/jm/simpleorgchart/user/UserListQueryTests.java`

**Interfaces:**
- Consumes: Raw controller values `page`, `size`, `sort`, `direction`, `searchField`, `query`, and `healthFilter`.
- Produces: `UserListQuery.of(int page, int size, String sort, String direction, String searchField, String query, String healthFilter)`, nested enums `SortField`, `Direction`, and `HealthFilter`, `String escapedLikeValue()`, and `UserListPage(List<User> users, int page, int size, long totalElements, int totalPages)`.

- [ ] **Step 1: Write failing query-validation tests**

Add tests named `acceptsSupportedDefaultsAndOptions`, `rejectsNegativePageAndUnsupportedSize`, `requiresSearchFieldAndQueryTogether`, `rejectsUnknownSortDirectionSearchAndHealthValues`, and `escapesLiteralLikeCharacters`. Assert the exact sizes `25/50/100`, zero-based non-negative pages, five field names, `asc/desc`, two health values, a 200-character query limit, and `A%_! -> A!%!_!!`.

- [ ] **Step 2: Run the tests and verify they fail**

Run: `./mvnw -Dtest=UserListQueryTests test -ntp`

Expected: FAIL because `UserListQuery` and `UserListPage` do not exist.

- [ ] **Step 3: Implement the immutable query and page value types**

Use wire values `fullName`, `email`, `team`, `jobRole`, `supplierName`; `asc`, `desc`; `without-team`, `incomplete-profile`. Normalize an empty query plus absent search field to no search, but reject every other one-sided pair. Defensively copy the page's user list.

- [ ] **Step 4: Run the focused tests**

Run: `./mvnw -Dtest=UserListQueryTests test -ntp`

Expected: PASS.

- [ ] **Step 5: Commit the query contract**

```bash
git add src/main/java/com/jm/simpleorgchart/user/UserListQuery.java src/main/java/com/jm/simpleorgchart/user/UserListPage.java src/test/java/com/jm/simpleorgchart/user/UserListQueryTests.java
git commit -m "feat: define user page query"
```

### Task 2: Execute filtered, sorted pages in PostgreSQL

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/user/UserPageRepository.java`
- Create: `src/main/java/com/jm/simpleorgchart/user/UserPageRepositoryImpl.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserRepository.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserService.java`
- Test: `src/test/java/com/jm/simpleorgchart/user/UserRepositoryTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/user/UserServiceTests.java`

**Interfaces:**
- Consumes: `UserListQuery` from Task 1.
- Produces: `UserPageRepository.findPage(UserListQuery query): UserListPage` and `UserService.list(UserListQuery query): UserListPage`; retains `UserService.list(): List<User>` unchanged.

- [ ] **Step 1: Write failing repository page tests**

Add integration tests that seed more than 25 users and assert page boundaries and totals; all five ascending/descending sorts; null team/job-role/supplier values last; case-insensitive searches for all five fields; literal `%`, `_`, and `!`; both health filters; stable full-name/ID tie-breaks; and no duplicate users from role hydration.

- [ ] **Step 2: Run the repository tests and verify they fail**

Run: `./mvnw -Dtest=UserRepositoryTests test -ntp`

Expected: FAIL because `findPage` is absent.

- [ ] **Step 3: Implement the repository fragment**

Use a native page-ID query with `LEFT JOIN team` and `LEFT JOIN job_role`, a matching count query, named parameters, `LIMIT`, and `OFFSET`. Select the sort/search SQL expression only through the query enums, append direction only through `Direction`, use `CASE` to keep nullable display values last, and hydrate the selected IDs with one JPQL fetch query for job roles and roles before restoring the page-ID order.

- [ ] **Step 4: Run repository tests**

Run: `./mvnw -Dtest=UserRepositoryTests test -ntp`

Expected: PASS.

- [ ] **Step 5: Write the failing service delegation test**

Add `listsAPageUsingTheValidatedQuery` to `UserServiceTests`; assert the service returns the exact `UserListPage` supplied by `repository.findPage(query)` while the existing unpaged list test still uses `findAllByOrderByIdAsc()`.

- [ ] **Step 6: Implement and verify the service overload**

Add `public UserListPage list(UserListQuery query)` and run:

`./mvnw -Dtest=UserServiceTests,UserRepositoryTests test -ntp`

Expected: PASS.

- [ ] **Step 7: Commit database paging**

```bash
git add src/main/java/com/jm/simpleorgchart/user/UserPageRepository.java src/main/java/com/jm/simpleorgchart/user/UserPageRepositoryImpl.java src/main/java/com/jm/simpleorgchart/user/UserRepository.java src/main/java/com/jm/simpleorgchart/user/UserService.java src/test/java/com/jm/simpleorgchart/user/UserRepositoryTests.java src/test/java/com/jm/simpleorgchart/user/UserServiceTests.java
git commit -m "feat: query paged users"
```

### Task 3: Expose the paged HTTP collection contract

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/user/UserListResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserController.java`
- Test: `src/test/java/com/jm/simpleorgchart/user/UserControllerTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/user/UserApiComponentTests.java`

**Interfaces:**
- Consumes: `UserListQuery.of(...)` and `UserService.list(UserListQuery)`.
- Produces: `GET /api/users?page=0&size=25&sort=fullName&direction=asc` returning `{ users, page, size, totalElements, totalPages }`; defaults are applied when paging/sort parameters are absent.

- [ ] **Step 1: Write failing controller contract tests**

Replace the array-list assertion with an envelope assertion, verify defaults and every supplied parameter reach the service query, and assert `users`, `page`, `size`, `totalElements`, and `totalPages` exactly.

- [ ] **Step 2: Add invalid-boundary tests**

For negative page, sizes `0/24/26/101`, unknown sort/direction/search/health values, over-200 query text, and one-sided `searchField`/`query`, assert HTTP 400 with code `INVALID_REQUEST` and path `/api/users`.

- [ ] **Step 3: Run controller tests and verify they fail**

Run: `./mvnw -Dtest=UserControllerTests test -ntp`

Expected: FAIL against the old array contract.

- [ ] **Step 4: Implement `UserListResponse.from(UserListPage)` and the controller parameters**

Keep POST `/api/users`, GET `/api/users/{id}`, and GET `/api/users/search` unchanged. Map every page user with `UserResponse.from`.

- [ ] **Step 5: Update and run component tests**

Update `listsUsersInIdentifierOrder` into a default full-name page assertion and add a supplied filter/page integration assertion.

Run: `./mvnw -Dtest=UserControllerTests,UserApiComponentTests test -ntp`

Expected: PASS.

- [ ] **Step 6: Commit the API contract**

```bash
git add src/main/java/com/jm/simpleorgchart/user/UserListResponse.java src/main/java/com/jm/simpleorgchart/user/UserController.java src/test/java/com/jm/simpleorgchart/user/UserControllerTests.java src/test/java/com/jm/simpleorgchart/user/UserApiComponentTests.java
git commit -m "feat: expose paged users API"
```

### Task 4: Decode pages and manage remote user state

**Files:**
- Modify: `frontend/app/features/users/model.ts`
- Modify: `frontend/app/features/users/api.ts`
- Modify: `frontend/app/features/users/api.test.ts`
- Modify: `frontend/app/features/users/use-users.ts`
- Create: `frontend/app/features/users/use-users.test.tsx`

**Interfaces:**
- Consumes: `UserPageQuery { page, size, sortField, sortDirection, searchField, searchQuery, healthFilter }` and the Task 3 envelope.
- Produces: `UserPage`, `decodeUserPage(value): UserPage | null`, `listUsers(request, query): Promise<ListUsersResult>`, `getUserDetails(request, id): Promise<GetUserDetailsResult>`, and `useUsers(query)` returning the page state plus `create`, `update`, and `remove` mutation functions.

- [ ] **Step 1: Write failing model/API tests**

Assert atomic decoding of a valid envelope, rejection of malformed/negative/internally inconsistent metadata, and exact URL parameters. Assert empty search omits both search parameters while a non-empty search sends both, health filter is omitted when null, and `getUserDetails` decodes the full response without changing the existing narrow manager lookup.

- [ ] **Step 2: Run the API tests and verify they fail**

Run: `cd frontend && npm test -- app/features/users/api.test.ts`

Expected: FAIL against the array decoder and parameterless request.

- [ ] **Step 3: Implement the page types, decoder, and API request**

Keep `decodeUsers` for any remaining callers, but make the collection API decode only the envelope. Serialize the exact wire names from Task 1.

- [ ] **Step 4: Run API tests**

Run: `cd frontend && npm test -- app/features/users/api.test.ts`

Expected: PASS.

- [ ] **Step 5: Write failing hook lifecycle tests**

Cover initial load; aborting an older request when query state changes; ignoring an older mutation generation; reloading after successful create/update/delete; and not reloading after failed mutations.

- [ ] **Step 6: Implement `useUsers(query)` and verify it**

Replace optimistic local array edits with a stable `reload` generation. Preserve mutation result values for dialogs. Abort superseded list requests and only commit the latest generation.

Run: `cd frontend && npm test -- app/features/users/use-users.test.tsx app/features/users/api.test.ts`

Expected: PASS.

- [ ] **Step 7: Commit frontend data paging**

```bash
git add frontend/app/features/users/model.ts frontend/app/features/users/api.ts frontend/app/features/users/api.test.ts frontend/app/features/users/use-users.ts frontend/app/features/users/use-users.test.tsx
git commit -m "feat: load paged users"
```

### Task 5: Make Manage Users a server-driven paged table

**Files:**
- Modify: `frontend/app/features/users/users-table.tsx`
- Modify: `frontend/app/features/users/users-table.test.tsx`
- Modify: `frontend/app/features/users/users-page.tsx`
- Modify: `frontend/app/features/users/users-page.test.tsx`

**Interfaces:**
- Consumes: `useUsers(UserPageQuery)`, `getUserDetails` for deep-linked edit hydration, and MUI `TablePagination`.
- Produces: A presentational `UsersTable` that renders the server-provided rows and emits search, sort, page, and rows-per-page changes.

- [ ] **Step 1: Rewrite table tests for server-owned rows**

Remove client-side sort/filter expectations. Assert the table renders rows in supplied order, emits sort/search controls, exposes page and size callbacks, renders `TablePagination` with count metadata and `[25, 50, 100]`, and distinguishes an empty search result from an empty organisation.

- [ ] **Step 2: Run table tests and verify they fail**

Run: `cd frontend && npm test -- app/features/users/users-table.test.tsx`

Expected: FAIL because the table still sorts and filters locally and has no pagination control.

- [ ] **Step 3: Convert `UsersTable` to a presentational paged table**

Delete `filterAndSortUsers`, `compareUsers`, and the memoized local result. Add `page`, `rowsPerPage`, `totalElements`, `onPageChange`, and `onRowsPerPageChange` props; render rows exactly as received.

- [ ] **Step 4: Run table tests**

Run: `cd frontend && npm test -- app/features/users/users-table.test.tsx`

Expected: PASS.

- [ ] **Step 5: Write failing page interaction tests**

Update response fixtures to envelopes. Assert the initial `page=0&size=25&sort=fullName&direction=asc` request; next-page and 50-row requests; reset to page zero after sort, search field/query, row-size, and health-filter changes; server empty-result copy; loading/error behaviour; and catalogue requests remaining independent.

- [ ] **Step 6: Add deep-link and mutation regression tests**

Assert `editUserId` outside the current page or active health filter is loaded through `GET /api/users/{id}` and opens the dialog; an actually missing user clears only `editUserId`; successful mutations reload the active page; and deleting the final last-page row lands on the new last page.

- [ ] **Step 7: Implement page query state and edit hydration**

Build a memoized `UserPageQuery`, reset page in every query-changing handler, pass server metadata to `UsersTable`, and fetch the full edit target independently when it is absent from the page. When a loaded response reports `page >= totalPages` and `totalPages > 0`, set the page to `totalPages - 1`; when the result becomes empty, retain page zero. Retain the existing current-user delete protection and URL-preservation rules.

- [ ] **Step 8: Run the users feature tests**

Run: `cd frontend && npm test -- app/features/users/users-table.test.tsx app/features/users/users-page.test.tsx app/features/users/use-users.test.tsx app/features/users/api.test.ts`

Expected: PASS.

- [ ] **Step 9: Commit the paged screen**

```bash
git add frontend/app/features/users/users-table.tsx frontend/app/features/users/users-table.test.tsx frontend/app/features/users/users-page.tsx frontend/app/features/users/users-page.test.tsx
git commit -m "feat: paginate manage users"
```

### Task 6: Verify the complete feature

**Files:**
- Modify only files required to correct failures caused by Tasks 1–5.

**Interfaces:**
- Consumes: The complete backend and frontend feature.
- Produces: A verified build with no formatting, type, lint, focused-test, or regression failures.

- [ ] **Step 1: Run frontend verification**

Run: `cd frontend && npm run verify`

Expected: lint, typecheck, and all Vitest tests PASS.

- [ ] **Step 2: Run backend user tests**

Run: `./mvnw -Dtest='UserListQueryTests,UserRepositoryTests,UserServiceTests,UserControllerTests,UserApiComponentTests' test -ntp`

Expected: PASS.

- [ ] **Step 3: Run the full Maven test suite**

Run: `./mvnw test -ntp`

Expected: frontend verification and all backend tests PASS.

- [ ] **Step 4: Check the final diff**

Run: `git diff --check && git status --short`

Expected: no whitespace errors; only planned source, test, spec, and plan files are changed.

- [ ] **Step 5: Commit verification-only fixes if needed**

```bash
git add <only files changed to fix verification failures>
git commit -m "fix: complete user pagination verification"
```
