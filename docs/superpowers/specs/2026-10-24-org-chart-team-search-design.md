# Org Chart Team Search Design

## Intent

Extend the organisation-chart search so a person can search either for one user or for one team. User mode keeps the existing focused management-path behaviour. Team mode returns the reporting relationships induced by members of the selected team: only team members appear, and a member is nested under their real manager only when that manager is also in the selected team. Otherwise the member is a separate root.

Success means the search mode is explicit and accessible, both modes share the established autocomplete and submission semantics, committed searches are URL-addressable, team results preserve real user identifiers and manager IDs for later dynamic expansion, and ambiguous or invalid states fail safely rather than showing a misleading partial chart.

## Goals

- Add **User** and **Team** radio buttons to the org-chart search controls, with User selected initially when the URL contains no focus.
- Keep the existing three-character minimum, 200-character maximum, leading-whitespace validation, literal case-insensitive substring matching, deterministic ordering, seed caching, local narrowing, request cancellation, retry, and explicit-submit behaviour in both modes.
- Preserve the visible input text when the radio selection changes, clear the incompatible selected option, and immediately run the newly selected autocomplete when that text is valid.
- Reset a focused chart to a freshly loaded full chart when the radio selection changes, while preserving the input text for the new autocomplete mode.
- Rename the existing user endpoint outright to `GET /api/org-chart/focused-user/{userId}`; do not retain `/focused/{userId}` as an alias.
- Add `GET /api/org-chart/focused-team/{teamId}`, returning a JSON array representing the selected team's induced reporting forest.
- Add `GET /api/teams/search?query=...` with the same query rules as user autocomplete.
- Use mutually exclusive `userId` and `teamId` browser query parameters for committed searches and preserve unrelated query parameters.
- Reject a URL containing both focus parameters as ambiguous; do not choose one silently or start a focused request.
- Return `200` with an empty array for a known team with no users, and show a team-specific empty state.
- Preserve each returned user's real `managerId`, including when that manager is omitted from the team forest.

## Non-goals

- Dynamic expansion of an omitted manager or report. The response must preserve the IDs needed for that later feature, but this increment does not fetch or insert nodes interactively.
- Including non-team managers as contextual nodes in a team result.
- Reconnecting team members across omitted managers. If Alice (Team A) manages Bob (Team B), who manages Carol (Team A), Alice and Carol are separate roots.
- Fuzzy, tokenized, phonetic, email, job-role, or colour search.
- Pagination, result limits, ranking changes, or new frontend dependencies.
- Retaining the old `/api/org-chart/focused/{userId}` route.
- Changing stored users, teams, reporting lines, or database schema.
- Encoding transient input text or autocomplete candidates in the URL.

## Constraints

- Keep the existing React 19, TypeScript, Material UI, React Router, AntV G6, Spring Boot, JPA, and PostgreSQL stack.
- Keep `GET /api/org-chart` and its full-forest contract unchanged.
- Keep the existing user-search response and focused-user tree semantics unchanged apart from the endpoint path rename.
- Both focused org-chart routes and both search routes require a recognized local user with the `USER` role.
- The team forest's array position and nested `reports` define its displayed roots and edges. A top-level team member may legitimately have a non-null `managerId` referring to an omitted user.
- Existing uncommitted colour-key changes in `org-chart-page.tsx` and its test are current user work and must be preserved.

## Approaches considered

### Dedicated team-search endpoint — selected

Add `/api/teams/search?query=...` with server-side literal substring matching and the same validation contract as `/api/users/search`. The frontend uses a team-specific autocomplete controller with the existing three-character remote seed and local narrowing behaviour.

This keeps network and response size bounded by the matching catalogue subset, gives the two modes genuinely equivalent request semantics, and provides a stable contract for future consumers. It requires a small team query value, repository search, response tests, and frontend controller.

### Load the complete team catalogue after three characters

Call `GET /api/teams` after the threshold, cache the complete catalogue, and filter locally. This adds less backend code but downloads unrelated teams on every cold autocomplete and only superficially matches user search semantics. It was rejected because its scaling and request contract diverge from the selected user-search model.

### Generic focused endpoint with a type discriminator

Replace explicit routes with a single endpoint such as `/api/org-chart/focused?kind=team&id=...`. This centralizes dispatch but weakens response typing because user focus returns one tree while team focus returns a forest, and it conflicts with the requested `focused-user` and `focused-team` vocabulary. It was rejected.

## Backend design

### REST contracts

The org-chart controller exposes:

- `GET /api/org-chart` → the unchanged full forest array.
- `GET /api/org-chart/focused-user/{userId}` → one focused `OrgChartResponse` object using the existing management-path-plus-selected-subtree semantics.
- `GET /api/org-chart/focused-team/{teamId}` → an array of `OrgChartResponse` roots for the team's induced forest.

The old `/api/org-chart/focused/{userId}` mapping is removed. Requests to it receive the application's normal unmapped-route response.

The focused-team service resolves the team first. An unknown ID raises the existing `TeamNotFoundException` and produces `404 TEAM_NOT_FOUND`. A known team with no members returns `200 []`. A malformed UUID follows the established `400 INVALID_REQUEST` mapping. An invalid reporting graph produces the existing stable `409 ORG_CHART_INVALID` response without leaking user emails or roles.

`GET /api/teams/search?query=...` returns the existing team projection (`id`, `name`, and `colour`) as an array. It applies the same external query constraints as user search:

- at least 3 and at most 200 UTF-16 code units;
- no leading whitespace;
- raw trailing whitespace remains significant;
- `%`, `_`, and the escape character are matched literally;
- case-insensitive substring matching; and
- deterministic order by case-insensitive team name, then ID.

The frontend queries using the first three raw characters and narrows the returned seed results locally as more characters are typed. Team names are already unique case-insensitively at mutation boundaries, so no duplicate-name disambiguation is needed. Suggestions show the team name and its colour swatch.

### Team-forest construction

`OrgChartService.getFocusedTeamOrgChart(UUID teamId)` remains inside the service's read-only transaction and uses one in-memory catalogue snapshot. It:

1. resolves the selected team, distinguishing an unknown team from a known empty team;
2. loads users once and constructs a duplicate-rejecting `usersById` map;
3. validates manager references and cycles for the loaded reporting graph so a corrupt relationship cannot produce a plausible partial forest;
4. selects users whose `teamId` equals the requested team;
5. treats a selected user as a root when their manager is null or their manager is not selected;
6. nests a selected user beneath their manager only when that immediate manager is also selected;
7. preserves the user's original `managerId` in every response node; and
8. enriches nodes with the existing team and job-role summaries.

Every selected user appears exactly once. Traversal and validation use visited states and are bounded by the number of loaded users. Result and child order follow the deterministic existing user catalogue order; no additional product-significant ranking is introduced.

Reporting-graph validation uses an iterative three-colour traversal over the complete loaded user catalogue before team filtering. Each user ID is `UNSEEN`, `VISITING`, or `VALIDATED`. For every unvalidated user, follow its single `managerId` chain while marking encountered users `VISITING` and recording the current path. A missing manager ID raises `InvalidOrgChartException`; encountering a `VISITING` user raises the same exception for a cycle; reaching a null manager or a `VALIDATED` user proves termination, after which every ID on the current path becomes `VALIDATED`.

The traversal is iterative rather than recursive so organisation depth cannot exhaust the Java call stack. Every user changes state at most twice, giving `O(users)` time and `O(users)` auxiliary memory. Because validation precedes filtering and covers every loaded user, it rejects self-cycles, same-team cycles, cross-team cycles, and disconnected cycles even when the malformed component is unrelated to the selected team. This is intentional: a focused-team endpoint never presents a plausible partial view of a globally invalid reporting graph.

For:

```text
Alice (Team A)
└── Bob (Team B)
    └── Carol (Team A)
```

the Team A response is structurally:

```text
Alice (managerId = null)
Carol (managerId = Bob's ID)
```

Alice and Carol are separate array roots. Bob does not appear. Carol retains Bob's ID so later node expansion can request real context without reconstructing identity.

### Search-domain implementation

Team search follows the user-search boundary rather than loading all teams and filtering in the controller. A validated team-search query value owns length, whitespace, and SQL-LIKE escaping rules. The repository performs an escaped, case-insensitive contains query with deterministic ordering. The service and controller remain thin and return the existing `TeamResponse` projection.

The implementation may extract a small shared search-query primitive only if doing so reduces real duplication without weakening domain naming or changing the existing user contract. A speculative generic search framework is out of scope.

## Frontend design

### Canonical view state and URLs

The page models committed chart focus as a discriminated state:

- no focus → `GET /api/org-chart`;
- `{ kind: "user", id }` from `?userId=` → `GET /api/org-chart/focused-user/{id}`;
- `{ kind: "team", id }` from `?teamId=` → `GET /api/org-chart/focused-team/{id}`;
- both parameters present → an ambiguous-URL error and no chart request.

Generated URLs never contain both focus parameters. Submitting a user deletes `teamId` and sets `userId`; submitting a team deletes `userId` and sets `teamId`. Search and reset navigation preserve unrelated parameters and create normal browser-history entries. Back and Forward derive mode and chart loading from the restored URL.

On initial navigation, `userId` selects User mode, `teamId` selects Team mode, and no focus parameter defaults to User mode. A direct team URL resolves its display option through the existing `GET /api/teams/{id}` contract so the input and an empty-team message can show the team name and colour even when the forest is empty.

If both focus parameters are present, the page displays a safe ambiguity alert with **Reset search**. Reset removes both focus parameters, preserves unrelated parameters, selects User mode, and starts a fresh full-chart request.

### Mode switching

The radio group is labelled for assistive technology and contains **User** and **Team** choices. Changing it performs one state transition:

1. capture the input's currently visible text, including a selected option's label;
2. clear the mode-specific selected option;
3. change the active autocomplete mode;
4. remove both committed focus parameters while preserving unrelated URL parameters;
5. if the chart was focused, start a fresh full-chart request and replace the old chart with loading state; and
6. pass the captured text to the new autocomplete, which immediately validates it and starts the appropriate search when at least three valid characters are present.

Changing mode never treats a user option as a team option or vice versa, and never commits a chart search automatically. The user must select a valid suggestion in the new mode and activate Search. When already on the full chart, switching mode does not make a redundant full-chart request; it only changes the controls and reruns autocomplete.

The selected radio mode is local while there is no committed focus. Consequently, a hard reload of `/org-chart` defaults to User, while a committed `userId` or `teamId` restores the corresponding mode.

### Autocomplete and submission

The search control owns a discriminated selected value and shared visible input text. User mode composes the existing user autocomplete. Team mode mirrors its controller semantics:

- zero to two characters produce no remote request;
- the first three valid raw characters form the remote seed;
- later input narrows those results locally by team name;
- normalized seeds reuse a per-controller cache;
- a changed seed aborts obsolete work and rejects stale completion;
- validation, empty, loading, and retryable failure states are accessible;
- typing after selection clears that selection;
- selecting a suggestion enables Search but does not navigate; and
- Enter may submit only after selection, through the same explicit form path.

The Search button is disabled without a valid selection and during committed chart navigation. Autocomplete lookup failure affects only the controls and leaves the current chart state intact.

### Chart loading and decoding

The org-chart API layer retains separate decoders for its different shapes:

- full forest: array roots must be real organisation roots with `managerId: null`;
- focused user: one tree whose outer node has `managerId: null`;
- focused team: array roots may have non-null `managerId`, while every nested child must still name its enclosing parent as manager.

All decoders validate recursively and fail atomically on malformed nodes, duplicate returned user IDs, or inconsistent nested relationships. The chart request hook accepts the discriminated committed focus, aborts obsolete loads, and prevents stale completions from replacing a newer URL state.

User focus continues to pass `focusedUserId` into the graph for its selected/detailed initialization and focused collapse policy. Team focus passes no focused user: it renders the returned forest using the established full-forest progressive-collapse policy. The accessible hierarchy contains every returned team member, including visually collapsed members. The existing static team colour key derives from the returned forest and therefore shows the teams actually present.

### Empty and error states

- Full forest empty: retain the existing `No users found.` state.
- Focused team known but empty: show `No users found in <team name>.` and keep **Reset search** available.
- Focused-user request, decode, or render failure: retain the focused-chart error with Reset.
- Focused-team request, decode, or render failure: show the same stable focused-chart recovery pattern with team-specific wording and Reset.
- Ambiguous `userId` plus `teamId`: show an invalid-search-URL alert, make no chart request, and offer Reset.
- Autocomplete search failure: show an inline retry action without replacing the chart.

Reset search removes both focus parameters, clears the committed selection, keeps the current radio mode for an ordinary focused-user or focused-team reset, and loads a fresh full chart. The ambiguous-URL reset uses the safe User default because no valid mode can be inferred.

## Correctness, security, and performance

- All new read endpoints use the same recognized-local-user and `USER` authorization boundary as existing org-chart and user-search reads.
- External query strings and path IDs are validated at controller boundaries; frontend path segments are encoded.
- Team filtering does not mutate entities or fabricate manager relationships.
- Duplicate users, missing managers, and cycles are rejected before a team forest is returned.
- Focused-team construction is linear in the loaded users plus returned edges after catalogue loading, with no per-user database lookup.
- Search queries use escaped literal matching so wildcard characters cannot broaden results accidentally.
- Frontend request cancellation plus generation checks cover mode changes, URL changes, retries, unmount, and Back/Forward races.
- Stable API errors and frontend copy do not expose emails, roles, or internal exception messages.
- No schema migration, new dependency, background job, or deployment flag is required.

## Testing

Backend tests cover:

- team-search validation parity with user search;
- literal wildcard and escape-character matching;
- case-insensitive substring matching and deterministic ordering;
- `USER`, `ADMIN`, anonymous, and unknown-local-principal authorization;
- focused-user path renamed with the old path absent;
- one selected-team hierarchy with adjacent same-team members nested;
- same-team members separated by an out-of-team manager becoming separate roots;
- preservation of a top-level member's non-null real `managerId`;
- exclusion of all non-team users;
- every selected user returned exactly once;
- known team with no users returning `200 []`;
- unknown and malformed team IDs returning stable `404` and `400` errors;
- duplicate IDs, missing managers, and cycles returning `409 ORG_CHART_INVALID`;
- self-cycles, multi-user same-team cycles, cross-team cycles, disconnected cycles, and valid users sharing one manager; and
- one bounded catalogue load per focused-team request.

Frontend tests cover:

- User default and radio-group accessibility;
- mode derived from direct `userId` and `teamId` URLs;
- both parameters producing an error and no chart request;
- switching mode preserving raw text, clearing selection, resetting a focused chart, and searching the new domain;
- zero-to-two-character suppression and three-character team request seeding;
- local team narrowing, cache reuse, retry, cancellation, and stale-result rejection;
- team swatches and names in suggestions;
- explicit selection and Search requirements in both modes;
- mutually exclusive URL writes with unrelated parameters preserved;
- direct team hydration, including an empty team;
- focused-team forest decoding with non-null top-level manager IDs;
- malformed or duplicate forest rejection;
- Back and Forward across full, user, and team states;
- stale chart completion ignored after switch or reset;
- focused-team empty, request-error, decode-error, and render-error recovery;
- graph input and accessible hierarchy containing exactly the returned team forest; and
- regression coverage for focused-user search, graph initialization, the static colour key, and full-chart behaviour.

Verification runs focused tests during TDD, the complete Maven suite, frontend lint/typecheck/tests, and the production frontend build.

## Documentation, rollout, and rollback

README API documentation is updated for the endpoint rename, new focused-team response rules, non-null manager IDs on filtered roots, team search contract, authorization, errors, and URL parameters. The old focused-user path is explicitly removed rather than deprecated.

No stored data or configuration changes are required. Backend and frontend must be deployed together because the user-focused path rename is intentionally breaking. Rollback restores the previous route and frontend request path and removes team-mode code; no data rollback is needed.

## Builder calls

- Use `GET /api/teams/{id}` to hydrate direct team URLs rather than changing the focused-team forest into a metadata wrapper.
- Show a team colour swatch in team autocomplete results using the colour already present in `TeamResponse`.
- Keep radio mode local when no focus parameter exists; do not add a third URL parameter solely for transient mode.
- Use ordinary push navigation for submitted searches, radio-triggered focused resets, and Reset search so browser Back can restore the prior committed view.
- Avoid a generic cross-domain autocomplete abstraction unless extraction is demonstrably smaller than keeping user and team controllers explicit.
