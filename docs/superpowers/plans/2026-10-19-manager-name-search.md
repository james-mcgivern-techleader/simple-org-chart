# Manager Name Search Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the manager UUID input in the Manage Users edit dialog with a reusable name-search picker backed by a `USER`-authorized full-name search API.

**Architecture:** A validated `UserSearchQuery` preserves raw whitespace and escapes SQL wildcard characters before a deterministic PostgreSQL contains query. A narrow REST projection exposes only ID, full name, email, and job role. A focused React picker resolves the existing manager through `GET /api/users/{id}`, performs one remote search per three-character seed, and filters later input locally while the parent dialog continues to submit the existing `managerId` contract.

**Tech Stack:** Java 25, Spring Boot 4.1.1, Spring MVC, Spring Security 7.1, Spring Data JPA/Hibernate, PostgreSQL 17, JUnit 5, Mockito, MockMvc, Testcontainers, TypeScript 6, React 19, Material UI 9, Testing Library, Vitest.

**Spec:** `docs/superpowers/specs/2026-10-19-manager-name-search-design.md`

## Global Constraints

- The endpoint is exactly `GET /api/users/search?query=<name fragment>`.
- Search results contain exactly `id`, `fullName`, `email`, and nullable `jobRole`; do not expose roles, manager ID, team ID, or identity data.
- Search requires a recognized local `USER`, not `ADMIN`; the edit screen and user mutation remain administrator-only.
- Match `fullName` with case-insensitive literal contains semantics and deterministic order by case-insensitive full name, email, then ID.
- Preserve the raw query: length is 3–200, leading whitespace is invalid, and trailing whitespace is valid and significant. Thus `Li ` is valid and ` li` is invalid.
- Return all matches; do not add pagination, truncation, server caching, a new dependency, or a database migration.
- Resolve an existing manager with a fresh `GET /api/users/{managerId}` request; never use the table's loaded users for that resolution.
- Additional characters narrow the initial three-character result set locally; a changed first-three-character seed makes a new request.
- Search selection changes only `managerId`; preserve the existing `PUT /api/users/{id}` body and persistence model.
- A failed manager-resolution request must preserve the original manager ID unless the administrator explicitly clears or replaces it.
- Keep manager foreign keys, hierarchy-cycle validation, fuzzy search, and new consumers of the search endpoint out of scope.

## Review Focus

- A slower response for an old seed, an old dialog, or the initial manager lookup must not overwrite a newer search or selection; Task 4 pins each race with deferred promises.
- A failed or malformed `GET /api/users/{managerId}` must preserve the original ID during an unrelated save and still provide an explicit clear action; Tasks 4–5 pin both outcomes.
- Query input containing `%`, `_`, or the chosen escape character must match those literal characters rather than expanding the result set; Task 1 pins all three characters against PostgreSQL.
- The 200-character boundary must be accepted while 201 characters must neither call the frontend API nor reach the repository through direct HTTP; Tasks 2–3 pin both boundaries.
- Duplicate full names with distinct emails or nullable job roles must remain deterministic, selectable by ID, and visibly distinguishable without rendering `null`; Tasks 1 and 4 pin ordering and option presentation.

---

### Task 1: Add validated query semantics and deterministic PostgreSQL search

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/user/UserSearchQuery.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserRepository.java:11-24`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserService.java:39-60`
- Create: `src/test/java/com/jm/simpleorgchart/user/UserSearchQueryTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserRepositoryTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserServiceTests.java`

**Interfaces:**
- Consumes: raw Java `String` query values and the existing `app_user(full_name, email, job_role)` table.
- Produces: `UserSearchQuery.of(String): UserSearchQuery`, `UserSearchQuery.value(): String`, package-visible `UserSearchQuery.escapedLikeValue(): String`, `UserRepository.searchByFullName(String escapedQuery): List<User>`, and `UserService.search(UserSearchQuery): List<User>`.

- [ ] **Step 1: Write failing query-value tests**

Create `UserSearchQueryTests` with named cases asserting `Li ` and a 200-character non-leading-whitespace value are accepted without trimming; `li`, ` li`, blank whitespace, null, and 201 characters throw `IllegalArgumentException`. Assert `escapedLikeValue()` escapes `%`, `_`, and `!` with `!` while leaving trailing whitespace unchanged.

- [ ] **Step 2: Run the query-value tests and verify they fail**

Run: `./mvnw -Dtest=UserSearchQueryTests test`

Expected: FAIL because `UserSearchQuery` does not exist.

- [ ] **Step 3: Implement `UserSearchQuery`**

Implement an immutable record whose compact constructor enforces the exact raw-input constraints and whose `of` factory delegates to that constructor, so no construction path can represent an invalid query. Use `Character.isWhitespace` for the first-character and all-whitespace checks. `escapedLikeValue()` replaces `!` with `!!`, `%` with `!%`, and `_` with `!_`; it must not lowercase or trim the value.

- [ ] **Step 4: Run the query-value tests and verify they pass**

Run: `./mvnw -Dtest=UserSearchQueryTests test`

Expected: PASS.

- [ ] **Step 5: Write failing PostgreSQL repository and service tests**

In `UserRepositoryTests`, persist distinct users whose names prove case-insensitive contains behavior, significant trailing-space behavior (`Li Wei` matches `Li `), literal `%`, `_`, and `!` behavior, no-match behavior, and ordering by lowercased full name then lowercased email. Include duplicate full names with distinct emails. Retain `u.id` as the final SQL order expression even though the case-insensitive unique-email constraint makes that tie-breaker unreachable through valid persisted data.

In `UserServiceTests`, add `searchesWithValidatedEscapedQuery` and assert the service passes `query.escapedLikeValue()` to the repository and returns the repository order unchanged.

- [ ] **Step 6: Run the search tests and verify they fail**

Run: `./mvnw -Dtest='UserRepositoryTests,UserServiceTests' test`

Expected: FAIL because the repository and service search methods do not exist.

- [ ] **Step 7: Implement the native projection-preserving repository query and service method**

Add a parameter-bound native query returning complete `User` entities:

```sql
SELECT u.*
FROM app_user u
WHERE LOWER(u.full_name) LIKE LOWER('%' || :escapedQuery || '%') ESCAPE '!'
ORDER BY LOWER(u.full_name), LOWER(u.email), u.id
```

Do not add a result limit or migration. `UserService.search(UserSearchQuery)` remains under the class-level read-only transaction and passes only `escapedLikeValue()` to the repository.

- [ ] **Step 8: Run Task 1 tests and verify they pass**

Run: `./mvnw -Dtest='UserSearchQueryTests,UserRepositoryTests,UserServiceTests' test`

Expected: PASS with Testcontainers PostgreSQL proving literal wildcard behavior and ordering.

- [ ] **Step 9: Commit the search query increment**

```bash
git add src/main/java/com/jm/simpleorgchart/user/UserSearchQuery.java src/main/java/com/jm/simpleorgchart/user/UserRepository.java src/main/java/com/jm/simpleorgchart/user/UserService.java src/test/java/com/jm/simpleorgchart/user/UserSearchQueryTests.java src/test/java/com/jm/simpleorgchart/user/UserRepositoryTests.java src/test/java/com/jm/simpleorgchart/user/UserServiceTests.java
git commit -m "feat: search users by full name"
```

### Task 2: Expose the reusable search API and `USER` authorization

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/user/UserSearchResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserController.java:38-51`
- Modify: `src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java:46-52`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserApiComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/auth/SecurityComponentTests.java`

**Interfaces:**
- Consumes: `UserSearchQuery.of`, `UserService.search`, existing `LocalUserAuthorization`, and the established JSON API error handlers.
- Produces: `UserSearchResponse(UUID id, String fullName, String email, String jobRole)`, `UserSearchResponse.from(User)`, and `GET /api/users/search?query=...` protected by `LocalUserAuthorization.hasRole(authentication, UserRole.USER)`.

- [ ] **Step 1: Write failing MVC contract and validation tests**

Add `UserControllerTests.searchesUsersByFullName` using MockMvc's `queryParam("query", "Li ")`; assert it calls `service.search(UserSearchQuery.of("Li "))` and returns an array with exactly the four response fields, preserving nullable `jobRole`. Add parameterized invalid-query cases for missing, two-character, leading-whitespace, blank, and 201-character input; each returns `400 INVALID_REQUEST` at `/api/users/search`. Add an accepted 200-character case and assert `/api/users/search` is not parsed as `/{id}`.

- [ ] **Step 2: Write failing component and security tests**

In `UserApiComponentTests`, exercise the real endpoint and PostgreSQL with mixed-case contains input, `Li `, literal wildcard characters, deterministic results, no matches, and null/non-null job roles. Assert each JSON object has exactly four fields.

In `SecurityComponentTests`, assert a stored non-admin `USER` and an `ADMIN` receive `200`, anonymous access receives JSON `401`, and a logged-in principal whose local user is missing receives JSON `403`. The GET must succeed without a CSRF token and must not grant either principal additional write permission.

- [ ] **Step 3: Run the endpoint tests and verify they fail**

Run: `./mvnw -Dtest='UserControllerTests,UserApiComponentTests,SecurityComponentTests' test`

Expected: FAIL because the search response and controller route do not exist.

- [ ] **Step 4: Implement the response and controller endpoint**

Create the four-field record and mapper. Add `search(@RequestParam String query): List<UserSearchResponse>` at `@GetMapping("/search")`; construct `UserSearchQuery` at this HTTP boundary, delegate to the service, map results, and annotate the method with the existing local-role expression for `USER`. Add `MissingServletRequestParameterException` to the existing invalid-request handler so an omitted `query` uses the stable JSON error shape. Do not reuse `UserResponse`.

- [ ] **Step 5: Run the complete backend search slice**

Run: `./mvnw -Dtest='UserSearchQueryTests,UserRepositoryTests,UserServiceTests,UserControllerTests,UserApiComponentTests,SecurityComponentTests' test`

Expected: PASS.

- [ ] **Step 6: Commit the API and security increment**

```bash
git add src/main/java/com/jm/simpleorgchart/user/UserSearchResponse.java src/main/java/com/jm/simpleorgchart/user/UserController.java src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java src/test/java/com/jm/simpleorgchart/user/UserControllerTests.java src/test/java/com/jm/simpleorgchart/user/UserApiComponentTests.java src/test/java/com/jm/simpleorgchart/auth/SecurityComponentTests.java
git commit -m "feat: expose reusable user search API"
```

### Task 3: Isolate and test client-side search rules

**Files:**
- Create: `frontend/app/routes/manager-search.ts`
- Create: `frontend/app/routes/manager-search.test.ts`

**Interfaces:**
- Consumes: unknown JSON from `/api/users/search` or `/api/users/{id}`, raw combobox input, and the edited user's ID.
- Produces: `ManagerOption { id: string; fullName: string; email: string; jobRole: string | null }`, `decodeManagerOption(unknown): ManagerOption | null`, `decodeManagerOptions(unknown): ManagerOption[] | null`, `managerSearchIssue(string): "too-short" | "leading-whitespace" | "too-long" | null`, `managerSearchSeed(string): string | null`, and `filterManagerOptions(ManagerOption[], string, string): ManagerOption[]`.

- [ ] **Step 1: Write failing decoder and validation tests**

Assert the decoders require ID, full name, email, and nullable/string job role while tolerating unrelated fields from `GET /api/users/{id}`. Assert zero-to-two characters return `too-short`, ` li` returns `leading-whitespace`, 201 characters return `too-long`, and `Li ` plus a 200-character value return no issue.

- [ ] **Step 2: Write failing seed and local-filter tests**

Assert `managerSearchSeed("Li Wei")` preserves and case-normalizes the raw `Li ` seed; invalid input returns null. Assert local filtering is case-insensitive literal contains matching, keeps trailing whitespace significant, excludes the edited user by ID, preserves API order, and does not mutate its input array.

- [ ] **Step 3: Run the pure search tests and verify they fail**

Run from `frontend/`: `npm test -- app/routes/manager-search.test.ts`

Expected: FAIL because the module does not exist.

- [ ] **Step 4: Implement the pure search module**

Use `toLowerCase()` only for comparison/cache keys; never trim input or use the browser's locale to change matching semantics. Keep JSON decoding and filtering free of React state or network effects.

- [ ] **Step 5: Run the pure search tests and verify they pass**

Run from `frontend/`: `npm test -- app/routes/manager-search.test.ts`

Expected: PASS.

- [ ] **Step 6: Commit the client search rules**

```bash
git add frontend/app/routes/manager-search.ts frontend/app/routes/manager-search.test.ts
git commit -m "feat: define manager search behavior"
```

### Task 4: Build the manager picker with fresh resolution and race-safe lookup

**Files:**
- Create: `frontend/app/routes/manager-picker.tsx`
- Create: `frontend/app/routes/manager-picker.test.tsx`

**Interfaces:**
- Consumes: the Task 3 search helpers and `ApiRequestResult` from `frontend/app/auth/session.ts`.
- Produces: `ManagerPicker({ disabled, editedUserId, initialManagerId, onManagerIdChange, request }): ReactElement`, where `initialManagerId` is `string | null`, `onManagerIdChange` receives `string | null` only after an explicit select/clear action, and `request` has the same `(RequestInfo | URL, RequestInit?) => Promise<ApiRequestResult>` signature as `useSession().request`.

- [ ] **Step 1: Write failing current-manager resolution tests**

Assert a non-null initial ID triggers exactly `GET /api/users/{id}`, renders the returned full name plus email/job role, and does not call `/api/users` or consume any supplied table data. Assert no initial ID makes no resolution request. With a deferred response, assert closing/unmounting or selecting another option prevents the old response from changing the field.

- [ ] **Step 2: Write failing resolution-failure preservation tests**

For non-OK, anonymous/access-denied, thrown, and malformed responses, assert an accessible resolution error appears, `onManagerIdChange` is not called, and an explicit **Clear manager** action calls it once with `null`. This pins preservation of the parent's original ID.

- [ ] **Step 3: Write failing search, caching, and race tests**

Assert fewer than three characters and leading whitespace make no search request; `Li ` makes a request whose parsed pathname is `/api/users/search` and whose `query` parameter decodes to `Li `; typing `Li W` filters locally without another request; deleting to `Li ` reuses results; a changed seed makes one new request; a longer paste requests its first three raw characters then applies the full filter; a case-only seed change reuses results; 201 characters make no request; retry repeats the current failed seed; and an older deferred response cannot replace newer results.

- [ ] **Step 4: Write failing presentation and selection tests**

Assert duplicate names render email and job role, null job role uses a neutral display rather than `null`, keyboard selection calls `onManagerIdChange` with the selected ID, clear calls it with `null`, the edited user is absent, and loading/no-results/validation/search-error states are accessible.

- [ ] **Step 5: Run picker tests and verify they fail**

Run from `frontend/`: `npm test -- app/routes/manager-picker.test.tsx`

Expected: FAIL because `ManagerPicker` does not exist.

- [ ] **Step 6: Implement the controlled Material UI autocomplete**

Keep displayed input, selected option, active seed/results, resolution state, and search state separate. Use `AbortController` plus an active request/seed check for both lookup flows. URL-encode the raw three-character seed with `URLSearchParams`. Do not call `onManagerIdChange` for initialization or failures. Provide the explicit failed-resolution clear action and a retry action for the active failed search.

- [ ] **Step 7: Run picker tests and frontend static checks**

Run from `frontend/`: `npm test -- app/routes/manager-search.test.ts app/routes/manager-picker.test.tsx`

Expected: PASS.

Run from `frontend/`: `npm run typecheck && npm run lint`

Expected: PASS.

- [ ] **Step 8: Commit the reusable picker**

```bash
git add frontend/app/routes/manager-picker.tsx frontend/app/routes/manager-picker.test.tsx
git commit -m "feat: add manager name picker"
```

### Task 5: Integrate the picker into the Manage Users edit dialog

**Files:**
- Modify: `frontend/app/routes/users.tsx:36-52,198-256,377-414`
- Modify: `frontend/app/routes/users.test.tsx:228-322`

**Interfaces:**
- Consumes: `ManagerPicker` from Task 4 and the route's existing authenticated `request` function.
- Produces: `EditDraft.managerId: string | null`; a **Manager name** combobox keyed to the edited user; and unchanged PUT JSON with the chosen, cleared, or preserved `managerId`.

- [ ] **Step 1: Rewrite the dialog and save-flow tests before production integration**

Replace Manager ID textbox assertions with Manager name combobox behavior. Add route-level scenarios proving: the existing manager is fetched by ID when the dialog opens; selecting a search result submits its ID; clearing submits `null`; a failed resolution followed by an unrelated name/job-role edit submits the original manager ID; and closing/reopening for another user does not reuse prior picker state. Retain the existing CSRF, disabled email, roles, safe save-error, and table-row refresh assertions.

- [ ] **Step 2: Run route tests and verify they fail**

Run from `frontend/`: `npm test -- app/routes/users.test.tsx`

Expected: FAIL because the dialog still renders Manager ID and treats it as a trimmed string.

- [ ] **Step 3: Integrate `ManagerPicker` and make manager ID nullable in the draft**

Initialize `EditDraft.managerId` directly from `user.managerId`. Render `ManagerPicker` with `key={editingUser.id}`, `editedUserId`, `initialManagerId={editDraft.managerId}`, `disabled={saving}`, the session `request`, and an explicit draft update callback. Submit `editDraft.managerId` without trimming. Do not pass `loadState.users` or any table-derived manager object into the picker.

- [ ] **Step 4: Run the complete affected frontend tests**

Run from `frontend/`: `npm test -- app/routes/manager-search.test.ts app/routes/manager-picker.test.tsx app/routes/users.test.tsx`

Expected: PASS.

- [ ] **Step 5: Run full frontend verification**

Run from `frontend/`: `npm run verify`

Expected: lint, React Router type generation, TypeScript, and all Vitest tests PASS.

- [ ] **Step 6: Commit the dialog integration**

```bash
git add frontend/app/routes/users.tsx frontend/app/routes/users.test.tsx
git commit -m "feat: edit managers by name"
```

### Task 6: Document the API and run complete verification

**Files:**
- Modify: `README.md:132-160`

**Interfaces:**
- Consumes: the completed backend and frontend contracts from Tasks 1–5.
- Produces: user-facing API documentation and evidence that the complete application still passes its verification lifecycle.

- [ ] **Step 1: Document the search endpoint**

Add `GET /api/users/search?query=<name fragment>` to the User API table. Document `USER` authorization, the exact four response fields, case-insensitive literal full-name contains matching, 3–200 raw-character validation, invalid leading whitespace, valid/significant trailing whitespace with `Li ` and ` li` examples, deterministic complete results, and the unchanged `managerId` mutation field.

- [ ] **Step 2: Run focused backend verification**

Run: `./mvnw -Dtest='UserSearchQueryTests,UserRepositoryTests,UserServiceTests,UserControllerTests,UserApiComponentTests,SecurityComponentTests' test`

Expected: PASS.

- [ ] **Step 3: Run full frontend verification**

Run from `frontend/`: `npm run verify`

Expected: PASS.

- [ ] **Step 4: Run the complete Maven lifecycle verification**

Run: `./mvnw test`

Expected: `BUILD SUCCESS`; Maven's frontend verification and every Java unit, MVC, security, repository, component, and context test pass.

- [ ] **Step 5: Check the final diff and repository state**

Run: `git diff --check`

Expected: no output.

Run: `git status --short`

Expected: only the intended README change remains uncommitted before the documentation commit.

- [ ] **Step 6: Commit documentation**

```bash
git add README.md
git commit -m "docs: document user name search"
```

- [ ] **Step 7: Record completion evidence**

Run: `git status --short && git log -7 --oneline`

Expected: a clean worktree and the six implementation commits listed above after the already-committed design and plan artifacts.
