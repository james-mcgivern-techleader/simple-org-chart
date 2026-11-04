# OIDC Authentication Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add confidential OIDC browser login, session-backed API security, local user provisioning and roles, and a reproducible dev-oidc-toolkit environment to the existing Spring Boot and React application.

**Architecture:** Spring Boot acts as the OIDC client/BFF and keeps all OIDC tokens server-side. A decorated OIDC user service provisions one local `User` and one `UserIdentity` before creating the HTTP session; React consumes only `/api/session`, CSRF state, and the session cookie. PostgreSQL owns identity and email uniqueness, while current local `UserRole` values are consulted for write authorization.

**Tech Stack:** Java 25, Spring Boot 4.1.1, Spring Security 7.1, Spring MVC, Spring Data JPA, Flyway, PostgreSQL 17, Testcontainers, React 19, React Router 7, Material UI 9, Vitest, Docker Compose, dev-oidc-toolkit 0.7.0.

**Spec:** `docs/superpowers/specs/2026-10-18-oidc-authentication-design.md`

## Global Constraints

- Spring Boot is a confidential OIDC client/BFF for the built-in browser frontend; do not add bearer-token resource-server support.
- React never receives or stores OIDC access tokens, ID tokens, refresh tokens, or the client secret.
- `UserRole` contains exactly `USER` and `ADMIN`; JPA persists enum names as strings, never ordinals.
- Every local user has `USER`; `ADMIN` is application-managed and is never synchronized from OIDC.
- Login synchronizes email only; it never overwrites full name, roles, job role, manager, or team.
- One `User` links to exactly one `UserIdentity`, identified uniquely by `(issuer, subject)`.
- Rewrite `V1__create_users.sql` as the final initial schema; do not add an upgrade migration or preserve existing database contents.
- Unsafe session-authenticated requests remain CSRF protected.
- OIDC settings are environment-backed and provider-neutral; dev-oidc-toolkit is local-development/test infrastructure only.
- Keep API failures JSON-based: unauthenticated is `401`, insufficient local authority is `403`, and neither may redirect to HTML.

## Review Focus

- An unlinked email match that already belongs to a different `UserIdentity` must reject linking rather than hijack or merge the account; Task 2 pins this with `rejectsEmailMatchAlreadyLinkedToAnotherIdentity`.
- A linked identity changing its email to one owned by another user must preserve both records and fail login; Task 2 pins this with `rejectsSynchronizedEmailOwnedByAnotherUser`.
- Blank, malformed, duplicate, or whitespace-padded bootstrap administrator email configuration must either normalize deterministically or fail startup; Task 3 pins this with `validatesAndNormalizesBootstrapAdministratorEmails`.
- User mutations containing no `USER`, a duplicate role, or an unknown role must return `400` without modifying persistence; Task 1 pins these cases in controller and component tests.
- An anonymous API call must receive JSON `401`, while an anonymous HTML navigation may reach the landing page or start interactive login; Task 3 pins both content-negotiation paths in `SecurityComponentTests`.

---

### Task 1: Replace the job-title field and add local application roles

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/user/UserRole.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/User.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserCommand.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserRequest.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserService.java`
- Modify: `src/main/resources/db/migration/V1__create_users.sql`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserServiceTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserRepositoryTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserApiComponentTests.java`

**Interfaces:**
- Consumes: Existing user CRUD service, controller, JPA entity, and empty-database Flyway setup.
- Produces: `enum UserRole { USER, ADMIN }`; `User.create(String, EmailAddress, UUID, UUID, String, Set<UserRole>)`; `User.replaceDetails(String, EmailAddress, UUID, UUID, String, Set<UserRole>)`; `User.hasRole(UserRole)`; `UserRequest.roles()` as `List<UserRole>` so duplicate JSON values remain detectable; `UserCommand.roles()` as `Set<UserRole>`; and responses exposing `jobRole` plus a deterministic role array.

- [ ] **Step 1: Rewrite service and domain tests for `jobRole` and enum roles**

Update `UserServiceTests` so creation and replacement assert nullable `jobRole`, `Set.of(USER)` or `Set.of(USER, ADMIN)`, UUID preservation, and email normalization. Add `rejectsRolesWithoutUser` and `copiesRoleInputDefensively`; both must assert that invalid or subsequently mutated caller collections cannot violate the entity invariant.

- [ ] **Step 2: Run the domain tests and verify the old model fails**

Run: `./mvnw -Dtest=UserServiceTests test`

Expected: FAIL because `UserRole`, `jobRole`, role collection signatures, and invariants do not exist.

- [ ] **Step 3: Implement the enum-backed domain model and service contract**

Create `UserRole` with `USER` and `ADMIN`. Replace `User.role` with nullable `jobRole` and an eagerly available, encapsulated `Set<UserRole>` mapped by `@ElementCollection`, `@Enumerated(EnumType.STRING)`, and collection table `app_user_role`. Require `USER`, reject null entries, return an unmodifiable copy, and sort roles when mapping to JSON. Change `UserCommand`, `UserRequest`, `UserResponse`, and `UserService` to the exact interfaces above; `UserRequest.toCommand()` checks its list for duplicates before constructing the set. The request contract rejects empty, duplicate, missing-`USER`, null, and unknown values with the existing `INVALID_REQUEST` shape.

- [ ] **Step 4: Run the domain tests and verify they pass**

Run: `./mvnw -Dtest=UserServiceTests test`

Expected: PASS.

- [ ] **Step 5: Rewrite persistence and MVC tests for the final initial schema and API contract**

Update `UserRepositoryTests`, `UserControllerTests`, and `UserApiComponentTests` to assert string enum persistence, nullable `jobRole`, deterministic `roles`, cascaded role deletion, the new seven-field response, and rejection of no-`USER`, duplicate, null, and unknown roles. Component requests use `"jobRole": null|"Senior Software Engineer"` and `"roles": ["USER"]` or `["USER", "ADMIN"]`.

- [ ] **Step 6: Run repository, controller, and component tests and verify the old schema fails**

Run: `./mvnw -Dtest='UserRepositoryTests,UserControllerTests,UserApiComponentTests' test`

Expected: FAIL because `V1` still creates `role` and has no `app_user_role` table or constraints.

- [ ] **Step 7: Rewrite `V1__create_users.sql` as the clean-install schema**

Create `app_user.job_role VARCHAR(200) NULL`; create `app_user_role(user_id UUID, role VARCHAR(32), PRIMARY KEY (user_id, role))`; add a cascading foreign key to `app_user`; and add a check constraint restricting role to `USER` or `ADMIN`. Retain the UUID primary key and case-insensitive email unique index. Do not create `V2`.

- [ ] **Step 8: Run the complete user slice and verify it passes**

Run: `./mvnw -Dtest='EmailAddressTests,UserServiceTests,UserRepositoryTests,UserControllerTests,UserApiComponentTests' test`

Expected: PASS with Testcontainers applying the rewritten `V1` to an empty PostgreSQL database.

- [ ] **Step 9: Commit the domain and schema increment**

```bash
git add src/main/java/com/jm/simpleorgchart/user src/main/resources/db/migration/V1__create_users.sql src/test/java/com/jm/simpleorgchart/user
git commit -m "feat: model local user roles"
```

### Task 2: Persist OIDC identities and provision local users transactionally

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/auth/OidcIdentity.java`
- Create: `src/main/java/com/jm/simpleorgchart/auth/UserIdentity.java`
- Create: `src/main/java/com/jm/simpleorgchart/auth/UserIdentityRepository.java`
- Create: `src/main/java/com/jm/simpleorgchart/auth/BootstrapAdminPolicy.java`
- Create: `src/main/java/com/jm/simpleorgchart/auth/AuthenticatedUserService.java`
- Create: `src/main/java/com/jm/simpleorgchart/auth/InvalidOidcIdentityException.java`
- Create: `src/main/java/com/jm/simpleorgchart/auth/IdentityLinkConflictException.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/User.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserRepository.java`
- Modify: `src/main/resources/db/migration/V1__create_users.sql`
- Create: `src/test/java/com/jm/simpleorgchart/auth/AuthenticatedUserServiceTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/auth/UserIdentityRepositoryTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/auth/AuthenticatedUserComponentTests.java`

**Interfaces:**
- Consumes: `User.create(...)`, `UserRole`, `EmailAddress`, `UserRepository`, and the final clean-install schema from Task 1.
- Produces: `record OidcIdentity(String issuer, String subject, String email, Boolean emailVerified, String name, String givenName, String familyName)`; `User AuthenticatedUserService.provision(OidcIdentity)`; `BootstrapAdminPolicy.isBootstrapAdmin(EmailAddress)`; `User.synchronizeEmail(EmailAddress)`; and one-to-one `UserIdentity` lookup by issuer and subject.

- [ ] **Step 1: Write provisioning service tests for create, link, synchronize, and preserve behavior**

In `AuthenticatedUserServiceTests`, add named tests for: creating a `USER`; creating a bootstrap `USER` plus `ADMIN`; preferring `name` and falling back to given/family name; linking an existing normalized verified email; loading by issuer/subject on later login; synchronizing email; and preserving full name, job role, manager, team, and local roles. Assert `BootstrapAdminPolicy` is consulted only while creating the identity link.

- [ ] **Step 2: Add provisioning failure tests from the review focus**

Add `rejectsMissingIssuerSubjectVerifiedEmailOrUsableName`, `rejectsEmailMatchAlreadyLinkedToAnotherIdentity`, and `rejectsSynchronizedEmailOwnedByAnotherUser`. Each test asserts no user or identity mutation is saved after failure.

- [ ] **Step 3: Run provisioning unit tests and verify they fail**

Run: `./mvnw -Dtest=AuthenticatedUserServiceTests test`

Expected: FAIL because the auth domain and provisioning service do not exist.

- [ ] **Step 4: Implement the auth domain and transactional provisioning service**

Implement the interfaces above. `AuthenticatedUserService.provision` is `@Transactional`, resolves `(issuer, subject)` before email, requires `emailVerified == true`, normalizes through `EmailAddress`, creates at most one identity link, assigns bootstrap roles only during that link, and calls `User.synchronizeEmail` only after checking `existsByEmailAndIdNot`. Preserve exception context without including complete OIDC claim maps.

- [ ] **Step 5: Run provisioning unit tests and verify they pass**

Run: `./mvnw -Dtest=AuthenticatedUserServiceTests test`

Expected: PASS.

- [ ] **Step 6: Write PostgreSQL identity and concurrency tests**

In `UserIdentityRepositoryTests`, verify string issuer/subject round trips, unique `user_id`, unique `(issuer, subject)`, and cascade on user deletion. In `AuthenticatedUserComponentTests`, run two first-login attempts for the same identity against PostgreSQL and assert exactly one user and one identity remain; the losing request may safely fail, but it must not create partial state.

- [ ] **Step 7: Run persistence tests and verify the missing identity schema fails**

Run: `./mvnw -Dtest='UserIdentityRepositoryTests,AuthenticatedUserComponentTests' test`

Expected: FAIL because `user_identity` is absent from `V1`.

- [ ] **Step 8: Add the one-to-one identity table to `V1`**

Create `user_identity` with a generated UUID primary key, `user_id UUID NOT NULL UNIQUE`, bounded non-blank `issuer` and `subject` columns, `UNIQUE (issuer, subject)`, and a cascading foreign key to `app_user`. Map `UserIdentity.user` as a required lazy one-to-one association. `UserIdentityRepository` exposes `Optional<UserIdentity> findByIssuerAndSubject(String issuer, String subject)`, `Optional<UserIdentity> findByUserId(UUID userId)`, and `boolean existsByUserId(UUID userId)`.

- [ ] **Step 9: Run all auth-domain and persistence tests**

Run: `./mvnw -Dtest='AuthenticatedUserServiceTests,UserIdentityRepositoryTests,AuthenticatedUserComponentTests,UserRepositoryTests' test`

Expected: PASS.

- [ ] **Step 10: Commit the provisioning increment**

```bash
git add src/main/java/com/jm/simpleorgchart/auth src/main/java/com/jm/simpleorgchart/user src/main/resources/db/migration/V1__create_users.sql src/test/java/com/jm/simpleorgchart/auth src/test/java/com/jm/simpleorgchart/user
git commit -m "feat: provision users from OIDC identities"
```

### Task 3: Add Spring Security OIDC login, session APIs, CSRF, and local authorization

**Files:**
- Modify: `pom.xml`
- Modify: `src/main/resources/application.properties`
- Create: `src/main/java/com/jm/simpleorgchart/auth/BootstrapAdminProperties.java`
- Create: `src/main/java/com/jm/simpleorgchart/auth/OidcClientProperties.java`
- Create: `src/main/java/com/jm/simpleorgchart/auth/LocalOidcUser.java`
- Create: `src/main/java/com/jm/simpleorgchart/auth/LocalOidcUserService.java`
- Create: `src/main/java/com/jm/simpleorgchart/auth/LocalUserAuthorization.java`
- Create: `src/main/java/com/jm/simpleorgchart/auth/SecurityConfiguration.java`
- Create: `src/main/java/com/jm/simpleorgchart/auth/SessionController.java`
- Create: `src/main/java/com/jm/simpleorgchart/auth/SessionResponse.java`
- Create: `src/main/java/com/jm/simpleorgchart/auth/CsrfController.java`
- Create: `src/main/java/com/jm/simpleorgchart/auth/CsrfResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserController.java`
- Modify: `src/test/java/com/jm/simpleorgchart/PostgresIntegrationTest.java`
- Modify: `src/test/java/com/jm/simpleorgchart/FrontendWebTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserControllerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/user/UserApiComponentTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/auth/BootstrapAdminPropertiesTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/auth/OidcClientPropertiesTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/auth/LocalOidcUserServiceTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/auth/SessionControllerTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/auth/SecurityComponentTests.java`

**Interfaces:**
- Consumes: `AuthenticatedUserService.provision(OidcIdentity)`, current `UserRepository`, and `UserRole` from Tasks 1–2.
- Produces: serializable `LocalOidcUser` with `UUID localUserId()` and delegated validated OIDC claims; `LocalUserAuthorization.hasRole(Authentication, UserRole)`; `GET /api/session`; `GET /api/csrf`; OIDC login at `/oauth2/authorization/simple-org-chart`; and CSRF-protected `POST /logout` with provider logout.

- [ ] **Step 1: Add OAuth2 client and security test dependencies**

Add `org.springframework.boot:spring-boot-starter-oauth2-client` and test-scoped `org.springframework.security:spring-security-test`. Do not add the resource-server starter or a frontend OIDC package.

- [ ] **Step 2: Write configuration and OIDC adapter tests**

`BootstrapAdminPropertiesTests.validatesAndNormalizesBootstrapAdministratorEmails` covers comma-separated trimming, case normalization, duplicate collapse, an empty setting, and startup rejection of malformed entries. `OidcClientPropertiesTests` uses a configuration-property context runner to assert that every URI is absolute HTTP(S), client ID/secret are non-blank, the redirect template contains `{registrationId}`, valid explicit endpoint configuration performs no discovery request, and missing/inconsistent values fail binding with a useful message. `LocalOidcUserServiceTests` mocks the standard `OidcUserService`, verifies the exact claim-to-`OidcIdentity` mapping, invokes provisioning once, and returns a `LocalOidcUser` carrying the resulting local ID without exposing tokens through application DTOs.

- [ ] **Step 3: Run configuration and adapter tests and verify they fail**

Run: `./mvnw -Dtest='BootstrapAdminPropertiesTests,OidcClientPropertiesTests,LocalOidcUserServiceTests' test`

Expected: FAIL because the properties, adapter, and custom principal do not exist.

- [ ] **Step 4: Implement validated properties, the OIDC adapter, and client registration**

Bind `APP_BOOTSTRAP_ADMIN_EMAILS` through `app.security.bootstrap-admin-emails`. Bind expected issuer, browser authorization URI, backchannel token/user-info/JWK URIs, end-session URI, client ID, client secret, scopes `openid,profile,email`, and redirect template through `OidcClientProperties`. Build a `ClientRegistrationRepository` programmatically so Docker can use different browser and backchannel hosts without discovery changing the expected issuer. `LocalOidcUserService.loadUser(OidcUserRequest)` delegates protocol validation first, then provisions, then returns `LocalOidcUser`.

- [ ] **Step 5: Run configuration and adapter tests and verify they pass**

Run: `./mvnw -Dtest='BootstrapAdminPropertiesTests,OidcClientPropertiesTests,LocalOidcUserServiceTests' test`

Expected: PASS.

- [ ] **Step 6: Write session, authorization, API-entry-point, and CSRF tests**

`SessionControllerTests` asserts the exact anonymous and authenticated payloads and absence of tokens/raw claims. `SecurityComponentTests` covers: public root and assets; anonymous API JSON `401`; authenticated GET access; `USER` write `403`; `ADMIN` write success with CSRF; unsafe request rejection without CSRF; immediate promotion and demotion via a database reread; missing local user denial; anonymous HTML landing behavior; safe login failure redirect; and local logout invalidation plus provider end-session redirect. Update existing MVC/component tests to use authenticated local principals and CSRF where their target endpoint requires them.

- [ ] **Step 7: Run security tests and verify they fail**

Run: `./mvnw -Dtest='SessionControllerTests,SecurityComponentTests,FrontendWebTests,UserControllerTests,UserApiComponentTests' test`

Expected: FAIL because no filter chain, local authorization, session endpoint, or CSRF endpoint exists.

- [ ] **Step 8: Implement the security filter chain and local write authorization**

Configure public static/landing, OIDC callback, login-error, `/api/session`, and `/api/csrf` routes; require authentication elsewhere; and use JSON `AuthenticationEntryPoint`/`AccessDeniedHandler` behavior for `/api/**`. Enable SPA CSRF support, secure session-cookie properties, OIDC login with `LocalOidcUserService`, and `OidcClientInitiatedLogoutSuccessHandler`. Annotate each user mutation with `@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)")`; `LocalUserAuthorization` extracts `localUserId` and queries current roles for every write.

- [ ] **Step 9: Implement session and CSRF endpoints**

`SessionController.session(Authentication)` returns `authenticated: false` anonymously or current local user ID, full name, email, and sorted roles for `LocalOidcUser`. `CsrfController.csrf(CsrfToken)` forces deferred-token creation and returns parameter name, header name, and token while Spring's SPA CSRF repository emits `XSRF-TOKEN`. Neither endpoint returns OIDC token values.

- [ ] **Step 10: Run security and regression tests**

Run: `./mvnw -Dtest='BootstrapAdminPropertiesTests,OidcClientPropertiesTests,LocalOidcUserServiceTests,SessionControllerTests,SecurityComponentTests,FrontendWebTests,UserControllerTests,UserApiComponentTests' test`

Expected: PASS; anonymous API assertions are JSON `401`, role failures are JSON `403`, and all unsafe successful mutations include CSRF.

- [ ] **Step 11: Commit the Spring Security increment**

```bash
git add pom.xml src/main/java/com/jm/simpleorgchart/auth src/main/java/com/jm/simpleorgchart/user/UserController.java src/main/resources/application.properties src/test/java/com/jm/simpleorgchart
git commit -m "feat: secure the application with OIDC sessions"
```

### Task 4: Add frontend session, login, logout, and authorization states

**Files:**
- Create: `frontend/app/auth/session.ts`
- Create: `frontend/app/auth/session-context.tsx`
- Create: `frontend/app/auth/auth-boundary.tsx`
- Create: `frontend/app/auth/login-page.tsx`
- Create: `frontend/app/auth/access-denied.tsx`
- Create: `frontend/app/auth/session.test.ts`
- Create: `frontend/app/auth/auth-boundary.test.tsx`
- Modify: `frontend/app/root.tsx`
- Modify: `frontend/app/components/app-shell.tsx`
- Modify: `frontend/app/routes/home.test.tsx`
- Modify: `frontend/vite.config.ts`

**Interfaces:**
- Consumes: anonymous/authenticated `GET /api/session`, `GET /api/csrf`, login path `/oauth2/authorization/simple-org-chart`, and form `POST /logout` from Task 3.
- Produces: `loadSession(): Promise<SessionState>`; `loadCsrf(): Promise<CsrfState>`; `SessionProvider`; `useSession()`; `AuthBoundary`; anonymous landing; authenticated shell; CSRF-protected logout form; and shared `401`/`403` state transitions.

- [ ] **Step 1: Write request-layer tests for session and CSRF behavior**

In `session.test.ts`, mock `fetch` and assert same-origin session loading, anonymous/authenticated decoding, safe failure on malformed payloads, CSRF loading, `401` conversion to anonymous state, and `403` conversion to an access-denied result without erasing the valid session. Assert no code reads or persists OIDC tokens or browser local storage.

- [ ] **Step 2: Run the request-layer tests and verify they fail**

Run from `frontend/`: `npm test -- app/auth/session.test.ts`

Expected: FAIL because the auth request module does not exist.

- [ ] **Step 3: Implement the typed session and CSRF request layer**

Define discriminated anonymous/authenticated session types, validate the small JSON boundary defensively, and centralize `401`/`403` handling. Use same-origin credentials and the CSRF endpoint; do not add token, PKCE, refresh, or provider-claim logic.

- [ ] **Step 4: Run request-layer tests and verify they pass**

Run from `frontend/`: `npm test -- app/auth/session.test.ts`

Expected: PASS.

- [ ] **Step 5: Write component tests for anonymous, loading, authenticated, denied, and logout states**

`auth-boundary.test.tsx` asserts: loading progress; public copy and **Log in** link for anonymous users; login-error copy without raw query/error details; authenticated `AppShell` with current name and roles; a logout form posting to `/logout` with the CSRF parameter; and a non-destructive access-denied view. Update `home.test.tsx` to render inside an authenticated session context rather than asserting there are no controls.

- [ ] **Step 6: Run component tests and verify they fail**

Run from `frontend/`: `npm test -- app/auth/auth-boundary.test.tsx app/routes/home.test.tsx`

Expected: FAIL because the provider, boundary, landing, and logout UI do not exist.

- [ ] **Step 7: Implement the auth boundary and integrate it at the root**

`SessionProvider` loads session and CSRF state once and exposes refresh/error transitions. `AuthBoundary` renders the public landing or authenticated `AppShell`; `AppShell` displays the current user and a real POST logout form with hidden CSRF input. Preserve the existing home content for authenticated users and safe root error behavior.

- [ ] **Step 8: Extend the Vite proxy for the complete security flow**

Proxy `/api`, `/oauth2`, `/login`, and `/logout` to `http://localhost:8080` while preserving the browser-visible host needed for the port-5173 callback. Do not add CORS configuration.

- [ ] **Step 9: Run frontend verification**

Run from `frontend/`: `npm run verify`

Expected: lint, typecheck, and all Vitest tests PASS.

- [ ] **Step 10: Commit the frontend increment**

```bash
git add frontend/app frontend/vite.config.ts
git commit -m "feat: add authenticated frontend session flow"
```

### Task 5: Add the local OIDC toolkit environment, documentation, and full verification

**Files:**
- Modify: `docker-compose.yml`
- Modify: `README.md`
- Modify: `src/main/resources/application.properties`

**Interfaces:**
- Consumes: validated environment-backed OIDC settings, callback/logout paths, and frontend proxy behavior from Tasks 3–4.
- Produces: version-pinned dev-oidc-toolkit service; packaged callback `http://localhost:8080/login/oauth2/code/simple-org-chart`; Vite callback `http://localhost:5173/login/oauth2/code/simple-org-chart`; corresponding post-logout URLs; two local users; and one bootstrap administrator.

- [ ] **Step 1: Verify the selected toolkit image and discovery contract**

Run: `docker manifest inspect ghcr.io/businesssimulations/dev-oidc-toolkit:0.7.0`

Expected: exit 0 with an image manifest. Start the image temporarily with explicit port, issuer, one user, and one client; inspect `/.well-known/openid-configuration`; record the exact authorization, token, user-info, JWK, and end-session paths in Compose/application properties. If the published tag is absent, stop and resolve the immutable release tag or digest from the official package before editing configuration; do not use `latest`.

- [ ] **Step 2: Add the toolkit service and application OIDC environment to Compose**

Add `oidc` using the verified pinned image, explicit address/port/issuer, readiness health check, two declarative users, a confidential local client secret, both callbacks, and both post-logout URLs. Keep toolkit storage in memory. Configure `app` with the public issuer/authorization URL, Compose-internal backchannel URLs, registration ID `simple-org-chart`, local client credentials, non-secure local cookie setting, and `APP_BOOTSTRAP_ADMIN_EMAILS` matching one toolkit user. Make `app` depend on healthy `db` and `oidc`.

- [ ] **Step 3: Validate Compose interpolation and service wiring**

Run: `docker compose config`

Expected: exit 0; the rendered configuration contains the pinned toolkit image, both callback origins, health dependency, explicit issuer, and no unresolved variables.

- [ ] **Step 4: Document clean installation and both local workflows**

Update `README.md` with: the mandatory database/volume wipe caused by rewriting `V1`; toolkit purpose and development-only warning; configured local identities and bootstrap administrator; login/logout behavior; packaged Compose workflow; DB+OIDC plus local Spring+Vite workflow; all OIDC/bootstrap environment variables; callback URLs; secure-cookie production requirement; role ownership; and troubleshooting for issuer, callback, CSRF, and stale volume failures.

- [ ] **Step 5: Run the complete automated suite**

Run: `./mvnw test`

Expected: all backend, PostgreSQL component, frontend lint, frontend typecheck, and frontend Vitest checks PASS.

- [ ] **Step 6: Run the packaged OIDC smoke test**

Run: `./mvnw package`, then `docker compose up`.

Expected: PostgreSQL and OIDC become healthy; the application starts; the bootstrap identity can log in, read, and mutate users; the ordinary identity can read but receives `403` on mutation; logout returns to the landing page and allows choosing another toolkit identity. Stop with `Ctrl+C`; retain or remove the fresh volume according to the README.

- [ ] **Step 7: Run the Vite OIDC smoke test**

Run PostgreSQL and OIDC with Compose, start Spring Boot locally with the documented environment, then run `npm run dev` from `frontend/`.

Expected: login callback returns through port 5173, session and CSRF requests proxy successfully, role behavior matches packaged mode, and provider logout returns to the Vite landing page.

- [ ] **Step 8: Check the final diff and commit the environment/documentation increment**

Run: `git diff --check && git status --short`

Expected: no whitespace errors or unrelated files.

```bash
git add docker-compose.yml README.md src/main/resources/application.properties
git commit -m "feat: add local OIDC development environment"
```

- [ ] **Step 9: Record final verification evidence**

Run: `git status --short && git log --oneline -8`

Expected: clean working tree and five focused implementation commits following the plan and design/specification commits.
