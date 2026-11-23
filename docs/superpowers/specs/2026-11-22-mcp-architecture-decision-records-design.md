# MCP Architecture Decision Records Design

## Intent

Record the two architecturally significant choices behind the read-only MCP integration so future
maintainers understand which boundaries are deliberate, what alternatives were considered, and
which changes would require a new decision rather than an incidental implementation edit.

## Goals

- Add two focused retrospective `ACCEPTED` ADRs using the repository's established format.
- Preserve the original MCP decision date separately from the recording date.
- Keep the embedded read-only integration decision independently supersedable from the
  authentication decision.
- Link the decisions to the approved MCP design, current implementation, tests, and operator guide.
- Add both records to the accepted-decision index.

## Non-goals and anti-goals

- Do not change application code, dependencies, configuration, tests, or runtime behaviour.
- Do not reopen the approved MCP tool contracts or authentication design.
- Do not create separate ADRs for pagination, cursor encoding, audit fields, HTTPS enforcement, or
  the individual tools; these are consequences of the two broader decisions.
- Do not claim that real macOS ChatGPT/Codex acceptance has happened.
- Do not manufacture advice that was not part of the recorded design dialogue.

## Approaches considered

### Two focused retrospective accepted ADRs — selected

Create ADR-0009 for the embedded permanently read-only MCP boundary and ADR-0010 for the separate
installation-wide service authentication model. The two choices can evolve independently: the MCP
adapter could move without changing credential semantics, and authentication could later move to
OAuth without changing the tool/query boundary.

### One combined MCP architecture ADR

Rejected because it would couple deployment structure, interface scope, and authentication into one
record that would be difficult to supersede selectively.

## Record boundaries

### ADR-0009: Embed a permanently read-only MCP server in the Spring application

Record that the MCP server runs inside the existing Spring Boot deployment, exposes Streamable HTTP
at `/mcp`, calls a dedicated read-only query facade directly, uses MCP-specific DTOs, and advertises
a closed catalogue of ten organisation-query tools. Write operations, generic query access,
application roles, and administrator status remain permanently outside the MCP boundary. Compare
this with a separate MCP service and a generic database or CRUD interface.

Original decision date: 2026-11-15.

### ADR-0010: Authenticate MCP clients with installation-issued opaque bearer credentials

Record that MCP authentication is independent of browser OIDC and sessions. Each client receives a
separate high-entropy opaque token representing the same installation-wide read authority; only a
digest and non-secret client identity are configured, and credentials remain independently
attributable and revocable. Require HTTPS except for loopback development. Compare this with an
external OAuth authorization server and an authentication gateway.

Original decision date: 2026-11-15.

## Advice and attribution

James remains the decision owner. Codex participated in the design dialogue, recommended the
selected split and security boundaries, implemented the approved prototype with subagents, and will
draft the retrospective records from the approved design and verified implementation. The ADRs must
describe that contribution without transferring accountability or claiming unrecorded third-party
advice.

## Verification

- Confirm ADR numbers and filenames are unique and sequential.
- Confirm each ADR uses the established metadata and section order.
- Confirm every relative supporting-material link resolves to an existing file.
- Confirm the accepted-decision index contains ADR-0009 and ADR-0010 with the original decision
  date.
- Confirm only the two ADRs, the ADR index, this design, and its implementation plan changed.

