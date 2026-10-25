# First-login Setup Wizard Design

## Intent

Make a new installation self-bootstrapping: the first person who successfully logs in becomes the administrator and must create the minimum organisation data before entering the application.

## Goals

- Atomically grant `ADMIN` to exactly one first-login user, including when multiple people log in concurrently.
- Entirely replace the configured bootstrap-admin email allowlist.
- Present that user with a mandatory three-step setup wizard immediately after authentication.
- Hold every other authenticated user outside the application until the setup owner finishes configuration.
- Create one job role in step one.
- Create an optional team, or explicitly skip it, in step two.
- Edit every field supported by the existing self-service profile form in step three, while showing email as read-only.
- Preselect the job role and, when created, the team from the earlier steps on the profile form.
- Resume from the last completed step after logout, browser closure, or application restart.
- Enter the normal application only after the profile step succeeds.

## Non-goals

- Letting later users run the installation wizard.
- Allowing the setup owner to dismiss or permanently skip the wizard.
- Adding email, role, or identifier editing to the profile form.
- Building a general-purpose multi-step workflow framework.
- Changing ordinary job-role, team, profile, or user-management behavior after setup.
- Deleting administrator roles already persisted before this feature is deployed.

## Selected approach

Add a singleton, database-backed application-setup record. Its row is the coordination point for first-login ownership and the durable source of truth for wizard progress. Provisioning locks this row while deciding whether a user is the first login, which makes the decision safe across concurrent requests and multiple application instances.

The record has one fixed identifier, an optional owner user ID, a constrained step (`UNCLAIMED`, `JOB_ROLE`, `TEAM`, `PROFILE`, or `COMPLETE`), and optional references to the job role and team created by the wizard. A new database starts at `UNCLAIMED`. For an upgraded database that already contains an administrator, the migration records one existing administrator as owner and starts at `COMPLETE`; their persisted role remains unchanged and no wizard is shown. If an upgraded database has users but no administrator, the next successful login claims setup and becomes the administrator.

The OIDC provisioning transaction saves or resolves the local user, locks the setup record, and claims it only when it is still `UNCLAIMED`. Claiming grants `ADMIN`, records the user as owner, and advances to `JOB_ROLE`. All subsequent users receive only `USER` unless an administrator later changes their roles through existing application behavior. The bootstrap-admin property, policy, configuration class, and tests are removed.

## Wizard API and transactions

Setup mutations use dedicated endpoints rather than composing ordinary catalogue/profile calls in the browser. Each mutation runs in one transaction, locks the singleton setup row, verifies that the authenticated user owns it, and verifies the expected current step.

- `POST /api/setup/job-role` accepts the existing job-role input, creates the job role, stores its ID, and advances to `TEAM`.
- `POST /api/setup/team` accepts the existing team input, creates the team, stores its ID, and advances to `PROFILE`.
- `POST /api/setup/team/skip` records the skip by advancing directly to `PROFILE` with no team ID.
- `PUT /api/setup/profile` accepts the existing profile input, updates the setup owner's profile, and advances to `COMPLETE`.

Duplicate-name and validation failures use the established API error behavior and leave the setup step unchanged. A request for a completed or out-of-order step is rejected as a conflict rather than creating duplicate data. A non-owner is forbidden from setup mutations.

While setup is incomplete, safe read-only application endpoints are available only to the setup owner. This allows the owner to load their profile and use the manager, team, and job-role pickers. The owner may mutate state only through the dedicated setup endpoints; every ordinary state-changing endpoint is blocked until setup reaches `COMPLETE`. This prevents direct API calls from removing the owner's admin role, deleting the owner, changing the owner outside the completion transaction, or altering/deleting wizard-created catalogue data while the setup record depends on it. Another authenticated `USER` cannot bypass the holding page with a direct API request. Session and CSRF endpoints plus logout remain available to everyone.

The session response includes optional setup access state while setup is incomplete. For the owner it contains `OWNER`, the current step, and any created job-role/team IDs. For another authenticated user it contains `WAITING` without exposing the owner's identity or progress details. Completed setup sessions omit setup state. After each successful owner step the endpoint returns the new setup state. After the final step the client refreshes the session so the ordinary application replaces the wizard.

## Frontend flow

`AuthBoundary` retains the existing loading, anonymous, and access-denied behavior. When the authenticated session contains `OWNER` setup state, it renders `SetupWizard` inside the normal application shell so the owner can still log out, but it does not render the requested route. This also prevents direct navigation around the wizard.

When the authenticated session contains `WAITING` setup state, `AuthBoundary` renders a holding page instead of the requested route. It says: `This application is being configured. Please speak to your administrator.` The page keeps the normal logout action and provides a `Check again` action that refreshes the session. Once setup is complete, that refresh admits the user to the normal application without requiring a new account or role change.

The wizard uses a three-step Material UI stepper and a single focused form at a time:

1. **Create a job role** — required name, with inline failure feedback. Success advances immediately.
2. **Add a team** — name and colour fields matching the existing team rules, plus a clear `Skip for now` action. Creating or skipping advances immediately.
3. **Complete your profile** — the existing profile fields: full name, read-only email, supplier name, manager, team, and job role. The wizard-created job role and team are the initial selections. Saving successfully completes setup.

The profile form is extracted into a reusable component rather than duplicating its validation and pickers. The ordinary profile page keeps its existing labels and save behavior; the wizard supplies initial selections and a `Complete setup` submit label. Step components retain entered values after a failed request but do not persist partially typed, unsubmitted text. Progress means the last successfully completed step, matching the resume requirement.

There is no close or back action. The owner may log out at any point. On their next login, session state returns the persisted step and the wizard resumes there. Server restart behavior is identical because all progress is in PostgreSQL.

## Approaches considered

### Singleton persisted setup record — selected

This accurately models installation-wide state, supplies a row that can be locked for a race-free first-login claim, survives restarts, and keeps setup lifecycle data out of ordinary user records. It requires a migration, a small setup domain, dedicated endpoints, and session response changes.

### Setup step stored on the first user

This would use fewer schema objects, but there is no user row to lock before the first user is chosen. Correct concurrent first-login behavior would therefore need an unrelated database lock or a unique-marker workaround, and installation-wide state would be mixed into every user entity.

### Infer progress from existing organisation data

This avoids explicit setup state but cannot distinguish wizard-created data from pre-existing data, cannot represent an intentionally skipped team, and cannot reliably identify the setup owner. It also makes resumption and concurrency ambiguous.

## Constraints and safety

- PostgreSQL row locking, not an in-memory flag, is the first-login serialization boundary.
- Role assignment and setup ownership are committed in the same provisioning transaction.
- Wizard-created catalogue data and step advancement commit atomically.
- Existing server-side role checks remain authoritative; frontend gating is only navigation and presentation.
- An application-setup authorization check blocks normal API use by non-owners while setup is incomplete; the holding page is not the security boundary.
- The same authorization check blocks ordinary unsafe methods for the setup owner until completion; only dedicated setup mutations may change state.
- Setup endpoints do not accept an owner/user ID from the client; they derive it from `LocalOidcUser`.
- The setup owner cannot use the wizard endpoints to edit another user's profile.
- Existing administrators remain administrators during an upgrade even though the email allowlist is removed.
- Failed or rolled-back mutations never advance setup.

## Testing

- Repository/component tests cover the seeded singleton row, locking, and migration-compatible state.
- Authentication service tests cover first-user admin assignment, later-user roles, existing-user linking, linked-user upgrade claiming, and removal of allowlist behavior.
- A concurrent component test proves two different first-login attempts produce exactly one administrator/setup owner.
- Setup service/controller/API tests cover ownership, ordering, job-role creation, team creation, team skip, profile completion, rollback on failure, and completed-state rejection.
- Session tests cover `OWNER` state for the incomplete owner, `WAITING` state for other users, and omission after completion.
- Security tests cover blocked normal API access for non-owners, blocked ordinary mutations for the owner during setup, owner access to required reads/setup mutations, and normal access after completion.
- Frontend model/API tests cover setup response decoding and all step mutations.
- Wizard tests cover step rendering, validation, failures, skip behavior, created-value preselection, logout availability, and completion refresh.
- Holding-page tests cover its configuration message, logout availability, retry behavior, and transition into the application after completion.
- Authentication-boundary tests cover forced wizard/holding-page rendering and prevention of route-content rendering until completion.
- Existing job-role, team, profile, authorization, and session regression tests continue to pass.
- Final verification runs Maven tests plus frontend lint, typecheck, unit tests, and production build.

## Rollback

The application code can stop reading and mutating the setup record, but the migration should not be reversed in place. Restoring the old email allowlist would require intentionally reintroducing its configuration and policy. Any administrator roles, job roles, teams, or profile edits already created are normal application data and remain intact.
