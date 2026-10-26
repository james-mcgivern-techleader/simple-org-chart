# First-login Profile Completion Design

## Intent

Require every person to review and save their profile after their OIDC identity is linked for the first time, before the frontend shows the normal application. This applies whether the first OIDC login creates a local user or links an existing unlinked user by verified email.

## Goals

- Treat the first successful OIDC identity link as the start of profile completion for both new and pre-existing local users.
- Show a focused **First sign-in / Complete your profile** experience inside the authenticated application shell until the user saves.
- Reuse the complete existing self-service profile form and its validation, catalogue pickers, error handling, and save behaviour.
- Consider profile completion successful after one valid save, even when no value changed and optional fields remain empty.
- Persist completion so later logins enter the application normally.
- Let the installation setup owner's existing final profile step satisfy this requirement without showing a second profile screen.

## Non-goals

- Enforce profile completion in backend authorization or prevent direct API access.
- Require manager, team, job role, or supplier name.
- Detect whether profile values are materially different from their initial values.
- Track last-login time, login history, or authentication activity.
- Build a general onboarding workflow or add more onboarding steps.
- Preserve or migrate local development data. The database will be reset before the next deployment.

## Selected approach

Add a nullable `profile_completed_at` timestamp to `app_user`, represented on `User` as `profileCompletedAt`. Null means that the user must complete the first-login profile screen. The first successful self-profile save records the current instant if the value is still null; subsequent saves preserve the original completion time.

This timestamp models the fact the product needs. A `lastLoginDateTime` field was rejected because authentication must not populate the value: the gate remains active until a profile save succeeds. Writing a last-login field during profile save would give it misleading semantics and prevent later use as genuine login tracking.

Because the product is still in local development and the database will be reset, `V1__create_users.sql` is updated directly. There is no data backfill or compatibility path. Users created dynamically and users created by development seeding both begin with null completion state. Linking an OIDC identity does not change it.

## Domain and persistence behaviour

- `app_user.profile_completed_at` is nullable and stored as an absolute instant using a timezone-aware PostgreSQL timestamp.
- `User` exposes whether profile completion has occurred without allowing arbitrary callers to clear it.
- The profile service supplies the current instant through an injected clock when a valid profile update succeeds. Time is therefore deterministic in service tests.
- Completing an already completed profile is idempotent with respect to the timestamp: ordinary later edits do not replace the first completion time.
- Validation or persistence failure leaves both profile data and completion state unchanged through the existing transaction.
- OIDC provisioning and identity linking leave completion null. Returning users retain their persisted value.
- Administrator edits to another user's record do not mark that user's first-login profile complete. Completion represents the user's own successful confirmation.

## Session contract and frontend gate

Authenticated `/api/session` responses add a required boolean `profileComplete`, derived from whether `profileCompletedAt` is non-null. The response does not expose the timestamp because the frontend only needs the state.

The frontend session decoder requires this boolean for authenticated sessions and fails closed on malformed values. `AuthBoundary` chooses authenticated content in this order:

1. installation setup `WAITING` state renders the existing holding page;
2. incomplete installation setup for the `OWNER` renders the existing setup wizard;
3. an incomplete profile renders the new focused first-login profile screen; and
4. otherwise the requested application route renders normally.

This ordering preserves the installation-wide setup workflow. A non-owner who first logs in during installation setup waits until setup is complete, then sees profile completion. The setup owner completes both requirements through the setup wizard's existing profile step.

The gate is intentionally presentational. The backend continues to authorize API calls exactly as it does today. Direct API access remains possible for an authenticated user whose profile is incomplete; strengthening this boundary can be a later security increment.

## First-login profile experience

The selected visual direction is a focused onboarding state inside `AppShell`:

- eyebrow: **First sign-in**;
- heading: **Complete your profile**;
- supporting copy explains that the user should review their details before entering the application and that only full name is required;
- the reusable profile form shows full name, read-only OIDC-managed email, supplier name, manager, team, and job role;
- the primary action reads **Complete profile**;
- there is no back link, application route content, dismiss action, or skip action; and
- the normal shell logout action remains available.

The existing profile hooks load the profile and catalogues. A successful save already refreshes the session; the refreshed `profileComplete: true` state removes the gate and reveals the originally requested route. Load, validation, reporting-cycle, network, and save failures keep the user on the form with the established error treatment and preserve entered values where the existing form already does so.

The ordinary **Your profile** route retains its current title, copy, back link, and **Save profile** action after onboarding is complete.

## Setup integration

`SetupWorkflowService.completeProfile` already delegates the setup owner's final step to `UserProfileService.update`. The shared profile update records `profileCompletedAt` in the same transaction as the profile fields and setup completion. A failure rolls back all three effects: profile changes, completion time, and setup step.

The setup wizard continues to use **Complete setup** and its existing layout. It does not render the separate first-login screen. After its successful session refresh, setup is complete and `profileComplete` is true, so normal application content appears directly.

## Approaches considered

### Completion timestamp on `User` — selected

This is the smallest durable model of the real business event. It supports a simple session boolean, preserves when confirmation first occurred, and integrates transactionally with both ordinary and setup profile saves.

### `lastLoginDateTime` used as a sentinel

This uses one nullable column but gives it false semantics. It cannot be populated at login, must instead be populated by a profile save, and would not represent later logins. It was rejected to avoid coupling two different lifecycle concepts.

### Separate per-user onboarding record

This gives room for multiple future steps but adds a table, repository, lifecycle, and joins for one binary milestone. No additional onboarding workflow is currently planned, so the abstraction is disproportionate.

## Testing and verification

- User domain and persistence tests cover null initial state, one-time completion, timestamp preservation, and PostgreSQL mapping.
- Profile service/controller tests prove a successful self-profile save marks completion, optional fields may remain null, a no-change save completes, and failures do not complete.
- Setup workflow tests prove the final setup profile step marks completion atomically and a failed step leaves both states incomplete.
- OIDC provisioning tests cover both newly created and existing email-linked users remaining incomplete, plus linked returning users retaining completion.
- Session controller and frontend decoder tests cover the required `profileComplete` boolean.
- Authentication-boundary tests cover the precedence of setup waiting, setup owner, profile completion, and normal route content.
- Focused-screen tests cover its copy, complete profile action, absence of route/back/skip content, logout availability, loading and error states, optional empty fields, and transition to the requested route after save.
- Existing ordinary profile and setup wizard tests remain green.
- Final verification runs Maven tests plus frontend lint, typecheck, unit tests, and production build.

## Deliberate limitation and follow-up

This increment does not establish a server-side authorization boundary. A technically capable authenticated user can call normal APIs directly while `profileComplete` is false. The frontend gate satisfies the agreed local-development product behaviour, but any later requirement to make completion mandatory for security or data integrity should add backend authorization and explicit allow-listing for session, CSRF, logout, profile completion, and profile-form catalogue/search reads.
