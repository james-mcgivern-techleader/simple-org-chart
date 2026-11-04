# ADR-0004 - Make import confirmation atomic and retry-safe

  * Date: 2026-10-29
  * Status: ACCEPTED
  * Decision owner: James
  * Recorded retrospectively: 2026-11-04
  * Contributors: Codex (retrospective drafting and source reconciliation)

## Decision

Apply a current, accepted user-import proposal as one transaction under the organisation revision
guard. In the same transaction, persist a minimal immutable confirmation receipt scoped by the
authenticated actor and client-supplied idempotency key. Consume each preview at most once and bind
the receipt to the preview ID and accepted ETag through a versioned request fingerprint.

On retry, look up the actor and key before requiring the original HTTP session. Return the original
result only when the request fingerprint matches; reject reuse of the same actor/key for a different
preview or ETag. Persist counts and the resulting revision, but do not persist imported row data, the
proposal, mappings, or a general import history.

## Context

Import confirmation changes users, teams, job roles, manager relationships, administrator state,
and the organisation revision together. Partial success would leave an organisation that does not
match the reviewed proposal. A client may also lose the success response after the database commit,
making an ordinary retry indistinguishable from a second confirmation attempt.

The preview itself is held in the user's HTTP session and is intentionally not durable import
history. That is sufficient before confirmation, but it cannot prove the outcome after session loss
or process restart. The recovery record must therefore be durable without retaining the imported
personal data that the session deliberately discards.

## Options considered

### Option 1 (SELECTED): Actor-scoped durable receipt in the import transaction

The confirmation transaction locks the organisation revision, rechecks the preview preconditions,
materialises and validates the complete proposal, advances the revision only when state changes, and
inserts the receipt before commit. Receipt uniqueness and request fingerprints make retries
deterministic across session loss and application restart.

#### Consequences

  * Adopted because: the organisation changes, resulting revision, and recovery receipt either all
    commit or all roll back.
  * Adopted because: an ambiguous client outcome can be retried safely with the same actor, key,
    preview, and ETag after session loss or process restart.
  * Adopted because: actor scoping lets independent users generate UUID keys without coordinating a
    global namespace.
  * Adopted because: the minimal receipt contains operational identifiers and committed counts but no
    imported names, email addresses, mappings, CSV data, or proposal.
  * Adopted because: a unique preview constraint prevents two different keys from applying the same
    reviewed proposal twice.
  * Adopted despite: receipts are retained indefinitely in v1 because expiry would weaken the retry
    guarantee and no cleanup policy has been designed.
  * Adopted despite: the receipt table is durable operational state even though it is intentionally
    not searchable import history or an audit log.

### Option 2: Make idempotency keys globally unique

Treat the client UUID as unique across all actors.

#### Consequences

  * Rejected because: unrelated users would share an unnecessary key namespace and a collision could
    disclose that another actor had used a key.
  * Rejected despite: lookup and uniqueness constraints would be slightly simpler.

### Option 3: Keep receipts only in the session or preview

Mark the session preview as confirmed and replay from the retained in-memory state.

#### Consequences

  * Rejected because: session loss, process restart, or a failure after commit but before session
    update would erase the authoritative outcome.
  * Rejected because: it cannot safely distinguish an uncommitted request from a committed request
    whose response was lost.
  * Rejected despite: it would avoid a durable receipt table and retention policy.

### Option 4: Persist the full proposal or an import-history record

Store the evaluated rows, mappings, source data, and final result for replay and audit.

#### Consequences

  * Rejected because: deterministic retry needs only a request identity and committed result, not a
    durable copy of imported personal data.
  * Rejected because: import history, retention, access control, and audit are separate product and
    privacy decisions.
  * Rejected despite: a full record could support later inspection, audit, or reapplication features.

## Advice

No contemporaneous advice record exists. This ADR reconstructs the accepted decision from the
approved design, current API contract, transaction tests, and implementation; Codex did not
participate in the original decision as a recorded adviser.

## Supporting material

  * [Atomic import confirmation design](../superpowers/specs/2026-10-29-atomic-user-import-confirmation-design.md)
  * [Import confirmation API documentation](../../README.md#user-import-preview-and-confirmation-api)
  * [Confirmation service](../../src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationService.java)
  * [Confirmation applier](../../src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationApplier.java)
  * [Confirmation receipt](../../src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationReceipt.java)
  * [Confirmation receipt repository](../../src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationReceiptRepository.java)

