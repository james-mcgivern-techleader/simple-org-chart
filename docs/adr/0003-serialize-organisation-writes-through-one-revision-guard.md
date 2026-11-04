# ADR-0003 - Serialize organisation writes through one revision guard

  * Date: 2026-10-28
  * Status: ACCEPTED
  * Decision owner: James
  * Recorded retrospectively: 2026-11-04
  * Contributors: Codex (retrospective drafting and source reconciliation)

## Decision

Store a non-negative, monotonically increasing organisation revision on the persisted
`application_setup` singleton. Every application transaction that may change users, teams, or job
roles must acquire that row's pessimistic lock through `OrganisationWriteGuard`. A changing
transaction advances the revision exactly once; a no-op or rolled-back transaction does not advance
it.

Use the same guarded transaction boundary for organisation-wide invariants, including reporting-line
cycle validation and retention of at least one administrator. Keep entity optimistic versions for
entity-level stale writes; they serve a different purpose from the organisation revision.

## Context

User import preview and confirmation need a coherent snapshot and a reliable way to prove that the
organisation has not changed between evaluation and commit. Existing user writes also protect
cross-row invariants: a manager change must not create a reporting cycle, and an administrator
change must not leave the organisation without an administrator.

Those rules previously used separate coordination mechanisms, while several other mutation paths,
including provisioning and catalogue writes, did not participate in either. Multiple locks would
make a future atomic import depend on permanent lock ordering and would still not provide one opaque
version for all organisation state.

## Options considered

### Option 1 (SELECTED): One revision and pessimistic singleton-row guard

Reuse the durable application-setup row as the serialization point and revision holder. The guard
requires an existing transaction, returns a transaction-bound handle, and remembers whether that
transaction has already advanced the revision.

#### Consequences

  * Adopted because: every committed organisation-changing transaction has one coherent revision
    boundary that previews and conditional writes can compare.
  * Adopted because: reporting-cycle and final-administrator checks execute against state protected
    by the same lock as the write.
  * Adopted because: advancing at most once per transaction makes the revision describe committed
    states rather than row counts or service-call counts.
  * Adopted because: the design reuses an existing durable singleton and normal PostgreSQL/JPA
    transaction semantics.
  * Adopted despite: all organisation mutations contend on one row and therefore serialize, even
    when two writes would not otherwise conflict.
  * Adopted despite: every production mutation path must consistently use the guard; direct SQL
    writes are outside the application concurrency contract and do not advance the revision.
  * Adopted despite: revision overflow is treated as a failing transaction rather than wrapping or
    automatically resetting the value.

### Option 2: Keep separate locks for separate invariants

Retain an administrator lock, a reporting-line advisory lock, and add further coordination for
import snapshots or catalogue changes.

#### Consequences

  * Rejected because: multiple locks require a permanent acquisition order and increase deadlock and
    test complexity.
  * Rejected because: they do not provide one version representing all user, team, and job-role
    state.
  * Rejected despite: unrelated mutation types could proceed concurrently and reduce contention.

### Option 3: Advance revisions with database triggers

Attach triggers to all organisation tables so database writes automatically update a revision.

#### Consequences

  * Rejected because: row-level triggers naturally count row changes rather than one committed
    application transaction and obscure the ownership of the rule.
  * Rejected because: trigger ordering and conditional no-op semantics would complicate tests and
    import confirmation.
  * Rejected despite: triggers could observe direct SQL writes that bypass application services.

## Advice

No contemporaneous advice record exists. This ADR reconstructs the accepted decision from the
approved design, concurrency tests, and current implementation; Codex did not participate in the
original decision as a recorded adviser.

## Supporting material

  * [Organisation revision design](../superpowers/specs/2026-10-28-organisation-revision-design.md)
  * [Reporting-cycle validation design](../superpowers/specs/2026-10-25-reporting-cycle-write-validation-design.md)
  * [Retain an administrator design](../superpowers/specs/2026-10-26-retain-an-administrator-design.md)
  * [Organisation write guard](../../src/main/java/com/jm/simpleorgchart/setup/OrganisationWriteGuard.java)
  * [Application setup aggregate](../../src/main/java/com/jm/simpleorgchart/setup/ApplicationSetup.java)

