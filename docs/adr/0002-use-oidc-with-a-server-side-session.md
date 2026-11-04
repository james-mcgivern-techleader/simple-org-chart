# ADR-0002 - Use OIDC with a server-side session

  * Date: 2026-10-18
  * Status: ACCEPTED
  * Decision owner: James
  * Recorded retrospectively: 2026-11-04
  * Contributors: Codex (retrospective drafting and source reconciliation)

## Decision

Use Spring Boot as the confidential OpenID Connect client and backend-for-frontend for the built-in
browser application. Spring performs the authorization-code exchange, retains OIDC tokens and the
client secret server-side, and authenticates the browser with an HTTP session protected by CSRF.

Link each validated `(issuer, subject)` to one local user. Use provider-verified email only when
creating the first link, synchronise email after linking, and keep application roles and organisation
profile data under local control. Authorise requests from the current local roles rather than from
provider roles or browser-held tokens.

## Context

The browser UI and API are one same-origin deployment, and no mobile, third-party, or machine API
client is required for v1. Authentication must provision or resolve exactly one durable local user
before a session becomes usable, while local administrators must retain control of application roles
and organisation data.

Giving tokens to the browser would create storage, refresh, and bearer-token handling concerns that
the current client does not need. Treating provider claims as application authorization would also
couple product permissions to a deployment-specific identity provider and make local role changes
dependent on token or session refresh.

## Options considered

### Option 1 (SELECTED): OIDC backend-for-frontend with local users and roles

Spring Security owns the OIDC protocol flow, server-side token handling, session fixation protection,
logout, and CSRF boundary. Application services atomically link or provision the local user before
authentication succeeds. Browser responses expose only frontend-safe local session data.

#### Consequences

  * Adopted because: access and ID tokens, raw claims, and the client secret never enter browser
    storage or frontend code.
  * Adopted because: same-origin cookies and CSRF protection fit the single-deployment architecture.
  * Adopted because: durable `(issuer, subject)` linkage survives provider email changes without
    silently merging identities.
  * Adopted because: local roles can change immediately and remain independent of provider-specific
    groups or role claims.
  * Adopted despite: HTTP sessions are local and are not preserved across instance loss, failover, or
    rolling replacement in v1.
  * Adopted despite: v1 deliberately supports one provider identity per local user and does not
    provide bearer-token access for other clients.

### Option 2: Give the SPA tokens and make the API a resource server

Have the browser perform or complete the OIDC flow, retain tokens, and call Spring with bearer access
tokens.

#### Consequences

  * Rejected because: it introduces browser token storage, refresh, expiry, and leakage concerns for
    a client that already shares an origin with the API.
  * Rejected because: it adds a second authorization model before any independent API consumer
    exists.
  * Rejected despite: bearer tokens would better support future mobile, machine, or separately hosted
    clients.

### Option 3: Use provider roles as application authorization

Map provider group or role claims directly to application permissions.

#### Consequences

  * Rejected because: product authorization would depend on provider-specific claims and external
    administration.
  * Rejected because: the provider should not overwrite locally managed roles, job roles, managers,
    teams, or profile state during login.
  * Rejected despite: central provider groups could simplify permission administration in an
    organisation that already governs product roles there.

## Advice

No contemporaneous advice record exists. This ADR reconstructs the accepted decision from the
approved design, current documentation, tests, and implementation; Codex did not participate in the
original decision as a recorded adviser.

## Supporting material

  * [OIDC authentication design](../superpowers/specs/2026-10-18-oidc-authentication-design.md)
  * [Authentication scope and recovery](../../README.md#authentication-scope-and-recovery)
  * [Security configuration](../../src/main/java/com/jm/simpleorgchart/auth/SecurityConfiguration.java)
  * [Authenticated-user service](../../src/main/java/com/jm/simpleorgchart/auth/AuthenticatedUserService.java)
  * [Local user authorization](../../src/main/java/com/jm/simpleorgchart/auth/LocalUserAuthorization.java)

