# Org Chart Admin Edit User Design

## Intent

Let administrators move directly from a selected employee in the interactive org chart to that employee's existing edit dialog on Manage Users.

## Goals

- Show a small pencil icon in the top-right of a selected employee card only when the signed-in user has the `ADMIN` role.
- Treat the pencil as a distinct Canvas control so clicking it does not toggle reports or otherwise change node selection.
- Navigate to `/users?editUserId=<user-id>` and open the existing edit-user dialog after the Manage Users dependencies have loaded.
- Keep the administrator on Manage Users after a successful save.
- Make cancellation, successful save, reload, direct navigation, and an unknown user ID behave predictably through URL state.

## Non-goals

- Editing a user without leaving the org chart.
- Adding a separate DOM-based edit action or changing the existing Canvas treatment of report controls.
- Preserving graph pan, zoom, expansion, or selection state after navigating away.
- Changing the user API, authorization model, user dialog fields, or save behavior.

## Approach

The selected employee's native G6 Canvas node will render a pencil control when an edit callback is present. `OrgChartPage` supplies that callback only for an authenticated administrator and uses React Router navigation to open `/users?editUserId=<encoded-id>`. The control stops propagation before navigating, matching the report-control event boundary.

`UsersPage` treats `editUserId` as the source of truth for an edit dialog. It waits for users, teams, and job roles to load, finds the complete user from the existing users collection, and opens the existing `UserDialog`. Successful save and cancel both remove `editUserId` with history replacement while leaving the administrator on Manage Users. A malformed or unknown ID is removed and produces a non-blocking `User could not be found.` alert.

Table-originated editing will use the same URL contract so there is one edit-dialog state model. Create-user state remains local because it is not part of this feature.

## Approaches considered

### URL-driven Manage Users dialog — selected

This reuses the complete user record and supporting team/job-role data already loaded by Manage Users. It is reloadable and directly testable, and keeps chart rendering separate from user administration.

### Edit directly on the chart

Rejected because the chart would need to load user-management dependencies and reconcile successful edits back into its graph model. That adds coupling and stale-data behavior without supporting the requested destination.

### Separate DOM action for the selected employee

Rejected because the existing report affordance is also a Canvas node control and the requested interaction should follow that established model.

## Constraints and safety

- The pencil is a native Canvas shape, not a Material UI or React child.
- The visual affordance is client-side role gating only. Existing server-side protection of `/users` and `PUT /api/users/{id}` remains the authorization boundary.
- The pencil gets its own generous hit area, hover cursor, selected-only visibility, and listener cleanup.
- URL updates preserve unrelated query parameters.
- Closing the dialog uses history replacement so browser Back returns to the chart rather than reopening the dialog.
- A failed save keeps the dialog open and preserves the URL, as the shared dialog does today.

## Testing

- Node tests cover selected-only pencil rendering, a practical hit area, click propagation, callback identity, and listener cleanup.
- Graph tests cover forwarding the employee ID through the edit callback without affecting report behavior.
- Org-chart page tests cover admin callback availability, non-admin omission, and navigation to the encoded deep link.
- Manage Users tests cover direct opening after dependencies load, successful save, cancellation, reload-compatible URL behavior, unrelated parameter preservation, failed save, and malformed or unknown IDs.
- Final verification runs frontend lint, typecheck, unit tests, and production build.

## Rollback

Remove the optional graph edit callback and Canvas pencil control, then remove `editUserId` handling from Manage Users. No backend or data migration rollback is required.
