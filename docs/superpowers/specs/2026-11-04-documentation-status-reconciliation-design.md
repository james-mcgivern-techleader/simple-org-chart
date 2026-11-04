# Documentation Status Reconciliation Design

## Intent

Make the project plans and historical designs safe to read as documentation of the current project. A reader must be able to distinguish implemented work, removed functionality, current follow-up work, and statements that were only true at the time of an earlier increment.

## Goals

- Give every implementation plan an explicit status near its title.
- Preserve unchecked task boxes as historical execution instructions rather than rewriting them as a false record of execution.
- Add one central index that defines the status vocabulary and lists every plan by status.
- Reconcile older design pages whose deferred or future-work sections were later implemented.
- Preserve original design intent and link later work instead of silently rewriting history.

## Non-goals

- Do not move or rename existing plans or specifications.
- Do not convert old unchecked boxes to checked boxes.
- Do not claim that conditional v2 ideas are committed roadmap work.
- Do not change application behavior, source code, dependencies, or tests.
- Do not mark the server-side profile-completion boundary, production identity-provider setup, administrator recovery runbook, or other genuine follow-up work as complete.

## Approaches considered

1. **Status banners only.** Smallest diff, but readers still lack a project-wide inventory and stale design sections remain misleading when opened directly.
2. **Status banners, central index, and current-disposition notes — selected.** Individual documents remain understandable, the index provides a navigable overview, and later implementation is recorded beside stale statements without erasing history.
3. **Move completed documents into archive directories.** Rejected because it would create link churn and imply that historical rationale is no longer useful.

## Status vocabulary

- **Implemented:** The plan's intended outcome was delivered and remains represented in the current product, even if later work extended it.
- **Implemented and superseded:** The plan was delivered, but its defining behavior or artifact was later removed or replaced.
- **Implemented and partially superseded:** The plan combined outcomes; some remain current while others were removed or replaced.
- **Completed:** A documentation-maintenance plan was carried out and has no product implementation lifecycle.

Unchecked boxes in an implemented or superseded plan remain unchanged. They describe the original execution procedure and are not the authoritative record of delivery; the status banner and linked evidence are authoritative.

## Plan classification

### Implemented and superseded

- `2026-10-15-spring-boot-hello-world.md`: established the application, but `/api/hello` was later retired.
- `2026-10-22-dev-profile-seed-data.md`: development seeding was delivered and later removed after bulk import became available.
- `2026-10-24-expanded-dev-data.md`: expanded seed fixtures were delivered and later removed with the seeder.

### Implemented and partially superseded

- `2026-10-25-job-role-normalization-and-seed-toggle.md`: normalization and duplicate feedback remain current; the seed toggle and seeder were removed.

### Completed

- `2026-11-04-import-api-docs-and-seeder-status.md`
- `2026-11-04-oidc-v1-scope-documentation.md`
- The implementation plan produced for this reconciliation, once its verification steps pass.

### Implemented

Every other existing implementation plan. Repository history and current source provide direct evidence for their delivered feature outcomes. Later extensions do not make a foundational plan superseded when its central behavior remains in use.

## Central index

Create `docs/superpowers/README.md` containing:

- the purpose and historical nature of `plans/` and `specs/`;
- the status vocabulary;
- the rule for interpreting unchecked boxes;
- a complete plan table with date, plan link, status, and a concise current note;
- a short **Current follow-up boundaries** section linking genuine remaining intentions rather than presenting every old non-goal as backlog;
- guidance that the root README is the operational source of truth and later current-disposition notes override earlier deferred-work lists.

## Historical design reconciliation

Add compact current-disposition notes to these designs:

- Spring Boot Hello World: frontend integration was implemented; the bootstrap endpoint was later removed.
- React frontend foundation: authentication and domain screens were subsequently implemented.
- User CRUD API: manager/team references, search/filtering, and authorization were later implemented; pagination, audit fields, soft deletion, and PATCH remain deferred.
- OIDC authentication: retain the existing current-disposition section and link it from the index.
- Manager name search: referential integrity, reporting-cycle validation, and reuse in later screens were implemented; specialist search and pagination remain conditional.
- Job role and org chart: managed relationships and write validation were implemented; pagination, richer role metadata, bulk reassignment, and shared state remain conditional.
- G6 org chart: progressive subtree loading was later implemented; representative scale benchmarking remains conditional.
- Pure import engine: the complete authorized draft/preview/confirmation shell and public documentation were later implemented.

Do not add disposition notes merely because a design contains ordinary non-goals. Add them only when later work makes a future/deferred statement materially stale or when a removed feature needs an explicit historical warning.

## Verification

- Every file in `docs/superpowers/plans/` has exactly one recognized status banner.
- The index lists every plan exactly once and links to an existing file.
- The three superseded plans and one partially superseded plan use their approved classifications.
- No old task checkbox is altered as part of the mechanical status pass.
- Genuine current follow-up boundaries remain described as open or conditional.
- Repository searches find no unreconciled deferred/future statement identified in this design.
- `git diff --check` passes and the focused diff contains documentation changes only.

