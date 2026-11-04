# OIDC v1 Scope Documentation Implementation Plan

> **Status: Completed.** This documentation-maintenance plan was carried out. Its checked boxes record the completed verification steps.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Record the accepted v1 authentication, session, identity-provider, test, and administrator-recovery boundaries in the current README and historical OIDC design.

**Architecture:** Add one operationally focused README subsection near OIDC configuration and one current-disposition table beside the historical design's deferred-work list. Preserve the original deferred list, distinguish deliberate v1 constraints from future candidates and deployment work, and cross-reference the existing administrator-retention design.

**Tech Stack:** Markdown, Spring Security OIDC client/BFF, servlet HTTP sessions, PostgreSQL identity links.

**Spec:** Approved short design in the 2026-11-04 project conversation.

## Global Constraints

- Account lifecycle is managed by the configured identity provider; the application has no separate local disabled flag.
- State explicitly that provider disablement prevents future authentication but does not immediately invalidate an existing application HTTP session.
- v1 supports one configured identity provider and at most one OIDC identity link per local user; administrator-created and imported users may remain unlinked until first login.
- Persistent or distributed sessions are a possible v2 capability only if deployment or availability requirements justify them.
- Production identity-provider registration, credentials, endpoints, and policy remain deployment responsibilities.
- Automated browser E2E orchestration of a real provider is intentionally omitted for v1; deterministic application-boundary tests and documented smoke verification remain.
- Administrator recovery is a break-glass operational database intervention in v1, not automatic promotion or a public recovery endpoint.

## Review Focus

- Do not claim that disabling an IdP account revokes an already-active `JSESSIONID`.
- Do not imply that the local application can disable or re-enable an account independently of the IdP.
- Distinguish one configured provider from provider-neutral configuration.
- Distinguish production provider setup work from missing application code.
- Explain why automatic administrator recovery would be unsafe and name the failure cases that bypass normal last-admin guards.

---

### Task 1: Document the current v1 authentication boundary in the README

**Files:**
- Modify: `README.md` after `OIDC configuration`

**Interfaces:**
- Consumes: current `SecurityConfiguration`, `UserIdentity` schema, servlet session configuration, and last-administrator behavior.
- Produces: a discoverable `Authentication scope and recovery` subsection for operators and deployers.

- [x] **Step 1: Add the six v1 scope decisions**

Document IdP-owned account lifecycle, single provider and identity, in-memory servlet sessions, production provider setup, v1 test scope, and break-glass administrator recovery.

- [x] **Step 2: Document active-session behavior precisely**

State that provider disablement prevents later authentication but an existing application session remains valid until logout, expiry, restart, or deployment-specific invalidation because v1 has no back-channel logout listener, central session registry, or administrative session-revocation endpoint.

- [x] **Step 3: Explain administrator recovery**

Name representative loss-of-access cases and state that recovery requires controlled database intervention by an authorized operator. Do not provide executable SQL in the README; require validation of the intended person and identity link, restoration of `ADMIN`, audit recording, and post-recovery login verification.

### Task 2: Reconcile the historical OIDC deferred-work list

**Files:**
- Modify: `docs/superpowers/specs/2026-10-18-oidc-authentication-design.md:292`

**Interfaces:**
- Consumes: the original deferred-work list and current README decisions from Task 1.
- Produces: a current v1 disposition table without rewriting historical design intent.

- [x] **Step 1: Add a current-disposition introduction**

Explain that the list records the original increment and that subsequent decisions have implemented, accepted, or retained its items differently.

- [x] **Step 2: Add dispositions for the six requested topics**

Classify account lifecycle, provider/identity cardinality, distributed sessions, production setup, real-provider browser E2E, and administrator recovery using the exact v1 decisions in the README.

- [x] **Step 3: Cross-reference administrator retention**

Link `2026-10-26-retain-an-administrator-design.md` and distinguish prevention through supported application writes from break-glass recovery after external or unsupported changes.

### Task 3: Verify documentation accuracy and scope

**Files:**
- Verify: `README.md`
- Verify: `docs/superpowers/specs/2026-10-18-oidc-authentication-design.md`

**Interfaces:**
- Consumes: Tasks 1 and 2.
- Produces: checked documentation with no unrelated changes.

- [x] **Step 1: Compare claims with source and schema**

Run: `rg -n 'invalidateHttpSession|deleteCookies|user_id UUID NOT NULL UNIQUE|server.servlet.session' src/main/java/com/jm/simpleorgchart/auth/SecurityConfiguration.java src/main/resources/application.properties src/main/resources/db/migration/V1__initialise_db.sql`

Expected: local logout invalidates the current session, identity links are one-to-one, and no persistent/distributed session configuration exists.

- [x] **Step 2: Check wording, links, and stale deferred claims**

Run: `rg -n -i 'account disabling|login revocation|multiple identity|distributed HTTP|production identity-provider|end-to-end browser|administrator recovery|break-glass' README.md docs/superpowers/specs/2026-10-18-oidc-authentication-design.md docs/superpowers/specs/2026-10-26-retain-an-administrator-design.md`

Expected: the README and current-disposition table agree, while the original deferred list remains visibly historical.

- [x] **Step 3: Inspect and validate the focused diff**

Run: `git diff --check && git diff -- README.md docs/superpowers/specs/2026-10-18-oidc-authentication-design.md docs/superpowers/plans/2026-11-04-oidc-v1-scope-documentation.md`

Expected: no whitespace errors and only approved authentication-scope documentation changes, alongside previously approved uncommitted work.
