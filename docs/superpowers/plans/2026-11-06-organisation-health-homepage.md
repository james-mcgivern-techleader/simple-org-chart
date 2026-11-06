# Organisation Health Homepage Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the logged-in launchpad with a live, role-aware organisation-health dashboard that gives every user a complete overview and adds actionable attention findings for administrators.

**Architecture:** Add one read-only Spring endpoint that calculates an immutable health snapshot from the existing user, team, job-role, and reporting data. The React frontend decodes that purpose-built contract, renders the same overview for USER and ADMIN sessions, and prepends the administrator attention call to action when the server includes admin detail. Existing focused-chart URLs are reused, while the users page gains two allow-listed health filters.

**Tech Stack:** Java 25, Spring Boot 4, Spring Security, JUnit 5, Mockito, React 19, React Router 7, TypeScript 6, Material UI 9, Vitest, Testing Library

**Spec:** `docs/superpowers/specs/2026-11-05-organisation-health-homepage-design.md`

## Global Constraints

- Do not add a database migration, persisted health snapshot, scheduler, health score, or historical comparison.
- Do not treat teams spanning multiple reporting branches as unhealthy; matrix reporting is expected.
- `supplierName != null` identifies a contractor.
- Exactly one managerless root is healthy; `additionalRootCount = max(0, rootCount - 1)`, while all roots remain review candidates when the count is non-zero.
- A wide manager span means more than 10 direct reports; keep `10` as a named server constant.
- An incomplete profile means a null job role only; a null team is reported separately.
- Suspicious roles use Unicode NFKC, `Locale.ROOT` lowercase, punctuation-to-space normalization, collapsed whitespace, and optimal-string-alignment Damerau-Levenshtein over Unicode code points. Require both names to have at least five code points, distance at most two, and `1 - distance / maxLength >= 0.85`.
- Non-admin JSON must omit the `attention` property; hiding it in React is not a security boundary.
- Add no new production dependency for string similarity, charts, or icons.
- Preserve keyboard access, semantic headings, visible focus, reduced-motion behaviour, narrow-screen layout, and textual equivalents for visual metrics.

## Review Focus

- Empty organisations must return finite zero metrics and render a getting-started state rather than `NaN` or warnings (Task 2 service tests; Task 6 component tests).
- A malformed or partial health response must become a retryable safe error without retaining stale dashboard data (Task 4 API/hook tests; Task 7 home tests).
- Multiple roots must never cause the server to guess which root is wrong: count only the extras and expose all roots as candidates (Task 2 service tests).
- Unicode, punctuation, transpositions, and threshold-boundary role names must classify deterministically without splitting surrogate pairs (Task 1 matcher tests).
- Unknown `healthFilter` values and valid filters combined with `editUserId` must not break or hide the edit flow (Task 5 users-page tests).

---

### Task 1: Suspicious job-role matcher

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/health/JobRoleSimilarity.java`
- Create: `src/test/java/com/jm/simpleorgchart/health/JobRoleSimilarityTests.java`

**Interfaces:**
- Consumes: `com.jm.simpleorgchart.jobrole.JobRole`
- Produces: package-private `JobRoleSimilarity.findMatches(List<JobRole>) -> List<JobRoleSimilarity.Match>` and `Match(JobRole first, JobRole second)` for Task 2.

- [ ] **Step 1: Write the failing normalization and matching tests**

Cover these exact expectations in `JobRoleSimilarityTests`:

```java
assertThat(matches("Software Engineer", "Software Enginer")).isTrue();
assertThat(matches("Product Manager", "Product Manger")).isTrue();
assertThat(matches("UX Designer", "UX Desginer")).isTrue();
assertThat(matches("DevOps Engineer", "Dev-Ops Engineer")).isTrue();
assertThat(matches("Senior Engineer", "Engineer")).isFalse();
assertThat(matches("VP Engineering", "VP of Engineering")).isFalse();
assertThat(matches("Lead", "Leed")).isFalse(); // normalized names are shorter than five code points
```

Also assert that NFKC-equivalent text compares consistently, an emoji/supplementary code point is never split, distance two at similarity `0.85` is included, the next value below the threshold is excluded, and three roles yield each unordered pair at most once in name/id-stable order.

- [ ] **Step 2: Run the matcher test to verify it fails**

Run: `./mvnw -Dtest=JobRoleSimilarityTests test`

Expected: FAIL because `JobRoleSimilarity` does not exist.

- [ ] **Step 3: Implement the matcher contract**

Implement `JobRoleSimilarity` with:

```java
final class JobRoleSimilarity {
    static List<Match> findMatches(List<JobRole> roles);
    static boolean areSimilar(String left, String right);
    record Match(JobRole first, JobRole second) {}
}
```

Use Unicode code-point arrays and an internal optimal-string-alignment distance function. Sort a copy of the input by case-insensitive display name then UUID before generating unordered pairs; do not mutate the supplied list.

- [ ] **Step 4: Run the matcher test to verify it passes**

Run: `./mvnw -Dtest=JobRoleSimilarityTests test`

Expected: PASS.

- [ ] **Step 5: Commit the matcher**

```bash
git add src/main/java/com/jm/simpleorgchart/health/JobRoleSimilarity.java src/test/java/com/jm/simpleorgchart/health/JobRoleSimilarityTests.java
git commit -m "feat: detect suspiciously similar job roles"
```

### Task 2: Live organisation-health calculation

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/health/OrganisationHealthSnapshot.java`
- Create: `src/main/java/com/jm/simpleorgchart/health/OrganisationHealthService.java`
- Create: `src/test/java/com/jm/simpleorgchart/health/OrganisationHealthServiceTests.java`

**Interfaces:**
- Consumes: `UserService.list()`, `TeamService.list()`, `JobRoleService.list()`, and `JobRoleSimilarity.findMatches(...)` from Task 1.
- Produces: `OrganisationHealthService.calculate(boolean includeAttention) -> OrganisationHealthSnapshot`; Task 3 serializes the snapshot.

- [ ] **Step 1: Write failing overview-calculation tests**

In `OrganisationHealthServiceTests`, mock the three catalogue services and assert:

- an empty organisation returns `totalPeople=0`, `contractorCount=0`, `totalTeams=0`, zero finite averages/maxima, and empty team sizes;
- a tree with depths `0, 1, 1, 2` reports average depth `1.0`, maximum depth `2`, manager count `2`, average manager span `1.5`, and maximum span `2`;
- non-null normalized supplier names count as contractors;
- teams include empty teams and sort by member count descending, then name, then id;
- `calculate(false)` returns no attention data and never calls `jobRoleService.list()`.

- [ ] **Step 2: Run the overview tests to verify they fail**

Run: `./mvnw -Dtest=OrganisationHealthServiceTests test`

Expected: FAIL because the snapshot and service do not exist.

- [ ] **Step 3: Define the immutable snapshot contract**

Create `OrganisationHealthSnapshot` with nested records matching these Java-level properties:

```text
overview: totalPeople, contractorCount, totalTeams, teamSizes, structure
team size: teamId, teamName, colour, memberCount
structure: managerCount, averageManagerSpan, maximumManagerSpan,
           averageReportingDepth, maximumReportingDepth
attention: additionalRootCount, rootCandidates, peopleWithoutTeams,
           incompleteProfiles, onePersonTeams, similarJobRoles, wideManagerSpans
```

Use typed person/team/role-pair/wide-span records carrying the ids, names, and counts fixed by the spec. Defensive-copy every list in a compact constructor. Represent absent non-admin attention as `null` internally so Task 3 can omit it from JSON.

- [ ] **Step 4: Implement overview calculation**

Implement:

```java
@Service
@Transactional(readOnly = true)
public class OrganisationHealthService {
    static final int WIDE_MANAGER_SPAN_THRESHOLD = 10;
    public OrganisationHealthSnapshot calculate(boolean includeAttention);
}
```

Load users and teams once, build id and direct-report maps, validate missing managers/cycles before depth traversal, and calculate averages as `0.0` when their denominators are zero. Throw the existing `InvalidOrgChartException` for an invalid reporting graph so standard conflict handling is preserved.

- [ ] **Step 5: Run the overview tests to verify they pass**

Run: `./mvnw -Dtest=OrganisationHealthServiceTests test`

Expected: the overview tests PASS.

- [ ] **Step 6: Add failing administrator-attention tests**

Assert all of the following:

- zero or one root yields `additionalRootCount=0`; three roots yield `2` and return all three root candidates without designating one as wrong;
- null team and null job role populate separate people lists without overlap-by-definition;
- exactly one team member produces a one-person team while zero and two members do not;
- direct-report counts `10` and `11` put only the `11` manager in `wideManagerSpans`;
- similar-role pairs come from Task 1;
- people sort by display name then id, teams by name then id, similar pairs stably, and wide spans by count descending then name/id;
- a disconnected cycle and a missing manager throw `InvalidOrgChartException` rather than returning partial metrics.

- [ ] **Step 7: Implement administrator-attention calculation**

Only when `includeAttention` is true, load the job-role catalogue and populate all attention records using the exact rules and ordering above. Do not add a matrix-branch signal.

- [ ] **Step 8: Run all health-service tests**

Run: `./mvnw -Dtest=OrganisationHealthServiceTests,JobRoleSimilarityTests test`

Expected: PASS.

- [ ] **Step 9: Commit the health calculation**

```bash
git add src/main/java/com/jm/simpleorgchart/health/OrganisationHealthSnapshot.java src/main/java/com/jm/simpleorgchart/health/OrganisationHealthService.java src/test/java/com/jm/simpleorgchart/health/OrganisationHealthServiceTests.java
git commit -m "feat: calculate live organisation health"
```

### Task 3: Role-aware organisation-health API

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/health/OrganisationHealthResponse.java`
- Create: `src/main/java/com/jm/simpleorgchart/health/OrganisationHealthController.java`
- Create: `src/test/java/com/jm/simpleorgchart/health/OrganisationHealthControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/auth/SecurityComponentTests.java`

**Interfaces:**
- Consumes: `OrganisationHealthService.calculate(boolean)` and `OrganisationHealthSnapshot` from Task 2; `LocalUserAuthorization.hasRole(Authentication, UserRole)`.
- Produces: `GET /api/organisation-health` and its stable JSON contract for Task 4.

- [ ] **Step 1: Write failing controller contract tests**

With `@WebMvcTest(OrganisationHealthController.class)`, assert that a USER-authorized request:

- calls `service.calculate(false)`;
- returns exactly `overview` with numeric zero/decimal fields and ordered `teamSizes`;
- has no `attention` JSON property.

Assert that an ADMIN-authorized request calls `service.calculate(true)` and returns every attention array with the exact camel-case field names from the spec.

- [ ] **Step 2: Run the controller tests to verify they fail**

Run: `./mvnw -Dtest=OrganisationHealthControllerTests test`

Expected: FAIL because the endpoint does not exist.

- [ ] **Step 3: Implement the response and controller**

Create `OrganisationHealthResponse.from(OrganisationHealthSnapshot)` with nested response records mirroring the approved contract. Annotate the top-level response for non-null serialization so absent attention is omitted.

Create:

```java
@RestController
@RequestMapping(value = "/api/organisation-health", produces = MediaType.APPLICATION_JSON_VALUE)
public class OrganisationHealthController {
    @GetMapping
    @PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).USER)")
    public OrganisationHealthResponse get(Authentication authentication);
}
```

Derive `includeAttention` only from `localUserAuthorization.hasRole(authentication, UserRole.ADMIN)`; accept no role/detail request parameter.

- [ ] **Step 4: Run the controller tests to verify they pass**

Run: `./mvnw -Dtest=OrganisationHealthControllerTests test`

Expected: PASS.

- [ ] **Step 5: Add endpoint security regression coverage**

Extend `SecurityComponentTests` to assert unauthenticated requests receive `401`, a known USER receives overview without attention, and a known ADMIN receives attention. Use persisted local roles rather than OIDC claims to prove the server-side boundary.

- [ ] **Step 6: Run backend health and security tests**

Run: `./mvnw -Dtest=OrganisationHealthControllerTests,OrganisationHealthServiceTests,JobRoleSimilarityTests,SecurityComponentTests test`

Expected: PASS.

- [ ] **Step 7: Commit the endpoint**

```bash
git add src/main/java/com/jm/simpleorgchart/health/OrganisationHealthResponse.java src/main/java/com/jm/simpleorgchart/health/OrganisationHealthController.java src/test/java/com/jm/simpleorgchart/health/OrganisationHealthControllerTests.java src/test/java/com/jm/simpleorgchart/auth/SecurityComponentTests.java
git commit -m "feat: expose role-aware organisation health"
```

### Task 4: Frontend health contract and request lifecycle

**Files:**
- Create: `frontend/app/features/organisation-health/model.ts`
- Create: `frontend/app/features/organisation-health/model.test.ts`
- Create: `frontend/app/features/organisation-health/api.ts`
- Create: `frontend/app/features/organisation-health/api.test.ts`
- Create: `frontend/app/features/organisation-health/use-organisation-health.ts`
- Create: `frontend/app/features/organisation-health/use-organisation-health.test.tsx`

**Interfaces:**
- Consumes: `ApiRequest` and the Task 3 JSON contract.
- Produces: `OrganisationHealth`, `OrganisationHealthAttention`, `loadOrganisationHealth(request)`, and `useOrganisationHealth() -> { state, retry }` for Tasks 6–7.

- [ ] **Step 1: Write failing decoder tests**

Assert `decodeOrganisationHealth(value)` accepts a complete overview with omitted attention and a complete admin response. Assert it rejects negative/non-integer counts, non-finite averages, invalid colours, malformed ids/names, missing nested fields, duplicate team ids, and a present-but-partial attention object.

- [ ] **Step 2: Run decoder tests to verify they fail**

Run from `frontend`: `npm test -- app/features/organisation-health/model.test.ts`

Expected: FAIL because the model does not exist.

- [ ] **Step 3: Implement the TypeScript model and decoder**

Define types with the exact Task 3 property names. Treat `attention` as optional, require non-negative safe integers for counts, require finite non-negative numbers for averages, and reuse the lowercase six-digit team-colour rule.

- [ ] **Step 4: Run decoder tests to verify they pass**

Run from `frontend`: `npm test -- app/features/organisation-health/model.test.ts`

Expected: PASS.

- [ ] **Step 5: Write failing API and hook tests**

Assert `loadOrganisationHealth` sends `GET /api/organisation-health`, safely returns failure for anonymous/access-denied/non-OK/rejected/invalid-JSON/malformed responses, and returns decoded data on success.

For `useOrganisationHealth`, assert initial loading, successful loaded state, retry transitions back to loading and starts a fresh request, error state, abort on unmount, and that a late older response cannot replace a retried response.

- [ ] **Step 6: Implement the API and hook**

Implement:

```ts
export async function loadOrganisationHealth(request: ApiRequest): Promise<
  { status: "success"; health: OrganisationHealth } | { status: "failure" }
>;

export function useOrganisationHealth(): {
  state: { status: "loading" } | { status: "loaded"; health: OrganisationHealth } | { status: "error" };
  retry: () => void;
};
```

Use an `AbortController` per generation and clear prior loaded data immediately on retry.

- [ ] **Step 7: Run frontend contract tests**

Run from `frontend`: `npm test -- app/features/organisation-health/model.test.ts app/features/organisation-health/api.test.ts app/features/organisation-health/use-organisation-health.test.tsx`

Expected: PASS.

- [ ] **Step 8: Commit the frontend contract**

```bash
git add frontend/app/features/organisation-health
git commit -m "feat: load organisation health in the frontend"
```

### Task 5: Allow-listed people health filters

**Files:**
- Create: `frontend/app/features/users/health-filter.ts`
- Create: `frontend/app/features/users/health-filter.test.ts`
- Modify: `frontend/app/features/users/users-page.tsx`
- Modify: `frontend/app/features/users/users-page.test.tsx`

**Interfaces:**
- Consumes: existing `User` and the `healthFilter` search parameter.
- Produces: `/users?healthFilter=without-team` and `/users?healthFilter=incomplete-profile` behaviour for Task 7 links.

- [ ] **Step 1: Write failing pure-filter tests**

Define and test:

```ts
export type HealthFilter = "without-team" | "incomplete-profile";
export function decodeHealthFilter(value: string | null): HealthFilter | null;
export function applyHealthFilter(users: User[], filter: HealthFilter | null): User[];
```

Assert `without-team` selects only `teamId === null`, `incomplete-profile` selects only `jobRoleId === null`, and unknown/case-changed/blank values decode to null and preserve the full list.

- [ ] **Step 2: Run the pure-filter tests to verify they fail**

Run from `frontend`: `npm test -- app/features/users/health-filter.test.ts`

Expected: FAIL because the helper does not exist.

- [ ] **Step 3: Implement the pure filter helper**

Return a new filtered array for valid filters and the original array for null. Do not interpret arbitrary query text.

- [ ] **Step 4: Add failing users-page integration tests**

In `users-page.test.tsx`, assert each valid URL filters the rendered rows, names the active filter, and exposes `Clear filter`. Assert clearing removes only `healthFilter`, preserving `editUserId` and opening that user's edit dialog even when the user is outside the active filter. Assert an unknown filter shows the unfiltered list without an invalid-filter warning.

- [ ] **Step 5: Modify `UsersPage` to apply and clear the filter**

Decode `searchParams.get("healthFilter")`, filter only the users passed to `UsersTable`, and render a compact dismissible/clearable filter indicator above the table. Keep edit lookup against the unfiltered `state.users`.

- [ ] **Step 6: Run user filter tests**

Run from `frontend`: `npm test -- app/features/users/health-filter.test.ts app/features/users/users-page.test.tsx`

Expected: PASS.

- [ ] **Step 7: Commit the people drill-down filters**

```bash
git add frontend/app/features/users/health-filter.ts frontend/app/features/users/health-filter.test.ts frontend/app/features/users/users-page.tsx frontend/app/features/users/users-page.test.tsx
git commit -m "feat: filter people by health finding"
```

### Task 6: Shared organisation overview and USER homepage

**Files:**
- Create: `frontend/app/features/organisation-health/organisation-overview.tsx`
- Create: `frontend/app/features/organisation-health/organisation-overview.test.tsx`
- Create: `frontend/app/features/organisation-health/dashboard-state.tsx`
- Modify: `frontend/app/routes/home.tsx`
- Modify: `frontend/app/routes/home.test.tsx`

**Interfaces:**
- Consumes: `OrganisationHealth["overview"]` and `useOrganisationHealth()` from Task 4.
- Produces: `OrganisationOverview`, `HealthDashboardSkeleton`, and `HealthDashboardError` reused by the ADMIN composition in Task 7.

- [ ] **Step 1: Write failing overview component tests**

Render representative overview data and assert:

- totals label people, teams, and contractors;
- every team displays name, colour text alternative, member count, and `/org-chart?teamId=<encoded-id>` link in size-descending order;
- structure labels manager count, average/max span, and average/max depth with averages formatted to one decimal place;
- `View org chart` links to `/org-chart` and `Edit my profile` links to `/profile`;
- zero people renders a finite, calm getting-started message with no `NaN`, `Infinity`, or warning copy;
- narrow layouts do not rely on fixed pixel widths, and all visual bars retain text labels.

- [ ] **Step 2: Run the overview tests to verify they fail**

Run from `frontend`: `npm test -- app/features/organisation-health/organisation-overview.test.tsx`

Expected: FAIL because the component does not exist.

- [ ] **Step 3: Implement `OrganisationOverview`**

Create:

```ts
export function OrganisationOverview({ overview }: {
  overview: OrganisationHealthOverview;
}): ReactElement;
```

Use semantic sections, link-backed team rows/bars, CSS-grid breakpoints, existing theme colours, and text for all values. Avoid a chart dependency.

- [ ] **Step 4: Run the overview tests to verify they pass**

Run from `frontend`: `npm test -- app/features/organisation-health/organisation-overview.test.tsx`

Expected: PASS.

- [ ] **Step 5: Write failing regular-user home-state tests**

Update `home.test.tsx` to assert a USER session:

- sees a stable loading skeleton/region before the health request resolves;
- sees the complete overview and no administration/attention content on success;
- sees a page-level error with `Try again`, plus working org-chart/profile links, on failure;
- retry starts another request and replaces the error with the successful overview;
- no former `What would you like to do?` launchpad remains.

- [ ] **Step 6: Implement the shared dashboard state shell and USER composition**

`dashboard-state.tsx` owns skeleton and retryable error presentation through these exports:

```ts
export function HealthDashboardSkeleton(): ReactElement;
export function HealthDashboardError({ retry }: { retry: () => void }): ReactElement;
```

Rewrite `HomeRoute` to keep the greeting, call `useOrganisationHealth`, and render `OrganisationOverview` for loaded USER data.

- [ ] **Step 7: Run USER homepage tests**

Run from `frontend`: `npm test -- app/routes/home.test.tsx app/features/organisation-health/organisation-overview.test.tsx`

Expected: PASS for USER cases.

- [ ] **Step 8: Commit the shared overview**

```bash
git add frontend/app/features/organisation-health/organisation-overview.tsx frontend/app/features/organisation-health/organisation-overview.test.tsx frontend/app/features/organisation-health/dashboard-state.tsx frontend/app/routes/home.tsx frontend/app/routes/home.test.tsx
git commit -m "feat: replace user home with organisation overview"
```

### Task 7: ADMIN attention call to action and completed homepage

**Files:**
- Create: `frontend/app/features/organisation-health/organisation-attention.tsx`
- Create: `frontend/app/features/organisation-health/organisation-attention.test.tsx`
- Modify: `frontend/app/routes/home.tsx`
- Modify: `frontend/app/routes/home.test.tsx`

**Interfaces:**
- Consumes: `OrganisationHealthAttention`, the people filters from Task 5, and the overview/state components from Task 6.
- Produces: the final role-aware homepage.

- [ ] **Step 1: Write failing attention component tests**

Assert `OrganisationAttention`:

- reports the number of non-empty finding categories, not the total number of affected records;
- orders categories as additional roots, people without teams, incomplete profiles, one-person teams, suspicious roles, then wide spans;
- links roots to `/org-chart`, missing teams to `/users?healthFilter=without-team`, incomplete profiles to `/users?healthFilter=incomplete-profile`, each one-person team to focused `teamId`, each wide manager to focused `userId`, and suspicious pairs to `/job-roles`;
- moves zero-count categories into `Healthy signals`;
- uses advisory copy and never calls matrix reporting unhealthy;
- has descriptive keyboard-focusable link names whose meaning does not depend on colour/icon.

- [ ] **Step 2: Run attention tests to verify they fail**

Run from `frontend`: `npm test -- app/features/organisation-health/organisation-attention.test.tsx`

Expected: FAIL because the component does not exist.

- [ ] **Step 3: Implement `OrganisationAttention`**

Create:

```ts
export function OrganisationAttention({ attention }: {
  attention: OrganisationHealthAttention;
}): ReactElement;
```

Render the attention CTA as the first dashboard section. Keep finding lists compact but include every returned team, role pair, and manager link; do not silently truncate the API results.

- [ ] **Step 4: Run attention tests to verify they pass**

Run from `frontend`: `npm test -- app/features/organisation-health/organisation-attention.test.tsx`

Expected: PASS.

- [ ] **Step 5: Add failing ADMIN composition tests**

In `home.test.tsx`, assert an ADMIN sees, in order: attention CTA, the unchanged complete USER overview including full team sizes, and compact links to manage people/teams/job roles. Assert an empty organisation additionally offers `/users/import` and `/users` as administrator getting-started routes. Assert an ADMIN response with omitted attention becomes the retryable error state instead of falling back to the USER view. Assert a USER session does not render attention even if a decoded response contains it.

- [ ] **Step 6: Complete the role-aware `HomeRoute`**

For loaded data, require `attention` when the authenticated session has `ADMIN`; render `OrganisationAttention` above `OrganisationOverview`, followed by the existing three administration destinations in compact form. Regular users render only the overview.

- [ ] **Step 7: Run focused frontend tests**

Run from `frontend`: `npm test -- app/features/organisation-health app/features/users/health-filter.test.ts app/features/users/users-page.test.tsx app/routes/home.test.tsx`

Expected: PASS.

- [ ] **Step 8: Run complete verification**

Run from repository root: `./mvnw test`

Expected: BUILD SUCCESS with all backend tests passing.

Run from `frontend`: `npm run verify`

Expected: lint, typecheck, and all Vitest tests pass.

Run from repository root: `git diff --check`

Expected: no output.

- [ ] **Step 9: Commit the completed homepage**

```bash
git add frontend/app/features/organisation-health/organisation-attention.tsx frontend/app/features/organisation-health/organisation-attention.test.tsx frontend/app/routes/home.tsx frontend/app/routes/home.test.tsx
git commit -m "feat: add admin organisation health attention"
```
