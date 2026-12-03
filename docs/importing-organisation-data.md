# Importing organisation data and reviewing its history

Use the existing CSV people import or organisation JSON import workflow: upload, resolve mappings or
conflicts, review the preview, and confirm. Confirmation checks the preview's organisation revision
and current administrator access. If another effective change makes the preview stale, regenerate
and review it before confirming. File formats and detailed merge rules are in the
[README import reference](../README.md#data-import-and-export).

## Snapshot, change set and receipt

An effective bulk import captures the complete logical organisation immediately before mutation,
under the organisation-write lock. That **pre-import checkpoint** is stored in the same transaction
as the import's live changes and one semantic import change set. The ledger identifies CSV or JSON
source, historical actor and import counts; expand it to see prior/new values. Its pre-import boundary
is the revision immediately before the import. Use Compare to inspect that boundary and the import
revision; timestamps resolve at-or-before a committed revision.

The snapshot is a history replay starting point. It is different from the existing **confirmation
receipt**, which proves the result of an idempotent import confirmation and allows retries after
session preview loss. A receipt is not a database backup or a second organisation snapshot. Drafts,
previews and confirmation receipts are workflow data, outside replayed organisation state. Retrying
the same accepted confirmation does not append another import, revision or checkpoint. A failed
import rolls everything back; a no-op confirmation creates no history revision/checkpoint.

History also retains baseline and periodic checkpoints in integrity-checked fragments. These are
internal replay artifacts, not downloaded import documents or user-editable restore points.

## Reversing an import

An import is one ordinary stack action, even when it contains many semantic events. It may be undone
only when it is the latest active ordinary action. Select a contiguous undo range if newer actions
must be reversed first. Each selected action commits separately and processing stops at the first
failure; the import itself remains one transaction. Redo is available until the next effective
ordinary change. Ordinary changes include imports, administrator edits, self-service edits and
authentication-driven local-user changes. A new successful import therefore invalidates an existing
redo path; rejected/no-op imports do not.

Undo/redo range receipts are a third concept: durable progress for a serial set of controls. They
report completed, failed and unstarted actions and survive process restart. Read the
[administrator guide](administration.md) before using recovery or confirming further actions.

## Data and operational boundaries

History is administrator-only and no-store. Import events preserve historical personal values and
display labels. Replaced/deleted profile photos and other historical data remain retained, including
values absent from a later export. Cleanup controls are deferred. Organisation CSV/JSON formats do
not gain profile enrichment, photo bytes, sessions or OIDC identities through this feature. Restoring
a deleted user does not restore their authentication identity link.

Never repair a failed import by changing the revision counter or editing ledger rows. Corrupt history,
unavailable retained blobs, optimistic conflicts and resource budgets can prevent safe controls;
retain the receipt/correlation ID and investigate using bounded diagnostics. Consistent backups need
live state and all history artifacts together. See
[ADR-0014](adr/0014-use-a-transactional-semantic-event-ledger.md) for the chosen ledger boundary and
the work that remains before any future full event-sourced write model.
