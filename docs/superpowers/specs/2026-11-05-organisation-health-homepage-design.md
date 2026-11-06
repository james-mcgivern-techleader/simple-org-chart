# Organisation health homepage

## Intent

Replace the logged-in launchpad with a useful, live view of organisation health. Regular users should get a calm, read-only overview of the organisation. Administrators should immediately see the highest-value data and structure problems they can act on.

The dashboard should make better use of people, teams, job roles, supplier names, and reporting lines already stored by the application. It should not invent a health score, require historical data, or introduce new persistence.

## Goals

- Show all authenticated users an executive overview with total people, contractor count, team sizes, manager spans of control, and reporting depth.
- Show administrators an attention-first view of actionable health findings:
  - additional top-level people beyond the one expected organisation root;
  - people without teams;
  - one-person teams;
  - teams split across multiple reporting branches;
  - suspiciously similar job-role names;
  - incomplete profiles;
  - unusually wide manager spans.
- Keep overview and attention findings within one role-aware homepage rather than building two unrelated pages.
- Make every dashboard result lead somewhere useful: a filtered people list, a focused user or team chart, or the relevant management screen.
- Calculate results live from the existing domain model through one server endpoint.
- Preserve accessible loading, empty, error, keyboard, reduced-motion, and responsive behaviour.

## Non-goals

- A composite organisation-health score.
- Historical snapshots, trends, benchmarking, notifications, or scheduled calculations.
- New organisation-health database tables or schema changes.
- Editing people, teams, or job roles directly on the homepage.
- Automatically repairing or merging suspicious records.
- Making all health heuristics configurable in this iteration.
- Replacing the org chart or management pages.

## Anti-goals

- A dashboard that is only a new arrangement of navigation shortcuts.
- Hiding security-sensitive administrator details in the UI while still returning them to non-administrators.
- Fetching several full catalogues in the browser and duplicating organisation-graph logic in TypeScript.
- Presenting arbitrary scoring or false precision as an objective measure of organisation quality.
- Flagging the expected top-level leader as an error.

## Constraints and current system

- The application is a Spring Boot service with a React Router and Material UI frontend.
- Roles are `USER` and `ADMIN`. The existing homepage already branches on those roles.
- All users can open an org chart focused by `?userId=` or `?teamId=`. Administrators can manage users, teams, and job roles.
- Users already expose manager, team, job-role, role, and supplier information. A non-null normalized `supplierName` identifies a contractor.
- Team list results already include team size. The complete org chart can derive depths, direct-report counts, roots, and reporting branches.
- Job-role names are stripped and unique case-insensitively, so suspicious-role detection is about likely typos or punctuation variants rather than exact duplicates.
- The reporting graph rejects cycles and missing manager references on existing write and chart paths.
- The homepage must remain useful on narrow screens and with reduced motion.

## Approaches considered

### 1. Compute health in the browser

The homepage could fetch users, teams, roles, and the full chart and derive all metrics locally. This is initially quick, but adds multiple requests, returns more data than the page needs, duplicates graph semantics, and makes the metrics harder to reuse or test consistently.

### 2. Add one live organisation-health API — selected

A dedicated backend service calculates a purpose-built response from the existing entities. It keeps definitions such as additional roots and reporting branches in one place, provides one request for the homepage, and can omit administrator findings from non-admin responses. No database migration is needed.

### 3. Persist health snapshots

Scheduled snapshots would support trends and comparisons, but require storage, scheduling, retention semantics, and change attribution before those capabilities have been validated. This is intentionally deferred.

## Experience design

### Shared frame

The homepage retains the existing application shell. Its content begins with a compact greeting and an `Organisation health` label. The page loads as one dashboard request and renders a layout appropriate to the signed-in user's role.

### Regular-user overview

Regular users see the executive-overview direction chosen in the visual exploration:

1. A top summary row for total people, total teams, and contractors.
2. A team-size section showing all teams, including empty teams, ordered largest first with name, colour, and member count. Selecting a team opens `/org-chart?teamId=<id>`.
3. A structure section showing:
   - number of people managers;
   - average and maximum direct-report span;
   - average and maximum reporting depth.
4. A clear route to the complete org chart and a smaller route to edit the signed-in user's profile.

This presentation is descriptive rather than diagnostic. It does not expose the administrator-only issue list or affected-person identifiers.

### Administrator attention view

Administrators see the attention-first direction:

1. A heading states how many categories currently need attention, not the sum of all affected records.
2. Action cards are ordered by likely data/structure impact:
   - additional organisation roots;
   - people without teams;
   - incomplete profiles;
   - teams split across reporting branches;
   - one-person teams;
   - suspiciously similar job roles;
   - unusually wide manager spans.
3. Cards with a zero count move into a compact `Healthy signals` section rather than disappearing, so admins can see what was checked.
4. Below the attention call to action, administrators see the complete regular-user overview unchanged: headline totals, the full team-size section, structure metrics, and chart/profile routes. The attention section is additive rather than a reduced administrator variant.
5. Existing administration destinations remain available in a compact footer area, avoiding loss of current capability.

Cards use plain factual language such as `4 people may be missing a manager` and avoid claiming a definitive organisational problem.

### Loading, error, and empty states

- Loading uses stable skeleton blocks matching the eventual dashboard footprint; it must not flash the former launchpad.
- A failed request shows a page-level error with a retry action. Existing profile and org-chart navigation remains available.
- An organisation with no people shows an intentional getting-started state and, for admins, links to create/import people. Metrics must not render `NaN`, divide by zero, or imply warnings.
- Partial calculation failures are not returned. The endpoint either returns one internally consistent snapshot or fails.

## Health definitions

### Counts

- `totalPeople`: all persisted users.
- `contractorCount`: users whose normalized `supplierName` is non-null.
- `totalTeams`: all persisted teams, including empty teams.
- `teamSizes`: persisted teams with current member counts.

### Roots and reporting depth

- A root is a person with no manager.
- Exactly one root is expected and healthy.
- `additionalRootCount` is `max(0, rootCount - 1)`.
- When multiple roots exist, the endpoint returns every root as a review candidate because the system cannot know which person is the intended primary root. The UI displays the additional-root count but the drill-down opens the full chart, where all roots are visible; it must not arbitrarily label a specific person as incorrect.
- Root depth is zero. Each report increases depth by one.
- `maximumReportingDepth` is the greatest depth in the organisation.
- `averageReportingDepth` is the arithmetic mean across all people, rounded for display by the frontend to one decimal place. The API returns an unformatted numeric value.

### Manager spans

- A manager is a person with at least one direct report.
- Span is the number of direct reports, not total descendants.
- Overview returns manager count, average span, and maximum span.
- A manager span greater than 10 is initially considered unusually wide. This is a named server constant and a product heuristic, not a database setting.
- Each wide-span result links to `/org-chart?userId=<manager-id>`.

### Missing teams and incomplete profiles

- `peopleWithoutTeams` includes users whose `teamId` is null.
- `incompleteProfiles` includes users whose job role is null. Team absence is not counted again here because it has its own finding. Names and emails are required by existing invariants; supplier name is optional and does not affect completeness.
- Administrator drill-downs open `/users?healthFilter=without-team` and `/users?healthFilter=incomplete-profile` respectively.
- The users page adds these allow-listed query values as first-class filters and shows a removable filter indicator. Unknown values are ignored rather than interpreted dynamically.

### One-person teams

- A one-person team is a persisted team with exactly one member.
- Empty teams remain visible in team-size overview data but are not labelled a bus-factor issue in this iteration.
- Each one-person team links to `/org-chart?teamId=<team-id>`.

### Teams split across reporting branches

- For a given team, a branch root is a team member whose manager is null or whose manager is not a member of the same team.
- A team is split when it has more than one branch root.
- The response includes the team id, name, member count, and branch-root count.
- Selecting the finding opens `/org-chart?teamId=<team-id>`, whose existing focused-team view already renders those branches.

### Suspiciously similar job roles

- Comparison is performed after Unicode NFKC normalization, lowercasing with `Locale.ROOT`, converting punctuation to spaces, and collapsing whitespace.
- Identical normalized values should not occur because existing uniqueness rules already prevent the important exact-duplicate cases.
- Distance uses the optimal-string-alignment variant of Damerau-Levenshtein, including adjacent transpositions. Length and distance operate on Unicode code points rather than UTF-16 code units.
- Similarity is `1 - (distance / max(leftCodePointLength, rightCodePointLength))`.
- Two distinct roles are suspicious when both normalized names are at least five code points and their similarity is at least 0.85 with an edit distance no greater than two.
- Each unordered role pair is returned once in stable name order.
- This is advisory. The card links to `/job-roles`; no automatic merge or rename is offered.
- The matching function is isolated and directly unit tested so the heuristic can evolve without changing transport or persistence.

## Backend design

### Endpoint

Add `GET /api/organisation-health`, authorized for `USER` and above.

The response has two top-level sections:

- `overview`, always present for authenticated users;
- `attention`, present only when the authenticated local user has `ADMIN`.

Non-admin responses must omit administrator issue details at serialization time. The frontend role check controls presentation but is not the security boundary.

The response uses typed records rather than a generic list of key/value metrics. The exact Java names are left to the builder, but the contract contains:

```text
overview
  totalPeople
  contractorCount
  totalTeams
  teamSizes[] { teamId, teamName, colour, memberCount }
  structure
    managerCount
    averageManagerSpan
    maximumManagerSpan
    averageReportingDepth
    maximumReportingDepth

attention (admin only)
  additionalRootCount
  rootCandidates[] { userId, fullName }
  peopleWithoutTeams[] { userId, fullName }
  incompleteProfiles[] { userId, fullName }
  onePersonTeams[] { teamId, teamName }
  splitTeams[] { teamId, teamName, memberCount, branchRootCount }
  similarJobRoles[] { firstRoleId, firstRoleName, secondRoleId, secondRoleName }
  wideManagerSpans[] { userId, fullName, directReportCount }
```

Arrays are stable and deterministic: people and roles by display name then id, teams by name then id, and wide spans by count descending then name. Overview team sizes are ordered by member count descending then team name.

### Calculation service

Add an organisation-health service in its own package. It reads users, teams, and job roles once within a read-only transaction and constructs maps for users, team membership, and reports. It validates or safely relies on the existing reporting invariants before traversing the graph.

The service calculates one immutable snapshot in linear time for people and teams, plus pairwise job-role comparison. Pairwise role comparison is acceptable for the current catalogue size; the matching function remains isolated if indexing is needed later.

The service must avoid calling the public org-chart service merely to re-flatten a response DTO. Shared graph primitives may be extracted only if doing so clearly reduces duplication without coupling health calculations to presentation-specific chart loading.

The controller determines whether administrator detail is included from the authenticated local user's persisted roles. It does not accept a client-controlled role or detail parameter.

### Failure behaviour

Invalid reporting structure continues to surface through the application's standard API error handling. The endpoint does not silently skip malformed users or calculate partial metrics. No new write path or concurrency guard is required because the operation is read-only and results are request-scoped.

## Frontend design

Add an `organisation-health` feature with:

- runtime decoding for the endpoint response, including the optional admin section;
- an abortable request hook with `loading`, `loaded`, and `error` states;
- pure formatting and ordering helpers where useful;
- presentational overview, attention, and signal components.

`HomeRoute` remains responsible for selecting the regular-user or administrator composition from the authenticated session. If an administrator session receives a response without `attention`, treat it as an error rather than quietly showing the regular-user experience.

Links are constructed by the frontend from typed ids and allow-listed finding kinds. Existing focused-chart query parameters are reused. The manage-users page reads `healthFilter`, applies the corresponding predicate before its existing text search and sort, and keeps `editUserId` compatible with the filter.

Use semantic sections and headings. Finding cards are links with descriptive accessible names; colour and icons are supplementary. Counts use real text, not chart-only labels. Team-size visualization has an accessible list/table equivalent in the same component. Motion remains subtle and obeys the existing reduced-motion theme rule.

## Testing and verification

### Backend

- Service tests cover empty, single-person, normal tree, and multi-root organisations.
- Tests prove one root is healthy and only `rootCount - 1` is counted as additional.
- Tests cover contractor counting, empty and one-person teams, team sizes, direct-report spans, average/max depths, and the wide-span threshold boundary.
- Split-team tests cover one contiguous branch, multiple branches, a root team member, and managers outside the team.
- Similar-role tests cover punctuation, transposition, short names, threshold boundaries, stable pair ordering, and false-positive guards.
- Controller/security tests prove users receive overview only, admins receive attention, and unauthenticated callers are rejected.
- Contract tests cover deterministic ordering and empty-array/zero semantics.

### Frontend

- Home tests cover regular-user overview, administrator attention view, loading, retryable error, and empty organisation.
- Decoder and hook tests reject malformed data and abort stale requests.
- Link tests verify focused user/team chart URLs and management destinations.
- User-page tests cover each allow-listed `healthFilter`, unknown filters, clearing a filter, and coexistence with `editUserId`.
- Accessibility assertions cover heading structure, link names, text alternatives for the team-size visualization, and keyboard focus.
- Responsive behaviour is checked at narrow and desktop widths.

Run focused backend and frontend tests during implementation, followed by the repository's full Maven and frontend verification commands.

## Decisions left to the builder

- Exact component and record names consistent with neighbouring packages.
- Whether small shared dashboard UI primitives live inside the health feature or a general components directory; prefer feature-local until there is a second consumer.
- Exact skeleton dimensions, icon paths, spacing, and responsive breakpoints within the chosen visual direction and existing theme.
- Whether averages are represented internally as `double` or `BigDecimal`, provided the JSON remains numeric, finite, and consistently tested.
