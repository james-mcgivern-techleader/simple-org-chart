# ADR-0009 - Embed a permanently read-only MCP server in the Spring application

  * Date: 2026-11-15
  * Status: ACCEPTED
  * Decision owner: James
  * Recorded retrospectively: 2026-11-22
  * Contributors: Codex (design advice, implementation with subagents, and retrospective drafting)

## Decision

Run the organisation-query MCP server inside the existing Spring Boot application and deployment.
Expose it over Streamable HTTP at `/mcp`, and have its adapter call a dedicated transactionally
read-only query facade directly rather than loop back through REST controllers. Keep MCP request and
result types separate from browser API contracts so fields that are safe for one interface are not
accidentally inherited by the other.

Advertise a closed catalogue of exactly ten purpose-built tools: people search by name, email, or
team; exact person lookup by email or identifier; direct-report and reporting-chain reads; team
membership and size reads; and job-role catalogue listing. MCP will never expose create, update,
delete, import, setup, arbitrary-query, generic CRUD, repository, or database tools. MCP person
results will never contain application roles or administrator status. Adding mutation support would
supersede this decision rather than extend it.

## Context

Simple Org Chart already owns the organisation model, PostgreSQL data, revision semantics, and query
behaviour needed to answer simple chat questions about people and reporting structure. The prototype
needs a remote AI assistant to retrieve those facts through predictable schemas, but it does not
need a second deployment, a chat interface, or a general-purpose data-access protocol.

Keeping the MCP boundary implicit would make two regressions likely. A future change could introduce
a separate service with duplicated data and security behaviour, or it could expose existing browser
responses that include application roles. A generic query interface would also turn a deliberately
narrow read capability into an open-ended data-access surface whose privacy, performance, and
read-only properties are much harder to verify.

The authentication mechanism is an independent decision recorded in
[ADR-0010](0010-authenticate-mcp-clients-with-installation-issued-opaque-bearer-credentials.md).
That separation allows the deployment boundary or the credential mechanism to change without
rewriting the other decision.

## Options considered

### Option 1 (SELECTED): Embedded adapter with a closed read-only tool catalogue

Use Spring AI's MCP server support in the current application. The MCP adapter translates the ten
declared tools into calls on an MCP-specific read facade and returns MCP-specific DTOs. Repository
queries are bounded and deterministic; collection tools use opaque keyset cursors, and reads remain
bound to the organisation revision where consistency requires it.

#### Consequences

  * Adopted because: the MCP tools reuse the authoritative organisation model, validation,
    transactions, and PostgreSQL queries without duplicating data or behaviour.
  * Adopted because: direct facade calls avoid an internal HTTP hop and avoid coupling MCP contracts
    to browser-controller response types.
  * Adopted because: a closed catalogue and facade with no write methods make the permanent
    read-only promise structural as well as descriptive.
  * Adopted because: dedicated DTOs prevent application roles and administrator status from crossing
    the MCP boundary.
  * Adopted despite: MCP library changes and endpoint operation share the Spring application's build,
    release, scaling, and failure boundary.
  * Adopted despite: a problem in the embedded MCP transport can consume resources in the main
    application process, so request bounds and payload evidence remain operationally important.
  * Adopted with: real macOS ChatGPT/Codex acceptance still required before the prototype is described
    as fully accepted; automated Java-client verification proves the server contract, not that manual
    client journey.

### Option 2: Deploy MCP as a separate service

Run an independent service that reads the same database or calls the application's HTTP API.

#### Consequences

  * Rejected because: a database-reading service would duplicate query, revision, privacy, and schema
    knowledge across deployment boundaries.
  * Rejected because: an API-calling service would add an internal network hop and inherit browser API
    contracts that were not designed as the MCP disclosure boundary.
  * Rejected because: a second deployable, health model, secret boundary, and release lifecycle are
    disproportionate to a read-only prototype.
  * Rejected despite: independent deployment could isolate resource use and allow MCP to scale or fail
    separately later.

### Option 3: Expose generic CRUD, repository, database, or query tools

Give the assistant a general interface and rely on prompts or permissions to keep requests safe.

#### Consequences

  * Rejected because: the allowable data and operations would no longer be obvious from the tool
    catalogue or enforceable through a method-level read facade.
  * Rejected because: arbitrary query shapes make result disclosure, query cost, pagination, and
    stable assistant behaviour harder to test and audit.
  * Rejected because: prompt instructions are not an adequate substitute for a closed technical
    capability boundary.
  * Rejected despite: a generic interface could satisfy future questions without adding new tools.

## Advice

During the MCP design dialogue, Codex advised embedding the prototype in the existing Spring
application and keeping the capability surface explicit and permanently read-only. James accepted
that recommendation, selected the ten-tool catalogue, and confirmed that all approved organisation
fields except administrator status may be exposed. Codex and its subagents subsequently implemented
and verified the selected boundary.

## Supporting material

  * [MCP authentication decision](0010-authenticate-mcp-clients-with-installation-issued-opaque-bearer-credentials.md)
  * [Read-only MCP prototype design](../superpowers/specs/2026-11-15-read-only-mcp-prototype-design.md)
  * [Read-only MCP operator guide and acceptance status](../../README.md#read-only-mcp-prototype)
  * [MCP server configuration](../../src/main/java/com/jm/simpleorgchart/mcp/McpServerConfiguration.java)
  * [Closed tool catalogue](../../src/main/java/com/jm/simpleorgchart/mcp/McpToolCatalog.java)
  * [Read-only directory facade](../../src/main/java/com/jm/simpleorgchart/mcp/McpDirectoryService.java)
  * [Read-only boundary verification](../../src/test/java/com/jm/simpleorgchart/mcp/McpReadOnlyBoundaryTests.java)
  * [Streamable HTTP end-to-end verification](../../src/test/java/com/jm/simpleorgchart/mcp/McpStreamableHttpEndToEndTests.java)
