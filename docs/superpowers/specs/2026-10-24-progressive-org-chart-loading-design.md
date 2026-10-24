# Progressive Org Chart Loading Design

## Intent

Reduce the default organisation-chart payload and load deeper reporting lines only when a user asks to see them. The default view remains immediately useful by showing every employee without a manager and each root employee's direct reports.

## Goals

- Add `GET /api/org-chart/default`, implemented by `getDefaultOrgChart`, returning root employees and only their direct reports.
- Add `GET /api/org-chart/managers/{managerId}/reports`, implemented by `findUsersByManagerId`, returning that manager's direct reports.
- Return `404 USER_NOT_FOUND` when the manager ID is unknown, `400 INVALID_REQUEST` for a malformed UUID, and `200 []` when a known manager has no reports.
- Include `reportCount` on org-chart responses so the UI can offer expansion without preloading the next level.
- Make the unfocused/default org chart use only `/api/org-chart/default` and fetch a manager's children the first time “Show reports” is selected.
- Cache successfully loaded children in the active graph so collapsing and re-expanding does not repeat the request.
- Preserve the existing focused-user and focused-team behavior and the current uncommitted org-chart work.

## Non-goals and anti-goals

- Do not change user CRUD responses or add client-side joins across user, team, and job-role APIs.
- Do not change focused-user or focused-team payload depth in this change.
- Do not silently present a failed child request as an employee with no reports; use the existing chart error path.
- Do not overwrite or revert unrelated or existing uncommitted changes.

## Constraints

- Keep Spring MVC, the existing service/controller boundaries, React, and G6.
- Authorize both new endpoints for `USER` role, matching the existing org-chart endpoints.
- Preserve deterministic repository ordering and validate response structure client-side.
- Fetch direct reports at most once per expanded manager during a mounted graph session.

## Approaches

1. **Selected — org-chart-specific endpoints with enriched nodes.** Add `reportCount` to `OrgChartResponse`; return enriched direct-report nodes from the org-chart service. This gives the graph every field it needs in one request and keeps user CRUD unchanged.
2. **Rejected — ordinary user lookup endpoint.** Return `UserResponse` records and hydrate team, job-role, and report metadata separately. This creates extra calls and duplicates composition logic in the frontend.

## Design

The backend will query direct reports by `managerId` through `UserRepository` and `UserService`. `OrgChartService` will enrich those users with team and job-role data and calculate each node's direct-report count. The default method will load roots, attach exactly one report level, and set counts without recursively building the full forest. Existing focused endpoints continue to build their current trees, with the same `reportCount` field added to every serialized node.

The frontend decoder and model will store `reportCount` independently from the loaded `reports` array. The default loader will call `/api/org-chart/default`. When G6 receives “Show reports” for a node whose children are not yet loaded, it will call `/api/org-chart/managers/{managerId}/reports`, validate the returned nodes, merge them into the in-memory graph data, lay out the graph, and reveal them. A successful empty response is valid; request, HTTP, or decoding failures trigger the existing render-error handling. Already-loaded children are only expanded or collapsed locally.

## Verification

- Repository, service, controller, and component tests cover direct-report lookup, unknown and leaf managers, response depth, authorization, and error mapping.
- Frontend API tests cover paths and decoding, including `reportCount`.
- Graph tests prove first expansion fetches and merges children, repeated expansion does not refetch, failures surface, and existing collapse behavior remains intact.
- Run the focused backend and frontend tests, then the complete Maven and frontend test suites.
