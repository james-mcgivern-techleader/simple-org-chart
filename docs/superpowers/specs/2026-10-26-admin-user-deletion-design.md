# Administrator User Deletion Design

## Intent

Allow administrators to delete other users from either the Manage Users table or the edit-user dialog, while making the self-deletion restriction visible in both places.

## Goals

- Add a trash icon beside the edit icon in every Manage Users row.
- Add a Delete button to the edit-user dialog.
- Show both delete controls disabled for the signed-in user's own account.
- Route both enabled controls through one confirmation dialog with Cancel and Delete actions.
- Remove a successfully deleted user from the loaded table and close the edit dialog when deletion began there.
- Explain direct-report, last-administrator, and generic deletion failures without closing the confirmation dialog.

## Non-goals and constraints

- Do not change the existing backend deletion endpoint or its administrator, self-deletion, last-administrator, and direct-report safeguards.
- Do not add dependencies or introduce a second deletion workflow.
- The backend remains the authoritative authorization boundary; disabled frontend controls are guidance, not security.

## Approaches

- Chosen: a shared Material UI confirmation dialog, opened from either UI control, backed by one users-hook delete operation. This matches the existing job-role deletion interaction and supports useful failure feedback.
- Rejected: `window.confirm()`. It is smaller, but visually inconsistent and cannot keep contextual failure messages in the confirmation surface.
- Rejected: separate table and edit-dialog confirmation implementations. This duplicates behavior and makes the two entry points likely to drift.

## Design

The users API maps `DELETE /api/users/{encodedId}` to a small result union covering deleted, in-use, administrator-required, self-deletion, and generic failure. The users hook removes the matching user from its loaded collection only after a successful response. `UsersPage` owns the current delete target so both the table and edit dialog open the same `UserDeleteDialog`. The dialog prevents duplicate submissions, stays open on failure, and displays safe local copy derived only from recognized API error codes.

The signed-in user ID is passed to the table and edit dialog. Their delete controls stay visible but disabled when the displayed user is the signed-in user. The existing server-side self-deletion rejection remains tested and unchanged.
