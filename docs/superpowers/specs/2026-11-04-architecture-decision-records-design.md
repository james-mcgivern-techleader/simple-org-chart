# Architecture Decision Records Design

## Intent

Introduce a small, durable architecture decision log for Simple Org Chart. The first pass will
retrospectively record the four implemented decisions that most strongly constrain future work, then
list the remaining ADR candidates without turning the existing design history into duplicate ADRs.

The log is primarily for James and future coding agents: it should let a reader discover the current
decision quickly, understand why alternatives were rejected, and know when a new ADR is required.

## Goals

- Use Andrew Harmel-Law's decision-first ADR structure: metadata, decision, context, options and
  their consequences, advice, then supporting material.
- Keep each ADR focused on one decision and short enough to scan.
- Make human accountability and agent participation explicit.
- Preserve accepted ADRs as immutable historical records; a changed decision gets a new ADR that
  supersedes the old one.
- Link claims to the implemented source and existing design history rather than reconstructing
  unsupported rationale.
- Distinguish the original decision date from the date a retrospective ADR was written.

## Non-goals and anti-goals

- Do not replace the root README, the Superpowers design history, API documentation, or operational
  guidance.
- Do not create an ADR for every feature, domain rule, dependency, or implementation detail.
- Do not present Codex's retrospective synthesis as advice that was offered when the decision was
  originally made.
- Do not rewrite an accepted ADR in place when circumstances change.
- Do not add an ADR management tool or generated index.

## Approaches considered

### System-spine set — selected

Start with the four decisions having the widest reach, highest reversal cost, or strongest effect on
security and consistency:

1. serve the React frontend and Spring MVC API as one deployable, same-origin application;
2. use Spring Boot as an OIDC backend-for-frontend with server-side sessions and local authorization;
3. serialize organisation mutations through one durable revision guard; and
4. make import confirmation atomic and retry-safe with actor-scoped durable receipts.

This gives future agents the project's architectural backbone without duplicating every design spec.

### Risk-first set — rejected

Start with security and import workflow decisions. Rejected because it would omit the deployment
shape that explains several later choices, including same-origin sessions, CSRF, and the absence of a
separate frontend runtime.

### Broader six-record set — rejected for now

Add the pure import pipeline and bounded Graphviz process boundary immediately. Rejected for the
initial pass because those are important but more localised; they will remain visible in the
candidate inventory for an explicit follow-up decision.

## Repository shape

Create `docs/adr/` containing:

- `README.md`: purpose, significance test, workflow, status lifecycle, agent adaptation, numbered
  index, and remaining-candidate inventory;
- `0001-serve-the-frontend-and-api-as-one-application.md`;
- `0002-use-oidc-with-a-server-side-session.md`;
- `0003-serialize-organisation-writes-through-one-revision-guard.md`; and
- `0004-make-import-confirmation-atomic-and-retry-safe.md`.

The numbering is chronological by original decision date. Filenames describe accepted decisions,
not the questions that prompted them.

## ADR format and solo-agent adaptation

Each record will use this order:

1. title containing the ADR number and accepted decision;
2. original decision date, status, decision owner, retrospective recording date, and contributors;
3. `Decision`;
4. `Context`;
5. `Options considered`, with the selected option first;
6. consequences phrased as `Adopted because`, `Adopted despite`, `Rejected because`, and
   `Rejected despite`;
7. `Advice`; and
8. `Supporting material`.

James is the decision owner and the only person who accepts or supersedes a decision. Agents may
draft, research, challenge, or review an ADR and are named by role under `Contributors`. Advice is
recorded with the agent identity and date when it is actually sought during a decision. For these
retrospective records, the advice section will state that no contemporaneous advice record exists;
it will not manufacture one from the old specs.

Accepted ADRs are historical records. Typographical or broken-link fixes may be made without changing
meaning. A material change requires a new ADR whose metadata identifies the record it supersedes;
the older record receives only a status/link annotation pointing to its successor.

## Significance test

A future decision warrants an ADR when it materially changes at least one of Harmel-Law's five
areas: structure, a non-functional characteristic, an external dependency, an offered interface, or
a construction technique. In this repository, a decision should normally also be expensive to
reverse, broad in impact, or likely to be reopened by a future agent. Ordinary feature behavior,
local refactoring, and minor dependency updates stay in code, tests, plans, or the README.

When significance is unclear, an agent asks James one focused question about the decision's expected
reach, lifetime, reversibility, or quality impact before creating an ADR.

## Remaining-candidate inventory

The index will outline, but not yet record, these current candidates in priority order:

1. keep import evaluation as a pure staged pipeline;
2. keep import drafts and previews session-scoped and immutable at the preview boundary;
3. render complete charts through a bounded external Graphviz process;
4. use UUID fields plus service validation and database foreign keys for manager/team relationships;
5. prevent reporting cycles and loss of the final administrator within the organisation-write
   transaction;
6. organise frontend code by feature with typed API boundaries and local remote-state hooks;
7. support only fresh database installation through the consolidated Flyway baseline; and
8. model first-run setup as a persisted singleton workflow.

The inventory is deliberately not a backlog commitment. After the first four ADRs are reviewed,
James will decide whether any candidate is important enough to promote into the decision log.

## Verification

- Check every ADR option and consequence against current source, tests, and the linked design spec.
- Check that titles state decisions and that each ADR contains only one decision.
- Check all relative Markdown links.
- Confirm the index separates accepted records from undecided candidates.
- Run a repository search to ensure ADR numbers and filenames are unique.

