# Vacant Positions Design

## Intent

Make an organisational position, rather than a person, the stable unit of the organisation chart. Every complete
person occupies one position, while a position may have no occupant. A position keeps its place in the hierarchy,
including its reports, when it becomes vacant.

This lets administrators represent open roles without fake people, fake email addresses, or destructive reporting-line
changes. It also separates organisational structure (position, team, job role, and reporting line) from personal and
security data (name, email, supplier, identity, and application roles).

The application is unreleased and will adopt this design with a fresh database. Existing persisted data, fixtures, and
portable JSON examples may be discarded or rewritten. No schema migration, backfill, compatibility endpoint, dual
write, or portable-document version increment is required.

## Success criteria

- Every non-provisioned user occupies exactly one position; a provisioned user may temporarily have no position.
- Every position has exactly one required job role, an optional team, an optional manager position, and at most one
  occupant.
- An unoccupied position is vacant and remains a first-class node in the reporting hierarchy.
- Removing or moving an occupant leaves the old position and its reports intact.
- Administrators can create, edit, fill, vacate through reassignment or deletion, and delete eligible positions.
- The interactive and generated full charts render occupied and vacant positions consistently and accessibly.
- CSV import continues to import people and creates occupied positions; organisation JSON round-trips occupied and
  vacant positions without changing `orgVersion: 1`.
- Organisation health and read-only MCP results use the position-backed structure without reporting misleading people
  relationships.

## Goals

- Model vacancies without representing them as users.
- Preserve reporting continuity when a person leaves or changes position.
- Keep position identity stable through occupant changes and portable JSON round trips.
- Retain the existing team, job-role, reporting-cycle, organisation-revision, import-preview, and confirmation safety
  guarantees at their new position boundary.
- Keep identity, onboarding, supplier status, and `USER`/`ADMIN` authorization on the user.
- Preserve current self-service profile behaviour: an occupant may update their own position's team, job role, and
  manager through the profile form, subject to the same validation and cycle protection as today.

## Non-goals

- Effective dates, position history, audit history, approval workflows, requisitions, hiring stages, or headcount
  budgets.
- Multiple occupants, job sharing, temporary acting occupants, secondary positions, dotted-line reporting, or matrix
  management.
- Position names, descriptions, grades, cost centres, locations, human-managed position codes, or display ordering.
- Archiving users or positions. Deletion remains a hard delete with explicit eligibility rules.
- A bulk position-management UI, drag-and-drop reorganisation, or inline chart editing.
- Making CSV capable of representing vacant positions.
- Preserving compatibility with the current user-, org-chart-, JSON-, or MCP-level data contracts.

## Anti-goals

- A fake user with a synthetic email representing a vacancy is a failure.
- Vacating a management position must not silently attach its reports to another manager.
- Deleting a position must not orphan or silently move reports.
- A completed user without a position, or two users occupying one position, is invalid.
- Team, job role, or reporting-line values stored independently on both user and position are invalid because they create
  competing sources of truth.
- Reimporting an unchanged organisation export must not duplicate vacant positions or advance the organisation revision.

## Approaches considered

### Chosen: position-owned structure with `app_user.position_id`

Add a first-class `org_position` entity. It owns job role, team, and `manager_position_id`. `app_user.position_id` is a
unique foreign key and is nullable only for the existing temporary `PROVISIONED` onboarding state. A position is vacant
when no user references it.

This keeps the reporting graph independent of occupant lifecycle. User deletion naturally leaves a vacancy, while user
reassignment naturally vacates the old position. It also keeps identity lifecycle user-owned and avoids bidirectional
aggregate ownership.

### Rejected: position owns a nullable occupant ID

Putting `occupant_user_id` on `org_position` makes vacancy queries direct, but position commands would own user identity
assignment and user deletion would have to mutate a separate aggregate. It also complicates OIDC provisioning, which
creates a user before a complete position is known.

### Rejected: vacancies alongside a person hierarchy

A separate vacancy table attached to users appears smaller, but reports could not sit below a vacant position without a
polymorphic parent relationship. Filling a vacancy would then replace one node type with another and rewrite reporting
references. That works against the requirement that the position remain stable through occupant changes.

## Domain model

### Position

Create `com.jm.simpleorgchart.position.Position` with:

- `UUID id`, generated by the existing UUIDv7 generator for application-created positions;
- required lazy `JobRole jobRole`;
- nullable scalar `UUID teamId`, following the existing Team association style;
- nullable scalar `UUID managerPositionId`;
- optimistic-lock `long version`; and
- focused creation and replacement methods.

The position deliberately has no occupant field or user collection. Occupancy is queried through the unique
`app_user.position_id` reference. It has no status enum: occupancy determines `OCCUPIED` or `VACANT`, and v1 has no
other lifecycle states.

The position UUID is also its portable JSON identity. There is no separate code or reference attribute. Organisation
import accepts supplied position UUIDs and preserves them when creating positions; ordinary application creation always
generates UUIDv7 server-side. A supplied import UUID that already identifies a position matches that position. A UUID
collision with incompatible proposed state is handled through the ordinary preview and replace policy, never silently.

### User

`User` retains:

- ID, full name, email, supplier name, onboarding state, optimistic version, and application roles;
- OIDC identity relationships; and
- `positionId`, a nullable scalar UUID with a unique foreign key.

Remove `managerId`, `teamId`, and `jobRole` from `User`. These values are resolved through the user's position wherever
they are needed. `PROVISIONED` users may have `positionId = null`; `PROFILE_PENDING` and `COMPLETE` users must have a
position. Completing a profile without a valid position is rejected in the domain and database.

### Invariants

- A position cannot manage itself.
- Position manager relationships must reference an existing position and must remain acyclic.
- A position has at most one occupant, enforced by a unique `app_user.position_id` constraint.
- A non-provisioned user has exactly one position.
- Assigning an occupied position to another user returns a conflict and changes neither user.
- Position team and job-role references must exist.
- A position may manage reports whether occupied or vacant.
- A root position has `managerPositionId = null` regardless of occupancy.

All organisation-changing transactions continue to lock and mark the existing `OrganisationWriteGuard`. A transaction
that makes no effective change does not advance the organisation revision.

## Persistence

Rewrite `V1__initialise_db.sql` for the fresh schema:

```sql
CREATE TABLE org_position (
    id UUID PRIMARY KEY,
    manager_position_id UUID,
    team_id UUID,
    job_role_id UUID NOT NULL,
    row_version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT fk_org_position_manager
        FOREIGN KEY (manager_position_id) REFERENCES org_position (id),
    CONSTRAINT fk_org_position_team
        FOREIGN KEY (team_id) REFERENCES team (id),
    CONSTRAINT fk_org_position_job_role
        FOREIGN KEY (job_role_id) REFERENCES job_role (id),
    CONSTRAINT ck_org_position_not_own_manager
        CHECK (manager_position_id IS NULL OR manager_position_id <> id)
);
```

Replace the three structural columns on `app_user` with:

```sql
position_id UUID,
CONSTRAINT fk_app_user_position
    FOREIGN KEY (position_id) REFERENCES org_position (id),
CONSTRAINT ck_app_user_position_required
    CHECK (position_id IS NOT NULL OR onboarding_state = 'PROVISIONED')
```

Add a unique `position_id` constraint (`ux_app_user_position_id`), deferrable and initially immediate; PostgreSQL
permits multiple nulls. JSON confirmation defers it to apply atomic occupant swaps, while ordinary assignment checks
remain immediate. Add deterministic indexes for manager traversal, team membership, and MCP cursor ordering. Keep
foreign-key deletion restrictive. Application services translate named constraint failures to stable conflicts.

`application_setup` continues to retain its temporary selected `job_role_id` and `team_id` while setup is in progress.
At profile completion it creates the owner's occupied root position atomically, then completes the user and setup.

## Position API and lifecycle

Add administrator-only position mutation endpoints and authenticated read endpoints:

```text
GET    /api/positions
GET    /api/positions/{positionId}
POST   /api/positions
PUT    /api/positions/{positionId}
DELETE /api/positions/{positionId}
PUT    /api/positions/{positionId}/occupant
```

The general position response contains `id`, `managerPositionId`, `teamId`, `jobRoleId`, and a nullable occupant summary
containing `id`, `fullName`, and `email`. The create and replace request contains `managerPositionId`, nullable `teamId`,
and required `jobRoleId`.

`PUT .../occupant` accepts one `userId`. It assigns an unoccupied position to that user and vacates the user's previous
position in the same guarded transaction. The target position must be vacant unless it is already occupied by that same
user, in which case the request is an effective no-op. The user's previous position remains in place.

There is no standalone remove-occupant endpoint in v1 because every public case would either violate the complete-user
position invariant or duplicate a different lifecycle operation. The UI expresses vacating as moving the person to
another vacant position or deleting the person. User deletion removes the user and leaves the position vacant in one
transaction. Future inactive-user support may introduce an explicit removal operation with different invariants.

A position can be deleted only when vacant and when no position reports to it. Otherwise return a specific conflict.
Deleting an eligible position does not affect any user.

Position list ordering is deterministic by UUID. UI presentation may sort by role, occupant, or team. No pagination is
introduced in v1 because the management page follows the existing bounded catalogue-style pattern; org-chart and MCP
paths retain their existing bounded/progressive behavior.

## User and profile behavior

### User administration

Replace structural user request fields with required `positionId` for administrator create and replace. The response
returns `positionId` rather than manager, team, and job-role IDs. Supplier and roles remain user fields.

The People page lists resolved position, job-role, team, and manager information, but edits only person-owned fields and
position assignment. Creating a person requires selecting a vacant position. The Position page's **Fill position** action
opens the same create-person dialog with that position preselected; it may also select an existing provisioned user.

Replacing a user's `positionId` atomically validates vacancy and vacates the old position. Deleting a user is permitted
even when their position manages reports because the reports belong to the position; deletion leaves the position
vacant. Existing acting-administrator and last-administrator protections remain unchanged.

### Self-service profile and onboarding

The profile response includes `positionId` and resolves the current position's manager, team, and job role for the form.
An existing occupant updating manager, team, or job role edits their position in the same guarded transaction. Full name
and supplier edit the user. Cycle, reference, and authorization checks apply before either aggregate changes, so the
operation remains atomic.

A newly OIDC-provisioned user without a position completes their profile by creating one occupied position from the
selected manager position, team, and job role. This preserves the current first-login experience. The manager picker
continues to display people, but submits that person's position ID. Vacant manager positions are not offered in the
self-service profile picker; administrators can attach a position below a vacant manager from Manage Positions.

During first-install setup, the owner position is created as a root from the setup-selected role and team. Setup does not
introduce a separate vacancy step.

## Manage Positions UI

Add administrator-only `/positions` navigation and a feature-local frontend slice matching existing page, API, model,
hook, dialog, and test conventions.

The page shows one row per position with:

- job role;
- team or **No team**;
- manager position, displayed as occupant name when occupied and `Vacant — <job role>` otherwise;
- occupant name/email or a prominent **Vacant** status; and
- edit/fill actions.

Create and edit dialogs select job role, optional team, and optional manager position. Manager choices include occupied
and vacant positions, exclude the edited position, and are validated again by the server. Filling a vacancy either
creates a person assigned to it or moves an existing provisioned/unassigned user into it. Moving an already-positioned
person requires explicit confirmation that their former position will become vacant.

Deleting a position requires the established confirmation dialog. Filled positions and positions with reports show
specific guidance instead of a generic failure. Mutation controls require `ADMIN`, retain drafts on failure, disable
repeat submission, and refresh or update local state only after validated success.

## Organisation chart

### Backend contract

Build all chart forests from positions. A chart node has this conceptual shape:

```json
{
  "id": "019...",
  "managerPositionId": null,
  "occupancy": "VACANT",
  "occupant": null,
  "team": { "id": "019...", "name": "Platform", "colour": "#123456" },
  "jobRole": { "id": "019...", "name": "Engineering Manager" },
  "reportCount": 2,
  "reports": []
}
```

Occupied nodes use `occupancy: "OCCUPIED"` and an occupant summary containing `id`, `fullName`, `email`, nullable
`supplierName`, and roles. `id` is always the position ID. `managerPositionId` and progressive report endpoints also use
position IDs.

Keep the existing complete, default/progressive, focused-user, focused-team, and generated-image capabilities. Focused
user lookup resolves the user's position first. Team focus includes every position assigned to the team, including
vacancies. Add focused-position lookup for direct links and administration. User search remains people-only; position
search on the chart is deferred.

Cycle, orphan, duplicate-position, duplicate-occupant, and report-parent consistency validation fail the chart safely
rather than returning a misleading partial tree.

### Interactive chart

Replace `UserTreeNode` with a position-node model and discriminated occupied/vacant presentation data. Occupied cards
retain the current person details. Vacant cards show:

- `Vacant` as the primary label;
- the job-role name;
- the team colour when present;
- no email, supplier, or person-edit action; and
- a dashed border plus text label so vacancy is never communicated by colour alone.

Both node kinds support progressive report loading and collapse. For administrators, the edit action opens Manage
Positions for the selected position. Occupied-person editing remains available from the People page rather than as the
chart's primary edit action. The accessible hierarchy announces `Vacant, <job role>, <team if present>` and report
count.

### Full SVG chart

Update the Graphviz card builder to use position IDs and render the same occupied/vacant semantics. Vacant cards use a
dashed border and visible `Vacant` text. Preserve existing escaping, size/resource limits, natural dimensions, team
contrast, and verification fixtures, adding mixed occupied/vacant and vacant-manager cases.

## Import and export

### Portable JSON v1

Rewrite the unreleased `orgVersion: 1` contract in place:

```json
{
  "orgVersion": 1,
  "teams": [{ "name": "Platform", "colour": "#123456" }],
  "jobRoles": [{ "name": "Engineering Manager" }],
  "positions": [
    {
      "id": "019...",
      "jobRole": "Engineering Manager",
      "team": "Platform",
      "managerPositionId": null,
      "occupantEmail": null
    }
  ],
  "people": [
    {
      "fullName": "Ada Lovelace",
      "email": "ada@example.com",
      "supplierName": null,
      "administrator": true
    }
  ]
}
```

`positions` and `people` are required arrays. Position IDs are required UUIDs and unique within the document.
`managerPositionId` and `occupantEmail` are required nullable properties. Every occupant email resolves to exactly one
document or existing person, and a person may occupy at most one proposed position. Every non-provisioned proposed
person must be referenced by exactly one proposed or retained position.

Team and job-role names keep the current matching and colour-conflict rules. People continue to match by normalized
email. Positions match by UUID. A missing position is created with that UUID. For a matching position, the imported
position declaration is authoritative for manager, team, job role, and occupant, independent of the existing-person
strategy. Every effective structural or occupancy difference is shown as a position update in preview and is applied
only by explicit confirmation; an identical declaration is a no-op. The existing-person `ERROR`, `SKIP`, or `REPLACE`
strategy applies only to the person-owned full name, supplier, and administrator fields. This separation prevents the
word **Skip** from ambiguously controlling two aggregates. Omitted records remain untouched. The preview explicitly
reports position creates, updates, occupancy changes, and vacancies. Confirmation remains atomic, revision-guarded,
stale-safe, and idempotent.

An occupancy declaration may reference an existing person even when that person is omitted from `people`. Moving an
existing person between positions is therefore a position update, not a person replacement. The preview names the
affected person and both positions. The complete proposed state must still give every non-provisioned person exactly one
position and each position at most one occupant; conflicts block confirmation rather than choosing a winner.

Export includes all positions, including vacancies, and all eligible people. If any `PROVISIONED` user has no position,
the whole export returns the existing `409 ORGANISATION_EXPORT_INCOMPLETE_PROFILES` contract with an aggregate count and
no names or emails. This preserves a self-contained round trip without exposing onboarding state in the portable
document. Export orders positions by UUID and people by normalized email. The exported document reimports without
effective changes. UUIDs remain excluded for users, teams, job roles, identities, receipts, and operational state.

Retain the existing byte and collection bounds, adding positions as another maximum-1,000 collection and to aggregate
limit errors. Update parser duplicate-key, exact-property, graph-cycle, reference, and proposal-integrity validation.

### CSV people import

Keep the existing CSV columns and mapping concepts. `Manager email`, team, and job role describe the new occupied
position created or updated for that person. Manager email resolves to that manager's position. CSV cannot create a
vacant position.

For a new person, confirmation creates a new UUIDv7 position and user atomically. For an existing person under
`REPLACE`, confirmation updates the person's current position rather than replacing its identity, preserving the
position UUID and any reports. If the matching existing person is still `PROVISIONED` and has no position, `REPLACE`
creates and assigns a new UUIDv7 position before applying the mapped structure. `SKIP` leaves both user and position
unchanged. Proposed-state validation works over the resulting positions and occupants, including vacancy, uniqueness,
and cycle invariants.

## Organisation health

Retain people-oriented counts but derive structure from positions. Add:

- total positions;
- occupied positions/headcount;
- vacant positions and vacancy rate;
- vacant management positions with direct-report counts; and
- position-based average/maximum span and depth.

Team sizes remain occupied-person counts so they do not silently change meaning. Add a separately labelled position
count by team only if the UI needs it; it is not required in v1. Multiple-root attention uses root positions, and a
vacant root is reported explicitly rather than as a missing person.

## Read-only MCP surface

Keep existing people tools and their names, but join through `app_user.position_id` to resolve team, job role, manager
occupant, and direct-report people. A person whose manager position is vacant has `manager: null` in the existing
person-shaped result; do not fabricate a person. `list_direct_reports` for a person means occupants of positions that
report to that person's position.

Add no write tools. Position/vacancy discovery tools are deferred; the MCP remains a people directory in this
increment. Team membership and size continue to count occupants, not positions. Cursor ordering and query-count bounds
must be re-established against the new joins and indexes.

## Authorization and privacy

- Any recognized `USER` may read org-chart and position summaries required by the chart.
- Only `ADMIN` may create, replace, fill, or delete positions and assign other users.
- Existing users may update their own profile and occupied position through the existing profile endpoint only; they do
  not receive general position mutation permission.
- Position summaries expose no additional secrets. Vacancies contain no personal data.
- Import/export remains administrator-only and excludes identity-provider data.
- CSRF protection and existing API error sanitization remain unchanged.

## Errors and concurrency

Add stable errors for position not found, position occupied, position in use by reports, position cycle, invalid
occupancy, and duplicate position ID in import. Use `404` for missing references, `400` for malformed/self-manager input,
and `409` for state conflicts and cycles, following existing conventions.

Service validation provides useful errors, while named database constraints remain the concurrency authority. Position
assignment locks the organisation revision and performs the occupancy check and user reassignment in one transaction.
Concurrent attempts to fill one position result in one success and one stable conflict. Effective repeated assignment
of the same user to the same position is a no-op.

## Testing

Implementation uses test-driven increments and covers:

- position entity, repository, UUIDv7 creation, constraints, CRUD, authorization, and stable errors;
- manager existence, self-management, multi-position cycles, vacant managers, and concurrent occupancy;
- user provisioning exception, complete-user position requirement, reassignment, deletion-to-vacancy, and administrator
  safeguards;
- setup and first-login creation of occupied positions;
- position management loading, dialogs, confirmation, stale/failure states, and accessibility;
- chart contracts, progressive loading, focus modes, mixed occupied/vacant forests, and accessible labels;
- Graphviz mixed forests, escaping, geometry, and existing resource limits;
- CSV create/replace/skip semantics over positions;
- JSON parse, preview, no-op round trip, vacant positions, occupancy conflicts, graph validation, bounds, stale preview,
  atomic confirmation, and retry safety;
- health counts and definitions with vacant leaf, manager, and root positions;
- MCP people semantics and query bounds when managers or reports are vacant; and
- complete frontend verification and Maven test suites.

## Documentation and architecture records

Update the README's schema, user/profile/position APIs, chart contract, import formats, health definitions, authorization,
and fresh-database prerequisite. Rewrite affected examples rather than documenting compatibility behavior.

Add an ADR recording that organisational structure belongs to positions and users occupy positions. The decision is
architecturally durable, affects every read/write boundary, and should not live only in an implementation-era feature
spec.

## Delivery boundaries

Deliver as sequential, independently testable increments:

1. Establish position persistence, invariants, CRUD, and the fresh schema.
2. Move user lifecycle, setup, profile, and People administration onto positions.
3. Move interactive and full-image chart reads onto position forests and add vacancy presentation.
4. Add the Manage Positions UI and assignment workflows.
5. Rewrite CSV and JSON import/export around positions.
6. Update health, MCP, documentation, ADRs, fixtures, and full-system verification.

The application and frontend ship together, and the database is recreated for adoption. Rollback is therefore the prior
application plus a fresh prior-version database; no mixed-version deployment or data downgrade is supported.

## Builder calls

The following are deliberate implementation-level calls rather than user-specified product requirements:

- Use `org_position` as the table name to avoid the SQL keyword and make its domain role explicit.
- Preserve current self-service structural profile editing, translated to the occupant's position.
- Use position UUID directly as portable identity rather than adding a human-readable or hidden duplicate reference.
- Expose no standalone occupant-removal endpoint; v1 vacates through reassignment or user deletion.
- Keep MCP people-oriented and defer vacancy discovery tools.
- Treat team size as occupied headcount and introduce separately named position/vacancy measures.
