# Manager and Team Referential Integrity Design

## Intent

Every non-null `app_user.manager_id` must identify an existing `app_user`, and every non-null
`app_user.team_id` must identify an existing `team`. The API should reject invalid references with
the existing resource-specific not-found contracts, while PostgreSQL remains the final authority
under concurrent writes. A referenced manager or team cannot be deleted until its references have
been cleared or reassigned.

## Goals

- Enforce manager and team referential integrity in PostgreSQL.
- Validate manager and team IDs before user creation or update so normal API failures remain clear.
- Return `404 USER_NOT_FOUND` for an unknown manager and `404 TEAM_NOT_FOUND` for an unknown team.
- Block deletion of managers with direct reports and teams with assigned users.
- Return stable `409 USER_IN_USE` and `409 TEAM_IN_USE` errors for those blocked deletions.
- Preserve nullable manager and team assignments and the existing UUID-based domain model.

## Non-goals

- Do not replace `managerId` or `teamId` with lazy JPA associations.
- Do not add reporting-cycle detection to user writes; existing organisation-chart validation remains
  responsible for detecting multi-user cycles. The existing self-manager rejection remains in place.
- Do not cascade deletion or automatically clear assignments.
- Do not repair legacy dangling references. This application is still in development and the database
  will be recreated from an empty state.
- Do not change frontend request or response shapes.

## Constraints

- `manager_id` and `team_id` remain nullable UUID values on `User`.
- Deletes use restrictive semantics: referenced records remain unchanged when deletion is rejected.
- Database constraint handling must not expose SQL or PostgreSQL diagnostics through the API.
- The change should follow the established job-role deletion pattern where practical.

## Approaches Considered

### Chosen: UUID fields with service validation and database foreign keys

Keep the current ID-oriented model, validate references at the service boundary, and add named
foreign keys as race-safe enforcement. Add explicit in-use errors for delete operations. This is the
smallest change and avoids lazy-loading behaviour.

### Database constraints with minimal service validation

This would enforce integrity, but routine invalid requests would depend on translating persistence
exceptions and would produce less precise error context.

### JPA associations for manager and team

This would make the relationships explicit in the persistence model, but would spread changes into
org-chart construction, response mapping, and fetch behaviour. It adds lazy-loading risk without a
corresponding benefit for this requirement.

## Design

### Database invariants

Extend the initial `V1__create_users.sql` migration because development will start from a blank
database:

- `fk_app_user_manager`: `app_user.manager_id` references `app_user(id)`.
- `fk_app_user_team`: `app_user.team_id` references `team(id)`.

Neither constraint uses `ON DELETE CASCADE` or `ON DELETE SET NULL`; PostgreSQL's restrictive default
blocks deletion while references exist. The existing nullable columns continue to allow unassigned
users.

### User writes

Before mutating or saving a user, both admin user writes and profile updates validate every supplied
non-null reference:

- resolve `managerId` through `UserRepository`, throwing `UserNotFoundException` when absent;
- resolve `teamId` through `TeamService`, throwing `TeamNotFoundException` when absent;
- retain the existing job-role resolution and self-manager check.

Validation happens before entity mutation so a rejected replacement leaves the managed user
unchanged. Validating unchanged non-null IDs keeps the service contract explicit and removes the
legacy allowance for unresolved references.

The entity continues to store UUIDs only. Resolution proves existence; it does not attach manager or
team entities to `User`.

### Restricted deletion

Add `UserRepository.existsByManagerId` and `UserRepository.existsByTeamId` queries.

- `UserService.delete` rejects a user with direct reports by throwing `UserInUseException`.
- `TeamService.delete` rejects a team with assigned users by throwing `TeamInUseException`.
- Otherwise each service deletes and flushes inside its transaction.

The named foreign keys remain authoritative if a reference is created after the pre-check. Delete
services translate those race-time constraint failures into the same in-use exceptions. Other
integrity failures are rethrown.

`ApiExceptionHandler` maps the new domain exceptions to:

- `409 USER_IN_USE` with a message that the user manages one or more users;
- `409 TEAM_IN_USE` with a message that the team is assigned to one or more users.

For the narrower race where a referenced manager or team disappears between write validation and
flush, the handler recognizes the named constraints and returns a sanitized resource-specific
not-found response rather than leaking a database error.

### Transaction boundaries and concurrency

Keep the existing service convention of `@Transactional(readOnly = true)` at class level and mark
every mutation explicitly with `@Transactional`:

- `UserService.create`, `UserService.replace`, and `UserService.delete` are write transactions;
- `UserProfileService.update` is a write transaction;
- `TeamService.delete` remains a write transaction;
- lookup, list, and search methods retain read-only transactions.

Each reference lookup, in-use pre-check, entity mutation, delete, and required flush executes inside
its owning service method's single transaction. Validation therefore cannot commit separately from
the write, and a rejected operation rolls back all changes made by that service call.

Delete methods explicitly flush after `repository.delete(...)` so a race-time foreign-key violation
is raised and translated to `UserInUseException` or `TeamInUseException` before the service returns.
Create and update transactions rely on the same named foreign keys at flush/commit; the API's
constraint fallback sanitizes those rare concurrent not-found failures.

No pessimistic lock or elevated isolation level is needed. Under PostgreSQL's normal transaction
semantics, the foreign keys serialize the relevant insert/update and delete conflict: either the
reference is committed and deletion is blocked, or deletion commits first and the referencing write
is rejected. The pre-checks improve routine error reporting but are not treated as concurrency
guarantees.

### Compatibility and UI

All request and response JSON remains unchanged. Existing manager and team pickers already submit
catalogue UUIDs, so no frontend implementation change is required. Users can resolve a blocked delete
by clearing or reassigning the affected users and retrying.

## Testing

- Migration/repository integration tests prove valid references persist, null remains allowed, and
  unknown manager/team IDs are rejected by PostgreSQL.
- `UserService` tests cover valid and missing manager/team references on create and replace, validation
  before mutation, self-manager rejection, and blocked manager deletion.
- `UserProfileService` tests cover the same reference validation contract for profile updates and
  remove the legacy expectation that unchanged dangling IDs are preserved.
- `TeamService` tests cover blocked deletion and successful deletion after assignments are removed.
- Transaction tests verify write methods own the validation-plus-mutation boundary and that explicit
  delete flushes translate foreign-key races before returning.
- Controller and component tests assert exact `404 USER_NOT_FOUND`, `404 TEAM_NOT_FOUND`,
  `409 USER_IN_USE`, and `409 TEAM_IN_USE` responses and prove rejected operations preserve data.
- Existing fixtures that use arbitrary manager or team UUIDs are updated to persist the referenced
  records first.

## Documentation and Delivery

Update the README's user and team API sections with reference validity and restricted-delete
behaviour. This is a development-only schema change against a recreated database, so no data repair,
backfill, staged rollout, or rollback migration is required. Rollback is the corresponding code and
`V1` constraint change followed by recreating the development database.

