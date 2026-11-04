# Architecture Decision Records Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a concise architecture decision log containing the four approved system-spine ADRs and a ranked inventory of possible follow-up records.

**Architecture:** Store immutable, numbered Markdown ADRs under `docs/adr/` with a hand-maintained index and workflow in `docs/adr/README.md`. Reconstruct only rationale supported by current code and existing design documents, and label the records as retrospective rather than inventing contemporaneous advice.

**Tech Stack:** Markdown, Git, `rg`, existing Java/TypeScript source and Superpowers design history

**Spec:** `docs/superpowers/specs/2026-11-04-architecture-decision-records-design.md`

## Global Constraints

- Follow Harmel-Law's decision-first order: metadata, decision, context, options and consequences, advice, supporting material.
- Set James as decision owner; identify Codex only as a retrospective drafting contributor.
- Use the original decision date and a separate retrospective recording date of 2026-11-04.
- Do not manufacture contemporaneous advice or rationale unsupported by source, tests, or design history.
- Keep accepted ADRs immutable; a material change requires a superseding ADR.
- Do not add ADR tooling, generated files, application dependencies, or production-code changes.

## Review Focus

- A reader should be able to distinguish the original decision date from the retrospective recording date in every ADR.
- The advice section must not imply that an agent advised a decision before this ADR exercise.
- Each title and decision section must state one accepted decision rather than a topic or multi-decision summary.
- Rejected options and consequences must be traceable to linked historical designs rather than hindsight speculation.
- The candidate inventory must be clearly non-binding and separate from the accepted ADR index.

---

### Task 1: Establish the decision-log workflow and index

**Files:**
- Create: `docs/adr/README.md`

**Interfaces:**
- Consumes: the approved significance test, metadata rules, lifecycle, and candidate ranking from the spec.
- Produces: the canonical ADR workflow, accepted-record index, and follow-up candidate inventory used by all four ADRs.

- [ ] **Step 1: Create the ADR directory README**

Document the purpose, Harmel-Law significance criteria, repository-specific threshold, status lifecycle, immutability rule, solo-plus-agents roles, filename convention, accepted-record index, and ranked candidate inventory. State explicitly that the inventory is not a backlog commitment.

- [ ] **Step 2: Verify the workflow distinguishes accountability from contribution**

Run: `rg -n "Decision owner|Agents|immutable|supersed|not a backlog" docs/adr/README.md`

Expected: matches cover James's acceptance authority, agent drafting/advice roles, immutable accepted records, supersession, and the non-binding inventory.

- [ ] **Step 3: Commit the workflow**

```bash
git add docs/adr/README.md
git commit -m "docs: establish architecture decision log"
```

### Task 2: Record the application and authentication decisions

**Files:**
- Create: `docs/adr/0001-serve-the-frontend-and-api-as-one-application.md`
- Create: `docs/adr/0002-use-oidc-with-a-server-side-session.md`

**Interfaces:**
- Consumes: the ADR format and lifecycle from Task 1; the Spring foundation, React foundation, and OIDC designs.
- Produces: the accepted deployment-shape and authentication-boundary records that explain the system's same-origin browser architecture.

- [ ] **Step 1: Write ADR-0001**

Record the decision to build the React SPA during Maven and serve its static assets and `/api` from one Spring Boot executable application. Compare it with a separately deployed frontend and a Node production runtime/server-rendered React application. Capture same-origin simplicity and one-unit deployment as benefits, and coupled release/build lifecycle as accepted drawbacks.

- [ ] **Step 2: Write ADR-0002**

Record the decision for Spring Boot to act as a confidential OIDC client/backend-for-frontend, retain tokens server-side, use an HTTP session and CSRF protection, durably link `(issuer, subject)` to one local user, and enforce local roles. Compare it with browser-held bearer tokens and API resource-server authorization, and with provider roles as application authorization. Keep multiple providers and machine clients outside the accepted v1 boundary.

- [ ] **Step 3: Verify decision-first structure and retrospective metadata**

Run: `for f in docs/adr/000{1,2}-*.md; do rg -n '^# ADR-|^  \* Date:|^  \* Status:|^  \* Decision owner:|^  \* Recorded retrospectively:|^## Decision$|^## Context$|^## Options considered$|^## Advice$|^## Supporting material$' "$f"; done`

Expected: each file contains the complete metadata and section sequence, with `Decision` before `Context`.

- [ ] **Step 4: Commit the application and authentication ADRs**

```bash
git add docs/adr/0001-serve-the-frontend-and-api-as-one-application.md docs/adr/0002-use-oidc-with-a-server-side-session.md
git commit -m "docs: record application and authentication decisions"
```

### Task 3: Record the consistency and import-recovery decisions

**Files:**
- Create: `docs/adr/0003-serialize-organisation-writes-through-one-revision-guard.md`
- Create: `docs/adr/0004-make-import-confirmation-atomic-and-retry-safe.md`

**Interfaces:**
- Consumes: the ADR format from Task 1; the organisation-revision and atomic-confirmation designs; current guard, confirmation, and receipt implementation.
- Produces: the accepted concurrency and recovery records explaining organisation-wide coordination and safe confirmation retries.

- [ ] **Step 1: Write ADR-0003**

Record the decision to store a monotonically increasing revision on the persisted application-setup singleton and serialize all organisation mutations with its pessimistic row lock, advancing at most once per changing transaction. Compare it with separate invariant-specific locks and database triggers. State that direct SQL writes remain outside the application contract.

- [ ] **Step 2: Write ADR-0004**

Record the decision to confirm an evaluated import in one transaction and persist a minimal, actor-scoped receipt keyed by the idempotency key, with unique preview consumption and request-fingerprint validation. Compare it with globally scoped keys, session/preview-only receipts, and persisted full import proposals/history. Capture indefinite receipt retention as a current accepted cost, not as import history.

- [ ] **Step 3: Verify the records against current implementation names**

Run: `rg -n "class OrganisationWriteGuard|organisationRevision|class UserImportConfirmationService|record UserImportConfirmationReceipt|class UserImportConfirmationReceiptRepository" src/main/java`

Expected: current source contains the guard, revision, confirmation orchestration, receipt value, and repository concepts described by the ADRs.

- [ ] **Step 4: Verify decision-first structure and retrospective metadata**

Run: `for f in docs/adr/000{3,4}-*.md; do rg -n '^# ADR-|^  \* Date:|^  \* Status:|^  \* Decision owner:|^  \* Recorded retrospectively:|^## Decision$|^## Context$|^## Options considered$|^## Advice$|^## Supporting material$' "$f"; done`

Expected: each file contains the complete metadata and section sequence, with `Decision` before `Context`.

- [ ] **Step 5: Commit the consistency and recovery ADRs**

```bash
git add docs/adr/0003-serialize-organisation-writes-through-one-revision-guard.md docs/adr/0004-make-import-confirmation-atomic-and-retry-safe.md
git commit -m "docs: record consistency and import recovery decisions"
```

### Task 4: Reconcile and verify the complete decision log

**Files:**
- Modify: `docs/adr/README.md`
- Verify: `docs/adr/0001-serve-the-frontend-and-api-as-one-application.md`
- Verify: `docs/adr/0002-use-oidc-with-a-server-side-session.md`
- Verify: `docs/adr/0003-serialize-organisation-writes-through-one-revision-guard.md`
- Verify: `docs/adr/0004-make-import-confirmation-atomic-and-retry-safe.md`

**Interfaces:**
- Consumes: all artifacts from Tasks 1–3.
- Produces: a navigable, internally consistent decision log ready for James to decide whether the candidate list should be promoted further.

- [ ] **Step 1: Reconcile index links and descriptions with the final ADR titles**

Ensure each accepted ADR appears exactly once in the accepted index and each remaining candidate appears only in the candidate inventory.

- [ ] **Step 2: Check Markdown links**

Run a small shell loop over relative Markdown links in `docs/adr/*.md`, resolving each target from its containing directory.

Expected: every local target exists; external URLs and fragment-only links are excluded from the filesystem check.

- [ ] **Step 3: Check number and filename uniqueness**

Run: `find docs/adr -maxdepth 1 -type f -name '[0-9][0-9][0-9][0-9]-*.md' -print | sort && rg -n '^# ADR-[0-9]{4} - ' docs/adr`

Expected: exactly four numbered files and one unique title for each number from `ADR-0001` through `ADR-0004`.

- [ ] **Step 4: Check formatting and scope**

Run: `git diff --check && git status --short`

Expected: no whitespace errors; only the approved design, plan, ADR README, and four ADR files are changed or untracked.

- [ ] **Step 5: Commit final reconciliation**

```bash
git add docs/superpowers/specs/2026-11-04-architecture-decision-records-design.md docs/superpowers/plans/2026-11-04-architecture-decision-records.md docs/adr
git commit -m "docs: add architecture decision records"
```

