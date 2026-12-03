# ADR-0014 - Use a transactional semantic event ledger

* Date: 2026-12-02
* Status: ACCEPTED
* Decision owner: James
* Contributors: Codex (design, implementation, and drafting)

## Decision

Keep relational JPA state authoritative for live organisation commands. Record one append-only
change set and ordered, typed, versioned semantic events in the same PostgreSQL transaction as
every effective organisation revision. Synchronous projections serve administrator history and
the strict global undo/redo stack. Pure reducers reconstruct historical state for comparisons.
This is a transactional ledger with CQRS-style reads, not full event sourcing.

The existing organisation-write lock serializes supported mutations. Optimistic entity versions,
ETags, domain constraints, and durable import confirmation receipts continue to apply. A command
passes explicit local actor, source, and correlation context; the transaction-bound recorder
finalizes events before commit. A rollback removes both live mutation and ledger, while a no-op
creates neither. Diagnostic completion hooks are non-authoritative and run after transaction completion.

Setup completion permanently records Version 0 with the completed organisation. It cannot be
undone. This unreleased application uses the consolidated V1 schema and fresh databases; there is
no historical backfill or compatibility migration.

## Context and alternatives

Users need historical names and prior/new managers, teams, roles, occupants, profiles, visibility,
and retained photos, including when a referenced live record has been renamed or deleted. Existing
revision counters and receipts could detect stale work but could not explain or reverse it.

Full event sourcing would replace every write path and import applier, make projections authoritative
for reads, and require projection rebuild and recovery operations. That is deferred. Snapshotting
every revision would duplicate substantial state and still require a second model for domain intent.
Database row auditing lacks command semantics and authenticated attribution. Semantic events beside
the current model preserve the established concurrency boundary while satisfying the feature.

## Event and control boundaries

Events contain complete previous/new facets, stable IDs and immutable display snapshots. Every event
type/version has strict decoding, deterministic application and inverse semantics. Large aggregates
are represented by ordered bounded facets, not an unbounded person or catalogue document. Graph and
occupancy invariants are checked at change-set boundaries so swaps can replay safely.

Undo accepts only the newest active ordinary change; redo follows the undone path in original order.
Both append concrete semantic events and a target relationship as new monotonically increasing
revisions. Persisting only an instruction such as “undo revision 12” would make future replay depend
on mutable inversion code. An effective ordinary change clears redo but leaves the abandoned branch
visible. Failed and no-op commands do not clear it.

A contiguous range is a serial orchestration of independently committed items. The durable receipt
binds actor, idempotency key, operation, expected revision and ordered targets. An immutable link from
each committed control to its receipt item lets reconciliation recover committed progress even when
the mutable result update or process fails. Processing stops on the first failed item.

Checkpoints are atomic manifests plus deterministic integrity-checked fragments, created at baseline,
before effective imports, and periodically. They accelerate replay; they do not replace the event
contract. A corrupt later checkpoint permits safe fallback. Missing/corrupt baseline, unknown events,
or required unavailable photo bytes block replay. Integrity verification compares complete replay,
checkpoint replay, live logical state, and the derived stack without silently repairing differences.

## Consequences

Administrators can see full historical personal data, including values hidden from the current
employee directory. Photos remain retained after replacement/deletion. There is no cleanup UI or
retention policy yet. All history, comparison, controls, and receipts are admin-only and no-store.
Application append-only APIs and integrity hashes are not compliance-grade tamper evidence.

History storage grows with changes and retained data. Replay, controls and comparison have bounded
work budgets and fail closed rather than returning partial charts. Operators need consistent database
backups, integrity diagnostics and a plan for future retention tooling. Checkpoints and confirmation
receipts have different purposes and must not be conflated.

Authentication identities, issuer/subject links, tokens and sessions are outside history. Restoring a
deleted person never recreates their OIDC link. Normal verified login may relink through the existing
unique-email/conflict rules. Optimistic version floors, search indexes, import drafts/previews and
receipts remain persistence/workflow concerns; they are not replayed as organisation state. Search is
refreshed synchronously after controls and restored rows receive fresh versions to reject stale ETags.

Complete versioned events, pure reducers, replay parity tests and explicit command context narrow a
future full-CQRS migration. Remaining work would still include moving command authority to streams,
replacing JPA mutation paths, aggregate/concurrency design, rebuilding live projections, deployment
and recovery operations, and migration validation. This decision makes no promise that switching
authority later is automatic.

## Evidence and related documents

See [administrator guidance](../administration.md), [import guidance](../importing-organisation-data.md),
the [approved design](../superpowers/specs/2026-12-01-organisation-change-history-design.md), and
the [delivery plan](../superpowers/plans/2026-12-02-organisation-change-history.md).
The history test suite covers transaction atomicity, replay/live parity, versions, import checkpoints,
authorization, retained photos, strict-stack concurrency and restart-safe receipts. Browser journeys
cover administrator history and employee denial.
