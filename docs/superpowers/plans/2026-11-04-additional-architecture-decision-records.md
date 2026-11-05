# Additional Architecture Decision Records Implementation Plan

> **Status: Completed.** The three approved retrospective ADRs were recorded and the decision log was reconciled. The checked boxes below record the completed verification steps.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add three accepted retrospective ADRs for persistence ownership, UUIDv7 organisation-entity identifiers, and incomplete OIDC-user onboarding.

**Architecture:** Create one immutable decision-first record per approved choice and append them to the existing hand-maintained ADR log. Preserve original decision dates while allocating the next available ADR numbers, then reconcile the numbering rule without changing existing accepted records.

**Tech Stack:** Markdown, Git, repository search with `rg`, existing Java source and Superpowers design history

**Spec:** `docs/superpowers/specs/2026-11-04-additional-architecture-decision-records-design.md`

## Global Constraints

- Create ADR-0005, ADR-0006, and ADR-0007 as retrospective `ACCEPTED` records.
- Use original decision dates `2026-10-16`, `2026-10-16`, and `2026-10-26` respectively.
- Use `2026-11-04` as the retrospective recording date and James as decision owner.
- Identify Codex only as a retrospective drafting and source-reconciliation contributor.
- Follow the established section order: Decision, Context, Options considered, Advice, Supporting material.
- Do not manufacture contemporaneous advice or unsupported rationale.
- Do not modify application code, configuration, dependencies, migrations, APIs, or tests.
- Keep the fresh-install-only Flyway baseline as a separate undecided candidate.
- Limit UUIDv7 scope to server-generated user, team, and job-role identifiers.
- Keep the public onboarding contract as the derived `profileComplete` boolean.

## Review Focus

- The persistence ADR must not imply support for upgrading existing databases; verify it leaves the fresh-install candidate intact in Task 4.
- The UUIDv7 ADR must not claim protocol identifiers or external identity subjects use UUIDv7; verify its explicit scope in Task 2.
- The onboarding ADR must distinguish frontend gating from backend authorization; verify this consequence in Task 3.
- Newly appended ADR numbers must not falsify original decision dates; verify numbering workflow and metadata in Task 4.
- Every supporting-material link must resolve after the index update; verify all links mechanically in Task 4.

---

### Task 1: Record PostgreSQL and Flyway schema ownership

**Files:**
- Create: `docs/adr/0005-use-postgresql-with-a-flyway-owned-schema.md`

**Interfaces:**
- Consumes: the ADR format in `docs/adr/README.md` and the persistence design in `docs/superpowers/specs/2026-10-16-user-crud-api-design.md`.
- Produces: the accepted persistence-platform decision linked by the index in Task 4.

- [x] **Step 1: Draft ADR-0005 in the established format**

State PostgreSQL as the supported relational engine, Flyway as schema authority, Hibernate as schema validator, and PostgreSQL Testcontainers as verification of engine-specific behaviour. Compare with database-neutral or embedded persistence and Hibernate-managed schema generation. Record database coupling and migration ownership as accepted costs without absorbing the fresh-install-only baseline policy.

- [x] **Step 2: Verify the record structure and decision boundary**

Run: `rg -n '^# ADR-0005|^  \* Date: 2026-10-16$|^  \* Status: ACCEPTED$|^## (Decision|Context|Options considered|Advice|Supporting material)$|fresh-install|Hibernate|Testcontainers' docs/adr/0005-use-postgresql-with-a-flyway-owned-schema.md`

Expected: all metadata and section headings appear; the record identifies validation and real-engine testing and leaves fresh-install support outside its decision.

### Task 2: Record server-generated UUIDv7 entity identifiers

**Files:**
- Create: `docs/adr/0006-use-server-generated-uuidv7-entity-identifiers.md`

**Interfaces:**
- Consumes: the identifier design in `docs/superpowers/specs/2026-10-16-user-crud-api-design.md` and current `UuidV7Generator` implementation/tests.
- Produces: the accepted entity-identifier decision linked by the index in Task 4.

- [x] **Step 1: Draft ADR-0006 in the established format**

State that users, teams, and job roles receive immutable server-generated UUIDv7 identifiers stored in native PostgreSQL UUID columns and omitted from create bodies. Compare with database-generated numeric identifiers and UUIDv4. Explicitly exclude persistence-only identity-link and operational records, idempotency keys, OIDC subjects, and other protocol identifiers from the decision.

- [x] **Step 2: Verify the record structure and scope**

Run: `rg -n '^# ADR-0006|^  \* Date: 2026-10-16$|^  \* Status: ACCEPTED$|^## (Decision|Context|Options considered|Advice|Supporting material)$|UUIDv4|numeric|idempotency|OIDC' docs/adr/0006-use-server-generated-uuidv7-entity-identifiers.md`

Expected: all metadata and sections appear; alternatives and explicit non-entity exclusions are present.

### Task 3: Record incomplete OIDC provisioning and persisted onboarding

**Files:**
- Create: `docs/adr/0007-permit-incomplete-oidc-provisioning-and-require-persisted-onboarding.md`

**Interfaces:**
- Consumes: ADR-0002, the required-job-role design, the first-login profile-completion design, and current onboarding implementation/tests.
- Produces: the accepted user-lifecycle decision linked by the index in Task 4.

- [x] **Step 1: Draft ADR-0007 in the established format**

State the narrow `PROVISIONED` null-job-role exception, ordinary-write role requirement, persisted `PROVISIONED`/`PROFILE_PENDING`/`COMPLETE` lifecycle, and derived public `profileComplete` boundary. Compare with delaying local provisioning until complete data exists, using a completion timestamp alone, and combining separate flags. State that first-login UI gating does not create a new backend authorization tier.

- [x] **Step 2: Verify the record structure and lifecycle boundary**

Run: `rg -n '^# ADR-0007|^  \* Date: 2026-10-26$|^  \* Status: ACCEPTED$|^## (Decision|Context|Options considered|Advice|Supporting material)$|PROVISIONED|PROFILE_PENDING|COMPLETE|profileComplete|authorization' docs/adr/0007-permit-incomplete-oidc-provisioning-and-require-persisted-onboarding.md`

Expected: all metadata and sections appear; all three internal states, the public boolean, and the authorization distinction are explicit.

### Task 4: Reconcile and verify the decision log

**Files:**
- Modify: `docs/adr/README.md`
- Verify: `docs/adr/0005-use-postgresql-with-a-flyway-owned-schema.md`
- Verify: `docs/adr/0006-use-server-generated-uuidv7-entity-identifiers.md`
- Verify: `docs/adr/0007-permit-incomplete-oidc-provisioning-and-require-persisted-onboarding.md`

**Interfaces:**
- Consumes: the three accepted ADRs from Tasks 1–3.
- Produces: a discoverable, internally consistent decision log with allocation-order numbering.

- [x] **Step 1: Reconcile numbering workflow and accepted index**

Change the numbering text to allocate the next sequence when a record enters the log while retaining original decision dates in metadata. Append ADR-0005 through ADR-0007 to the accepted table. Leave all eight existing undecided candidates present, including the fresh-install-only Flyway baseline candidate.

- [x] **Step 2: Verify unique records, metadata, and section order**

Run: `for f in docs/adr/000{5,6,7}-*.md; do rg -n '^# ADR-|^  \* Date:|^  \* Status:|^  \* Decision owner:|^  \* Recorded retrospectively:|^## Decision$|^## Context$|^## Options considered$|^## Advice$|^## Supporting material$' "$f"; done`

Expected: each file contains one unique ADR number and the complete metadata and section sequence.

- [x] **Step 3: Verify the index and candidate preservation**

Run: `rg -n 'ADR-000[1-7]|sequence|original decision date|fresh database installation' docs/adr/README.md`

Expected: all seven accepted ADRs appear, numbering explains allocation order, original dates remain authoritative, and the fresh-install candidate remains.

- [x] **Step 4: Verify relative Markdown links**

Run: `python3 -c 'import pathlib,re; files=list(pathlib.Path("docs/adr").glob("*.md")); bad=[]; [(bad.append((str(f),u)) if not (f.parent/u.split("#",1)[0]).resolve().exists() else None) for f in files for u in re.findall(r"\[[^]]+\]\(([^)]+)\)",f.read_text()) if not u.startswith(("http://","https://","#"))]; print("OK" if not bad else bad); raise SystemExit(bool(bad))'`

Expected: `OK`.

- [x] **Step 5: Verify documentation-only scope**

Run: `git diff --name-only`

Expected: only the approved ADR, ADR-index, design, and plan Markdown files appear.
