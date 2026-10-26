# Required Job Role and Onboarding State Design

## Intent

Require every user to have a managed job role whenever a person or administrator completes an ordinary user write, while preserving the narrow exception needed to create a local user during OIDC provisioning before that person can choose a role. Replace the nullable profile-completion timestamp with one explicit onboarding state so first-login behaviour and the database exception are governed by the same model.

In this design, the requested “job title” is the existing managed `JobRole` selected through `jobRoleId`. The product and code continue to use the established **Job role** terminology; this change does not rename the catalogue.

## Goals

- Require a resolvable `jobRoleId` when an administrator creates or replaces a user.
- Require a resolvable `jobRoleId` whenever a user saves their profile, including first-login completion, later profile edits, and installation setup completion.
- Remove every user-facing path that deliberately clears a selected job role.
- Continue allowing a newly OIDC-provisioned local user to exist temporarily without a job role.
- Express onboarding as one explicit persisted state with legal, testable transitions.
- Enforce at the database layer that only an OIDC-provisioned user awaiting profile completion may have a null `job_role_id`.
- Preserve the existing setup and first-login screen ordering and the authenticated session’s `profileComplete` contract.

## Non-goals

- Add or change user imports.
- Rename `JobRole`, its API, catalogue screens, or UI label to “Job title.”
- Require manager, team, or supplier name.
- Change authorization or turn the presentational first-login gate into a backend access-control boundary.
- Preserve or migrate existing local data. Development starts from an empty database.
- Expose onboarding state through user or session APIs; clients continue to receive the derived `profileComplete` boolean.
- Add a completion timestamp, audit history, or general workflow engine.

## Selected approach

Replace `app_user.profile_completed_at` with a required string-backed `onboarding_state`, represented by a Java enum with three values:

| State | Meaning | Job role requirement | First-login gate |
| --- | --- | --- | --- |
| `PROVISIONED` | The local user was created automatically from an OIDC login and has not completed a profile | May temporarily be null | Shown |
| `PROFILE_PENDING` | An administrator created the user manually and the user has not yet confirmed their profile | Required | Shown after identity linking |
| `COMPLETE` | The user has completed the ordinary or setup profile step | Required | Not shown |

OIDC creation starts at `PROVISIONED`. Manual administrator creation starts at `PROFILE_PENDING`. A successful self-profile or setup-profile save moves either incomplete state to `COMPLETE`. Later profile saves leave `COMPLETE` unchanged. Administrator edits never change onboarding state.

The database check is equivalent to:

```sql
job_role_id IS NOT NULL OR onboarding_state = 'PROVISIONED'
```

The schema also constrains `onboarding_state` to the three known values. Because the database is reset in development, `V1__create_users.sql` is changed in place: remove `profile_completed_at`, add the state column and both checks, and perform no migration or backfill.

This is preferable to adding `provisioning_only` beside `profile_completed_at`: two mutable lifecycle markers could disagree. It is also preferable to using the completion timestamp alone, which cannot distinguish an OIDC-provisioned incomplete user from a manually created incomplete user even though only the former may lack a role.

## Domain invariants and transitions

`User` owns the onboarding state and prevents callers from constructing invalid combinations:

- The ordinary/manual factory requires a non-null `JobRole` and creates `PROFILE_PENDING`.
- A distinct provisioning factory is the only application path that accepts a null job role and creates `PROVISIONED`.
- Profile completion requires a non-null resolved `JobRole`, applies the submitted profile fields, and changes the state to `COMPLETE` in the same transaction.
- Re-completing or subsequently editing a complete profile is idempotent with respect to state.
- Administrator replacement requires a non-null resolved role but preserves the target user’s current onboarding state. Assigning a role to a `PROVISIONED` user does not bypass that user’s first-login confirmation.
- OIDC identity linking to an existing manually created user preserves `PROFILE_PENDING`. A returning linked identity preserves its current state.
- No public setter or general-purpose factory accepts an arbitrary onboarding state.

The enum, not a timestamp or frontend flag, is the source of truth for `User.isProfileComplete()`. Removing the completion timestamp also removes the now-unnecessary clock dependency from profile completion.

## API validation and service boundaries

The administrator request and self-profile request both reject a missing or explicit-null `jobRoleId` through bean validation, producing the existing validation-style `400` response. This covers:

- `POST /api/users` manual creation;
- `PUT /api/users/{id}` administrator replacement;
- `PUT /api/profile` first-login completion and later profile editing; and
- `PUT /api/setup/profile` setup completion, which reuses the profile request.

Controller validation is not the only defence. Commands and services must not silently translate null into “no role” on these ordinary write paths. They resolve the required identifier through `JobRoleService`, so an unknown identifier retains the existing not-found behaviour. The dedicated OIDC provisioning factory is the sole null-role entry point.

Response models remain nullable for `jobRoleId`. A `PROVISIONED` user can legitimately appear in administrative lists, manager search, user search, and org-chart reads before completing a profile. Existing “No job role” read-only display fallbacks therefore remain valid; only mutation paths become required.

## User-interface behaviour

The shared job-role picker continues to accept a nullable current value because a freshly provisioned user reaches first-login completion with no selection. It no longer exposes any operation that changes a non-null selection back to null:

- remove the explicit **Clear job role** button;
- remove the unresolved-role alert action that clears the value;
- disable the Material UI autocomplete clear affordance and Escape-to-clear behaviour;
- mark the input required; and
- emit only selected role identifiers from its change callback.

Users can still replace one selected role directly with another. An unresolved non-null role remains an error and blocks saving, but its message tells the user to reload or contact an administrator rather than offering a destructive clear action.

Administrator create/edit and profile forms enable their submit action only when catalogues are loaded and `jobRoleId` is non-null and resolves in the loaded catalogue. The server remains authoritative if a crafted request bypasses this check.

Update first-login supporting copy so it states that full name and job role are required. Setup completion already preselects the role created during setup, but the same required-form rule applies. Ordinary profile editing cannot clear its role.

## Existing first-login and setup behaviour

The authenticated session response continues to expose `profileComplete: boolean`; its value becomes `onboardingState == COMPLETE`. No frontend session contract or gate ordering changes.

`AuthBoundary` therefore continues to render, in order:

1. setup waiting state;
2. the setup wizard for an incomplete setup owner;
3. first-login profile completion when `profileComplete` is false; and
4. the requested route for a complete user.

The first installation owner is initially `PROVISIONED`. The setup wizard creates a job role, optionally creates a team, and submits its profile with that role. The profile fields, transition to `COMPLETE`, and setup transition to `COMPLETE` remain in one transaction and roll back together on failure.

A manually created user starts `PROFILE_PENDING` even though a role is already assigned. When their OIDC identity is first linked, they still see the existing first-login profile screen and can confirm or replace that role before completing.

## Failure behaviour and integrity

- Missing/null role IDs on ordinary write APIs fail with `400` and do not mutate user or setup state.
- Unknown non-null role IDs follow the existing job-role-not-found response and do not mutate state.
- Catalogue loading or resolution failures keep forms disabled and retain the draft selection.
- A profile or setup transaction that fails after validation leaves onboarding state incomplete.
- The existing foreign key and job-role-in-use handling prevent deletion of an assigned role.
- Direct SQL attempting to store a null role for `PROFILE_PENDING` or `COMPLETE` fails the named check constraint.
- Direct SQL may store a null role only for `PROVISIONED`, matching the intentional OIDC exception.

## Approaches considered

### Three-state onboarding enum — selected

This represents all current states directly, gives the database constraint one authoritative discriminator, and preserves both manual-user and OIDC-user first-login behaviour. It replaces rather than duplicates the current timestamp lifecycle signal.

### `provisioning_only` boolean replacing the timestamp

This can distinguish the database exception but cannot also distinguish a manually created user awaiting first-login confirmation from a completed user. Treating manual users as provisioning-only would weaken the database invariant; treating them as complete would remove their first-login screen.

### Completion timestamp plus immutable creation method

This models the same three combinations and preserves the completion instant, but requires two columns and a compound interpretation for behaviour that currently has no audit or reporting consumer. It is correct but less cohesive than the selected enum.

### Completion timestamp alone

This preserves the current model but cannot enforce “null only for provisioning-only records,” because both manually created and OIDC-created users initially have a null completion timestamp.

## Testing and verification

- Domain tests cover the three initial/terminal states, factory restrictions, completion transitions, idempotent later saves, and administrator replacement preserving state.
- Persistence tests cover enum round trips and direct constraint failures for null-role `PROFILE_PENDING` and `COMPLETE` rows, while allowing null-role `PROVISIONED` rows.
- OIDC provisioning tests prove new automatic users are `PROVISIONED`, may initially have no role, existing manual users retain `PROFILE_PENDING`, and returning users retain state.
- Administrator controller/service tests reject null roles for creation and replacement, accept resolvable roles, and preserve onboarding state during replacement.
- Profile controller/service tests reject null roles, require a resolvable role, transition both incomplete states to `COMPLETE`, preserve `COMPLETE`, and leave state unchanged on failure.
- Setup workflow/API tests prove completion requires the setup-created role and atomically completes both onboarding and setup.
- Session tests continue to cover exact `profileComplete` true/false output, now derived from the enum.
- Picker tests prove no clear button or clear affordance exists, a role can be selected or replaced, and unresolved roles cannot be cleared or submitted.
- User-dialog and profile-form tests prove submission is disabled without a resolved role and enabled after selection; first-login copy states both requirements.
- Read-model tests retain nullable-role coverage for provisioned users in lists, search results, manager options, and org-chart output.
- Final verification runs Maven tests plus frontend lint, typecheck, unit tests, and production build.

## Documentation and rollout

Update README/API examples so ordinary user/profile writes always contain `jobRoleId`, describe the temporary OIDC provisioning exception, and describe the three onboarding states only where internal persistence behaviour is documented. The public session contract remains a boolean.

Development databases must be reset because the baseline `V1` migration changes and no compatibility migration is supplied. No staged rollout or backfill is required.
