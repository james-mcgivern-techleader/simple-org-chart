# ADR-0011 - Model organisation structure as positions

  * Date: 2026-11-25
  * Status: ACCEPTED
  * Decision owner: James
  * Recorded retrospectively: 2026-11-26
  * Contributors: Codex (implementation and retrospective drafting from the approved design)

## Decision

Make a position the stable unit of organisational structure. `org_position` owns a required job
role, optional team, optional manager position, and optimistic row version. A user owns person and
security data and references one position through `app_user.position_id`. Vacancy means that no
user references the position; it is not a synthetic user or a separately stored status.

Only automatically `PROVISIONED` users may temporarily have no position. `PROFILE_PENDING` and
`COMPLETE` users must occupy one. A foreign key and a unique, deferrable, initially immediate
constraint enforce occupancy. JSON confirmation may defer uniqueness for atomic occupant swaps;
ordinary assignments enforce it immediately. Position references must exist, self-management is
invalid, and the position graph must remain acyclic. The organisation revision guard serializes
writes, and effective no-ops preserve the revision.

Application-created positions receive server-generated UUIDv7 IDs. Portable JSON preserves supplied
position UUIDs as stable structural identity; this is a deliberate exception to the ordinary
creation boundary in [ADR-0006](0006-use-server-generated-uuidv7-entity-identifiers.md). Other entity
IDs remain installation-local. Public CRUD never accepts a caller-selected position ID.

## Context

When people own reporting lines, removing a manager either breaks the hierarchy or requires moving
their reports. An open role cannot be shown without inventing a person and email address. The
organisation needs to preserve a role's place and reports while occupants join, move, or leave.

This separation affects persistence, lifecycle commands, chart identity, imports, health, and the
read-only directory. It is therefore a durable domain boundary, rather than a chart-only feature.
The application is unreleased; adoption can require a fresh database and coordinated frontend and
backend deployment without preserving the previous contracts.

## Options considered

### Option 1 (SELECTED): Position-owned structure with a unique user occupancy reference

Keep the graph on positions and let each user reference their occupied position.

#### Consequences

  * Adopted because: vacancy and reporting continuity survive occupant changes without replacing a
    node or moving reports. User deletion leaves a vacancy; reassignment vacates the former position.
  * Adopted because: OIDC provisioning can create a person before their position is known. Profile
    completion creates one occupied position, while setup creates the owner's occupied root.
  * Adopted with: positions may be deleted only when vacant and without reports. There is no
    standalone remove-occupant route; vacating uses reassignment or person deletion.
  * Adopted with: administrator-only position mutation and occupant assignment, `USER` reads, and
    existing CSRF protection. Self-service profile edits change only the person's occupied position
    and person-owned editable fields atomically. Administrator retention safeguards remain intact.
  * Adopted despite: person reads now join through positions and all structural validators and
    imports must reason about the complete graph, including vacant nodes.

### Option 2: Put a nullable occupant ID on the position

Let position commands own the user reference directly.

#### Consequences

  * Rejected because: user deletion and OIDC provisioning would require a separate aggregate's
    occupancy mutation, and enforcing one position per complete person becomes less direct.
  * Rejected despite: vacancy queries could read a nullable column directly from each position.

### Option 3: Add vacancies beside the existing person hierarchy

Retain user-owned reporting lines and attach vacancy records alongside people.

#### Consequences

  * Rejected because: a vacant manager requires polymorphic parents. Filling a vacancy replaces
    node identity and rewrites reporting references, undermining structural continuity.
  * Rejected despite: it initially touches fewer person APIs and tables.

## Contract and adoption consequences

- Rewrite the consolidated Flyway `V1` baseline. Recreate existing development databases; do not
  add migrations, backfills, dual writes, or compatibility endpoints. Flyway repair alone is not an
  upgrade. Rollback requires the old application and a fresh database for its baseline.
- User administration accepts `positionId` instead of structural fields. Position CRUD owns job
  role, team, and manager position. Profile fields resolve through the current position. Chart
  node IDs, parent IDs, progressive loading, and position focus all identify positions; occupied
  nodes decorate that structure with person data. Both interactive and Graphviz views show vacancies.
- Keep `orgVersion: 1` and the application version unchanged. JSON requires positions and people
  arrays, retains position UUIDs, and exports vacant positions. Position records govern structure
  and occupant references independently of the person conflict policy. Final occupancy/cycle
  validation blocks the entire proposal on conflict; unchanged reimport is a no-op. Positionless
  provisioned users block export with the aggregate incomplete-profiles error.
- CSV stays people-only. Creation allocates an occupied position; replacement edits its existing
  position without changing identity or reports, or creates one for a positionless provisioned
  user. CSV cannot represent vacancies. JSON remains the portable structural format.
- Health separates people from positions: team size is occupied headcount; vacancy is a position
  count; roots, management span, and reporting depth use the position graph. Incomplete profiles
  continue to mean incomplete onboarding.
- Preserve the ten people-shaped read-only MCP tool schemas. Resolve facts through occupancy;
  vacant manager positions yield null managers and stop reporting chains. Direct reports and team
  sizes count occupants. Position/vacancy discovery remains outside MCP's current surface.

## Advice

This record documents the approved vacant-positions design. It does not infer additional advice
or approvals beyond that design. The implementation ledger records the staged contract migration
and the need for deferred uniqueness during atomic JSON occupant swaps.

## Supporting material

  * [Approved vacant-positions design](../superpowers/specs/2026-11-25-vacant-positions-design.md)
  * [Current API, JSON, CSV, health, and reset instructions](../../README.md)
  * [Organisation write guard decision](0003-serialize-organisation-writes-through-one-revision-guard.md)
  * [Atomic import confirmation decision](0004-make-import-confirmation-atomic-and-retry-safe.md)
  * [Persisted onboarding decision](0007-permit-incomplete-oidc-provisioning-and-require-persisted-onboarding.md)
  * [Fresh baseline](../../src/main/resources/db/migration/V1__initialise_db.sql)
  * [Position lifecycle](../../src/main/java/com/jm/simpleorgchart/position/PositionService.java)
  * [Occupancy lifecycle](../../src/main/java/com/jm/simpleorgchart/user/UserService.java)
