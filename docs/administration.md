# Organisation history administration

Administrators open **History** to see who changed the organisation, when, the source of each change,
and its previous/new values. Expand a revision for individual semantic changes. Manual administration,
self-service profile changes, authentication-driven local-user changes, CSV imports and organisation
JSON imports all share the same history. Names are historical snapshots, so later renames and deletions
do not erase an entry's meaning.

## Version 0 and revisions

Completing first-run setup writes the permanent **Version 0** baseline (“Initial organisation
established”). Setup steps before completion are not separate changes. Revision 1 is the first
effective change afterwards. Failed and no-op commands do not create revisions. Every effective
supported post-baseline transaction records one change set with its revision in the same database
transaction. Undo and redo also append new revisions; revision numbers never run backwards.

The application is in development and uses a fresh V1 database. Existing development databases need
the repository's documented fresh-database setup; history is not reconstructed from old rows.

## Undo, redo and ranges

Undo works through one global stack. To undo an older action you must also undo every newer active
action, even from a different feature or administrator. You cannot select individual events within
an action or undo below Version 0. Select a change to include the contiguous range from the current
head, review the ordered list, then confirm. A request accepts at most 100 actions.

Each range item commits separately. The progress panel lists completed, failed and unstarted items
with their resulting revisions. If item two fails, item one stays committed and item three is not
attempted. Refresh history, inspect the result, and confirm a new eligible selection for remaining
work. Safety checks include current administrator access, the reviewed revision, stack order, and
live-state/domain invariants. Another administrator's intervening write may make the selection stale.

Undone actions can be redone in original order until an effective ordinary change commits. That
change clears the redo path; invalidated actions remain visible as abandoned history. A failed or
no-op change does not clear redo. Redo uses the same serial range and safety rules as undo.

If the response is lost, keep the page open and use **Recover range**, **Resume range**, or
**Check receipt** when offered. The browser retains only the actor-scoped request identifiers and
reviewed target selection in session storage. Recovery reuses the original idempotency key and exact
request. The server's durable receipt survives application restart and reconciles committed controls;
it does not guess from an unfinished browser request. Clearing browser/session storage can lose the
convenient recovery pointer, so retain the displayed receipt ID when investigating an incident. An
administrator can retrieve their own receipt at `GET /api/history/ranges/{receiptId}`.

Restoring a deleted person restores organisation/profile/photo state, but not authentication identity
links. Subsequent verified login follows normal account-linking rules. Restored rows receive fresh
optimistic versions; an edit form opened before deletion must be refreshed.

## Compare dates

The **Compare** tab starts with Version 0 and the latest revision. Choose two browser-local date/times.
The timezone is shown; ambiguous daylight-saving times require an explicit occurrence and nonexistent
times are rejected. Each requested instant resolves to the last committed revision **at or before**
it. Both requested and resolved timestamps/revisions remain visible. Dates before Version 0 have no
history; dates after the latest change resolve to that latest revision. Two dates may resolve to the
same revision and therefore show no differences.

Both panels contain the complete organisation at their resolved revisions, including vacancies and
multiple roots. Added/removed/changed annotations do not rely on colour alone. Searchable position
details and matching-position controls support keyboard navigation; use arrow keys to pan the
focused chart, `+`/`-` to zoom and `0` to fit. Lists below the charts show structural and other changes,
including people without positions and profile/catalogue values. Historical photos are represented
by metadata in the comparison, not by an employee photo endpoint. Large accessible lists are paged.

## Retention and access

Only current local administrators may read history, comparisons, controls and their receipts. The
server enforces authorization and sends `Cache-Control: no-store`; hiding navigation alone is not
the security boundary. Historical values include personal data, archived custom fields, visibility
settings and replaced/deleted photos. Current directory privacy does not erase historical values.
There is no cleanup, purge or retention UI yet. Treat database backups and administrator access as
access to retained personal information. Do not manually delete history fragments or blobs to tidy
the database: undo/replay may depend on them.

## Integrity, resources and diagnostics

The live relational model remains authoritative for ordinary commands. History reconstructs logical
state with strict event readers. The revision-0 checkpoint is mandatory. Corrupt later checkpoints
may be skipped in favour of a verified earlier point; corrupt/missing baseline, unsupported event
versions, missing retained blobs and live/history disagreement fail safely. Controls do not silently
repair divergence or skip part of an action. Preserve evidence and investigate before retrying.

Replay defaults bound suffix work to 100,000 change sets/events, 64 MiB of reads, 100,000 checkpoint
fragments and a cooperative 10-second budget. Comparison additionally bounds top-level entities to
50,000, nested values to 5,000,000, output to 16 MiB and cooperative work to 20 seconds. Controls also
bound scans. A resource error returns no partial comparison; a smaller date range may reduce replay
work, but a large complete snapshot can still exceed limits. These are safety budgets, not latency
guarantees. A history failure does not authorize bypassing the revision/write guard.

Structured history diagnostics record operation, bounded outcome, revision, count, elapsed milliseconds
and UUID correlation only. They exclude names, emails, profile values, uploaded documents, semantic
payloads, checkpoint contents, photo bytes/digests, raw idempotency keys and raw exception text.
Correlation uses a generated diagnostic UUID or a server-generated range receipt ID. `COMMITTED` write/checkpoint
results are emitted only after commit; `ROLLED_BACK` means nothing was committed for that transaction.
`CHECKPOINT_FALLBACK`, `BLOCKED`, `DIVERGENCE` and `UNAVAILABLE` are investigation signals. Counts are
event counts for writes/replay, completed items for ranges, differences for comparison, and checkpoint
count for snapshots. Revision `-1` means no revision was resolved (for example a blob lookup).
Logs are operational evidence, not the durable ledger; their delivery is not part of transaction correctness.

Set `organisation.history.verify-on-startup=true` to run a read-only integrity diagnostic after the
application-ready event. For example, pass `--organisation.history.verify-on-startup=true` to the
executable JAR. It is disabled by default. It reports healthy state, bounded divergence issue codes,
or a blocked check without repairing anything or failing startup. Before setup establishes Version 0,
there is no completed history to verify: the integrity result carries `REPLAY_BLOCKED` and startup
diagnostics report `outcome=DIVERGENCE` with that issue code. The diagnostic uses the same replay
budgets as historical reads; opt in deliberately when investigating or validating a restore.
Unexpected errors are reported without their exception text or personal data.

Back up the live tables, ledger, checkpoints/fragments, retained blobs, cursor/version metadata and
receipts together. There is no database cleanup or repair UI.
See [ADR-0014](adr/0014-use-a-transactional-semantic-event-ledger.md) for the
architecture and [import guidance](importing-organisation-data.md) for snapshot/receipt terminology.
