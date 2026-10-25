# Reporting Cycle Write Validation Design

## Intent

Prevent supported application writes from creating cyclic reporting relationships. An administrator,
profile owner, or setup owner who selects a manager that would put the edited user back in that
manager's ancestor chain receives a specific, actionable error. Concurrent application writes must
not be able to pass validation independently and commit a cycle.

The database is not the policy boundary for this invariant. Direct SQL remains out of scope, and the
existing organisation-chart read validation remains the defensive backstop for invalid states created
outside the application.

## Goals

- Reject every multi-user reporting cycle before a supported application write mutates persisted data.
- Cover administrator replacement, self-service profile update, and setup profile completion.
- Preserve the existing self-manager rejection and missing-manager contracts.
- Make validation race-safe when reporting-line writes execute concurrently.
- Return `409 REPORTING_CYCLE` for a multi-user cycle and keep the rejected write atomic.
- Show a specific reporting-cycle message in the administrator user dialog, profile form, and setup
  profile step while preserving the entered form values.
- Keep the write-side validation proportional to reporting depth rather than organisation size.

## Non-goals

- Do not prevent or validate direct SQL changes, repository writes outside supported production
  services, or external database administration.
- Do not replace the existing organisation-chart read validation; it must continue to reject missing,
  repeated, or cyclic data as `409 ORG_CHART_INVALID`.
- Do not add a PostgreSQL trigger, recursive database constraint, schema migration, or data repair.
- Do not add client-side cycle prediction or download the reporting graph into a form.
- Do not redesign generic frontend API error handling beyond preserving the new recognized failure.
- Do not change successful request or response JSON.

## Constraints

- `User.managerId` remains a nullable UUID rather than a JPA association.
- PostgreSQL is the production database, so a transaction-scoped advisory lock may be used.
- The manager foreign key and existing service validation remain responsible for manager existence.
- A null manager removes an edge and cannot create a cycle.
- User IDs are generated inside `User.create`; creating a user adds a new leaf and cannot create a
  cycle because the new ID could not already appear in the reporting graph.
- Authentication provisioning creates users without managers. Development seeding creates users
  through `UserService` and likewise only attaches newly generated leaves.

## Approaches Considered

### Chosen: ancestor validation under one transaction-scoped advisory lock

Serialize application writes that assign a non-null manager with one PostgreSQL advisory lock. Once
the lock is held, walk upward from the proposed manager until a root is found. Reject if the edited
user is reached or if the walk repeats an existing user.

This is the smallest approach that closes the concurrent-write race. The lock affects only reporting
assignments, not reads or unrelated catalogue operations, and validation work grows with management
depth rather than total organisation size.

### Ancestor validation without coordination

This requires less infrastructure and rejects cycles visible when a request validates. It was not
chosen because two concurrent requests such as `A -> B` and `B -> A` could both validate against the
old graph and then commit a cycle.

### Database trigger

A recursive PostgreSQL trigger could protect writes from every database client. It was not chosen
because direct SQL is outside the supported contract, while trigger exception translation,
concurrency control, migration code, and testing would add disproportionate complexity.

## Design

### Write-side reporting-line boundary

Add a focused component in the user domain that owns application-level reporting-line coordination
and validation. It exposes one operation taking the edited user's ID and proposed manager ID. The
operation:

1. returns immediately for a null manager;
2. acquires the shared PostgreSQL transaction-scoped advisory lock;
3. follows `managerId` links beginning with the proposed manager;
4. throws `ReportingCycleException` if it reaches the edited user;
5. throws the same exception if it repeats any other visited user, so a write cannot attach to an
   already-cyclic branch; and
6. stops successfully at a user whose manager is null.

Manager lookups continue to use `UserRepository.findById`. An absent manager throws the existing
`UserNotFoundException`, retaining `404 USER_NOT_FOUND`. The visited set also bounds traversal if the
database already contains an externally introduced cycle.

Keep the existing explicit self-manager guards in `UserService.replace` and
`UserProfileService.update`. A direct self-reference therefore retains the established
`400 INVALID_REQUEST` contract; `409 REPORTING_CYCLE` describes newly covered multi-user cycles.

Do not reuse `OrgChartService` as a write dependency. It loads and enriches the complete catalogue,
mixes read-model construction with validation, and would introduce a circular user-to-org-chart
dependency. The write validator is intentionally smaller; the existing read validator remains
independent defense in depth.

### Advisory-lock adapter

Add a package-private `ReportingLineWriteLock` Spring component in the user feature package. It has
one `void acquire()` operation and directly owns the PostgreSQL-specific statement; do not add an
interface or a general-purpose locking abstraction for this single use case.

Inject Spring's `JdbcTemplate` and execute:

```sql
SELECT pg_advisory_xact_lock(?)
```

The parameter is one fixed `long` constant owned by the component and documented as reserved for
reporting-line writes. Use a `JdbcTemplate` result-set callback that executes the query while
discarding PostgreSQL's `void` result. Do not build SQL dynamically or derive the key at runtime.

Annotate `acquire()` with `@Transactional(propagation = Propagation.MANDATORY)`. Calling it without
an existing transaction must fail immediately; the adapter must never start an independent
transaction. `JdbcTemplate` therefore uses the connection bound to the calling service's Spring
transaction, including when `SetupWorkflowService.completeProfile` delegates to
`UserProfileService.update`.

The lock must be acquired inside an active write transaction and is released automatically when that
transaction commits or rolls back. No manual unlock is allowed. All non-null manager assignments use
the same key, so a waiter validates only after the preceding reporting write has committed or rolled
back. Under PostgreSQL's default `READ COMMITTED` isolation, the lookup statements after lock
acquisition observe preceding committed changes.

Because this is a transaction-level rather than session-level advisory lock, rollback, connection
loss, and process failure release it, and a pooled connection cannot retain it after transaction
completion. The lock coordinates every application instance connected to the same PostgreSQL
database but deliberately has no effect on direct SQL clients that do not acquire it.

The adapter must fail rather than silently continue if the lock statement cannot execute. Lock
acquisition uses PostgreSQL's normal blocking behavior without a feature-specific timeout, retry, or
second API error contract. This keeps the concurrency contract and user experience simple: a
contending write waits, then validates against the preceding committed state. A genuinely stuck
database transaction could delay another reporting edit until PostgreSQL or the connection
terminates it; that operational risk is accepted because reporting edits are rare and the lock holder
performs only a short validation and update.

### Covered write paths and ordering

`UserService.replace` and `UserProfileService.update` call the shared reporting-line operation after
loading the edited user and applying the existing direct self-manager guard, but before validating
the remaining associations or mutating the entity. Every request containing a non-null manager uses
the lock even when that manager ID appears unchanged; this avoids treating a stale full-replacement
request as concurrency-safe.

`SetupWorkflowService.completeProfile` is covered because it delegates to
`UserProfileService.update` within the setup transaction. Its existing pessimistic setup-state lock
is acquired first. No production path acquires those two locks in the reverse order, so the design
does not introduce a lock-order cycle.

`UserService.create` does not acquire the reporting lock: its server-generated user is a new leaf and
cannot close a path back to itself. Authentication provisioning and development seeding require no
new behavior for the same reason. Assigning `managerId = null` also skips the lock because removing an
edge cannot introduce a cycle. A concurrent clear may make another conservative validation reject a
write that would later become safe, but it cannot allow an invalid cycle; the caller can retry.

All validation occurs before entity mutation. Any exception rolls back the owning transaction, and
setup completion must leave both the profile and setup step unchanged.

### Domain and API error contract

Add `ReportingCycleException` as the expected domain failure for multi-user cycles. It should not
expose the traversed path or internal database details in its public message.

`ApiExceptionHandler` maps it to:

- HTTP status: `409 Conflict`
- code: `REPORTING_CYCLE`
- message: `Reporting line would create a cycle`
- path: the existing request URI field

Missing managers remain `404 USER_NOT_FOUND`, direct self-management remains
`400 INVALID_REQUEST`, and read-time invalid graphs remain `409 ORG_CHART_INVALID`.

### Frontend failure model and presentation

The user, profile, and setup API modules recognize an error body whose stable code is
`REPORTING_CYCLE`. They return a typed reporting-cycle failure while continuing to return the current
generic failure for network errors, malformed error bodies, unknown codes, and all other non-success
responses. The clients do not render the server-provided message.

Propagate that typed failure through `useUsers` and `useProfile` without turning either hook into a
general error framework. The submitting form remains mounted with its draft unchanged.

The administrator user dialog, profile form, and setup profile step display the same actionable copy:

> That manager assignment would create a reporting cycle. Choose a different manager.

All other failures retain their existing generic save messages. A subsequent submission clears the
previous cycle error before saving, consistent with the current save-state behavior.

### Performance and reliability

At most one non-null reporting assignment validates at a time. Ordinary reads, org-chart rendering,
user creation, manager clearing, and catalogue writes do not acquire this advisory lock. Contention
is expected to be negligible because reporting-line edits are short and infrequent.

Traversal uses one indexed primary-key lookup per management level and a bounded in-memory visited
set. It does not load every user. The advisory lock is held through transaction completion so the
validated graph cannot be changed by another coordinated non-null assignment before this write
commits.

The feature adds no logs containing user identifiers or reporting paths. Unexpected lock/database
failures continue through the established server-error path; expected cycle rejection is represented
by the stable API response and does not require new metrics or alerts at this scale.

## Testing

- Unit-test the reporting-line component for a root manager, a deep acyclic chain, a path reaching the
  edited user, an already-cyclic proposed branch, a missing user, and null manager short-circuiting.
- Assert the advisory lock is acquired before the first ancestor lookup and is used for every non-null
  proposed manager.
- Extend `UserService` and `UserProfileService` tests to prove cycle rejection happens before entity
  mutation and that self-manager and missing-manager behavior are unchanged.
- Keep creation tests explicit that a manager can be assigned without invoking cycle coordination.
- Add PostgreSQL integration coverage proving the advisory lock executes inside the transaction and
  two coordinated inverse assignments cannot both commit. The test must use bounded synchronization,
  not sleeps, and assert that exactly one write succeeds while the other returns a cycle conflict.
- Extend admin user, profile, and setup component/API tests to assert exact
  `409 REPORTING_CYCLE` responses and unchanged persisted state, including an unchanged setup step.
- Extend frontend API tests to distinguish the recognized cycle code from malformed, unknown, and
  network failures.
- Extend hook and UI tests to prove the specific message is shown, drafts remain available for
  correction, retry clears the prior error, and generic failures keep their existing copy.
- Run the existing org-chart invalid-cycle tests unchanged to confirm read-time defense remains in
  place.

## Documentation and Delivery

Update the README user and profile API sections with the `409 REPORTING_CYCLE` contract and explain
that supported application writes reject reporting cycles. Retain the organisation-chart section's
read-time `ORG_CHART_INVALID` behavior for externally corrupted data.

No schema migration, backfill, feature flag, or staged rollout is required. Rollback consists of
reverting the shared validator/lock calls, exception mapping, and typed frontend handling. Existing
read-time validation still protects consumers if the change is rolled back.
