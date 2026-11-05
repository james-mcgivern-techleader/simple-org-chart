# ADR-0008 - Require confirmation for UI deletions

  * Date: 2026-11-05
  * Status: ACCEPTED
  * Decision owner: James
  * Contributors: Codex (design advice and drafting)

## Decision

Require an explicit application confirmation dialog before every deletion initiated through the
user interface. The dialog identifies the target and states that the action cannot be undone. It
does not submit the delete request until the user confirms.

When the application already knows that a target cannot be deleted, disable the delete control and
explain the blocker before the confirmation step. Treat this client-side eligibility information as
advisory: backend authorization and integrity checks remain authoritative, and the confirmation
dialog handles a blocker discovered after it opens without exposing diagnostic server details.

## Context

Deletion is irreversible in the current product and can remove shared organisational catalogue
data. A compact icon in a table is particularly vulnerable to accidental activation, while a race
between rendering and confirmation can make an apparently eligible deletion invalid. Existing user
and job-role workflows already use application dialogs, so team deletion establishes the
cross-product rule rather than a one-off interaction.

The rule needs to protect against accidental actions without implying that the browser is a trusted
integrity boundary. It also needs consistent accessible labels, pending states, focused blocker
copy, and safe retry behaviour across deletion workflows.

## Options considered

### Option 1 (SELECTED): Application confirmation dialog

Show a target-specific dialog, require a deliberate confirmation action, disable its controls while
the request is pending, and keep it open with local safe copy when deletion fails.

#### Consequences

  * Adopted because: it protects against accidental irreversible actions and makes the affected
    target and consequence explicit.
  * Adopted because: application components provide consistent accessible naming, focus management,
    pending states, and local error handling.
  * Adopted because: known blockers can be explained at the initiating control while authoritative
    server conflicts can still be handled inside the dialog.
  * Adopted despite: every successful deletion requires an additional interaction.
  * Adopted despite: each deletion workflow must supply target-specific copy and test its pending,
    success, blocker, and generic-failure states.

### Option 2: Delete immediately and offer undo

Perform the deletion on activation, then briefly offer a way to restore the target.

#### Consequences

  * Rejected because: reliable undo would require a recoverable deletion model and restoration of
    related state that the product does not provide.
  * Rejected despite: the common successful path would take one fewer interaction.

### Option 3: Browser-native confirmation

Use `window.confirm` before issuing a deletion request.

#### Consequences

  * Rejected because: native prompts cannot provide the product's consistent accessible structure,
    styling, pending state, or reusable local error handling.
  * Rejected despite: it would require less application code than a dedicated dialog.

### Option 4: Delete without confirmation

Issue the request as soon as the delete control is activated.

#### Consequences

  * Rejected because: a misplaced click or key activation would immediately start an irreversible
    action.
  * Rejected despite: it would minimise interaction cost and implementation surface.

## Advice

On 2026-11-05, Codex advised using the existing application-dialog pattern rather than a
browser-native prompt. This keeps the new team flow consistent with user and job-role deletion,
supports accessible pending controls, and provides one place for safe handling of authoritative
server conflicts. James accepted the policy that all UI deletions require confirmation.

## Supporting material

  * [Team deletion design](../superpowers/specs/2026-11-05-team-deletion-design.md)
  * [Team deletion implementation plan](../superpowers/plans/2026-11-05-team-deletion.md)
  * [Teams page](../../frontend/app/features/teams/teams-page.tsx)
  * [Team confirmation dialog](../../frontend/app/features/teams/team-dialog.tsx)
  * [User confirmation dialog](../../frontend/app/features/users/user-delete-dialog.tsx)
  * [Job-role confirmation dialog](../../frontend/app/features/job-roles/job-role-dialog.tsx)
