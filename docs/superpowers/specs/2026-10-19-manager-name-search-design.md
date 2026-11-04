# Manager Name Search Design

## Purpose

Replace the raw manager UUID field in the **Manage users** edit dialog with a searchable manager-name combobox. A user begins a remote full-name search after entering three characters, then narrows the returned candidate set locally with each additional character. The selected candidate still updates the existing `managerId` field, so the user mutation contract and persisted model do not change.

The search API is intentionally reusable outside the administrator-only edit workflow. Any authenticated local user with the `USER` role may search, and each result supplies enough context to identify people who share a name.

Success means:

- administrators edit a manager by recognizable person details instead of a UUID;
- the first three input characters trigger one server lookup and later characters narrow those results locally;
- searches use case-insensitive, literal contains matching against `fullName`;
- duplicate names can be distinguished using email and job role;
- an existing manager is resolved from a fresh API request when the dialog opens;
- failures and stale responses cannot silently clear or replace a manager;
- ordinary authenticated `USER` accounts may use the search endpoint; and
- the API, frontend interaction, security policy, and PostgreSQL behavior have automated coverage.

## Scope and constraints

This change extends the existing Spring Boot user slice and React **Manage users** route. It does not change the `User` entity, `managerId` persistence, `PUT /api/users/{id}` request, or existing user-list response.

The current domain permits nullable, unconstrained manager UUIDs. The manager picker improves selection but does not introduce a manager foreign key, manager existence validation, self-manager validation at the write boundary, or reporting-cycle detection. The UI omits the user being edited from candidate results, but this is a usability rule rather than a new domain invariant.

The implementation uses the existing Material UI dependency. No new frontend dependency or database migration is required initially.

## Search API

The reusable endpoint is:

```text
GET /api/users/search?query=<name fragment>
```

A successful response is a JSON array whose entries contain exactly:

```json
{
  "id": "019...",
  "fullName": "Ada Lovelace",
  "email": "ada@example.com",
  "jobRole": "Principal Engineer"
}
```

`jobRole` may be `null`. The response deliberately excludes roles, manager ID, team ID, identity data, and other fields that the lookup does not need. Results are ordered case-insensitively by full name, then email, then ID so duplicate values remain deterministic.

The endpoint returns every match. Applying a server-side limit would make later local narrowing incorrect: a candidate outside the initial truncated set could never reappear when the user types a more specific name. The existing unbounded user-list endpoint already establishes that the current application targets organization-sized result sets. Search performance and result volume will be measured before adding pagination, truncation, or a specialized index.

### Query semantics

The query is validated and matched as supplied; it is not trimmed.

- Length must be between 3 and 200 characters, inclusive.
- At least one character must be non-whitespace.
- The first character must not be whitespace.
- Trailing whitespace is valid and significant.
- Matching is case-insensitive.
- Matching uses literal contains semantics; `%` and `_` are ordinary search characters, not SQL wildcards.

For example, `Li ` is a valid three-character query and matches a full name containing the characters `Li ` regardless of case. The query ` li` is invalid because it starts with whitespace. Invalid requests return the existing `400 INVALID_REQUEST` error representation.

The repository query must use parameter binding and an implementation that safely treats wildcard characters literally. It returns users in the endpoint's defined order. The service remains the read-only transaction boundary and maps users into the search projection; the controller owns request validation and HTTP representation.

## Authorization

`GET /api/users/search` requires an authenticated, recognized local user with the `USER` role. It does not require `ADMIN`. This permission is explicit because the endpoint is intended for reuse by future non-administrative workflows.

Anonymous requests return the established JSON `401 Unauthorized` response. A principal that does not resolve to a local `USER` fails safely with `403 Forbidden`. Search is read-only and does not require a CSRF token.

The existing manager edit screen and `PUT /api/users/{id}` remain restricted to administrators. Making search available to `USER` does not grant mutation access.

## Frontend interaction

The edit dialog replaces **Manager ID** with a clearable Material UI autocomplete labelled **Manager name**. The component maintains separate state for:

- the displayed input text;
- the selected manager option;
- the original `managerId`;
- the result set returned for the active three-character search seed;
- manager-resolution and search loading states; and
- manager-resolution, input-validation, and search failure states.

Separating these concepts prevents typed text, a failed request, or a cleared selection from mutating the saved manager accidentally.

Each option displays `fullName` as the primary label and email plus job role as secondary identifying context. A missing job role uses a neutral fallback rather than the string `null`. Selection identity and equality use `id`, never display text, so duplicate names remain safe.

The user being edited is filtered out of search results in the client. The API remains generic and does not take an exclusion parameter.

### Existing manager resolution

Opening the dialog does not resolve the manager from the table's already-loaded user data. When the edited user has a non-null `managerId`, the dialog issues a fresh `GET /api/users/{managerId}` request and maps its `id`, `fullName`, `email`, and `jobRole` into the selected manager option.

While resolution is pending, the field exposes an accessible loading state. If the manager is resolved, the combobox shows the manager's full name. If the request fails or the referenced user no longer exists, the UI reports that the current manager could not be loaded and retains the original `managerId` internally. Saving an unrelated edit therefore preserves that ID. The administrator may explicitly clear the manager or select a replacement; only those actions change the ID.

Responses arriving after the dialog closes or after a different user is opened are ignored.

### Search and local narrowing

The frontend uses the raw input, preserving whitespace, and applies the same validation rules as the API.

- Zero to two characters do not make a search request and do not show candidates.
- Leading whitespace is rejected locally with an explanatory hint and does not make a request.
- Upon reaching three valid characters, the frontend requests `/api/users/search?query=...` using those first three characters.
- If a longer value is pasted, the frontend requests using its first three characters and immediately filters the response with the entire pasted value.
- Further input whose first-three-character seed is unchanged filters the cached response locally using case-insensitive literal contains matching.
- Deleting back to the three-character seed reuses the same results.
- Deleting below three characters clears search suggestions.
- Changing any of the first three characters starts a new lookup.

The cache key is a case-normalized version of the raw three-character seed; it is not whitespace-trimmed. Case-only changes therefore reuse results because server matching is also case-insensitive. Trailing whitespace remains part of both the seed and later local filtering.

Only results associated with the current seed may update the dropdown. Requests use cancellation where supported, and the state transition also checks the active seed so an older response cannot overwrite a newer result even if cancellation races with completion.

Selecting an option submits its ID through the existing `managerId` property. Explicitly clearing the field submits `managerId: null`. If resolution failed and the administrator neither clears nor replaces the manager, saving submits the original manager ID.

## Loading, empty, validation, and error states

The combobox distinguishes these states without closing the dialog or exposing backend details:

- fewer than three characters: prompt for at least three characters;
- leading whitespace: explain that a manager search cannot start with a space;
- resolution in progress: announce that the current manager is loading;
- search in progress: announce that matching users are loading;
- successful empty response: state that no matching users were found;
- search failure: show a retryable inline error while retaining the input; and
- resolution failure: report that the current manager could not be loaded while preserving its ID.

Retry repeats the request for the current valid seed. A search failure does not clear the existing selection. Closing the dialog discards dialog-local lookup state. Save failures continue to use the dialog's existing safe error message and do not clear the manager selection.

The combobox must remain keyboard operable and expose its label, expanded state, active option, loading state, validation feedback, and errors through Material UI's accessible autocomplete behavior and appropriate supporting text.

## Backend structure

The user package gains a small search response record containing `id`, `fullName`, `email`, and `jobRole`. `UserController` maps `GET /search` before the existing `/{id}` route and delegates to a focused `UserService.search(String query)` read operation. The service invokes a repository method that performs safe case-insensitive literal contains matching and returns deterministic results.

The route remains under the existing `/api/users` controller. Search does not reuse `UserResponse`, because doing so would disclose fields irrelevant to this lookup and would couple future search consumers to the CRUD representation.

No search result cache is introduced on the server. The client holds only the active dialog's candidate set, and closing the dialog releases it.

## Testing and verification

Implementation follows test-driven development at the affected boundaries.

Repository and component tests using PostgreSQL cover:

- case-insensitive contains matching;
- a valid trailing-space query such as `Li `;
- literal `%` and `_` behavior;
- deterministic ordering across duplicate names and emails;
- no matches; and
- the four-field response projection, including nullable `jobRole`.

Service and MVC tests cover:

- delegation and mapping without exposing unrelated user fields;
- accepted lengths of 3 and 200 characters;
- rejection of two-character, oversized, blank, and leading-whitespace queries;
- preservation of trailing whitespace;
- the existing stable `400 INVALID_REQUEST` body; and
- static `/search` routing without accidental UUID-path handling.

Security tests prove:

- a recognized non-admin `USER` receives `200 OK`;
- an `ADMIN` also receives `200 OK` through its required `USER` role;
- anonymous access receives JSON `401`; and
- an unrecognized or otherwise unauthorized principal cannot search.

Frontend route tests prove:

- opening an edit dialog resolves an existing manager through `GET /api/users/{managerId}` rather than table data;
- unresolved and failed manager loads preserve the original ID on save;
- explicit clear submits `null`;
- selecting a result submits its ID;
- fewer than three characters make no request;
- the valid third character makes one request;
- additional characters narrow locally without another request;
- a changed first-three-character seed makes a new request;
- pasted longer input queries its first three characters and applies the full local filter;
- case-only seed changes reuse results;
- trailing whitespace is accepted and leading whitespace is rejected;
- stale or post-close responses are ignored;
- search loading, no-result, retryable failure, and duplicate-name displays are correct; and
- the combobox supports labelled keyboard interaction.

Verification runs frontend lint, type checking, and tests; focused Java unit, MVC, security, repository, and component tests; then the complete Maven test suite.

## Documentation and change safety

The README's user API section will document `/api/users/search`, its `USER` authorization rule, raw-query validation, contains semantics, and response fields. It will continue to document the unchanged `managerId` write contract.

The work is delivered in small, reversible increments: establish the tested search contract first, then add the frontend picker, then update documentation and run full verification. The implementation must preserve the committed Manage Users behavior at baseline `9f0d384` and avoid unrelated changes.

## Deferred work

The following remain outside this change:

- manager foreign keys or referential-integrity migration;
- server-side self-manager or reporting-cycle validation;
- pagination or truncation of search results;
- PostgreSQL trigram extensions or specialized name-search indexes;
- fuzzy, tokenized, phonetic, accent-insensitive, or ranked search;
- searching email or job role;
- server-side result caching;
- changing the existing user-list contract; and
- reusing search in additional screens, beyond keeping its API and authorization suitable for that future use.

## Current disposition

Manager referential integrity was later delivered by the [Manager and Team Referential Integrity plan](../plans/2026-10-25-manager-team-referential-integrity.md), and reporting-cycle validation by the [Reporting Cycle Write Validation plan](../plans/2026-10-25-reporting-cycle-write-validation.md). The search and autocomplete approach was subsequently reused for org-chart user and team focus. Pagination, specialist PostgreSQL indexes, fuzzy or ranked matching, broader searchable fields, and server-side result caching remain conditional scale or discovery work rather than promised v1 features.
