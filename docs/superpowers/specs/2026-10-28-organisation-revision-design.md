# Organisation Revision Design

## Intent

Introduce the durable organisation revision and global write-serialization primitive that a later
import preview and confirmation workflow can use. This increment changes organisation mutation
infrastructure only. It does not add preview, confirmation, import persistence, or new HTTP APIs.

The revision represents the committed state of users, teams, and job roles. Every successful
transaction that changes any of those entities acquires one global lock and advances the revision
once.

## Goals

- Store a non-negative, monotonically increasing organisation revision on the existing
  `application_setup` singleton.
- Serialize every production mutation of a user, team, or job role through that singleton's
  pessimistic row lock.
- Include automatic OIDC provisioning and email synchronization, first-login administrator grant,
  and profile/setup changes that modify organisation data.
- Advance once per successful organisation-changing transaction, even when nested service calls or
  development seeding change several entities.
- Leave the committed revision unchanged when a transaction fails or rolls back.
- Replace the administrator-specific and reporting-line-specific locks with the single organisation
  lock.
- Preserve all existing HTTP contracts and domain validation behaviour.

## Non-goals

- Do not add import preview or confirmation endpoints.
- Do not add ETag or `If-Match` handling yet.
- Do not add a repository-backed import snapshot reader or proposal persistence adapter.
- Do not change the pure `UserImportEngine` or its contracts.
- Do not build frontend import functionality.
- Do not add import history, audit history, undo, or expose the revision through an API.
- Do not count or reconstruct mutations that happened before the fresh local database was created.
- Do not treat `user_identity` linkage by itself as organisation state. A linked user's creation,
  role, email, or profile changes do change organisation state.

## Existing System Constraints

- `ApplicationSetup` is the durable singleton with ID `1`.
- `ApplicationSetupRepository.findSingletonForUpdate()` already obtains its PostgreSQL pessimistic
  row lock.
- `AdministratorWriteLock` currently uses that row for administrator-sensitive user replacement and
  deletion only.
- `ReportingLineWriteLock` separately uses a PostgreSQL advisory transaction lock for reporting-cycle
  validation.
- User creation and profile updates, team and job-role writes, and OIDC changes do not all use one
  lock today.
- Setup workflows already lock the singleton directly before some nested organisation changes.
- `User` has its own optimistic row version; that remains useful for entity-level stale writes and is
  separate from the organisation-wide revision.

## Approaches Considered

### Chosen: revision on `application_setup` with one row-lock guard

Add the revision to the existing singleton and make one `OrganisationWriteGuard` responsible for
locking it and advancing its revision. This reuses an existing durable row and PostgreSQL/JPA
transaction semantics without adding a table. Spring's existing transaction infrastructure owns the
transaction-local idempotence state.

The same lock serializes reporting-graph validation and final-administrator validation. Once every
user mutation uses it, the separate advisory reporting lock adds no protection.

### Rejected: retain separate administrator and reporting locks

Multiple locks would require a permanent acquisition order and would duplicate serialization already
provided by the global lock. They increase deadlock and testing complexity without preserving an
independent invariant.

### Rejected: database triggers on all organisation tables

Triggers would make direct SQL writes visible to the revision, but would advance per row rather than
per application transaction, obscure ownership of the behaviour, and complicate tests and future
conditional revision matching. Production writes already pass through Spring services, so an explicit
application guard is the proportionate design.

## Data Model

Amend the fresh-database baseline in `V2__create_application_setup.sql` so the table definition
contains:

```sql
organisation_revision BIGINT NOT NULL DEFAULT 0,
CONSTRAINT ck_application_setup_organisation_revision
    CHECK (organisation_revision >= 0)
```

There are no installed environments or migration-compatibility requirements. Local databases created
from the earlier V2 checksum are disposable and must be recreated after this baseline change.

Map the column as a Java `long` on `ApplicationSetup`. Expose its current value for internal use and
advance with `Math.incrementExact`-equivalent overflow checking. Overflow fails and rolls back rather
than wrapping negative.

Revision values are opaque. A difference means that some organisation state changed; it does not
encode the number or type of entity changes.

## Organisation Write Guard

Replace `AdministratorWriteLock` and `ReportingLineWriteLock` with one Spring component,
`OrganisationWriteGuard`, backed by `findSingletonForUpdate()`. Guard methods require an existing
transaction through `Propagation.MANDATORY`.

The guard exposes a transaction-bound lock handle. Its two operations are deliberately separate:

1. `lock()` obtains the singleton row lock, creates or reuses the current transaction's marker state,
   and returns a handle associated with the managed `ApplicationSetup`; and
2. `handle.markChanged()` advances the revision at most once in that transaction.

Separating these operations supports flows such as OIDC login and setup team-skip that must inspect
protected state but may legitimately make no organisation change. A handle cannot be used outside its
active transaction, and `markChanged()` without a successfully acquired lock is not representable.

Use Spring Framework 7's
`TransactionSynchronizationManager.bindSynchronizedResource(...)` with a private guard-owned key.
On the first `lock()` call in a transaction, bind a small state object with `advanced = false`. Later
calls see that state and acquire the same database lock reentrantly. The first `markChanged()` advances
the handle's managed singleton and sets `advanced = true`; later calls are no-ops. Spring automatically
unbinds the synchronized resource after transaction completion and scopes it across transaction
suspension and resumption. Guard methods verify that transaction synchronization is active in
addition to requiring `Propagation.MANDATORY`.

The transaction commits the entity changes and revision together; rollback discards both. The marker
is independent of the JPA persistence context, so an intentional flush or clear does not permit a
second increment.

Known mutation commands lock at entry and may mark changed immediately because all validation failures
propagate and roll back. Conditional flows lock before service queries or entity locks that decide
whether a mutation is required, then mark only on their changing branch.

## Mutation Coverage

Acquire the guard before organisation reads used to decide each mutation in:

- `UserService.create`, `replace`, and `delete`;
- `UserProfileService.update`;
- `TeamService.create`, `replace`, and `delete`;
- `JobRoleService.create`, `replace`, and `delete`; and
- `AuthenticatedUserService.provision` whenever it may create a user, synchronize a changed email,
  or grant the first administrator role.

Setup job-role creation, team creation, and profile completion already delegate to those services in
the same transaction. Their direct singleton lookup remains compatible with the guard and results in
one increment. `skipTeam` changes setup progress only, so it does not advance the organisation
revision.

Development seeding invokes the guarded services inside one outer transaction and therefore advances
once for the complete atomic seed.

A successful create, replace, delete, or profile command advances even if a replacement's submitted
values equal the stored values. This keeps command semantics simple and ensures every accepted
mutation path invalidates future cached snapshots. Authentication that finds an existing linked user
with an unchanged email and no setup role transition is read-only and does not advance.

The OIDC path takes the organisation lock before identity, user, and setup reads. It marks changed when
it provisions a user, synchronizes a different email, or grants the initial administrator role. An
existing linked user with an unchanged email and no role transition returns without marking changed.
The path may retain its existing targeted bulk email update, including its flush and clear; call
`markChanged()` before that update so the same flush persists the revision. The transaction-bound
marker remains valid if JPA then clears its persistence context, while the bulk update continues to
avoid flushing a stale loaded profile over a concurrent local edit.

## Reporting and Administrator Invariants

Remove `ReportingLineWriteLock` from `ReportingLineValidator`; the validator becomes validation-only.
Its mutation callers now hold the global organisation lock across graph read, validation, and write,
so concurrent inverse assignments cannot both validate against stale committed state.

Remove `AdministratorWriteLock` from `UserService`; the global guard is acquired for all user
mutations and protects the existing final-administrator checks.

Use one lock order everywhere:

```text
application_setup singleton row
  -> organisation reads and validation
  -> user, team, or job-role mutation
  -> transaction commit
```

No production organisation mutation may lock a user, team, or job-role row and then attempt to take
the singleton lock.

## Correctness Invariants

- The committed revision never decreases and never wraps.
- Every committed production change to a user, team, or job role changes the revision.
- One transaction changes the revision at most once, regardless of nested service calls or entity
  count.
- Failed validation and rolled-back writes leave the committed revision unchanged.
- All organisation mutation decisions occur while holding the singleton row lock.
- Reporting-cycle and final-administrator checks remain safe under concurrency.
- Existing API response bodies and status codes do not change.

## Testing Strategy

Use test-first implementation with focused and PostgreSQL-backed coverage:

- baseline/repository tests for initial revision `0`, persistence, the non-negative constraint, and
  overflow failure;
- guard integration tests proving cross-transaction exclusion, one increment across nested calls,
  separate-transaction increments, and rollback;
- service tests for guard acquisition by every user, team, and job-role mutation method;
- component tests asserting committed revision increments for each mutation family;
- OIDC tests for new provisioning, changed email, first administrator grant, and unchanged-login
  behaviour;
- setup tests proving nested job-role/team/profile changes increment once while team skip does not;
- development-seeder coverage proving the complete seed transaction increments once;
- updated administrator and reporting concurrency tests proving both invariants with the singleton
  row lock; and
- removal of advisory-lock-specific tests after equivalent organisation-lock coverage exists.

Tests that insert fixtures directly through repositories should not assert revision changes; the
contract covers production mutation services, not test setup or arbitrary direct SQL.

## Local Development Impact

The V2 checksum changes, so any local PostgreSQL volume initialized from the earlier baseline must be
discarded and recreated. No deployed data migration or rollback path is required.

The behavioural cost is serialization of organisation writes. This is intentional and proportionate
for the application's singleton organisation and current administrative write volume. Reads remain
concurrent. Future import preview evaluation must run outside the lock; that workflow will be designed
in its own cycle.

## Builder Decisions

The builder may choose package-private helper names, the private transaction-resource key, and how
tests read the revision while preserving the boundaries above. A third-party dependency is not
required because the current Spring Framework version provides synchronized transaction resources;
if implementation evidence shows that facility is insufficient, revisit the decision rather than
building manual thread-local cleanup.
