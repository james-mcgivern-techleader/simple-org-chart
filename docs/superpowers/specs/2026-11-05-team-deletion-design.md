# Team Deletion Design

> **Status:** Implemented on 2026-11-05. The cross-product confirmation policy is recorded in
> [ADR-0008](../../adr/0008-require-confirmation-for-ui-deletions.md).

## Intent

Add a delete action to every row of the Teams table while preventing administrators from starting
a deletion that is already known to be invalid. Record the broader product decision that every
deletion initiated through the UI requires explicit confirmation.

## Goals

- Show a trash icon at the right of every Teams table row.
- Require confirmation before an eligible team is deleted.
- Disable deletion when users are directly assigned to the team and explain the blocker in a
  tooltip.
- Expose each team's direct-assignment count as `teamSize` so the same data can support later
  catalogue and dashboard features.
- Keep the existing server-side in-use check authoritative so concurrent assignments cannot make
  deletion unsafe.
- Record the confirmation policy as accepted ADR-0008 and add it to the ADR index.

## Non-goals and anti-goals

- `teamSize` does not include indirect reports or reporting-tree descendants.
- This change does not add a homepage dashboard or retrofit deletion controls unrelated to the
  confirmation policy.
- The UI must not infer eligibility from reporting hierarchy, issue one usage request per row, or
  rely on the displayed count as the only integrity check.

## Constraints

- Preserve existing team ordering, edit/create behaviour, and non-administrator access controls.
- Obtain all team sizes without an N+1 query pattern.
- Preserve safe, non-diagnostic user-facing errors when deletion fails.
- Keep the user's unrelated in-progress frontend changes untouched.

## Approaches considered

1. Add an `inUse` flag to each team-list item. This is the smallest payload but encodes only the
   present delete rule and cannot directly support later team-size displays.
2. Add a separate deletion-eligibility endpoint. This separates concerns but adds a second request,
   coordination states, and avoidable latency to the Teams page.
3. **Selected: add `teamSize` to team-list items.** Populate it for all listed teams with one grouped
   direct-assignment count query. The UI disables deletion when `teamSize > 0`, can explain the
   exact member count, and gains reusable catalogue data without extra requests.

## Design

The backend team-list contract will return `id`, `name`, `colour`, and non-negative `teamSize` for
each team. `teamSize` counts users whose `team_id` is that team's identifier. A grouped repository
query supplies counts in bulk; teams absent from the grouped result receive zero. Team search,
single-item, create, and update contracts remain focused on the existing team representation unless
implementation constraints make a consistent summary representation materially simpler.

The frontend will decode list items strictly, retain `teamSize` in the loaded Teams state, and render
Edit followed by Delete in the right-aligned Actions cell. For `teamSize > 0`, Delete is disabled and
wrapped so its tooltip remains available; the tooltip states the member count and instructs the
administrator to reassign those users. For `teamSize === 0`, Delete opens a confirmation dialog that
names the team and states that the action cannot be undone.

Confirming calls the existing `DELETE /api/teams/{id}` endpoint. Success closes the dialog and
removes the row locally. A `TEAM_IN_USE` conflict, including a race after the list was loaded, keeps
the dialog open and explains that members must be reassigned. Other failures show generic safe copy
and allow retry.

ADR-0008 will state that destructive UI actions require an explicit confirmation step identifying
the target and consequence. It will also record that known blockers should be explained before the
confirmation step, while server-side authorization and integrity validation remain authoritative.

## Verification

- Backend tests cover grouped direct-assignment counts, zero-filled counts, list serialization, and
  unchanged delete conflict enforcement.
- Frontend API/model tests cover `teamSize` decoding and delete result classification.
- Hook tests cover successful local removal and preservation after conflict/failure.
- Teams page tests cover row placement, enabled confirmation, disabled icons, tooltip copy, success,
  conflict, and generic failure.
- ADR checks confirm the next unique number, required section structure, and index entry.

