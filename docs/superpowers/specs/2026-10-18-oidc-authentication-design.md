# OIDC Authentication and Local User Provisioning Design

## Purpose

Secure the built-in React frontend and Spring Boot API with OpenID Connect while preserving the application's single-origin deployment model. Spring Boot will act as a confidential OIDC client and backend-for-frontend (BFF): it will perform the authorization-code exchange, retain tokens server-side, establish an application session, provision the authenticated person in PostgreSQL, and enforce local application roles. React will use only the Spring session and will never receive OIDC tokens or the client secret.

Local development and testing will use [dev-oidc-toolkit](https://github.com/BusinessSimulations/dev-oidc-toolkit) as a disposable authorization server. Runtime OIDC settings remain provider-neutral so a production provider can be supplied later without provider-specific application code.

Success means:

- unauthenticated visitors can reach a public landing page and start login;
- successful OIDC login always produces or links exactly one local `User` before a session is established;
- every authenticated user receives read-only application access;
- locally assigned `ADMIN` users can mutate users;
- email changes from the identity provider are synchronized without overwriting application-managed profile fields or roles;
- logout ends both the application and provider sessions;
- packaged and hot-reload local development flows work against the toolkit; and
- authentication, provisioning, authorization, CSRF, persistence, and frontend states have automated coverage appropriate to their boundaries.

## Scope and architectural role

Spring Boot is an OIDC client/BFF for the built-in browser frontend. It is not a bearer-token resource server in this increment. The API is protected by the Spring Security session created through OIDC login.

This is the smallest coherent model because the frontend and API already ship from one application and no mobile, third-party, or other API client is anticipated. Bearer-token support can be introduced separately if that constraint changes.

The principal components are:

- `SecurityConfiguration`, which owns route policy, OIDC login and logout, session behavior, CSRF, and API-specific authentication errors;
- a decorated Spring Security `OidcUserService`, which receives a fully validated OIDC identity and invokes application provisioning before authentication succeeds;
- `AuthenticatedUserService`, which transactionally links, creates, and synchronizes the local user;
- `UserIdentity`, which records the durable association between one OIDC identity and one local `User`;
- `UserService`, which continues to own application-managed user operations;
- local-role authorization, which reads current application roles for write requests; and
- `/api/session`, which exposes a frontend-safe view of the current session and local user.

## Authentication flow

1. An unauthenticated visitor opens the SPA and sees a public landing page with a **Log in** action.
2. The action navigates to Spring Security's authorization endpoint.
3. Spring Boot redirects the browser to the configured OIDC authorization server.
4. The provider authenticates the user and returns an authorization code to Spring Boot's registered callback.
5. Spring Security exchanges the code server-side and validates the protocol response, issuer, signature, nonce, and OIDC identity.
6. The decorated OIDC user service passes the validated issuer, subject, email, verification state, and name claims to `AuthenticatedUserService`.
7. `AuthenticatedUserService` resolves or creates the local `User` and `UserIdentity` in one transaction.
8. Only after that transaction succeeds does Spring Security establish the authenticated session and redirect to the application.
9. React loads `/api/session` to obtain the current local user and render the authenticated application.

Any validation or provisioning failure fails authentication. The application must never establish a usable session without a corresponding local user.

## Domain model

### User

`User` will contain:

- immutable `UUID id`;
- application-managed `String fullName`;
- `EmailAddress email`, synchronized from OIDC after linking;
- nullable application-managed `UUID managerId`;
- nullable application-managed `UUID teamId`;
- nullable application-managed `String jobRole`; and
- a non-empty set of local `UserRole` values.

The existing singular `role` property represented a job title. It is replaced by nullable `jobRole`. Application permissions use a separate enum:

```java
public enum UserRole {
    USER,
    ADMIN
}
```

Roles are stored by enum name as strings, never as ordinals. The domain uses set semantics to prevent duplicates; JSON responses expose roles as a deterministic array. Every user must have `USER`. Administrators normally have both `USER` and `ADMIN`.

OIDC is not authoritative for application roles. Login never creates, removes, or synchronizes a user's local roles after the initial identity link.

### UserIdentity

`UserIdentity` records one durable external identity for one local user:

- immutable generated identifier;
- required, unique `userId` foreign key;
- required `issuer`;
- required `subject`; and
- a unique constraint over `(issuer, subject)`.

Both `userId` and `(issuer, subject)` are unique, enforcing a one-to-one relationship. Multiple providers and multiple identities per user are deliberately unsupported. Deleting a user cascades to their identity and role records. If the provider identity remains active, a later login provisions a fresh user as agreed; deleting the org-chart record is not an access-revocation mechanism.

## Initial database schema

The product has no data-upgrade requirement for this change. Existing development data will be wiped before installation. `V1__create_users.sql` will therefore be rewritten to create the final schema directly rather than adding a second Flyway migration.

The initial schema will create:

- `app_user`, with nullable `job_role` instead of `role`;
- `app_user_role`, keyed by `(user_id, role)` and cascading on user deletion;
- `user_identity`, with unique `user_id`, unique `(issuer, subject)`, and cascading deletion; and
- the existing case-insensitive unique email constraint.

Database constraints remain authoritative for identity, email, and role uniqueness. Application validation restricts role values to the `UserRole` enum. The README will state that existing PostgreSQL data or the Compose volume must be removed before running this incompatible initial-schema revision.

## Provisioning and synchronization

`AuthenticatedUserService` is the transaction boundary for login provisioning. It follows this order:

1. Look up `UserIdentity` by the exact validated `(issuer, subject)` pair.
2. If found, load its user and synchronize the email only.
3. If not found, normalize the trusted OIDC email and look up an existing user by email.
4. If a user exists and has no identity, create the one-to-one identity link.
5. If no user exists, create a user from the OIDC name and email, with nullable organization fields and `jobRole`.
6. When creating the identity link, assign `USER`; also assign `ADMIN` when the normalized email is in the configured bootstrap administrator set.
7. Persist the user and identity atomically and return a principal containing the local user ID.

An existing `(issuer, subject)` link always wins over email matching. Email matching is permitted only during the first identity link and only for an email claim the configured provider attests as verified. A first-time email match to a user that already has another identity is rejected rather than merged or reassigned.

Synchronization ownership is explicit:

- `email` is synchronized on every successful login;
- `fullName` is copied from OIDC only when creating a new user;
- `roles`, `jobRole`, `managerId`, and `teamId` are never changed by login; and
- administrators may edit application-managed fields through the user API.

For a newly created user, the service uses the OIDC `name` claim when usable, falling back to a non-blank combination of `given_name` and `family_name`. Initial provisioning fails if issuer, subject, verified email, or a usable name is unavailable. A synchronized email that conflicts with a different local user is rejected; it does not silently merge accounts.

Concurrent first-login attempts rely on database uniqueness as the final arbiter. Constraint failures are reconciled only when the winning committed record represents the same safe identity association; otherwise authentication fails with preserved diagnostic context.

## Bootstrap administrators

`APP_BOOTSTRAP_ADMIN_EMAILS` supplies a comma-separated set of normalized email addresses. Configuration parsing validates every value at startup and does not log the complete list.

The bootstrap rule runs only when the first `UserIdentity` link is created, including when linking to an existing unlinked user. A match assigns `USER` and `ADMIN`; a non-match assigns `USER`. Subsequent logins do not reapply the bootstrap configuration, so local administrators retain full control of roles after the account is linked. Changing or removing the environment setting does not silently grant or revoke established roles.

The supplied local Compose configuration includes one toolkit user in the bootstrap set. A deployment that omits the setting remains valid but initially has no administrator and therefore no write capability.

## Authorization and API behavior

Route policy is:

- public: the SPA landing page and static assets, OIDC authorization and callback endpoints, login failure handling, and `/api/session`;
- authenticated: application screens, `GET /api/users`, and `GET /api/users/{id}`; and
- local `ADMIN`: `POST`, `PUT`, and `DELETE` under `/api/users`.

Authentication alone grants read-only access and results in a local `USER` role. Missing or unrecognized OIDC roles have no effect because OIDC roles are ignored.

Write authorization consults the current local user record using the local user ID embedded in the authenticated principal. It does not rely solely on authorities snapshotted when the session was created. Administrator promotion and demotion therefore take effect immediately. A missing or deleted local user fails authorization safely.

The user create and replace contracts change from singular `role` to nullable `jobRole` plus enum-backed `roles`. Only an administrator can call those mutations. Requests must include `USER`, cannot contain duplicates or unsupported values, and may additionally contain `ADMIN`. Responses expose both `jobRole` and roles. An administrator may change the email of a linked user, but the provider's email replaces it at that user's next successful login.

`GET /api/session` is callable anonymously. Its authenticated form contains only frontend-safe application data:

```json
{
  "authenticated": true,
  "user": {
    "id": "019...",
    "fullName": "Ada Lovelace",
    "email": "ada@example.com",
    "roles": ["USER"]
  }
}
```

Its anonymous form is:

```json
{
  "authenticated": false
}
```

It never exposes access tokens, ID tokens, client secrets, or raw OIDC claims.

Unauthenticated `/api/**` access returns `401 Unauthorized`; authenticated access without sufficient local permission returns `403 Forbidden`. API failures use JSON error responses and never redirect to the provider or SPA HTML. Interactive login failures return to the public landing page with a non-sensitive error indicator.

## Session, CSRF, and logout

Spring Security owns session fixation protection and session invalidation. The session cookie is HTTP-only and `SameSite=Lax`; secure-cookie enforcement is enabled outside explicitly configured local HTTP development. Session timeout remains externally configurable, with the Spring default used unless configuration overrides it.

CSRF protection remains enabled for all unsafe session-authenticated requests. The SPA obtains a CSRF token through a small endpoint or Spring Security's SPA integration, receives the conventional readable `XSRF-TOKEN` cookie, and returns the value in `X-XSRF-TOKEN`. Authentication success and logout must refresh or clear CSRF state correctly before the next unsafe request.

Logout is a CSRF-protected `POST`. It invalidates the local session, clears relevant cookies, invokes OIDC client-initiated logout when advertised by the provider, and returns the browser to the public landing page. The local toolkit client registers the landing page as an allowed post-logout redirect so a user can subsequently select a different toolkit identity.

## Frontend behavior

React gains explicit anonymous, loading, authenticated, and authentication-error states:

- anonymous users see a small public landing page with **Log in**;
- the login action performs browser navigation to Spring's OIDC authorization endpoint;
- authenticated users see the existing application shell populated from `/api/session`;
- the shell provides **Log out** using a CSRF-protected form or request;
- `401` responses transition the UI back to the anonymous state; and
- `403` responses show an access-denied state without discarding the valid session.

A shared frontend request helper handles same-origin credentials, CSRF headers for unsafe methods, and consistent `401`/`403` interpretation. It does not implement token storage, token refresh, PKCE, or OIDC claim parsing.

## Provider-neutral configuration

Runtime configuration supplies:

- the expected issuer;
- browser-facing authorization endpoint;
- server-side token, user-info, and JWK endpoints where separate backchannel routing is required;
- client ID and client secret;
- redirect and post-logout base URLs;
- bootstrap administrator emails; and
- cookie security and session settings.

Separating browser-facing and backchannel endpoints is necessary for Docker Compose: the browser reaches the provider through a published localhost port, whereas the application container reaches it by its Compose service name. Tokens and discovery metadata must still use the single explicitly configured issuer. Configuration validation fails startup for incomplete or internally inconsistent OIDC settings.

No production identity provider, credentials, or provider-specific claim extensions are part of this change.

## dev-oidc-toolkit local environment

Docker Compose adds a version-pinned `ghcr.io/businesssimulations/dev-oidc-toolkit` service with:

- an explicit issuer and listen port;
- health checks using `/healthz/live` and `/healthz/ready`;
- at least two declaratively configured test users;
- a confidential client and clearly local-only secret;
- callback URLs for the packaged application and Vite workflow;
- post-logout URLs for both workflows; and
- in-memory persistence, because all required users and clients are declarative.

The application service waits for the database and provider readiness checks. The implementation will verify the exact endpoint paths and a stable published image tag against the selected toolkit release rather than assuming undocumented values.

The two supported development workflows are:

1. package the application and run the application, PostgreSQL, and toolkit through Compose; and
2. run PostgreSQL and the toolkit in Compose, Spring Boot locally, and the React development server locally.

For the hot-reload workflow, Vite proxies `/api`, `/oauth2`, `/login`, and `/logout` to Spring Boot. Callback and logout URLs preserve the browser-visible Vite origin while Spring handles the requests behind the proxy. Cookies remain same-site and no CORS policy is needed.

The README documents provider startup, both workflows, configured local identities, which identity bootstraps as administrator, login/logout behavior, required callback URLs, environment variables, troubleshooting, and the mandatory database/volume reset caused by rewriting `V1`.

## Failure handling and diagnostics

Failures are categorized and handled deliberately:

- invalid OIDC response, signature, issuer, state, or nonce: reject authentication;
- unavailable provider or backchannel endpoint: reject login and show a generic retryable error;
- missing or invalid required identity claims: reject initial provisioning;
- unsafe identity/email collision: roll back and reject login;
- unavailable database or failed transaction: do not create a session;
- unauthenticated API request: return JSON `401`;
- insufficient local role: return JSON `403`; and
- missing local user for an otherwise valid session: deny access and require a fresh login rather than recreating during an arbitrary API request.

Structured logs distinguish protocol, claim-validation, linking, provisioning, and persistence failures. They may include a generated correlation identifier and local user ID when available, but must not include tokens, client secrets, complete claim sets, or bootstrap email configuration. Normal successful logins do not log unnecessary personal data.

## Testing and verification

Implementation follows test-driven development and extends the existing PostgreSQL-based test approach.

Domain and service tests cover:

- enum-backed role validation and non-empty `USER` invariant;
- new-user provisioning with nullable job and organization fields;
- bootstrap administrator assignment;
- existing unlinked-user matching by verified normalized email;
- durable lookup by issuer and subject after linking;
- email synchronization;
- preservation of full name, local roles, job role, manager, and team during login;
- one-time bootstrap behavior after local role changes;
- missing claims and unsafe collision rejection; and
- concurrent first-login behavior and database uniqueness.

Security and MVC tests cover:

- public landing and session-status access;
- anonymous JSON `401` responses for protected APIs;
- authenticated read access;
- `USER` write denial;
- `ADMIN` write access;
- immediate effect of local role changes;
- CSRF rejection and acceptance for unsafe requests;
- safe login failure behavior;
- session response data minimization; and
- local plus provider logout redirection.

Persistence/component tests use Testcontainers PostgreSQL and the rewritten `V1` migration to verify the final empty-database schema, string enum persistence, foreign keys, cascades, and uniqueness constraints. There is no upgrade-path test because the database is intentionally reset.

Frontend tests cover anonymous, loading, authenticated, login-error, `401`, `403`, login, and logout behavior plus CSRF header handling. Existing frontend verification remains part of Maven's test lifecycle.

The real toolkit flow receives documented smoke verification in both packaged and Vite modes. Automated browser orchestration of the external toolkit is deferred; application behavior is automated using Spring Security test support and deterministic PostgreSQL integration tests.

## Dependencies and change safety

The implementation adds the Spring Boot OAuth2 client and Spring Security test capabilities required for OIDC login and security tests. It does not add a browser OIDC library, resource-server dependency, distributed-session technology, or a second authorization server.

The REST contract change from `role` to `jobRole` and `roles` is intentionally breaking. The built-in frontend is the only anticipated client, and the database is intentionally rebuilt. This constraint must be recorded in the README and commit history.

## Deferred work

The following are explicitly outside this increment:

- bearer-token resource-server support;
- mobile, third-party, or machine API clients;
- self-service editing of selected profile fields;
- multiple identity providers or identities per user;
- application-level account disabling or login revocation;
- last-administrator protection or an administrator recovery workflow;
- persistent or distributed HTTP sessions;
- production identity-provider setup;
- provider-driven application roles;
- automated end-to-end browser testing of the external toolkit; and
- preserving or migrating existing database contents.

## Current v1 disposition

The deferred-work list above records the boundary of the original authentication increment. Later work added self-service profile editing and transactional last-administrator protection. As of 2026-11-04, the following decisions clarify the remaining authentication and recovery scope; the current operational contract is documented in the README under **Authentication scope and recovery**.

| Topic | V1 disposition |
| --- | --- |
| Account disabling and login revocation | The configured identity provider owns account eligibility. The application has no local disabled flag. Provider disablement prevents future authentication but does not immediately invalidate an existing application `JSESSIONID`; v1 has no back-channel logout listener, central session registry, or administrator session-revocation endpoint. |
| Multiple identity providers or identities per user | Intentionally excluded from v1. One provider is configured at a time and each local user has at most one stored OIDC identity link. Administrator-created and imported users may have none until their first successful login establishes the link. Provider-neutral settings support choosing the deployment's provider, not simultaneous providers. |
| Persistent or distributed HTTP sessions | Deferred to v2 only if multi-instance deployment, failover, rolling upgrades, or observed session-loss costs justify it. V1 uses ordinary in-memory servlet sessions. |
| Production identity-provider setup | Still required deployment work. Operators must register and configure the confidential client, callbacks, logout redirect, credentials, endpoints, scopes, claims, and provider-side access policies. |
| Automated browser E2E coverage of real OIDC flows | Intentionally omitted for v1 as disproportionate to the current single-provider deployment. Deterministic application-boundary automation remains mandatory, with documented packaged and Vite smoke verification against the configured provider. |
| Administrator recovery | V1 uses explicit, operator-controlled database intervention when no usable administrator can authenticate. There is no automatic promotion or public recovery endpoint. Recovery must validate the intended user and identity link, restore `ADMIN`, record the intervention through the deployment's audit process, and verify login afterwards. |

The [Retain an Administrator Design](2026-10-26-retain-an-administrator-design.md) prevents supported application writes from removing the final administrator. Break-glass recovery covers failures outside that boundary, including loss of the sole administrator's provider identity, changed issuer or subject values, damaged identity-link data, or unsupported direct database changes.
