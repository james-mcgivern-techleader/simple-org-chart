# Org Chart User Search Design

## Intent

Add a URL-addressable user search to the organisation chart so someone can move from the full organisation forest to one focused reporting tree. A focused tree shows the selected user's complete management path, excludes unrelated branches above that user, and retains the selected user's complete descendant subtree.

Success means a user can find an employee by name, explicitly run the search, see that employee immediately in context, share or reload the focused URL, use browser Back and Forward normally, and recover from any focused-tree failure by resetting to a freshly loaded full chart.

## Goals

- Keep the existing full organisation forest as the default `/org-chart` view.
- Add a full-name autocomplete that reuses the existing user-search validation, matching, ordering, and duplicate-name disambiguation semantics.
- Keep the Search button disabled until an autocomplete result has been selected.
- Encode the committed focused user as `/org-chart?userId=<uuid>`; do not encode uncommitted input or candidate results.
- Add a `USER`-authorised backend endpoint that returns one focused recursive org-chart tree.
- Include only the topmost-manager-to-selected-user path above the selected user, with no ancestor sibling branches.
- Include the selected user's complete descendant subtree.
- Automatically expose and select the focused user in the graph while preserving progressive disclosure below that user's direct reports.
- Reject missing or cyclic reporting structures atomically instead of returning a partial tree.
- Replace the chart with a focused-search error and a **Reset search** link when the focused endpoint fails.
- Make Reset search remove the URL parameter and issue a fresh full-chart request.

## Non-goals

- Fuzzy, tokenized, email, job-role, phonetic, or ranked search.
- Changing the three-character minimum, 200-character maximum, literal substring matching, case handling, result ordering, or local narrowing rules of the existing user search.
- Encoding transient autocomplete text or options in the URL.
- Adding pagination, server-side search result limits, caching, or new frontend dependencies.
- Changing reporting relationships or adding manager foreign keys in this increment.
- Validating or changing the existing full-forest endpoint beyond preserving its current behaviour.
- Showing the unrelated reports of any ancestor above the selected user.

## Constraints and important choices

- The existing React 19, TypeScript, Material UI, React Router, AntV G6, Spring Boot, JPA, and PostgreSQL stack remains unchanged.
- `GET /api/org-chart` remains the full-forest endpoint and keeps its response contract.
- The new endpoint is `GET /api/org-chart/focused/{userId}` and returns one `OrgChartResponse` object whose outer node is the selected user's topmost manager, or the selected user when they have no manager.
- Both org-chart endpoints require the local `USER` role and are read-only.
- `userId` in the browser query string is the canonical focused-view state. An absent parameter means the full forest; any present value requests the focused endpoint, allowing the backend to return the established `400` response for a malformed UUID and `404` for an unknown user.
- Search input state remains local. Selecting an option does not change the URL or chart until Search is activated.
- The existing modified `frontend/app/components/app-shell.tsx`, `frontend/app/components/app-shell.test.tsx`, and `frontend/app/routes/home.test.tsx` are unrelated user work and must not be overwritten or included in feature commits.

## Approaches considered

### Build from one indexed catalogue snapshot — selected

Load users, teams, and job roles once, index them, validate and collect the selected user's ancestor path, recursively build the selected user's descendant subtree, then wrap that subtree in the ancestors from nearest to topmost. Each ancestor wrapper has exactly one report.

This matches the current in-memory org-chart architecture, uses a fixed number of catalogue loads, makes missing-manager and cycle failures explicit, and avoids a persistence-specific implementation.

### Build the full forest, then find and prune

Build the current full response, locate the selected node, and remove ancestor sibling branches. This is superficially smaller, but the existing full builder omits components that do not reach a null-manager root and therefore cannot reliably distinguish an unknown selection from an orphan or cycle. It was rejected because it conflicts with atomic validation.

### Recursive PostgreSQL queries

Use recursive CTEs to retrieve ancestors and descendants. This could reduce application-side work for a very large organisation, but it introduces PostgreSQL-specific graph construction, duplicates enrichment logic, and is unsupported by a measured performance need. It is deferred.

## Backend design

### Focused endpoint contract

`GET /api/org-chart/focused/{userId}` returns the existing recursive org-chart representation as a single object. For this reporting structure:

```text
Alice
├── Bob
│   ├── Carol
│   │   └── Carol's report
│   └── Bob's other report
└── Alice's other report
```

a request focused on Carol returns:

```text
Alice
└── Bob
    └── Carol
        └── Carol's report
```

The response uses the same node fields as the full endpoint: `id`, `fullName`, `email`, nullable `managerId`, sorted `roles`, nullable `team`, nullable `jobRole`, and recursive `reports`. The topmost returned node has `managerId: null` because it is the real organisation root; every nested relationship must agree with the child's `managerId`.

The controller maps the service result through `OrgChartResponse.from`, returns `200`, and applies the same explicit `USER` authorisation as the full endpoint.

### Focused-tree construction

`OrgChartService` retains the read-only transaction boundary. A focused request loads each catalogue once and constructs:

- a `usersById` map;
- a deterministic `reportsByManagerId` map in existing user-list order;
- team and job-role lookup maps; and
- a visited-ID set for traversal validation.

The selected ID must resolve to a user. Walking `managerId` upward must reach a user with no manager. Every referenced manager must exist, and no ID may be visited twice. The service then recursively builds the selected user's complete descendant subtree, rejecting any repeated ID. Finally, it wraps that subtree in the collected ancestors, giving each ancestor only the next node on the path as its reports list.

Unknown selected users continue to use `UserNotFoundException` and return `404 USER_NOT_FOUND`. A missing referenced manager, repeated user, or cycle raises a focused-org-chart structure exception mapped to `409 ORG_CHART_INVALID`. Error messages may identify record IDs for diagnosis but the frontend displays only stable generic copy.

No partial response is emitted. Team and job-role enrichment keeps the full endpoint's current nullable fallback behaviour; this feature does not broaden catalogue-integrity rules.

### User-search projection

The existing `GET /api/users/search?query=...` remains the autocomplete endpoint, including its raw-query validation, literal case-insensitive contains matching, deterministic ordering, and full result set. Its projection gains an additive nullable `jobRoleName` field while retaining `jobRoleId`. This allows the org-chart autocomplete to display the same email and job-role context without loading the complete job-role catalogue, and it remains compatible with the existing manager picker.

The frontend decoder treats both `jobRoleId` and `jobRoleName` as nullable strings. Existing manager resolution through `GET /api/users/{id}` may still obtain the display name from its already-loaded job-role map; the search response itself supplies the name to new consumers.

## Frontend design

### URL-driven loading

The org-chart page reads `userId` with React Router search-parameter APIs. Its load operation is derived only from that committed parameter:

- no `userId`: request `GET /api/org-chart` and decode a forest;
- `userId` present: request `GET /api/org-chart/focused/{encoded userId}` and decode one recursive node;
- parameter changed by Search, Reset search, Back, or Forward: abort the obsolete request and load the new URL state;
- unmount or a newer URL state: ignore any stale completion.

The page does not issue the full request before a focused request when opened from a focused URL. Loading replaces the chart area with its existing progress treatment. A successful direct focused load derives the selected user's autocomplete display option from the returned tree and the `userId` parameter.

Activating Search writes the selected option's ID to `userId` using navigation that creates a browser-history entry. Reset search removes only `userId`, preserves unrelated future query parameters, clears the committed autocomplete selection, and triggers a fresh full request. Back and Forward therefore restore full and focused views through ordinary URL navigation and fresh API loads.

### Search controls

A focused org-chart search component sits above the chart state. It uses Material UI Autocomplete and the existing user-search request/validation rules:

- zero to two characters make no request;
- the first three valid characters form the remote search seed;
- later characters narrow the returned seed results locally;
- leading whitespace and values over 200 characters are rejected locally;
- changing the first-three-character seed starts a new cancellable lookup;
- stale results cannot replace current options;
- duplicate names are distinguished by email and job-role name;
- empty, loading, validation, and retryable search-error states remain accessible.

The Search button is disabled when there is no selected option or while the committed chart navigation is loading. Typing after a selection clears the selected option and disables Search. Choosing an option enables Search but does not change the currently displayed chart. Pressing Enter while the button is enabled may submit through the same explicit search action; autocomplete selection alone never navigates.

Search lookup failure is local to the controls and does not replace the current chart. Only a committed focused-tree request failure produces the chart-replacing focused error.

### Focused graph state

`OrgChartGraph` gains an optional `focusedUserId`. Full-forest rendering passes no focused ID and preserves today's collapse and selection behaviour. Focused rendering passes the URL user ID.

The pure graph model marks the exact root-to-focused-user path and computes focused initial collapse state:

- every ancestor through the focused user is expanded;
- the focused user is expanded so direct reports are visible;
- any direct report of the focused user that has reports starts collapsed;
- deeper descendant managers retain progressive collapse;
- the focused node starts in selected and detailed states, even below the normal detail zoom threshold.

Graph initialization validates that the focused ID occurs exactly once and is reachable from the returned root. A mismatch is a graph-rendering failure rather than a best-effort display. Ordinary pointer selection, expansion, collapse, pan, and zoom continue to work after initialization.

The visually hidden accessible hierarchy contains the complete focused response, including descendants that begin visually collapsed. The focused user's initial visual selection does not add redundant focusable Canvas controls.

### Page and error states

The full view retains its existing loading, empty, request-error, graph-render-error, and accessible-hierarchy behaviour.

A focused request or focused-response decoding failure replaces the graph and semantic hierarchy with an error alert stating that the focused org chart could not be loaded. The alert contains a link labelled **Reset search**. Reset changes the URL first and leaves the loading indicator visible while a fresh full request runs; the full graph appears only after that request succeeds.

A focused graph-rendering failure uses the same focused error treatment because the requested result cannot be presented reliably. When a locally initiated focused request fails, the autocomplete retains its selected option so the failed context remains visible. A direct invalid or unknown URL may have no resolved display option; Reset search remains available.

## Correctness, security, and performance

- Both the search and focused endpoints require a recognized local user with the `USER` role; anonymous and unrecognized principals retain the established JSON `401`/`403` behaviour.
- User IDs come from the selected option or URL and are encoded into the request path. Spring UUID conversion validates the path boundary.
- All graph traversal is bounded by the number of loaded users. Visited sets make cycle detection deterministic and prevent recursion from looping indefinitely.
- The focused service uses one load per catalogue, matching the full endpoint's query profile. No N+1 manager lookup is introduced.
- Search request cancellation and generation checks prevent out-of-order options. Chart request cancellation and generation checks prevent stale URL results from replacing the active view.
- Error telemetry must not include email addresses or roles. Existing server request/error logging is sufficient; no new analytics or user-search logging is added.

## Testing

Backend unit and MVC tests cover:

- a root selection;
- a deeply nested selection with all ancestors, no ancestor siblings, and the complete selected subtree;
- selected-user direct reports and deeper descendants;
- one catalogue load each per focused request;
- unknown selected user (`404`);
- missing manager and reporting cycle (`409 ORG_CHART_INVALID`);
- the exact focused recursive response and sorted roles;
- `USER`, `ADMIN`, anonymous, and unrecognized-principal authorization;
- malformed UUID handling; and
- the additive nullable `jobRoleName` user-search field.

Frontend API, controller, model, graph, and page tests cover:

- initial full load with no URL parameter;
- direct focused load without an unnecessary full request;
- three-character remote search, local narrowing, duplicate-name context, retry, and stale-result suppression;
- Search disabled for typed text and enabled only for a selected option;
- Search writing `userId` and loading the focused endpoint;
- focused response decoding as one tree;
- automatic expansion of every ancestor, the focused user and direct reports;
- initial selected/detailed state for the focused node;
- progressive collapse below the focused user's direct reports;
- Back and Forward transitions between full and focused URLs;
- chart-replacing focused request, decoder, and graph errors;
- Reset search removing the parameter and making a fresh full request;
- stale focused completion ignored after Reset search; and
- the complete accessible hierarchy in successful full and focused views.

Verification runs focused backend and frontend tests, the complete Maven suite, frontend lint/typecheck/tests, and the production frontend build.

## Documentation, rollout, and rollback

README API documentation gains the focused endpoint, its single-tree response, `USER` authorization, structural failure semantics, and the additive search projection field. The org-chart page needs no deployment configuration or migration.

The change is backward compatible: the existing full endpoint remains intact, the user-search response change is additive, and an absent `userId` retains the current experience. Rollback consists of removing the focused endpoint, controls, URL handling, and focused graph initialization; no stored data or schema rollback is required.

## Builder calls

- Use `409 ORG_CHART_INVALID` for a present selected user whose manager structure cannot produce a complete focused tree; retain `404 USER_NOT_FOUND` for an unknown selected ID.
- Return one object from the focused endpoint rather than a one-element array because the contract guarantees exactly one focused tree.
- Preserve unrelated URL query parameters when adding or removing `userId`.
- Extend the reusable search projection with `jobRoleName` instead of adding a job-role catalogue request to the org-chart page.
