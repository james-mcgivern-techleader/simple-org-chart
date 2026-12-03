# Architecture decision records

This directory is the decision log for architecturally significant choices in Simple Org Chart. It
is written for James and for coding agents that need to understand why the system has its present
shape before proposing a change.

The root [README](../../README.md) remains the source of truth for current setup, operation, and API
behaviour. The [design history](../superpowers/README.md) records how features were designed and
delivered. An ADR is narrower: it records one consequential choice, its alternatives, and the
trade-offs that made the choice reasonable at the time.

## When to write an ADR

Following Andrew Harmel-Law's
[significance test](https://facilitatingsoftwarearchitecture.com/supportingmaterial/ismydecisionsignificantonepager.html),
a decision is architecturally significant when it materially affects one or more of:

- **Structure:** where responsibilities live, how parts interact, or which architectural pattern is
  used.
- **Non-functional characteristics:** qualities such as security, reliability, performance,
  privacy, or operability.
- **Dependencies:** an external system or service, a major-version upgrade, or a vendor change.
- **Interfaces:** a new offered API or a breaking change to an existing one.
- **Construction techniques:** a material change to how the product is built, tested, deployed,
  operated, or evolved.

In this repository, the choice should normally also be broad in impact, expensive to reverse, or
likely to be reopened by a future agent. Ordinary product behaviour, local refactoring, small
dependency upgrades, and implementation details belong in code, tests, plans, or operational
documentation instead.

If significance is unclear, the agent asks James one focused question about the choice's expected
reach, lifetime, reversibility, or effect on a system quality before starting an ADR.

## Decision process for James and agents

- **Decision owner:** James is accountable for accepting or superseding an architectural decision.
- **Agents:** Codex agents may draft, research, challenge, or review a decision. Their contribution
  is identified in the ADR metadata and any advice is attributed with the agent identity and date.
- **Advice:** advice informs the owner but does not transfer accountability. Retrospective ADRs must
  not invent advice that was not recorded when the original decision was made.
- **Acceptance:** James accepts the decision after reviewing its context, options, and consequences.

Start a record as `DRAFT` while the problem and options are still being formed. Use `PROPOSED` when a
specific option is ready for advice and a decision. Use `ACCEPTED` once James has taken the decision.
Use `SUPERSEDED` only when a later accepted ADR replaces it.

An accepted ADR is an immutable historical record. Typographical corrections and broken-link fixes
may be made without changing meaning. A material change requires a new ADR; the new record links to
the decision it supersedes, and the old record receives only a status/link annotation pointing to
its successor.

Files use `NNNN-decision-title.md`, where `NNNN` is the next available zero-padded sequence when the
record enters the log and the title states the decision rather than the original question. The
metadata and accepted-decision index retain the original decision date, so retrospectively recorded
decisions may have a later sequence number than decisions made after them.

## Accepted decisions

| ADR | Decision | Date |
| --- | --- | --- |
| [ADR-0001](0001-serve-the-frontend-and-api-as-one-application.md) | Serve the frontend and API as one application | 2026-10-16 |
| [ADR-0002](0002-use-oidc-with-a-server-side-session.md) | Use OIDC with a server-side session | 2026-10-18 |
| [ADR-0003](0003-serialize-organisation-writes-through-one-revision-guard.md) | Serialize organisation writes through one revision guard | 2026-10-28 |
| [ADR-0004](0004-make-import-confirmation-atomic-and-retry-safe.md) | Make import confirmation atomic and retry-safe | 2026-10-29 |
| [ADR-0005](0005-use-postgresql-with-a-flyway-owned-schema.md) | Use PostgreSQL with a Flyway-owned schema | 2026-10-16 |
| [ADR-0006](0006-use-server-generated-uuidv7-entity-identifiers.md) | Use server-generated UUIDv7 entity identifiers | 2026-10-16 |
| [ADR-0007](0007-permit-incomplete-oidc-provisioning-and-require-persisted-onboarding.md) | Permit incomplete OIDC provisioning and require persisted onboarding | 2026-10-26 |
| [ADR-0008](0008-require-confirmation-for-ui-deletions.md) | Require confirmation for UI deletions | 2026-11-05 |
| [ADR-0009](0009-embed-a-permanently-read-only-mcp-server-in-the-spring-application.md) | Embed a permanently read-only MCP server in the Spring application | 2026-11-15 |
| [ADR-0010](0010-authenticate-mcp-clients-with-installation-issued-opaque-bearer-credentials.md) | Authenticate MCP clients with installation-issued opaque bearer credentials | 2026-11-15 |
| [ADR-0011](0011-model-organisation-structure-as-positions.md) | Model organisation structure as positions | 2026-11-25 |
| [ADR-0012](0012-share-import-workflow-protocol-kernel.md) | Share the import workflow protocol kernel | 2026-11-26 |
| [ADR-0013](0013-separate-employee-directory-from-administrator-people.md) | Separate the employee directory from administrator People | 2026-11-30 |
| [ADR-0014](0014-use-a-transactional-semantic-event-ledger.md) | Use a transactional semantic event ledger | 2026-12-03 |

## Candidates for later review

These are architecturally significant candidates visible in the existing design history. This list
is an inventory, not a backlog commitment. James will decide whether the value of a separate record
justifies the extra decision-log surface.

1. Keep import evaluation as a pure staged pipeline.
2. Render complete charts through a bounded external Graphviz process.
3. Use UUID fields plus service validation and database foreign keys for manager and team
   relationships.
4. Prevent reporting cycles and loss of the final administrator within the organisation-write
   transaction.
5. Organise frontend code by feature with typed API boundaries and local remote-state hooks.
6. Support only fresh database installation through the consolidated Flyway baseline.
7. Model first-run setup as a persisted singleton workflow.

