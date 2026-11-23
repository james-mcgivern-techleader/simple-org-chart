# ADR-0010 - Authenticate MCP clients with installation-issued opaque bearer credentials

  * Date: 2026-11-15
  * Status: ACCEPTED
  * Decision owner: James
  * Recorded retrospectively: 2026-11-22
  * Contributors: Codex (security design advice, implementation with subagents, and retrospective drafting)

## Decision

Authenticate every MCP request independently from the browser's OIDC session by requiring an
installation-issued opaque bearer token in the `Authorization` header. Treat a valid credential as
a trusted installation-wide service identity with read access to the approved MCP organisation
surface. It is not a human application user, carries no `USER` or `ADMIN` role, and is never
substituted by a browser session or cookie.

Issue a distinct high-entropy token for each MCP client installation. Configure only its SHA-256
digest, a stable non-secret client identifier, and an enabled state; do not persist or log the raw
token. Compare a presented token digest with every configured digest using constant-time comparison
before selecting an enabled client. Use the matched client identifier for privacy-safe audit
attribution. Disabling or removing one configured credential revokes that client without changing
the shared installation-wide read authority or any other client's credential.

Accept credentials only from one bearer header, never from URLs, cookies, tool arguments, or MCP
payload fields. Keep MCP authentication stateless, without browser or servlet authentication
sessions; MCP transport sessions never replace bearer authentication. Require HTTPS for every
non-loopback connection. Plain HTTP is permitted only for explicitly enabled development access
whose actual remote address is a genuine loopback address.

## Context

The reference ChatGPT/Codex client needs to call a read-only installation service rather than act as
one of the organisation's human users. The application already uses OIDC with a server-side browser
session, but that flow represents a person, depends on interactive login, carries local application
roles, and is protected with browser-oriented CSRF semantics. Reusing it would blur the human and
machine trust boundaries and make the MCP client dependent on session cookies and login state.

The prototype needs client-level attribution and revocation while granting every approved client the
same installation-wide organisation view. It does not need delegated user consent, per-user scopes,
an authorization server, refresh tokens, or automated client registration. The service is
permanently read-only under [ADR-0009](0009-embed-a-permanently-read-only-mcp-server-in-the-spring-application.md),
which materially limits—but does not eliminate—the impact of a credential disclosure.

For the prototype, credentials are deployment secret configuration rather than database-managed
records. Token creation, rotation, disabling, or removal is therefore an explicit operator change
followed by an application restart. A production credential-management workflow may supersede this
part of the decision if operational need justifies it.

## Options considered

### Option 1 (SELECTED): Per-client opaque bearer credentials configured by the installation

Generate a random token outside checked-in configuration, show it to the client operator once, and
configure its digest with a stable client identifier. Require the bearer token on every Streamable
HTTP request, including follow-up and asynchronous dispatches.

#### Consequences

  * Adopted because: it represents the required installation-wide machine authority without
    pretending the MCP client is a human user or application administrator.
  * Adopted because: separate credentials give each client independent attribution and revocation
    even though their data authority is identical.
  * Adopted because: digest-only configuration and comparison across all entries reduce plaintext
    secret exposure and simple credential-matching timing signals.
  * Adopted because: a stateless bearer check works with Streamable HTTP and fits the reference local
    client's documented bearer-token configuration without adding an authorization server.
  * Adopted with: real macOS ChatGPT/Codex acceptance still pending; configuration support and
    automated Java-client verification do not prove that manual client journey.
  * Adopted despite: long-lived bearer tokens do not provide automatic expiry, refresh, discovery,
    consent, or proof-of-possession; possession is sufficient to exercise the read authority.
  * Adopted despite: provisioning and rotation are manual operator tasks, and configuration changes
    require an application restart in the prototype.
  * Adopted despite: a disclosed token remains usable until its credential is disabled, removed, or
    rotated, so TLS, secret handling, log redaction, and per-client revocation remain essential.

### Option 2: Use an external OAuth authorization server

Make the Spring application an OAuth resource server and obtain short-lived access tokens through a
standardized machine or delegated flow.

#### Consequences

  * Deferred because: the reference client's ordinary custom integration flow is oriented toward
    interactive user authorization, while this service requires one installation-wide machine
    identity rather than delegated human access.
  * Deferred because: an issuer, discovery metadata, client registration, scope design, token
    validation, and refresh lifecycle add disproportionate deployment and acceptance work for the
    read-only prototype.
  * Deferred despite: short-lived tokens, standardized discovery, and centralized client lifecycle
    would be stronger production-operability properties.
  * Reconsider if: production deployment requires automated credential lifecycle, standardized
    federation, centrally governed machine identities, or materially shorter compromise windows.

### Option 3: Delegate authentication to a gateway or reverse proxy

Put an identity-aware proxy in front of `/mcp` and trust identity headers or another internal
assertion at the Spring boundary.

#### Consequences

  * Rejected because: a critical security boundary would move into deployment-specific proxy
    configuration and become harder to verify consistently with the application.
  * Rejected because: the prototype would still need a secure, authenticated identity hand-off from
    the gateway and protection against direct access to the application.
  * Rejected despite: an organisation with an established gateway could centralize token issuance,
    rotation, rate limiting, and audit policy there.

### Option 4: Reuse browser OIDC sessions or application-user tokens

Authenticate MCP as a logged-in user and derive organisation access from that person's session or
roles.

#### Consequences

  * Rejected because: it changes the requested installation-wide service into delegated per-user
    access and couples availability to interactive login and session state.
  * Rejected because: it risks importing browser cookies, CSRF behaviour, local roles, and
    administrator semantics into a machine endpoint that deliberately exposes none of them.
  * Rejected despite: it could reuse the existing identity provider and support person-specific
    authorization if the product later required it.

## Advice

During the MCP design dialogue, Codex advised using separate opaque bearer credentials as the
smallest self-contained authentication model for a permanently read-only installation service and
explained the compromise window and manual rotation cost of long-lived bearer tokens. James chose a
trusted installation-wide identity, accepted the bearer-token trade-off for the prototype, and
required HTTPS transport with loopback-only local HTTP. Codex and its subagents subsequently
implemented and verified the selected boundary.

## Supporting material

  * [Embedded read-only MCP decision](0009-embed-a-permanently-read-only-mcp-server-in-the-spring-application.md)
  * [Browser OIDC and server-side session decision](0002-use-oidc-with-a-server-side-session.md)
  * [Read-only MCP prototype design](../superpowers/specs/2026-11-15-read-only-mcp-prototype-design.md)
  * [Read-only MCP operator guide and acceptance status](../../README.md#read-only-mcp-prototype)
  * [MCP security configuration](../../src/main/java/com/jm/simpleorgchart/mcp/McpSecurityConfiguration.java)
  * [Bearer authentication filter](../../src/main/java/com/jm/simpleorgchart/mcp/McpBearerAuthenticationFilter.java)
  * [Credential registry](../../src/main/java/com/jm/simpleorgchart/mcp/McpCredentialRegistry.java)
  * [MCP security component verification](../../src/test/java/com/jm/simpleorgchart/mcp/McpSecurityComponentTests.java)
