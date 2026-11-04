# Job Roles and Enriched Org Chart Design

## Purpose

Replace the free-text `User.jobRole` value with a managed `JobRole` entity and use that shared data consistently across user administration and the organisation chart. Administrators can manage the catalogue of job roles, assign one to a user, and receive a clear conflict when attempting to delete a role that is still assigned. Logged-in users can read job-role and organisation-chart data.

The organisation chart becomes its own backend capability. A dedicated `OrgChartController` delegates to an `OrgChartService`, which loads users, teams, and job roles through their existing domain services, builds the reporting forest in memory, and returns nodes enriched with nested team and job-role data.

Success means:

- each job role is a UUIDv7-backed `(id, name)` entity with no colour;
- job-role names are unique case-insensitively;
- users hold a nullable foreign-key relationship to a job role;
- ordinary user APIs exchange `jobRoleId`, not an embedded job-role name;
- administrators can create, rename, and delete unassigned job roles in the UI;
- an assigned job role cannot be deleted;
- Manage Users resolves team and job-role names from separately loaded client-side catalogues;
- the Org Chart consumes one enriched forest from `/api/org-chart`; and
- authorization, validation, database constraints, API errors, and frontend states have automated coverage.

## Scope and assumptions

This change extends the existing Spring Boot, PostgreSQL, Flyway, React, and Material UI implementation. It follows the established Team controller/service/repository and management-page patterns where those patterns fit the smaller JobRole tuple.

The database will be reset as part of adopting this change. The implementation modifies `V1__create_users.sql` directly and does not add a follow-on migration or preserve existing free-text job-role values.

The existing nullable `managerId` and `teamId` storage remain unchanged. In particular, this work does not add a team foreign key or change manager validation. Only the job-role association becomes a JPA relationship backed by a database foreign key.

## Domain model and persistence

The new `JobRole` entity lives in a `jobrole` package and contains only:

- `UUID id`, generated with the existing UUIDv7 generator; and
- `String name`, required and limited to 200 characters.

It supports creation and renaming through focused domain methods. It does not contain colour, presentation metadata, or a back-reference collection of users.

`V1__create_users.sql` creates `job_role` before `app_user`:

```sql
CREATE TABLE job_role (
    id UUID PRIMARY KEY,
    name VARCHAR(200) NOT NULL
);

CREATE UNIQUE INDEX ux_job_role_name_lower ON job_role (LOWER(name));
```

The existing `app_user.job_role VARCHAR(200)` column is replaced with:

```sql
job_role_id UUID,
CONSTRAINT fk_app_user_job_role
    FOREIGN KEY (job_role_id) REFERENCES job_role (id)
```

The foreign key uses PostgreSQL's restrictive default deletion behaviour. `User` maps the nullable column as a unidirectional `@ManyToOne` association. The association remains nullable so users may have no assigned role.

The database constraints remain the final protection against duplicate names, invalid references, and concurrent deletion/assignment races. Service-level checks provide earlier, more specific failures where possible.

## Job-role API and backend structure

The job-role slice contains:

- `JobRoleController` for HTTP mapping and authorization;
- `JobRoleService` for transactional CRUD and uniqueness behavior;
- `JobRoleRepository` for UUID persistence, case-insensitive duplicate checks, and deterministic listing;
- `JobRoleRequest` with `@NotBlank` and a 200-character maximum;
- `JobRoleResponse` containing `id` and `name`; and
- focused not-found, duplicate-name, and in-use exceptions.

The endpoints mirror the Team API:

```text
POST   /api/job-roles
GET    /api/job-roles
GET    /api/job-roles/{id}
PUT    /api/job-roles/{id}
DELETE /api/job-roles/{id}
```

Create returns `201 Created` with a `/api/job-roles/{id}` location. Replace preserves the existing UUID. List ordering follows the existing backend convention of ascending UUID, while UIs may sort names for presentation.

Names are compared case-insensitively for uniqueness. Duplicate create and replace operations return `409 DUPLICATE_JOB_ROLE_NAME`. Unknown IDs return `404 JOB_ROLE_NOT_FOUND`.

Deletion explicitly flushes within the service transaction. If the named `fk_app_user_job_role` constraint rejects the delete, the service translates that violation to `JobRoleInUseException`; the API returns `409 JOB_ROLE_IN_USE` with a message that users must be reassigned before deletion. Using the foreign key as the final authority keeps this rule safe when assignments and deletion occur concurrently.

## User API and service changes

`UserRequest`, `UserCommand`, and `UserResponse` replace `jobRole` with nullable `jobRoleId`. `UserSearchResponse` also returns nullable `jobRoleId`, allowing the Manage Users UI and manager picker to resolve names from the job-role catalogue already held in memory.

When a create or replace command supplies a role ID, `UserService` resolves it through `JobRoleService.get`. A missing role therefore returns the stable `404 JOB_ROLE_NOT_FOUND` contract before persistence. A null ID clears the association. `User.create`, `User.replaceDetails`, and getters work with the nullable `JobRole` relationship rather than a string.

User list, single-user, search, create, and replace responses never embed a job-role name. This keeps the user contract reference-oriented and makes the client-side catalogue the single source of display names on Manage Users.

The existing tree-building method and `/api/users/tree` endpoint are removed from the user slice after equivalent forest construction is established in the Org Chart slice.

## Org Chart backend

`OrgChartController` exposes:

```text
GET /api/org-chart
```

It delegates all composition to `OrgChartService`. The service depends on `UserService`, `TeamService`, and `JobRoleService` and performs one list operation through each. It then:

1. indexes teams and job roles by ID;
2. groups users with a non-null `managerId` by manager ID using the current insertion-preserving grouping pattern;
3. selects users with no manager as forest roots;
4. recursively creates each root's report nodes; and
5. enriches every user node with the indexed team and job role.

The response is a JSON array of root nodes. Each node has this conceptual shape:

```json
{
  "id": "019...",
  "fullName": "Ada Lovelace",
  "email": "ada@example.com",
  "managerId": null,
  "roles": ["USER"],
  "team": {
    "id": "019...",
    "name": "Platform",
    "colour": "#123456"
  },
  "jobRole": {
    "id": "019...",
    "name": "Principal Engineer"
  },
  "reports": []
}
```

`team` and `jobRole` are independently nullable. They replace `teamId` and the old job-role string in this response. The nested records are purpose-built Org Chart DTOs rather than exposing JPA entities. If a legacy or inconsistent scalar `teamId` does not match a loaded team, the response safely uses `team: null`; the job-role foreign key prevents the equivalent dangling role reference.

Forest ordering and handling of manager IDs follow current behaviour. This change does not add cycle detection, orphan promotion, manager foreign keys, or new ordering semantics.

## Authorization

Both job-role GET endpoints and the Org Chart GET endpoint require a recognized logged-in local user with the `USER` role, consistent with the application's known-user read policy. Job-role create, replace, and delete require `ADMIN` and a valid CSRF token.

The `/job-roles` management page and its navigation link are visible only to administrators, matching Manage Users and Manage Teams. Direct navigation by a non-admin displays the established access-denied experience even though read-only job-role API data remains available for authenticated user-facing features.

Anonymous API requests return the established JSON `401 UNAUTHORIZED` response. Authenticated users without the required mutation permission receive `403 FORBIDDEN`.

## Manage Job Roles UI

The new `/job-roles` route follows the visual and state-management conventions of Manage Teams without a colour field. It contains:

- a name-sorted table of current job roles;
- a **Create job role** action and modal form;
- an edit action on each row opening the same modal in edit mode;
- validation and disabled saving states;
- a delete action from edit mode; and
- a separate confirmation step before deletion.

Successful create, replace, and delete operations update the loaded client-side collection without requiring a full page reload. Duplicate names, generic save failures, and generic delete failures remain in the dialog so the administrator does not lose their work. `JOB_ROLE_IN_USE` receives a specific explanation that assigned users must first be moved to another role or left unassigned.

The page covers loading, empty, malformed-response, request-failure, and access-denied states. Dialogs remain keyboard accessible, labelled, and safe to close only when no mutation is in progress.

## Manage Users UI

Manage Users loads `/api/users`, `/api/teams`, and `/api/job-roles` independently and in parallel. It validates each response, then constructs ID-to-name maps in memory.

The table uses those maps for job-role and team display, sorting, and filtering. Null IDs display the existing neutral unassigned marker. An unknown non-null ID produces an explicit unknown-reference fallback rather than silently appearing unassigned.

The create/edit dialog replaces the free-text job-role field with a selector populated from the job-role catalogue. It includes an unassigned option and stores only `jobRoleId` in the draft. Saving sends that nullable ID in the user request.

Manager lookup continues to use the existing user search API, but manager options now contain `jobRoleId`. `ManagerPicker` receives the loaded job-role name map and resolves its secondary label locally. A missing catalogue entry uses a neutral unknown-role fallback. Manager selection, request caching, stale-response protection, and manager-ID submission behaviour otherwise remain unchanged.

If team or job-role catalogue loading fails, the page reports the corresponding load failure and does not allow the administrator to submit ambiguous reference data. Existing user data is not mutated as a side effect of a catalogue failure.

## Org Chart UI

The Org Chart route replaces its separate user-tree and team requests with one `/api/org-chart` request. Its decoder validates the recursive enriched contract, including nested team colour and nested job-role name.

Visual nodes use `team.colour` when a team is present and white otherwise. Text contrast continues to be calculated from the effective card colour. The displayed role label uses `jobRole.name`. The screen-reader hierarchy uses the same enriched name, email, and role values as the visual tree.

The route preserves existing pan, zoom, report-collapse, multiple-root, loading, empty, error, and accessibility behaviour. No second client-side merge or forest construction is performed on this page.

## Error handling and compatibility

`ApiExceptionHandler` gains stable mappings for:

- `JOB_ROLE_NOT_FOUND` with HTTP 404;
- `DUPLICATE_JOB_ROLE_NAME` with HTTP 409; and
- `JOB_ROLE_IN_USE` with HTTP 409.

The generic database-integrity handler also recognizes the named job-role unique index and user/job-role foreign key so race-condition failures retain the same stable contracts.

Changing `jobRole` to `jobRoleId`, removing `/api/users/tree`, and adding `/api/org-chart` are intentional breaking API changes within this unreleased application. The frontend and README change in the same delivery. No compatibility shim or deprecated endpoint is retained.

## Testing and verification

Implementation follows test-driven development at each affected boundary.

Backend tests cover:

- UUIDv7 generation for JobRole IDs;
- repository persistence, case-insensitive uniqueness, and deterministic listing;
- service create, get, list, replace, delete, missing-ID, duplicate-name, and in-use-delete behaviour;
- controller validation, response shape, location header, stable errors, and USER/ADMIN authorization;
- user relationship persistence, nullable assignment, replacement, clearing, and missing-role rejection;
- `jobRoleId` in user CRUD and search contracts;
- Org Chart forest construction for roots and reports;
- nested team and job-role enrichment, including null associations and an unmatched scalar team ID;
- multiple roots and preservation of current ordering behaviour; and
- removal of `/api/users/tree` in favour of `/api/org-chart`.

Frontend tests cover:

- administrator-only navigation and route access for Manage Job Roles;
- job-role loading, empty, malformed, and request-error states;
- create and edit dialogs, validation, successful local updates, and mutation failures;
- confirmed deletion, cancellation, and the specific assigned-role conflict message;
- three-way Manage Users loading and client-side team/job-role resolution;
- job-role display, filtering, sorting, selection, clearing, and submitted `jobRoleId`;
- manager-option role resolution from the in-memory catalogue;
- safe handling of catalogue failures and unknown IDs; and
- decoding and rendering the enriched Org Chart response, including team colours, readable text, job-role labels, multiple roots, and the accessible hierarchy.

Final verification runs focused red/green tests during implementation, frontend lint and tests, and the complete Maven test suite. The final report states the exact commands run and any residual risk.

## Documentation and delivery

The README updates the schema assumptions, user request and response shapes, job-role CRUD API, Org Chart endpoint, authorization rules, and database-reset prerequisite. Examples use `jobRoleId` for users and nested `team` and `jobRole` values for Org Chart nodes.

The work should be delivered in small, reviewable increments: establish JobRole persistence and API, migrate the User relationship, add Org Chart composition, then adapt the two frontend areas and documentation. Existing unrelated behaviour and formatting remain untouched.

## Deferred work

The following are outside this change:

- migration of existing free-text job-role data;
- a team foreign key or managed manager relationship;
- manager existence, self-management, orphan, or reporting-cycle validation;
- server-side pagination for users, teams, or job roles;
- job-role colours, descriptions, ordering metadata, or archival state;
- bulk reassignment before deleting a role;
- retaining `/api/users/tree` as a compatibility alias; and
- introducing a shared frontend data store beyond route-local in-memory maps.

## Current disposition

The deferred relationship and validation work was subsequently delivered: manager and team references are constrained and validated, referenced records are protected from deletion, and reporting cycles are rejected. See the [Manager and Team Referential Integrity plan](../plans/2026-10-25-manager-team-referential-integrity.md) and [Reporting Cycle Write Validation plan](../plans/2026-10-25-reporting-cycle-write-validation.md). Server-side pagination, richer job-role metadata or archival state, bulk reassignment before role deletion, and a shared frontend data store remain conditional enhancements, not incomplete v1 commitments. The removed `/api/users/tree` compatibility alias remains intentionally absent.
