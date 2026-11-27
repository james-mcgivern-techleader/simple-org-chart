# Project design and implementation history

The documents in `specs/` record design decisions and the documents in `plans/` record the procedures used to deliver them. They are retained as project history, so an older file may describe the scope at that point in time rather than the product as it works today.

The root [README](../../README.md) is the operational source of truth for setup, configuration, and current API behavior. A later **Current disposition** note takes precedence over an earlier deferred-work or future-work statement without erasing the historical decision.

## Plan statuses

- **Implemented:** The intended outcome was delivered and remains represented in the current product, even when later work extended it.
- **Implemented and superseded:** The plan was delivered, but its defining behavior or artifact was subsequently removed or replaced.
- **Implemented and partially superseded:** The plan combined outcomes; some remain current while others were removed or replaced.
- **Completed:** Documentation-maintenance work was carried out and has no product implementation lifecycle.
- **Automated implementation complete; manual acceptance pending:** Automated implementation and focused checks are delivered, but the design's required human/client acceptance has not been exercised. This is not an implemented/accepted status.

Unchecked task boxes inside an implemented, superseded, or completed plan preserve its original execution procedure. They are not a current backlog or an authoritative record of delivery; use the plan's status banner, this index, current source, and Git history instead.

## Plan index

| Date | Plan | Status | Current note |
| --- | --- | --- | --- |
| 2026-10-15 | [Spring Boot Hello World](plans/2026-10-15-spring-boot-hello-world.md) | Implemented and superseded | Established the application; the bootstrap `/api/hello` endpoint was later retired. |
| 2026-10-16 | [React Frontend Foundation](plans/2026-10-16-react-frontend-foundation.md) | Implemented | The packaged React SPA and development workflow remain current. |
| 2026-10-16 | [User CRUD API](plans/2026-10-16-user-crud-api.md) | Implemented | The user domain and API remain current and were extended by later relationship and authorization work. |
| 2026-10-18 | [OIDC Authentication](plans/2026-10-18-oidc-authentication.md) | Implemented | The single-provider, session-based OIDC architecture remains the v1 authentication model. |
| 2026-10-19 | [Manager Name Search](plans/2026-10-19-manager-name-search.md) | Implemented | Manager lookup remains current and its search primitives were reused later. |
| 2026-10-20 | [Job Roles and Enriched Org Chart](plans/2026-10-20-job-role-and-org-chart.md) | Implemented | Managed job roles and enriched chart data remain current. |
| 2026-10-22 | [Development Profile Seed Data](plans/2026-10-22-dev-profile-seed-data.md) | Implemented and superseded | The seeder was removed after CSV bulk import became available. |
| 2026-10-23 | [Frontend Feature Architecture Refactor](plans/2026-10-23-frontend-feature-architecture-refactor.md) | Implemented | Feature-owned frontend modules remain the current structure. |
| 2026-10-23 | [G6 Org Chart](plans/2026-10-23-g6-org-chart.md) | Implemented | G6 Canvas rendering remains current and was later extended with progressive loading. |
| 2026-10-23 | [Logged-in Home Launchpad](plans/2026-10-23-logged-in-home-launchpad.md) | Implemented | The authenticated launchpad remains current. |
| 2026-10-23 | [Org Chart User Search](plans/2026-10-23-org-chart-user-search.md) | Implemented | Focused-user chart search remains current. |
| 2026-10-24 | [Expanded Development Data](plans/2026-10-24-expanded-dev-data.md) | Implemented and superseded | The expanded fixtures were removed with the development seeder. |
| 2026-10-24 | [Org Chart Select-to-Focus](plans/2026-10-24-org-chart-select-to-focus.md) | Implemented | Autocomplete selection still focuses the chart immediately. |
| 2026-10-24 | [Org Chart Team Search](plans/2026-10-24-org-chart-team-search.md) | Implemented | Focused-team chart search remains current. |
| 2026-10-24 | [Progressive Org Chart Loading](plans/2026-10-24-progressive-org-chart-loading.md) | Implemented | Default chart depth and on-demand report loading remain current. |
| 2026-10-24 | [Server-Rendered Full Org Chart](plans/2026-10-24-server-rendered-full-org-chart.md) | Implemented | The bounded Graphviz full-chart renderer remains current. |
| 2026-10-24 | [Show Full Org](plans/2026-10-24-show-full-org.md) | Implemented | The full-organisation navigation remains current. |
| 2026-10-24 | [Supplier Contractors](plans/2026-10-24-supplier-contractors.md) | Implemented | Supplier affiliation remains part of users, profiles, and charts. |
| 2026-10-25 | [Deferred Setup Profile Loading](plans/2026-10-25-defer-setup-profile-loading.md) | Implemented | Setup profile catalogues still load only when required. |
| 2026-10-25 | [First-login Setup Wizard](plans/2026-10-25-first-login-setup-wizard.md) | Implemented | Transactional first-run ownership and setup remain current. |
| 2026-10-25 | [Job Role Normalization and Development Seed Toggle](plans/2026-10-25-job-role-normalization-and-seed-toggle.md) | Implemented and partially superseded | Normalization remains; the seed toggle and seeder were removed. |
| 2026-10-25 | [Manager and Team Referential Integrity](plans/2026-10-25-manager-team-referential-integrity.md) | Implemented | Relationship constraints and deletion protection remain current. |
| 2026-10-25 | [Org Chart Admin Edit User](plans/2026-10-25-org-chart-admin-edit-user.md) | Implemented | Administrators can still open user editing from the chart. |
| 2026-10-25 | [Reporting Cycle Write Validation](plans/2026-10-25-reporting-cycle-write-validation.md) | Implemented | Reporting-cycle protection remains current. |
| 2026-10-26 | [Administrator User Deletion](plans/2026-10-26-admin-user-deletion.md) | Implemented | Protected administrator-driven user deletion remains current. |
| 2026-10-26 | [First-login Profile Completion](plans/2026-10-26-first-login-profile-completion.md) | Implemented | The frontend completion gate remains; server-side enforcement is a conditional follow-up. |
| 2026-10-26 | [Required Job Role](plans/2026-10-26-required-job-role.md) | Implemented | Job roles remain required outside initial provisioning. |
| 2026-10-26 | [Retain an Administrator](plans/2026-10-26-retain-an-administrator.md) | Implemented | Last-administrator and self-demotion safeguards remain current. |
| 2026-10-27 | [Pure User Import Engine](plans/2026-10-27-pure-user-import-engine.md) | Implemented | The engine remains the core of the later public import workflow. |
| 2026-10-28 | [Organisation Revision](plans/2026-10-28-organisation-revision.md) | Implemented | Revision-based write coordination remains current. |
| 2026-10-29 | [Atomic User Import Confirmation](plans/2026-10-29-atomic-user-import-confirmation.md) | Implemented | Atomic, idempotent import confirmation remains current. |
| 2026-10-29 | [Flyway Baseline Consolidation](plans/2026-10-29-flyway-baseline.md) | Implemented | A single fresh-install V1 remains the supported migration baseline. |
| 2026-10-29 | [Session-Scoped Import Preview APIs](plans/2026-10-29-session-scoped-import-preview-apis.md) | Implemented | Preview APIs remain current and were extended by the draft workflow. |
| 2026-11-01 | [User Import Draft Workflow](plans/2026-11-01-user-import-draft-workflow.md) | Implemented | Resumable session draft behavior remains current. |
| 2026-11-01 | [Fixed Administrator Mapping](plans/2026-11-01-user-import-fixed-administrator-mapping.md) | Implemented | Column or fixed-value administrator mapping remains current. |
| 2026-11-01 | [User Import Preview Review API](plans/2026-11-01-user-import-preview-review-api.md) | Implemented | Review detail APIs remain current. |
| 2026-11-01 | [User Import Wizard Confirmation and Integration](plans/2026-11-01-user-import-wizard-confirm-integration.md) | Implemented | The end-to-end confirmation UI remains current. |
| 2026-11-01 | [User Import Wizard Reviews](plans/2026-11-01-user-import-wizard-reviews.md) | Implemented | Catalogue and user review steps remain current. |
| 2026-11-01 | [User Import Wizard Upload and Map](plans/2026-11-01-user-import-wizard-upload-map.md) | Implemented | Upload and mapping steps remain current. |
| 2026-11-02 | [Empty User Import Transition Boundary](plans/2026-11-02-empty-user-import-transition-boundary.md) | Implemented | Empty-body and CSRF transition hardening remains current. |
| 2026-11-04 | [Documentation Status Reconciliation](plans/2026-11-04-documentation-status-reconciliation.md) | Completed | Added this inventory and reconciled stale historical intentions. |
| 2026-11-04 | [Import API Documentation and Seeder Status](plans/2026-11-04-import-api-docs-and-seeder-status.md) | Completed | Corrected the public import contract and recorded seeder removal. |
| 2026-11-04 | [OIDC v1 Scope Documentation](plans/2026-11-04-oidc-v1-scope-documentation.md) | Completed | Recorded accepted authentication, session, test, and recovery boundaries. |
| 2026-11-06 | [Organisation JSON Import and Export](plans/2026-11-06-organisation-json-import-export.md) | Implemented | [Design](specs/2026-11-06-organisation-json-import-export-design.md): portable v1 export, reviewed non-destructive merge, explicit colour decisions, and durable confirmation replay. |
| 2026-11-19 | [Read-only MCP Prototype](plans/2026-11-19-read-only-mcp-prototype.md) | Automated implementation complete; manual acceptance pending | [Design disposition](specs/2026-11-15-read-only-mcp-prototype-design.md#current-disposition): ten read-only tools, official Java-client verification and 10,000-person scale/payload checks delivered. Real macOS ChatGPT/Codex acceptance remains open; see the root [checklist](../../README.md#acceptance-checklist-and-status). |
| 2026-11-26 | [Shared Import Workflow Protocol Kernel](plans/2026-11-26-shared-import-workflow-protocol-kernel.md) | Implemented | [Design](specs/2026-11-26-shared-import-workflow-protocol-kernel-design.md): one canonical draft-first HTTP contract, shared backend safety primitives and confirmation coordinator, and shared frontend transition/reconciliation runner; domain import engines remain separate. |

## Current follow-up boundaries

These are the documented areas that may still require work; they are not all committed roadmap items:

- **Production identity-provider setup:** each deployment must register and secure its real client and provider policy; see [OIDC authentication current disposition](specs/2026-10-18-oidc-authentication-design.md#current-v1-disposition).
- **Administrator recovery runbook:** v1 defines operator-controlled database recovery, but each production environment still needs an audited break-glass procedure; see the root [authentication scope](../../README.md#authentication-scope-and-recovery).
- **Server-side profile-completion enforcement:** the current gate is frontend behavior; add a backend boundary only if profile completion becomes a security or integrity requirement; see [First-login Profile Completion](specs/2026-10-26-first-login-profile-completion-design.md#deliberate-limitation-and-follow-up).
- **Persistent or distributed sessions:** consider for v2 only if multi-instance operation, failover, rolling upgrades, or measured session-loss costs justify it.
- **Immediate active-session revocation and real-provider browser E2E:** both are deliberate v1 omissions and should be reconsidered only if deployment risk or recurring regressions justify them.
- **Scale-driven enhancements:** pagination, specialist search indexes, richer role metadata, and additional performance work remain conditional on measured need.
- **MCP manual acceptance:** complete the real macOS ChatGPT/Codex checklist before marking the prototype accepted; automated Java-client journeys do not substitute for it.

