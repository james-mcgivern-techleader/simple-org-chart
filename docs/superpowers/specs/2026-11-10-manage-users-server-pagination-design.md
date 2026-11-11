# Manage Users server-side pagination design

## Intent

Keep the Manage Users page responsive as an organisation grows by fetching only the rows needed for the current table page. Pagination must not weaken the page's existing search, sorting, health-filter, edit, create, or delete behaviour.

## Goals

- Paginate the Manage Users table on the server, with 25 rows per page by default and 25, 50, and 100 as selectable sizes.
- Apply search, sorting, and health filters before pagination so totals and results cover the whole organisation.
- Return enough metadata for MUI's page-number pagination control.
- Keep ordering deterministic when several users have the same displayed value.
- Refresh or correct the current page after create, update, and delete operations.

## Non-goals and anti-goals

- Do not paginate internal user reads used by the org chart, imports, health calculations, or reporting-line validation.
- Do not change the narrow `/api/users/search` endpoint used by user pickers.
- Do not introduce cursor navigation or infinite scrolling.
- Do not perform search or health filtering on only the current page; that would produce incomplete and misleading results.
- Do not add new frontend state to the URL beyond the health and edit parameters already supported.

## Constraints

- The existing screen supports sorting and case-insensitive substring search by full name, email, team, job role, or supplier.
- Missing team, job-role, and supplier values remain last in either sort direction.
- Existing health filters map to `team IS NULL` and `jobRole IS NULL`.
- The user list contains related job-role data, so the paged query must avoid per-row lazy-loading queries.

## Selected approach

Add a dedicated paged query contract to `GET /api/users`. The request accepts zero-based `page`, `size`, `sort`, `direction`, optional `searchField` and `query`, and optional `healthFilter` parameters. Invalid fields, directions, filters, negative pages, unsupported sizes, or inconsistent search parameters return the application's normal invalid-request response.

The response is an object containing `users`, `page`, `size`, `totalElements`, and `totalPages`. Filtering and sorting happen in the database before offset pagination. Every ordering ends with the user's identifier as a stable tie-breaker. Text matching is case-insensitive substring matching, with SQL wildcard characters treated literally, matching the existing user-search behaviour.

The frontend stores the current page and page size alongside its existing table state. It requests a new page whenever pagination, sorting, search, or the health filter changes. Changing the size, sort, search field/query, or health filter resets to page zero. The table shows its existing loading and error treatment during requests and uses MUI's `TablePagination` with 25/50/100 options.

After a successful create, update, or delete, the frontend reloads the active query. If deletion or filtering leaves the requested page beyond the new last page, it requests the last valid page. Dialog state and deep-linked edits continue to work independently of which table page contains the edited user.

The existing unpaged service method remains available for internal application workflows; only the HTTP collection representation and the Manage Users data hook move to the paged contract.

## Approaches considered

1. **Full server-side table query — selected.** Moves pagination, sorting, search, and health filters together, keeping results and totals correct across the organisation.
2. **Pagination and sorting only — rejected.** Client-side search and health filters would see only one page and could hide valid matches.
3. **Cursor pagination — rejected.** It is useful for very large, frequently changing streams, but works poorly with this screen's page-number navigation and arbitrary sortable columns.

## Verification

- Repository/service tests cover each filter and sortable field, deterministic ordering, literal wildcard search, missing values last, page boundaries, and total counts.
- Controller and component tests cover parameter validation and the response envelope.
- Frontend API and page tests cover decoding, query construction, page navigation, row-size changes, reset-to-first-page behaviour, mutation reloads, and recovery when the current page disappears.
- Run the focused backend and frontend suites, then the project's frontend verification and relevant Maven tests.
