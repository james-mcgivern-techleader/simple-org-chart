# MCP Architecture Decision Records Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add two accepted ADRs that record the embedded read-only MCP boundary and its separate opaque-bearer authentication model.

**Architecture:** Keep the deployment/interface decision and authentication decision in separate, independently supersedable records. Follow the existing retrospective ADR format and update the hand-maintained accepted-decision index without changing application behaviour.

**Tech Stack:** Markdown, Git, repository ADR conventions

**Spec:** `docs/superpowers/specs/2026-11-22-mcp-architecture-decision-records-design.md`

## Global Constraints

- Create ADR-0009 and ADR-0010 as retrospective `ACCEPTED` records with decision date `2026-11-15`, recording date `2026-11-22`, and decision owner `James`.
- Keep the embedded read-only MCP boundary independently supersedable from MCP authentication.
- Do not change application code, dependencies, configuration, tests, or runtime behaviour.
- Do not claim that real macOS ChatGPT/Codex acceptance has happened.
- Attribute only advice and participation supported by the approved MCP design dialogue and implementation history.

## Review Focus

- The ADRs must distinguish permanent read-only scope from merely deferred prototype features.
- The authentication ADR must not imply browser OIDC, a human user, or application roles authorize MCP requests.
- The service-boundary ADR must not imply a separate deployment, REST loopback, or generic query capability.
- Original decision dates and retrospective recording dates must not be conflated.
- Supporting links must target current source and tests while preserving the manual-client acceptance caveat.

---

### Task 1: Record the embedded read-only MCP boundary

**Files:**
- Create: `docs/adr/0009-embed-a-permanently-read-only-mcp-server-in-the-spring-application.md`

**Interfaces:**
- Consumes: ADR conventions in `docs/adr/README.md` and the approved MCP design.
- Produces: ADR-0009, which ADR-0010 references as the service and capability boundary.

- [ ] **Step 1: Draft ADR-0009 using the established retrospective format**

Include metadata for the original and recording dates, `ACCEPTED` status, James as owner, and Codex's documented contribution. State the decision before its context.

- [ ] **Step 2: Record the selected structure and interface boundary**

Specify the in-process Spring Boot adapter, `/mcp` Streamable HTTP endpoint, dedicated read-only facade and DTOs, closed ten-tool catalogue, and permanent exclusion of mutations, generic queries, application roles, and administrator status.

- [ ] **Step 3: Record alternatives and consequences**

Compare the selected approach with a separate MCP service and with a generic CRUD/database/query interface. Include the accepted coupling to the Spring deployment and the benefit of reusing its transactional read model without REST loopback.

- [ ] **Step 4: Add advice and supporting material**

Link ADR-0010, the approved MCP design, root operator guide, MCP server configuration, tool catalogue, directory service, read-only boundary test, and Streamable HTTP end-to-end test.

- [ ] **Step 5: Verify the record structure and scope**

Run: `rg -n '^# ADR-0009|^  \* Date: 2026-11-15|^  \* Status: ACCEPTED|^## (Decision|Context|Options considered|Advice|Supporting material)$' docs/adr/0009-*.md`

Expected: the heading, metadata, and all required sections are present; manual review confirms no authentication mechanism is decided beyond referencing ADR-0010.

- [ ] **Step 6: Commit ADR-0009**

```bash
git add docs/adr/0009-embed-a-permanently-read-only-mcp-server-in-the-spring-application.md
git commit -m "docs: record embedded read-only MCP decision"
```

### Task 2: Record MCP authentication and index both decisions

**Files:**
- Create: `docs/adr/0010-authenticate-mcp-clients-with-installation-issued-opaque-bearer-credentials.md`
- Modify: `docs/adr/README.md`

**Interfaces:**
- Consumes: ADR-0009's embedded read-only service boundary and the approved MCP design.
- Produces: ADR-0010 and accepted-decision index entries for ADR-0009 and ADR-0010.

- [ ] **Step 1: Draft ADR-0010 using the established retrospective format**

Use the same metadata conventions as ADR-0009. State that MCP authentication is separate from browser OIDC and represents installation-wide read authority rather than a human application user.

- [ ] **Step 2: Record credential semantics and transport constraints**

Specify per-client high-entropy opaque bearer tokens, digest-only configuration, constant-time matching, stable audit identity, independent disable/removal, bearer-header-only transport, and mandatory HTTPS outside genuine loopback development.

- [ ] **Step 3: Record alternatives and consequences**

Compare the selected approach with an external OAuth authorization server and an authentication gateway. Include explicit provisioning/rotation and restart costs, lack of automatic expiry/refresh, and the reason those costs are accepted for the read-only prototype.

- [ ] **Step 4: Add advice and supporting material**

Link ADR-0009, ADR-0002 for the deliberately separate browser identity model, the approved MCP design, operator guide, security configuration, bearer filter, credential registry, and security component tests.

- [ ] **Step 5: Add both decisions to the accepted index**

Append ADR-0009 and ADR-0010 to the table in `docs/adr/README.md`, both dated `2026-11-15`, preserving ADR-number ordering. Do not add either decision to the candidate list.

- [ ] **Step 6: Verify links, index entries, and documentation-only scope**

Run:

```bash
test -f docs/adr/0009-embed-a-permanently-read-only-mcp-server-in-the-spring-application.md
test -f docs/adr/0010-authenticate-mcp-clients-with-installation-issued-opaque-bearer-credentials.md
rg -n 'ADR-0009|ADR-0010' docs/adr/README.md
git diff --check
git diff --name-only
```

Expected: both files exist; each appears once in the accepted index; the diff has no whitespace errors; changed files are limited to the two ADRs, the ADR index, the approved design, and this plan.

- [ ] **Step 7: Manually resolve every relative Markdown link**

For each link in ADR-0009 and ADR-0010, resolve the path relative to `docs/adr/` and confirm the target exists. Confirm the root README link retains the manual macOS ChatGPT/Codex acceptance caveat.

- [ ] **Step 8: Commit ADR-0010, the index, design, and plan**

```bash
git add docs/adr/0010-authenticate-mcp-clients-with-installation-issued-opaque-bearer-credentials.md docs/adr/README.md docs/superpowers/specs/2026-11-22-mcp-architecture-decision-records-design.md docs/superpowers/plans/2026-11-22-mcp-architecture-decision-records.md
git commit -m "docs: record MCP authentication decision"
```

