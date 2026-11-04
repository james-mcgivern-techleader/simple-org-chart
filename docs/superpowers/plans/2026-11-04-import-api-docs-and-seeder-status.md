# Import API Documentation and Seeder Status Implementation Plan

> **Status: Completed.** This documentation-maintenance plan was carried out. Its checked boxes record the completed verification steps.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make the live import API documentation match the implemented workflow and clearly mark the removed development seeder design as historical and superseded.

**Architecture:** Keep the README as the current operational contract by documenting the direct preview API and the draft-based wizard workflow together. Preserve the old seeder spec and plan unchanged below a prominent status notice that records commit `069f8e4` as the superseding decision.

**Tech Stack:** Markdown, Spring MVC controller mappings, Git history.

**Spec:** Approved short design in the 2026-11-04 project review conversation: preserve historical documents with a superseded banner and expand the README to cover the complete current user-import API without duplicating controller implementation detail.

## Global Constraints

- Do not restore the development seeder or change application behaviour.
- Do not rewrite the historical seeder design or implementation plan.
- Describe only endpoints and request constraints verified in current controllers.
- Keep detailed preview, confirmation, idempotency, and receipt semantics already present in the README.
- Do not imply that session-scoped drafts or previews are durable import history.

## Review Focus

- The endpoint table must include all current draft, workflow, preview, revalidation, transition, and confirmation mappings exactly once.
- The README must distinguish the wizard's draft-first path from direct preview creation.
- Authorization, CSRF, `If-Match`, empty-body, multipart, and session-replacement statements must remain accurate.
- The superseded notice must identify what remains valid: job-role normalization and duplicate feedback.
- The superseded notice must identify what changed: the seeder, fixtures, tests, setting, and Compose wiring were removed by `069f8e4` in favour of CSV import.

---

### Task 1: Document the complete current user-import API

**Files:**
- Modify: `README.md:136-226`

**Interfaces:**
- Consumes: mappings in `UserImportWorkflowController`, `UserImportDraftController`, `UserImportDraftPreviewController`, `UserImportPreviewController`, and `UserImportPreviewDraftController`.
- Produces: one current `User Import API` section covering the draft-based wizard and direct preview clients.

- [x] **Step 1: Replace the four-endpoint introduction with the complete endpoint catalogue**

Rename the section to `User Import API`. Add all ten current mappings, grouped or described so readers can distinguish workflow discovery, draft setup, transitions, preview operations, and confirmation.

- [x] **Step 2: Document workflow ownership and transition constraints**

State that one actor-bound workflow occupies the HTTP session, discovery returns the current draft or preview, replacement invalidates the previous session resource, transition endpoints require strong `If-Match` and empty bodies, and state disappears with session invalidation.

- [x] **Step 3: Preserve and contextualize the direct preview example**

Explain that `POST /api/user-import-previews` remains available to clients that already have complete settings, while the browser wizard normally uploads a draft, saves mappings, generates a preview, and can return to a draft for corrections.

- [x] **Step 4: Verify endpoint coverage against controllers**

Run: `rg -n '@(RequestMapping|GetMapping|PostMapping|PutMapping)' src/main/java/com/jm/simpleorgchart/userimport/*Controller.java`

Expected: every user-import controller mapping is represented in the README table, with no invented endpoint.

### Task 2: Mark the seeder design and plan as superseded

**Files:**
- Modify: `docs/superpowers/specs/2026-10-25-job-role-normalization-and-seed-toggle-design.md:1`
- Modify: `docs/superpowers/plans/2026-10-25-job-role-normalization-and-seed-toggle.md:1`

**Interfaces:**
- Consumes: commit `069f8e4` and the current absence of `DevDataSeeder`, `APP_DEV_DATA_ENABLED`, and seeder tests.
- Produces: prominent historical-status notices while retaining the original documents below them.

- [x] **Step 1: Add the superseded notice to the design**

State that job-role normalization and duplicate feedback remain current, while the seeder-retention goals were superseded by commit `069f8e4` after CSV bulk import became available. State that the seeder, fixtures, tests, opt-in property, and Compose wiring no longer exist.

- [x] **Step 2: Add the superseded notice to the implementation plan**

State that the plan is retained for history and must not be executed as current work; point readers to the current README user-import section for the replacement workflow.

- [x] **Step 3: Verify stale operational references are confined to historical documents**

Run: `rg -n 'DevDataSeeder|APP_DEV_DATA_ENABLED|app\.dev-data\.enabled' README.md docker-compose.yml src docs/superpowers/specs/2026-10-25-job-role-normalization-and-seed-toggle-design.md docs/superpowers/plans/2026-10-25-job-role-normalization-and-seed-toggle.md`

Expected: no live README, Compose, or source reference; only the explicitly superseded historical documents refer to the removed capability.

### Task 3: Documentation verification

**Files:**
- Verify: `README.md`
- Verify: `docs/superpowers/specs/2026-10-25-job-role-normalization-and-seed-toggle-design.md`
- Verify: `docs/superpowers/plans/2026-10-25-job-role-normalization-and-seed-toggle.md`

**Interfaces:**
- Consumes: completed documentation edits from Tasks 1 and 2.
- Produces: formatting- and diff-checked documentation ready for review.

- [x] **Step 1: Inspect the focused diff**

Run: `git diff -- README.md docs/superpowers/specs/2026-10-25-job-role-normalization-and-seed-toggle-design.md docs/superpowers/plans/2026-10-25-job-role-normalization-and-seed-toggle.md`

Expected: only the approved README contract update and superseded notices are present.

- [x] **Step 2: Check whitespace and repository state**

Run: `git diff --check && git status --short`

Expected: no whitespace errors; only the plan and intended documentation files are modified or untracked.
