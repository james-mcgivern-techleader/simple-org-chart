# Retain an Administrator Design

## Intent

Once first-login setup has assigned the initial administrator, every committed user mutation must
leave the application with at least one administrator. Administrators must also be unable to demote
themselves or delete their own user account. The interface should prevent these actions when it has
enough information, while the server remains authoritative under stale data and concurrent requests.

## Goals

- Allow zero administrators only while `application_setup.step` is `UNCLAIMED`.
- Reject removal of the final `ADMIN` role and deletion of the final administrator atomically.
- Prevent an authenticated administrator from removing their own `ADMIN` role, regardless of how
  many other administrators exist.
- Prevent an authenticated administrator from deleting their own user account.
- Disable self-demotion in the edit-user dialog and explain why it is unavailable.
- Return stable, sanitized API errors when a direct or stale request violates either rule.
- Preserve normal promotion, demotion of other administrators, and deletion of other users when the
  resulting state still contains an administrator.

## Non-goals

- Do not silently promote a user if a claimed installation somehow has no administrator.
- Do not provide an automated zero-administrator recovery workflow. Recovery remains an explicit
  operational database intervention.
- Do not introduce a dedicated administrator-management screen or transfer-admin workflow.
- Do not prevent administrators from editing their own non-security profile fields.
- Do not add a user-delete control to the current frontend; the existing backend delete endpoint is
  still covered, and any future delete control must apply the same self-action rule.
- Do not attempt to protect unsupported direct database writes. Application transactions are the
  supported mutation boundary.

## Constraints

- A fresh installation deliberately has no administrator until the first successful login claims
  setup, so an unconditional database constraint cannot represent the complete lifecycle.
- Roles are stored in the `app_user_role` element-collection table and can be replaced through the
  general user `PUT` operation.
- The existing singleton `application_setup` row already serializes first-login ownership with a
  pessimistic write lock and exists for every installation.
- UI state can become stale and is never the enforcement boundary.

## Approaches Considered

### Chosen: transactional application guard using the setup-row lock

Pass the acting local-user ID into user replacement and deletion. Acquire a pessimistic write lock
on the singleton setup row before loading the target's current roles, evaluate the policy against
committed user-role state, and mutate within the same transaction. Concurrent admin removals
therefore serialize, and the second operation observes the first operation's committed result.

This reuses the repository's established setup-lock mechanism, produces deliberate domain errors,
and is the smallest coherent change.

### Database trigger

A PostgreSQL trigger could guard the role table and user deletion, including direct SQL writes. It
was rejected because the permitted unclaimed state, multi-table lifecycle, self-action policy, useful
API errors, and concurrent statement behaviour would make the trigger substantially more complex and
database-specific. The application would still need policy checks for good user feedback.

### Dedicated administrator-management operations

Explicit promote, demote, and transfer endpoints would express intent clearly. This was rejected for
now because it requires a broader API and interface redesign while deletion and concurrency would
still need the same guard.

## Design

### Policy and actor identity

`UserController` obtains the acting user ID from the authenticated `LocalOidcUser`, following the
existing profile and setup-controller pattern, and supplies it to replacement and deletion service
operations.

The service applies these rules before changing a managed user:

- replacing oneself with roles that omit `ADMIN` is rejected;
- deleting oneself is rejected;
- removing `ADMIN` from another user is rejected when that user is the last administrator;
- deleting another administrator is rejected when that user is the last administrator;
- promoting any user, changing only non-role fields, demoting another administrator when at least one
  other administrator remains, and deleting another non-final user remain allowed subject to existing
  validation.

Self-demotion is detected only when the existing user has `ADMIN` and the replacement omits it. An
administrator may therefore edit their own profile while retaining the role. Self-deletion is always
rejected because the endpoint is administrator-only.

### Transaction and concurrency boundary

User replacement and deletion happen in one `UserService` transaction:

1. Acquire `application_setup` through `findSingletonForUpdate()`.
2. Fail explicitly if setup state is unexpectedly missing.
3. Load the target user and its current roles after acquiring the lock.
4. Apply the self-action rule.
5. When the operation would remove a current `ADMIN`, query whether another administrator exists, excluding the
   target.
6. Reject an unsafe operation or perform the existing mutation/delete while retaining the lock until
   commit.

The repository query asks whether an administrator other than the target exists rather than relying
on a count loaded by the browser. Because every application path that removes an administrator takes
the same singleton-row lock, two concurrent demotions/deletions cannot both decide they are safe.
The lock is also shared with initial setup claiming, preserving the transition from the sole allowed
zero-admin state.

All replacements and deletions take the lock so the decision cannot be based on a target role set
loaded before a competing request committed. User creation does not remove access and remains
outside this serialization. User-administration traffic is low-volume, so this simple correctness
boundary is preferred to an optimistic fast path with a second target reload. No new database trigger
or dependency is introduced.

### Invalid pre-existing state

The feature does not select or promote a replacement administrator. If claimed setup state has zero
administrators, no user can pass the existing administrator authorization boundary. Operators must
restore an administrator explicitly in PostgreSQL. This avoids granting privilege based on an
arbitrary ordering rule.

### API errors

Introduce separate domain exceptions and stable `409 Conflict` responses:

- `SELF_ADMIN_CHANGE_NOT_ALLOWED` for self-demotion or self-deletion, with copy explaining that an
  administrator cannot remove their own administrative access or account;
- `ADMINISTRATOR_REQUIRED` when an operation would leave the application without an administrator,
  with copy explaining that another administrator must be assigned first.

The exception handler returns only sanitized domain messages. Existing errors such as
`REPORTING_CYCLE`, `USER_IN_USE`, and `USER_NOT_FOUND` remain unchanged. Administrator-policy checks
run before destructive deletion so a request receives the most actionable policy failure.

### Frontend behaviour

The edit-user dialog receives the signed-in user's ID through its existing session context path. When
editing that same user, the checked `ADMIN` checkbox is disabled and helper text says:

> You cannot remove your own administrator access.

Other administrators' checkboxes remain editable. The server error decoder recognizes
`ADMINISTRATOR_REQUIRED` and `SELF_ADMIN_CHANGE_NOT_ALLOWED`; if stale state or a direct request
reaches the server, the dialog stays open and presents the corresponding actionable message rather
than the generic save failure.

There is currently no frontend delete action. A future delete control must be disabled for the
signed-in user and must still handle both server error codes.

## Testing

- Service tests prove self-demotion and self-deletion are rejected without mutation, including when
  another administrator exists.
- Service tests prove the final administrator cannot be demoted or deleted, while another
  administrator can be demoted or deleted when a different administrator remains.
- Service tests prove self-editing non-security fields works while `ADMIN` is retained and promotion
  remains unaffected.
- Controller/component tests assert the exact `409` status and error codes and confirm rejected
  operations preserve the stored user and roles.
- PostgreSQL concurrency tests run competing administrator removals and prove exactly one can commit
  when two administrators initially exist, leaving one administrator.
- Frontend tests verify that the signed-in administrator's checkbox is checked, disabled, and
  explained; another administrator's checkbox remains interactive; and both policy errors are shown
  without closing the dialog.
- Existing backend and frontend suites verify that setup claiming, user editing, authorization, and
  unrelated validation continue to work.

## Documentation and Delivery

Update the README's authorization description with the retained-administrator and self-action rules.
No schema migration, backfill, dependency, feature flag, or staged rollout is required. Rollback is
the corresponding server guard, frontend state, tests, and documentation removal.

The residual risk is unsupported direct SQL mutation, which can still violate the invariant. This is
accepted because the application is the supported write boundary and operational recovery itself may
need direct database access.
