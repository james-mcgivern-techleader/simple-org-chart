# Documentation Status Reconciliation Implementation Plan

> **Status: Completed.** This documentation-maintenance plan was carried out. Its checked boxes record the completed verification steps.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make every historical plan and stale future-work statement accurately communicate its current status without rewriting project history.

**Architecture:** Add a recognized status banner to every implementation plan, create a central documentation index, and append focused current-disposition notes to the eight historical designs identified by the approved specification. Treat unchecked task boxes as preserved historical procedure, not delivery state, and verify the inventory mechanically.

**Tech Stack:** Markdown, Git history, repository search with `rg`, shell inventory checks.

**Spec:** `docs/superpowers/specs/2026-11-04-documentation-status-reconciliation-design.md`

## Global Constraints

- Do not move, rename, or delete existing plans or specifications.
- Do not change historical task checkboxes.
- Use only `Implemented`, `Implemented and superseded`, `Implemented and partially superseded`, or `Completed` as plan statuses.
- Classify the Hello World, development seed, and expanded seed plans as `Implemented and superseded`.
- Classify the job-role normalization and seed-toggle plan as `Implemented and partially superseded`.
- Classify documentation-maintenance plans as `Completed` after their verification passes.
- Classify every other delivered product plan as `Implemented`.
- Preserve genuine current follow-up work as open or conditional.
- Make no application code, dependency, configuration, or test changes.

## Review Focus

- A historical unchecked box must not be mistaken for unfinished current work; every plan gets one banner and the index explains the rule.
- A later extension must not make a still-current foundation look superseded; use `Implemented` when the central behavior remains.
- Removed seeder behavior and the retired Hello endpoint must not be presented as current.
- Old deferred-work text must remain historical while a nearby disposition explains later implementation.
- Conditional future ideas must not be promoted into committed roadmap promises.

---

### Task 1: Build the central documentation status index

**Files:**
- Create: `docs/superpowers/README.md`

**Interfaces:**
- Consumes: the status vocabulary and plan classification in the approved design.
- Produces: the authoritative plan inventory and interpretation guidance used by Tasks 2 and 3.

- [x] **Step 1: Inventory every plan and its first heading**

Run: `for file in docs/superpowers/plans/*.md; do printf '%s\t' "$(basename "$file")"; sed -n '1s/^# //p' "$file"; done`

Expected: one row for every plan, including this reconciliation plan.

- [x] **Step 2: Create the index and complete plan table**

Add the selected status vocabulary, checkbox interpretation rule, operational-source guidance, one linked row per plan, and the current follow-up boundaries from the specification. Use concise notes that identify replacement behavior for superseded plans.

- [x] **Step 3: Verify index coverage and links**

Run a shell comparison between basenames in `docs/superpowers/plans/*.md` and plan-link targets in `docs/superpowers/README.md`, then test every local Markdown target from the plan table exists.

Expected: no missing, duplicate, or nonexistent plan entries.

### Task 2: Add status banners to every implementation plan

**Files:**
- Modify: every `docs/superpowers/plans/*.md`

**Interfaces:**
- Consumes: the index classification from Task 1.
- Produces: one self-contained status statement in every plan.

- [x] **Step 1: Capture the historical checkbox baseline**

Run: `rg -n '^\s*- \[[ xX]\]' docs/superpowers/plans > /tmp/simple-org-chart-plan-checkboxes-before.txt`

Expected: a baseline containing the original task lines before the mechanical status pass.

- [x] **Step 2: Add one recognized status banner after every plan title**

Use `> **Status: …**` and a short explanation. For implemented plans, state that unchecked boxes are retained historical procedure. For superseded plans, name the removal or replacement. Preserve the existing partial-supersession explanation while aligning its status phrase with the approved vocabulary.

- [x] **Step 3: Mark the documentation plans correctly**

Use `Completed` for `2026-11-04-import-api-docs-and-seeder-status.md` and `2026-11-04-oidc-v1-scope-documentation.md`. Keep this reconciliation plan `Completed` only after Task 4 passes; until then use `In progress` nowhere, because it is not part of the approved final status vocabulary and the file can remain without its final banner during execution.

- [x] **Step 4: Verify banner uniqueness and checkbox preservation**

Run inventory checks proving every plan has exactly one recognized status banner and compare the current checkbox lines with `/tmp/simple-org-chart-plan-checkboxes-before.txt`.

Expected: complete, unique banner coverage and no checkbox differences.

### Task 3: Reconcile stale historical design intentions

**Files:**
- Modify: `docs/superpowers/specs/2026-10-15-spring-boot-hello-world-design.md`
- Modify: `docs/superpowers/specs/2026-10-16-react-frontend-foundation-design.md`
- Modify: `docs/superpowers/specs/2026-10-16-user-crud-api-design.md`
- Modify: `docs/superpowers/specs/2026-10-19-manager-name-search-design.md`
- Modify: `docs/superpowers/specs/2026-10-20-job-role-and-org-chart-design.md`
- Modify: `docs/superpowers/specs/2026-10-23-g6-org-chart-design.md`
- Modify: `docs/superpowers/specs/2026-10-27-pure-user-import-engine-design.md`
- Verify only: `docs/superpowers/specs/2026-10-18-oidc-authentication-design.md`

**Interfaces:**
- Consumes: later plan links, current source, and the disposition decisions in the approved specification.
- Produces: historical designs that preserve original scope while pointing readers to current behavior.

- [x] **Step 1: Add current disposition to the retired bootstrap design**

State that the Spring Boot foundation remains, `/api/hello` was retired, and the frontend was subsequently integrated. Link the relevant frontend foundation plan.

- [x] **Step 2: Add current disposition to the frontend and CRUD foundations**

State that authentication and domain screens followed the frontend foundation. For CRUD, separate implemented relationships/search/authorization from pagination, audit fields, soft deletion, and PATCH, which remain conditional.

- [x] **Step 3: Add current disposition to manager search and job-role/org-chart designs**

Record implemented referential integrity, reporting-cycle validation, and later UI reuse. Preserve specialist search, pagination, richer role metadata, bulk reassignment, and shared state as conditional rather than promised.

- [x] **Step 4: Add current disposition to G6 and pure import designs**

Record progressive subtree loading and the completed authorized import workflow. Keep representative scale benchmarking conditional and link the current README import contract.

- [x] **Step 5: Verify OIDC and genuine follow-up boundaries**

Confirm the existing OIDC disposition remains consistent with the central index and that the first-login profile-completion limitation still appears as current follow-up work.

### Task 4: Verify inventory, accuracy, and focused scope

**Files:**
- Verify: `docs/superpowers/README.md`
- Verify: every `docs/superpowers/plans/*.md`
- Verify: the eight design files from Task 3
- Modify: `docs/superpowers/plans/2026-11-04-documentation-status-reconciliation.md`

**Interfaces:**
- Consumes: Tasks 1–3.
- Produces: a completed and mechanically verified documentation reconciliation.

- [x] **Step 1: Check every plan appears once in the index and has one banner**

Run the coverage checks from Tasks 1 and 2 over the final tree.

Expected: all plan files listed exactly once and all have exactly one recognized final status.

- [x] **Step 2: Search for the reconciled stale intentions**

Run: `rg -n -i 'deferred work|future integration|future frontend|follow-up work|out of scope|not yet' docs/superpowers/specs docs/superpowers/README.md`

Expected: historical text remains, but each materially stale statement named by the specification has a nearby current-disposition note or index explanation.

- [x] **Step 3: Inspect documentation-only scope and Markdown hygiene**

Run: `git diff --check && git status --short && git diff -- docs/superpowers README.md`

Expected: no whitespace errors; only the approved documentation reconciliation plus the user's preceding approved documentation changes appear.

- [x] **Step 4: Complete the reconciliation plan metadata**

Add the `Completed` status banner to this plan and check every task box only after Steps 1–3 pass.

- [x] **Step 5: Re-run the final checks**

Run the final banner, index, checkbox, stale-intention, and `git diff --check` checks after updating this plan.

Expected: every check passes with no unclassified plan or altered historical task procedure.

