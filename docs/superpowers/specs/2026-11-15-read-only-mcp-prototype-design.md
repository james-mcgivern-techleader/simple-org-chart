# Read-only MCP prototype design

## Current disposition

As of 2026-11-20, the automated implementation and focused verification are complete: the ten tools run through the official Java MCP client, retain the read-only/security boundaries, and pass the 10,000-person query/payload checks. **Real macOS ChatGPT/Codex acceptance is pending. This design is not yet fully implemented/accepted against its success criteria.** Follow the root [operator guide and manual checklist](../../../README.md#read-only-mcp-prototype); record an actual client/version/date and results before changing this disposition. Official Java-client tests and CLI configuration help are evidence of server/configuration support, not evidence that the reference desktop session passed.

Scale verification uses bulk PostgreSQL fixtures, bounded keyset pages and a single recursive query for a 1,000-person chain. Plans and byte counts are regenerated under `target/mcp-scale/`. Leading-wildcard name/email discovery can scan all 10,000 rows; selective team discovery scans the team catalogue and uses the team membership index. No search extension or timing threshold was added. Maximum-length ASCII, supplementary Unicode, three-byte BMP and backslash fixtures fit the planned wire budgets after compacting the fact-equivalent text fallback into a column-described CSV table; structured results and every field/cursor remain intact. The measurements use application UTF-16 limits and valid ASCII emails. They are representative evidence, not a mathematical bound for all accepted control-character strings. Production adoption must constrain display characters or revisit these budgets; direct SQL data exceeding application validation is also outside this evidence. See the root [scale diagnostics](../../../README.md#repeatable-scale-diagnostics).

## Intent

Prove that a remote AI assistant can answer simple chat questions about an installation's organisation structure by calling a small, explicit set of read-only tools. The MCP server lives inside the existing Spring Boot application, uses the application's query services and database, and is deployed with the application rather than as a separate service.

The assistant interprets natural language and chooses tools. The MCP server supplies structured organisational facts; it does not implement a chat interface or natural-language interpretation itself.

## Goals

- Expose a standards-compliant MCP endpoint over HTTPS using Streamable HTTP.
- Support name, email, and team-based people discovery; exact person lookup; direct-report and management-chain queries; team membership and size queries; and job-role catalogue listing.
- Make tool schemas narrow and predictable enough for an assistant to combine them reliably.
- Authenticate every MCP request as a trusted installation-wide service identity using a revocable opaque bearer token.
- Keep individual MCP clients independently identifiable, revocable, and auditable even though they share the same installation-wide data access.
- Reuse existing read models and query services where their semantics match, while keeping MCP contracts independent from browser API response contracts.
- Return all approved organisational fields while never exposing application roles or administrator status.
- Produce enough evidence to decide whether simple chat queries against the organisation structure are useful and reliable.

## Non-goals and anti-goals

- Never expose create, update, delete, import, setup, administrative, or other mutating MCP tools. Write support is a permanent non-goal, not deferred scope.
- Do not expose generic CRUD, database, repository, or arbitrary-query tools.
- Do not expose MCP resources, prompts, sampling, elicitation, tasks, or interactive MCP Apps in the prototype.
- Do not expose the entire organisation as a bulk resource.
- Do not add a chat user interface to Simple Org Chart.
- Do not treat the MCP service identity as an application user or inherit a human user's `USER` or `ADMIN` role.
- Do not reuse the browser session cookie and CSRF flow for MCP authentication.
- Do not add OAuth discovery, authorization-code, client-credentials, refresh-token, or consent flows to the prototype.
- Do not put tool arguments, results, names, emails, search terms, or other employee data into ordinary logs or MCP audit events.

## Existing application context

The application already has read operations for people, teams, job roles, direct reports, team sizes, and org-chart traversal. Existing person search performs case-insensitive substring matching against full name. The organisation model supports incomplete profiles, so team, job role, manager, and supplier can be absent. Existing org-chart reads include those people. Initial application setup already gates human access to organisation reads.

MCP-facing DTOs remain separate from `UserResponse`, `UserSearchResponse`, and `OrgChartResponse`. In particular, the existing org-chart response contains application roles and must not be serialized from MCP tools.

## Selected approach

Add a dedicated MCP adapter and read-only query facade inside the current Spring Boot application. Serve it from a canonical `/mcp` resource using Streamable HTTP. The adapter calls application query services directly; it does not loop back through the application's REST controllers.

Protect the complete MCP endpoint with installation-issued opaque bearer tokens. Each token is generated from a cryptographically secure random source with enough entropy to resist offline guessing, is shown to the operator only at creation, and is never persisted in plaintext by the application. The application stores or receives only a one-way token digest, compares presented credentials in constant time, and associates each digest with a stable non-secret client identifier and enabled or revoked state.

Each registered MCP client has its own token and revocation lifecycle. All accepted clients receive the same installation-wide read authority. The matched credential record identifies the calling client for audit purposes; a request never supplies that identity as a tool argument. Missing, malformed, unknown, disabled, or revoked tokens are rejected before MCP dispatch with an HTTP `401` bearer challenge. Tokens are accepted only from the `Authorization: Bearer` header, never from URLs, cookies, or tool arguments.

For the prototype, the credential registry is supplied through deployment secret configuration rather than a new database table or administrator UI. Each entry contains the public client identifier and token digest. Adding, rotating, disabling, or removing a credential is an operator configuration change and application restart. A later production design may add a durable credential-management workflow, but that is outside this prototype.

HTTPS is mandatory outside the local machine. Local development and acceptance testing may use plain HTTP only on a loopback address. The existing browser OIDC login and CSRF flow remain unchanged and do not authenticate MCP requests.

The MCP layer exposes only a purpose-built query facade and MCP DTOs. The facade is transactionally read-only and has no methods for mutation. MCP tool declarations advertise read-only, non-destructive, idempotent, closed-world behaviour where supported. This structural separation is the primary safeguard against accidentally adding write behaviour later.

## Approaches considered

1. **Installation-issued opaque bearer tokens — selected.** This is the smallest self-contained model for a permanently read-only installation identity. It works with the reference ChatGPT desktop/Codex client, keeps clients independently attributable and revocable, and avoids building an authorization server. It trades automatic OAuth discovery and refresh for explicit secret provisioning and rotation.
2. **External OAuth authorization server with Spring as the resource server — deferred.** This offers stronger standardized discovery and automated short-lived credential lifecycle, but ChatGPT's ordinary custom-plugin OAuth path is user-oriented authorization-code plus PKCE rather than the installation-wide machine identity required here. The additional local issuer and client setup is not justified for this prototype.
3. **Authentication gateway — rejected.** A reverse proxy or identity-aware gateway could authenticate clients, but it would move a critical security boundary into deployment configuration and make the prototype less self-contained and harder to verify consistently.

## MCP capability surface

The prototype advertises exactly these ten tools. Tool names are stable snake-case identifiers.

### `search_people_by_name`

Inputs:

- `query`: required string, 3 to 200 characters, not blank, with no leading whitespace.
- `limit`: optional integer; defaults to 25 and cannot exceed 100.
- `cursor`: optional opaque continuation cursor.

Behaviour:

- Performs case-insensitive substring matching against full name.
- Treats SQL wildcard characters as literal search characters.
- Returns a paginated person result.

### `search_people_by_email`

Inputs and pagination are the same as `search_people_by_name`.

Behaviour:

- Performs case-insensitive substring matching against normalized email address.
- This is discovery, not exact lookup; `get_person_by_email` provides exact lookup.
- Treats SQL wildcard characters as literal search characters.
- Returns a paginated person result.

### `search_people_by_team`

Inputs and pagination are the same as `search_people_by_name`, with `query` referring to a team name.

Behaviour:

- Performs case-insensitive substring matching against team names.
- May match more than one team and combines the people assigned to all matching teams.
- Does not include people without a team.
- Returns each person once and includes the resolved team in every person result.
- Returns a paginated person result.

### `get_person_by_email`

Inputs:

- `email`: required complete email address.

Behaviour:

- Normalizes the email using the application's ordinary email normalization and requires an exact match after normalization.
- Returns one person or `PERSON_NOT_FOUND`.

### `get_person_by_id`

Inputs:

- `personId`: required UUID.

Behaviour:

- Requires an exact identifier match.
- Returns one person or `PERSON_NOT_FOUND`.

### `list_direct_reports`

Inputs:

- Exactly one of `personId` or `email` is required.
- `limit`: optional integer; defaults to 25 and cannot exceed 100.
- `cursor`: optional opaque continuation cursor.

Behaviour:

- Resolves the person exactly by UUID or normalized email.
- Returns immediate reports only, not all descendants.
- Returns an empty list when the person has no direct reports.
- Returns a paginated person result.

### `get_reporting_chain`

Inputs:

- Exactly one of `personId` or `email` is required.

Behaviour:

- Resolves the person exactly by UUID or normalized email.
- Returns an ordered list beginning with the requested person, followed by that person's manager and each successive manager until a person without a manager is reached.
- A top-level person produces a one-entry chain.
- Is not paginated.
- Stops with `RESULT_LIMIT_EXCEEDED` rather than returning a partial chain if the defensive maximum depth of 1,000 people would be exceeded.

### `list_team_members`

Inputs:

- Exactly one of `teamId` or `teamName` is required.
- `limit`: optional integer; defaults to 25 and cannot exceed 100.
- `cursor`: optional opaque continuation cursor.

Behaviour:

- Resolves a team exactly by UUID or by case-insensitive, whitespace-normalized team name.
- Returns a paginated person result containing everyone assigned to that team, including incomplete profiles.

### `get_team_size`

Inputs:

- Exactly one of `teamId` or `teamName` is required.

Behaviour:

- Resolves a team using the same exact rules as `list_team_members`.
- Returns the resolved team and the number of people assigned to it.
- Counts assigned people even when another profile field is incomplete.

### `list_all_job_roles`

Inputs:

- `limit`: optional integer; defaults to 25 and cannot exceed 100.
- `cursor`: optional opaque continuation cursor.

Behaviour:

- Returns the complete job-role catalogue, including roles assigned to nobody.
- Returns a paginated job-role result.

## Shared result contracts

Every successful tool result contains MCP structured content and a concise text fallback representing the same facts. The structured contracts, rather than prose parsing, are authoritative.

A person contains:

- `id`: UUID.
- `fullName`: string.
- `email`: normalized email string.
- `supplierName`: string or `null`.
- `team`: team summary or `null`.
- `jobRole`: job-role summary or `null`.
- `manager`: manager reference or `null`.
- `directReportCount`: non-negative integer.

A team summary contains `id`, `name`, and `colour`. A job-role summary contains `id` and `name`. A manager reference contains `id`, `fullName`, and `email`; it does not recursively embed another manager.

No MCP result contains application roles, `USER`/`ADMIN` flags, administrator status, authentication links, setup ownership, sessions, or import state.

Person collections use deterministic case-insensitive full-name ordering, then normalized email and UUID. Job roles use case-insensitive name ordering, then exact name and UUID. A multi-team `search_people_by_team` still uses person ordering; the team summary on each item shows which matching team produced it.

Paginated results contain `items`, `hasMore`, and `nextCursor`, where `nextCursor` is absent when no more results exist. Cursors are opaque, short-lived, tamper-evident, and bound to the tool, normalized query or resolved subject, page size, ordering, and current organisation revision. Reusing a cursor with different arguments fails with `INVALID_CURSOR`. If the organisation revision changes between pages, the cursor fails with `STALE_CURSOR` so a client restarts instead of receiving a silently inconsistent traversal. The implementation may choose the cursor encoding and reasonable expiry duration.

Organisation-bearing HTTP responses use `Cache-Control: no-store`. MCP cache metadata, where supported by the negotiated protocol version, marks results private with no reusable freshness period.

## Setup and incomplete profiles

The MCP transport can authenticate before initial application setup is complete, but every tool call then fails with `INSTALLATION_NOT_READY`. After setup completes, all people are visible to the MCP tools, including automatically provisioned or otherwise incomplete profiles. Missing supplier, team, job role, or manager values are represented explicitly as `null`; incomplete people are not silently filtered out.

## Errors

Bearer authentication failures are HTTP-level `401` failures with the appropriate bearer challenge, not successful MCP responses and not tool errors.

Expected tool failures use a safe MCP tool error with structured `code`, `message`, and `correlationId`. Stable initial codes are:

- `INVALID_ARGUMENT`
- `PERSON_NOT_FOUND`
- `TEAM_NOT_FOUND`
- `INVALID_CURSOR`
- `STALE_CURSOR`
- `INSTALLATION_NOT_READY`
- `ORGANISATION_STRUCTURE_INVALID`
- `RESULT_LIMIT_EXCEEDED`

Invalid UUIDs, invalid limits, missing required inputs, and supplying both alternatives where exactly one is allowed produce `INVALID_ARGUMENT`. Reporting cycles and dangling manager references produce `ORGANISATION_STRUCTURE_INVALID` in tools that traverse the affected relationship. The reporting chain also tracks visited identifiers and enforces its maximum depth even though supported writes already prevent cycles. An unexpected failure produces a generic safe message and correlation ID without exception, SQL, configuration, token, or internal topology details.

## Audit and observability

Every tool invocation records:

- Timestamp and correlation ID.
- Matched bearer-token client identifier.
- Tool name.
- Success or stable failure category.
- Duration.
- Result count where applicable.

Audit events and ordinary application logs do not contain tool arguments, cursor values, search terms, person or team identifiers, names, email addresses, raw access tokens, token digests, or returned content. Authentication failures record a client identifier only after a credential has been matched safely. Metrics aggregate invocation counts, outcomes, and timings without employee data.

For the prototype, audit events are structured application log events and use the deployment's existing log transport, access controls, and retention. A new audit database, audit browser, and prototype-specific retention policy are non-goals. Production adoption must review whether the deployment's log controls and retention satisfy its organisational requirements.

## Local reference acceptance environment

The reference client is the macOS ChatGPT desktop/Codex MCP client using its shared local MCP configuration. It connects directly to the application's loopback Streamable HTTP endpoint and reads the raw development token through an environment-variable reference or supported local header helper; the token is not written literally into checked-in or project-scoped configuration.

The local acceptance profile uses one dedicated development client identifier and token digest supplied through environment-based secret configuration. It does not require Keycloak or another authorization server. The development token is disposable, has no production value, and is rotated if exposed. This loopback-only exception does not weaken the HTTPS requirement for any non-loopback deployment.

## Prototype success criteria

The prototype succeeds when the reference MCP client can use the endpoint and the tools, individually or in combination, to answer a representative set of simple chat questions accurately. The evaluation set covers:

- Finding people from partial names, partial emails, and partial team names.
- Fetching an exact person by email and by UUID.
- Identifying a person's immediate reports across multiple pages.
- Explaining a person's reporting chain in the specified order.
- Listing a team's members across multiple pages.
- Reporting a team's size.
- Listing assigned and unassigned job roles across multiple pages.
- Handling unknown people and teams, incomplete profiles, empty results, invalid cursors, and an installation that is not ready.

The prototype must also demonstrate that missing, malformed, unknown, disabled, and revoked tokens are rejected; browser authentication is unaffected; administrator status never appears in results; tool activity is auditable without logging employee data; and no MCP capability can mutate application state.

## Constraints and builder decisions

- Preserve the existing JDK, Spring Boot, PostgreSQL, packaging, and deployment model.
- Use a maintained Java MCP implementation compatible with the current stable MCP Streamable HTTP specification at implementation time. Dependency and protocol-version selection belong in implementation planning.
- Keep the MCP resource URL canonical and configurable for the supported external HTTPS deployment topology.
- Do not weaken the browser application's session, CSRF, OIDC, setup, or role authorization rules.
- Prefer existing query services when their semantics and query efficiency fit. Add dedicated read queries when required for email/team search, stable cursor pagination, exact email lookup, or avoiding per-result database queries.
- The plan must include database-query and payload-size analysis for the maximum supported organisation size.
- The plan must include schema-level, service-level, transport-level, authorization, non-disclosure, audit, and end-to-end MCP-client verification.

