# Deferred Setup Profile Loading Design

## Intent

Ensure that saving or skipping the optional Team step opens a usable Profile step with the newly created job role and optional team already resolved. The current wizard loads profile catalogues when the wizard first mounts, before setup creates those records, so the Profile step receives stale lists and reports the new selections as unresolved.

## Goals

- Load profile, team, and job-role data only when setup reaches `PROFILE`.
- Preserve the existing three-step workflow, setup API contracts, selected IDs, resume behavior, and error copy.
- Cover both Team creation and Team skipping with regression tests that begin with catalogues lacking the setup-created records.

## Non-goals

- Change setup persistence or backend endpoints.
- Add general-purpose refresh controls to catalogue hooks.
- Alter team/job-role duplicate handling or profile field behavior.

## Approaches

1. **Deferred profile child (selected):** move profile-specific hooks into a child component rendered only for the `PROFILE` step. Its first mount fetches current catalogues after setup mutations complete. This is the smallest change and aligns data lifetime with the UI that consumes it.
2. **Refresh hook APIs:** add refresh functions to the existing hooks and coordinate multiple reloads after every setup mutation. This introduces more public hook behavior and loading coordination than this wizard needs.
3. **Expand setup mutation responses:** return full created team/job-role records and merge them into client catalogue state. This changes backend contracts and still leaves resume/reconciliation concerns.

## Verification

Add frontend regression coverage proving that catalogues are not loaded before `PROFILE`, are loaded after Team save and Team skip, and resolve the created setup IDs without warning alerts. Run the focused setup tests, then the complete Maven verification suite.
