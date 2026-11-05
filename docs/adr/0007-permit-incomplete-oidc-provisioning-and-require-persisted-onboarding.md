# ADR-0007 - Permit incomplete OIDC provisioning and require persisted onboarding

  * Date: 2026-10-26
  * Status: ACCEPTED
  * Decision owner: James
  * Recorded retrospectively: 2026-11-04
  * Contributors: Codex (retrospective drafting and source reconciliation)

## Decision

Allow OIDC authentication to create a local user in a persisted `PROVISIONED` state before that user
has supplied the job role required by ordinary user writes. Make that the only application-created
state in which `jobRoleId` may be null. Represent lifecycle state explicitly as `PROVISIONED`,
`PROFILE_PENDING`, or `COMPLETE`, enforce valid state/job-role combinations in the domain and
database, and move an incomplete user to `COMPLETE` in the same transaction as a successful profile
save.

Keep the internal lifecycle out of the browser contract. Expose the derived `profileComplete`
boolean in the authenticated session and use it to gate normal frontend content until the person has
reviewed and saved their profile. This presentational first-login gate does not create a new backend
authorization tier; normal endpoint authorization remains governed by the local roles and setup
rules described elsewhere.

## Context

OIDC authentication must resolve or create a durable local user before the application can establish
its session and local authorization identity. A newly seen identity does not yet have application-
owned profile information such as a managed job role, but requiring that role on normal
administrator and self-service writes is an important organisation-data invariant.

Manually created users have a different incomplete state: an administrator assigns their required
job role before persistence, but the person must still review their profile after the OIDC identity
is linked. A single completed/not-completed timestamp cannot distinguish these cases while also
supporting a database rule that only automatically provisioned users may lack a role.

## Options considered

### Option 1 (SELECTED): Persist a three-state onboarding lifecycle

Create OIDC-only users as `PROVISIONED`, create administrator-managed users as `PROFILE_PENDING`, and
transition either state to `COMPLETE` on successful self-profile completion. Require a job role for
`PROFILE_PENDING` and `COMPLETE`, preserve lifecycle state during administrator edits and identity
linking, and derive the public completion boolean from the enum.

#### Consequences

  * Adopted because: OIDC can establish a durable local identity without inventing application-owned
    profile data or blocking provisioning on an unavailable role choice.
  * Adopted because: the domain and database can express exactly which incomplete users may
    temporarily lack a job role.
  * Adopted because: manually created users retain first-login review even though an administrator
    has already assigned their job role.
  * Adopted because: one explicit state is the source of truth for legal construction and transition
    behaviour while the browser retains a small boolean contract.
  * Adopted despite: read models and administrative screens must tolerate a null job role for a
    legitimately provisioned user even though ordinary writes require one.
  * Adopted despite: frontend gating alone does not stop an incomplete authenticated user from
    calling every otherwise-authorized backend endpoint; adding such a restriction would require a
    separate security decision.

### Option 2: Require complete profile data before creating the local user

Delay durable local provisioning until the person has supplied all required application profile
data during the authentication flow.

#### Consequences

  * Rejected because: local identity resolution, session creation, and application-owned profile
    collection would become one coupled authentication transaction and user experience.
  * Rejected because: the application would have no durable local user through which to represent
    the authenticated but incomplete person.
  * Rejected despite: every persisted user could satisfy the ordinary job-role invariant from the
    moment of creation.

### Option 3: Keep only a profile-completion timestamp

Treat a null timestamp as incomplete and a non-null timestamp as complete.

#### Consequences

  * Rejected because: the timestamp cannot distinguish an OIDC-provisioned user who may lack a role
    from a manually created incomplete user who must already have one.
  * Rejected because: the database could not enforce the null-role exception without another
    lifecycle discriminator.
  * Rejected despite: it would retain the exact time of completion in one familiar field.

### Option 4: Combine completion state with a separate provisioning flag

Keep a timestamp or completion flag and add another boolean identifying automatically provisioned
users.

#### Consequences

  * Rejected because: two independently mutable lifecycle markers could contradict each other and
    require compound interpretation throughout the domain.
  * Rejected despite: separate fields could retain completion time and expose each fact directly.

## Advice

No contemporaneous advice record exists. This ADR reconstructs the accepted decision from the
approved profile-completion and required-job-role designs, current schema, domain model, session
contract, and tests; Codex did not participate in the original decision as a recorded adviser.

## Supporting material

  * [OIDC session and local-user decision](0002-use-oidc-with-a-server-side-session.md)
  * [First-login profile completion design](../superpowers/specs/2026-10-26-first-login-profile-completion-design.md)
  * [Required job role and onboarding design](../superpowers/specs/2026-10-26-required-job-role-design.md)
  * [User onboarding state](../../src/main/java/com/jm/simpleorgchart/user/UserOnboardingState.java)
  * [User aggregate](../../src/main/java/com/jm/simpleorgchart/user/User.java)
  * [Authenticated-user service](../../src/main/java/com/jm/simpleorgchart/auth/AuthenticatedUserService.java)
  * [Database onboarding constraints](../../src/main/resources/db/migration/V1__initialise_db.sql)
