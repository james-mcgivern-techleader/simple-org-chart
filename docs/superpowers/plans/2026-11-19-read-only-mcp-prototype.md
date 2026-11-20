# Read-only MCP Prototype Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Embed an authenticated, permanently read-only Streamable HTTP MCP server in the Spring application so ChatGPT/Codex can answer simple organisation-structure questions through ten narrow tools.

**Architecture:** Spring AI 2.0.2 supplies the WebMVC Streamable HTTP transport at `/mcp`; a separate ordered Spring Security chain authenticates installation-issued bearer tokens before MCP dispatch. Programmatic tool specifications call a read-only MCP facade backed by PostgreSQL keyset queries, with authenticated-encrypted revision-bound cursors, MCP-only DTOs, safe structured errors, and metadata-only audit events.

**Tech Stack:** Java 25, Spring Boot 4.1.1, Spring Security, Spring Data JPA, PostgreSQL 17, Spring AI 2.0.2 MCP WebMVC starter, MCP Java SDK, JUnit 5, MockMvc, Testcontainers

**Spec:** `docs/superpowers/specs/2026-11-15-read-only-mcp-prototype-design.md`

## Global Constraints

- Expose exactly ten tools: `search_people_by_name`, `search_people_by_email`, `search_people_by_team`, `get_person_by_email`, `get_person_by_id`, `list_direct_reports`, `get_reporting_chain`, `list_team_members`, `get_team_size`, and `list_all_job_roles`.
- Keep MCP permanently read-only: no create, update, delete, import, setup, administrative, generic-query, resource, prompt, sampling, elicitation, task, or MCP App capability.
- Use canonical Streamable HTTP `/mcp`; require HTTPS outside loopback and permit plain HTTP locally only when the actual remote address is loopback.
- Authenticate only `Authorization: Bearer` credentials; use a distinct high-entropy opaque token per client, retain only a SHA-256 digest, compare in constant time, and never accept credentials in URLs, cookies, or tool inputs.
- Keep the existing browser OIDC, session, CSRF, setup, and role authorization behaviour unchanged.
- Never expose application roles, administrator status, authentication/session data, setup ownership, import state, access tokens, or token digests in MCP schemas, results, errors, or logs.
- Person pages default to 25 and allow at most 100 items; order by case-insensitive full name, normalized email, and UUID. Job roles order by case-insensitive name, exact name, and UUID.
- Bind every opaque cursor to the tool, normalized query or resolved subject, page size, ordering, expiry, and organisation revision; argument mismatch is `INVALID_CURSOR` and a revision change is `STALE_CURSOR`.
- Return structured content plus an equivalent concise text fallback; expected failures contain only `code`, `message`, and `correlationId` and use the eight stable codes in the spec.
- Every MCP organisation response is `Cache-Control: no-store`; audit only timestamp, correlation ID, matched client ID, tool, outcome, duration, and result count.
- Treat 10,000 people as the prototype's supported scale-verification target. A person page must fetch at most `limit + 1` rows without per-result queries; a reporting chain must use one recursive database query and stop atomically at 1,000 people.
- At maximum field lengths, a 100-person result must remain below a conservative 768 KiB UTF-8 payload budget and a 1,000-person reporting chain below 8 MiB; verify these bounds rather than truncating valid fields.

## Review Focus

- A browser on a hostile origin must not use a loopback MCP endpoint for DNS rebinding; cover rejection of any non-allowlisted `Origin` while allowing native clients with no `Origin` in Task 2.
- TLS terminated by a trusted reverse proxy must not be confused with an insecure public request; cover secure forwarded requests and reject spoofed forwarding when trusted-proxy handling is not enabled in Task 2.
- A cursor decoded just as the organisation revision changes must not return a mixed page; cover the second revision check after the data query in Task 5.
- Unicode case folding and literal `%`, `_`, and `!` must not change search or page-boundary semantics; cover matching and continuation without skips or duplicates in Task 4.
- A corrupt reporting graph (cycle or a missing manager reached during traversal) must fail atomically without partial people or internal identifiers; cover both cases in Task 5.

---

## File map

- `pom.xml` and `src/main/resources/application.properties`: pin Spring AI, enable only the synchronous tool capability, and keep MCP disabled unless explicitly configured.
- `src/main/java/com/jm/simpleorgchart/mcp/McpServerProperties.java`: bind and validate enablement, client digests, cursor encryption key/TTL, loopback HTTP, and allowed origins.
- `src/main/java/com/jm/simpleorgchart/mcp/McpSecurityConfiguration.java`, `McpCredentialRegistry.java`, `McpBearerAuthenticationFilter.java`, `McpTransportSecurityFilter.java`, and `McpClientPrincipal.java`: isolate MCP transport security from browser security.
- `src/main/java/com/jm/simpleorgchart/mcp/McpCursorCodec.java`, `McpPageRequest.java`, `McpCursor.java`, and `McpErrorCode.java`: validate pagination inputs and encrypt/verify opaque cursors.
- `src/main/java/com/jm/simpleorgchart/mcp/McpDirectoryRepository.java` and `McpDirectoryRepositoryImpl.java`: execute exact, keyset-paged, count, catalogue, and recursive-chain PostgreSQL reads.
- `src/main/java/com/jm/simpleorgchart/mcp/McpRepositorySlice.java` and `McpReportingChainRead.java`: carry bounded database rows plus continuation and graph-integrity state without leaking persistence entities.
- `src/main/java/com/jm/simpleorgchart/mcp/McpPersonView.java`, `McpTeamView.java`, `McpJobRoleView.java`, `McpManagerView.java`, `McpPage.java`, and `McpTeamSizeView.java`: define the closed MCP output model.
- `src/main/java/com/jm/simpleorgchart/mcp/McpDirectoryService.java` and `McpToolException.java`: enforce setup, input, resolution, revision, and graph rules in read-only transactions.
- `src/main/java/com/jm/simpleorgchart/mcp/McpToolCatalog.java`, `McpToolSchemas.java`, `McpToolResultFactory.java`, `McpToolExecutor.java`, and `McpAuditLogger.java`: register the exact tools and convert facade results into safe MCP responses and metadata-only logs.
- `src/main/resources/db/migration/V1__initialise_db.sql`: add covering order/filter indexes required by the keyset queries.
- `docker-compose.yml`, `.env.example`, and `README.md`: document disposable local credentials and ChatGPT/Codex connection without checking a raw token into the repository.

### Task 1: Add a disabled-by-default MCP runtime and validated configuration

**Files:**
- Modify: `pom.xml`
- Modify: `src/main/resources/application.properties`
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpServerProperties.java`
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpServerConfiguration.java`
- Test: `src/test/java/com/jm/simpleorgchart/mcp/McpServerPropertiesTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/mcp/McpCapabilityConfigurationTests.java`

**Interfaces:**
- Consumes: environment values `MCP_ENABLED`, `MCP_ALLOW_INSECURE_LOOPBACK`, `MCP_CURSOR_ENCRYPTION_KEY`, `MCP_CURSOR_TTL`, `MCP_ALLOWED_ORIGINS`, and indexed `APP_MCP_CLIENTS_<n>_{ID,TOKEN_DIGEST,ENABLED}` overrides.
- Produces: `McpServerProperties(boolean enabled, boolean allowInsecureLoopback, Duration cursorTtl, String cursorEncryptionKey, Set<URI> allowedOrigins, List<ClientCredential> clients)` and conditional MCP server beans when `app.mcp.enabled=true`.

- [ ] **Step 1: Write failing configuration tests**

Add tests named `mcpIsDisabledByDefault`, `enabledConfigurationRequiresEncryptionKeyAndOneEnabledClient`, `rejectsDuplicateOrBlankClientIds`, `rejectsMalformedTokenDigestsAndEncryptionKeys`, and `enablesOnlySyncToolsOnStreamableHttp`. Assert a 15-minute default cursor TTL, an exactly 32-byte Base64URL encryption key, `sha256:` plus 64 lowercase hex digest syntax, protocol `STREAMABLE`, type `SYNC`, tool capability true, and resource/prompt/completion/change-notification capabilities false.

- [ ] **Step 2: Run the focused tests and verify they fail**

Run: `./mvnw -Dtest=McpServerPropertiesTests,McpCapabilityConfigurationTests test -ntp`

Expected: FAIL because the MCP dependency and configuration types do not exist.

- [ ] **Step 3: Add Spring AI 2.0.2 and the WebMVC server starter**

Import `org.springframework.ai:spring-ai-bom:2.0.2` in dependency management and add `org.springframework.ai:spring-ai-starter-mcp-server-webmvc`. Configure `/mcp`, server name `simple-org-chart`, the application version, `STREAMABLE`, `SYNC`, and tool-only capabilities; drive Spring AI enablement from `app.mcp.enabled`, defaulting false.

- [ ] **Step 4: Implement conditional property validation**

Bind `app.mcp` with `@ConfigurationProperties`; when disabled, permit absent secrets and clients, and when enabled reject invalid secrets, client IDs, duplicate IDs/digests, TTL outside 1 minute to 24 hours, and an empty enabled-client set. Do not place raw-token fields in the type or its `toString` output.

- [ ] **Step 5: Run the focused tests**

Run: `./mvnw -Dtest=McpServerPropertiesTests,McpCapabilityConfigurationTests test -ntp`

Expected: PASS, including an application context with MCP disabled and no `/mcp` handler.

- [ ] **Step 6: Commit the runtime boundary**

```bash
git add pom.xml src/main/resources/application.properties src/main/java/com/jm/simpleorgchart/mcp/McpServerProperties.java src/main/java/com/jm/simpleorgchart/mcp/McpServerConfiguration.java src/test/java/com/jm/simpleorgchart/mcp/McpServerPropertiesTests.java src/test/java/com/jm/simpleorgchart/mcp/McpCapabilityConfigurationTests.java
git commit -m "feat: configure embedded MCP runtime"
```

### Task 2: Isolate and authenticate the MCP HTTP boundary

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpClientPrincipal.java`
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpCredentialRegistry.java`
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpBearerAuthenticationFilter.java`
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpTransportSecurityFilter.java`
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpSecurityConfiguration.java`
- Modify: `src/main/java/com/jm/simpleorgchart/auth/SecurityConfiguration.java`
- Test: `src/test/java/com/jm/simpleorgchart/mcp/McpCredentialRegistryTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/mcp/McpSecurityComponentTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/auth/SecurityComponentTests.java`

**Interfaces:**
- Consumes: `McpServerProperties.clients`, the request's Authorization header, secure flag, remote address, and optional Origin.
- Produces: `McpCredentialRegistry.authenticate(String rawToken): Optional<McpClientPrincipal>` and an `@Order(1)` stateless `/mcp` security chain; the existing browser chain becomes `@Order(2)` without semantic changes.

- [ ] **Step 1: Write failing digest-registry tests**

Assert exact UTF-8 SHA-256 matching with `MessageDigest.isEqual`, successful lookup of an enabled client, and rejection of missing, empty, malformed, unknown, disabled, and revoked-equivalent (`enabled=false`) credentials. Assert returned principals expose only the stable client ID and never the digest.

- [ ] **Step 2: Implement the registry and principal**

Use `McpClientPrincipal(String clientId)` and `Optional<McpClientPrincipal> authenticate(String rawToken)`. Hash every syntactically valid presented token once and compare against all configured digest bytes without early return; select a principal only after the full constant-time comparison loop.

- [ ] **Step 3: Write failing MCP boundary tests**

With MCP enabled, assert missing/malformed/unknown/disabled Bearer headers return HTTP 401 with `WWW-Authenticate: Bearer realm="simple-org-chart-mcp"`; cookies and OIDC login do not authenticate `/mcp`; a valid token reaches MCP dispatch; CSRF is disabled only for `/mcp`; sessions are never created; and every response has `Cache-Control: no-store`.

Add the Review Focus cases: reject insecure non-loopback remote addresses; allow insecure `127.0.0.1` and `::1` only when the property is true; accept a genuinely secure request; accept proxy-forwarded HTTPS only when Spring's trusted forwarding strategy has made `request.isSecure()` true; ignore a raw spoofed `X-Forwarded-Proto`; reject any supplied Origin by default and allow only exact configured origins; allow native clients with no Origin.

- [ ] **Step 4: Implement the ordered chains and request filters**

Match both `/mcp` and `/mcp/**`, use `SessionCreationPolicy.STATELESS`, disable request caching/form login/logout/anonymous browser redirects and CSRF for that chain, install transport checks before bearer authentication, and return only a bearer challenge on failure. Put the authenticated `McpClientPrincipal` in the SecurityContext with no `USER` or `ADMIN` authority.

- [ ] **Step 5: Prove browser security did not regress**

Extend `SecurityComponentTests` to assert the existing public, OIDC, session, JSON 401, CSRF, admin, and setup behaviours still pass while `/mcp` never enters the browser chain.

Run: `./mvnw -Dtest=McpCredentialRegistryTests,McpSecurityComponentTests,SecurityComponentTests test -ntp`

Expected: PASS.

- [ ] **Step 6: Commit the security boundary**

```bash
git add src/main/java/com/jm/simpleorgchart/mcp src/main/java/com/jm/simpleorgchart/auth/SecurityConfiguration.java src/test/java/com/jm/simpleorgchart/mcp src/test/java/com/jm/simpleorgchart/auth/SecurityComponentTests.java
git commit -m "feat: authenticate MCP requests"
```

### Task 3: Define page inputs, stable errors, and encrypted cursors

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpErrorCode.java`
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpToolException.java`
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpPageRequest.java`
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpCursor.java`
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpCursorCodec.java`
- Test: `src/test/java/com/jm/simpleorgchart/mcp/McpPageRequestTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/mcp/McpCursorCodecTests.java`

**Interfaces:**
- Consumes: raw optional `limit`/`cursor`, tool name, normalized subject fingerprint, organisation revision, current `Clock`, `SecureRandom`, and the configured AES key/TTL.
- Produces: `McpPageRequest.first(Integer limit)`, `McpCursor.OrderingKey(String primaryFolded, String secondary, UUID id)`, `McpCursorCodec.encode(McpCursor): String`, and `McpCursorCodec.decode(String encoded, String tool, String subjectFingerprint, int limit, long currentRevision): McpCursor`.

- [ ] **Step 1: Write failing page and cursor contract tests**

Assert default limit 25, valid range 1–100, and `INVALID_ARGUMENT` outside it. Assert URL-safe opaque round-trip; encrypted payload fields `version`, `tool`, SHA-256 subject fingerprint, `limit`, `revision`, ordering key, and expiry; randomized ciphertext for the same payload; and no raw query, email, team name, person/team identifier, or ordering value visible in the encoded cursor or diagnostic representation.

Assert bit-flips, invalid Base64/ciphertext/version/authentication tag, wrong tool/subject/limit/order, and expired tokens produce `INVALID_CURSOR`; a revision mismatch produces `STALE_CURSOR`; and decoding never includes attacker-controlled text in the safe error message.

- [ ] **Step 2: Run the tests and verify they fail**

Run: `./mvnw -Dtest=McpPageRequestTests,McpCursorCodecTests test -ntp`

Expected: FAIL because the cursor contract is absent.

- [ ] **Step 3: Implement validation and AES-256-GCM cursors**

Serialize a versioned canonical JSON payload with Jackson and encrypt/authenticate it with AES-256-GCM using a fresh 96-bit nonce from injected `SecureRandom`; emit `v1.<nonce>.<ciphertext-and-tag>` as unpadded Base64URL. Authenticate the version as additional data, inject `Clock`, and map all parse/tag/verification failures to safe domain exceptions.

- [ ] **Step 4: Run the focused tests**

Run: `./mvnw -Dtest=McpPageRequestTests,McpCursorCodecTests test -ntp`

Expected: PASS.

- [ ] **Step 5: Commit cursor infrastructure**

```bash
git add src/main/java/com/jm/simpleorgchart/mcp/McpErrorCode.java src/main/java/com/jm/simpleorgchart/mcp/McpToolException.java src/main/java/com/jm/simpleorgchart/mcp/McpPageRequest.java src/main/java/com/jm/simpleorgchart/mcp/McpCursor.java src/main/java/com/jm/simpleorgchart/mcp/McpCursorCodec.java src/test/java/com/jm/simpleorgchart/mcp/McpPageRequestTests.java src/test/java/com/jm/simpleorgchart/mcp/McpCursorCodecTests.java
git commit -m "feat: add MCP encrypted cursors"
```

### Task 4: Build efficient MCP-only organisation queries

**Files:**
- Modify: `src/main/resources/db/migration/V1__initialise_db.sql`
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpPersonView.java`
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpTeamView.java`
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpJobRoleView.java`
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpManagerView.java`
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpPage.java`
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpTeamSizeView.java`
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpRepositorySlice.java`
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpReportingChainRead.java`
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpDirectoryRepository.java`
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpDirectoryRepositoryImpl.java`
- Test: `src/test/java/com/jm/simpleorgchart/mcp/McpDirectoryRepositoryTests.java`

**Interfaces:**
- Consumes: normalized search text, exact UUID/email/team references, `McpCursor.OrderingKey`, and a fetch size of `limit + 1`.
- Produces DTOs `McpPersonView(UUID id, String fullName, String email, String supplierName, McpTeamView team, McpJobRoleView jobRole, McpManagerView manager, long directReportCount)`, `McpTeamView(UUID id, String name, String colour)`, `McpJobRoleView(UUID id, String name)`, `McpManagerView(UUID id, String fullName, String email)`, `McpPage<T>(List<T> items, boolean hasMore, String nextCursor)`, `McpTeamSizeView(McpTeamView team, long size)`, and `McpRepositorySlice<T>(List<T> rows)`; nullable person fields and absent `nextCursor` are represented as JSON null/omission exactly as the spec requires.
- Produces repository methods `Optional<McpPersonView> findPersonById(UUID personId)`, `Optional<McpPersonView> findPersonByEmail(String normalizedEmail)`, `Optional<McpTeamView> findTeamById(UUID teamId)`, `Optional<McpTeamView> findTeamByName(String normalizedName)`, `McpRepositorySlice<McpPersonView> searchPeopleByName(String escapedQuery, McpCursor.OrderingKey after, int fetchSize)`, corresponding `searchPeopleByEmail`, `searchPeopleByTeam`, `listDirectReports(UUID, McpCursor.OrderingKey, int)`, and `listTeamMembers(UUID, McpCursor.OrderingKey, int)` methods, `long countTeamMembers(UUID teamId)`, `McpRepositorySlice<McpJobRoleView> listJobRoles(McpCursor.OrderingKey after, int fetchSize)`, and `McpReportingChainRead reportingChain(UUID personId, int maximumRows)`.

- [ ] **Step 1: Write failing PostgreSQL repository tests**

Seed complete and incomplete users, duplicate display names, mixed-case emails/team names, unassigned job roles, multiple matching teams, and more than 100 ordered people. Assert every view field, explicit nulls, direct-report counts, exact normalized lookups, immediate reports only, exact team resolution, empty lists, unused job roles, `limit + 1` slices, and deterministic keyset continuation without duplicates or gaps.

Cover the Review Focus search cases with mixed Unicode case and literal `%`, `_`, and `!`. Assert team search combines matching teams but returns each person once and excludes unassigned people. Assert no SQL query or projection ever joins or selects `app_user_role`.

- [ ] **Step 2: Run the repository tests and verify they fail**

Run: `./mvnw -Dtest=McpDirectoryRepositoryTests test -ntp`

Expected: FAIL because the repository and views do not exist.

- [ ] **Step 3: Add query-supporting indexes**

Add `ix_app_user_mcp_person_order` on `(LOWER(full_name), LOWER(email), id)`, `ix_app_user_mcp_manager_order` on `(manager_id, LOWER(full_name), LOWER(email), id)`, and `ix_app_user_mcp_team_order` on `(team_id, LOWER(full_name), LOWER(email), id)`. Keep V1 as the consolidated development baseline and document that existing local volumes must be recreated when its checksum changes.

- [ ] **Step 4: Implement the repository with bounded native reads**

Use `EntityManager` native queries following the existing `UserPageRepositoryImpl` pattern. Person projections join team, job role, and one manager alias and compute direct reports with a grouped count/subquery; do not hydrate `User` entities or roles. Escape LIKE text with `!`; bind all values; select SQL fragments only from fixed methods; and express continuation as the tuple `(LOWER(full_name), LOWER(email), id)` or `(LOWER(name), name, id)`.

Implement the management chain as one `WITH RECURSIVE` query that returns at most 1,001 rows plus manager IDs and cycle state, preserving requested-person-first order. Return `McpReportingChainRead(List<McpPersonView> people, boolean cycleDetected, boolean danglingManager, boolean limitExceeded)` so Task 5 can reject corrupt or oversized results atomically.

- [ ] **Step 5: Run the repository tests**

Run: `./mvnw -Dtest=McpDirectoryRepositoryTests test -ntp`

Expected: PASS.

- [ ] **Step 6: Commit the read model**

```bash
git add src/main/resources/db/migration/V1__initialise_db.sql src/main/java/com/jm/simpleorgchart/mcp/McpPersonView.java src/main/java/com/jm/simpleorgchart/mcp/McpTeamView.java src/main/java/com/jm/simpleorgchart/mcp/McpJobRoleView.java src/main/java/com/jm/simpleorgchart/mcp/McpManagerView.java src/main/java/com/jm/simpleorgchart/mcp/McpPage.java src/main/java/com/jm/simpleorgchart/mcp/McpTeamSizeView.java src/main/java/com/jm/simpleorgchart/mcp/McpRepositorySlice.java src/main/java/com/jm/simpleorgchart/mcp/McpReportingChainRead.java src/main/java/com/jm/simpleorgchart/mcp/McpDirectoryRepository.java src/main/java/com/jm/simpleorgchart/mcp/McpDirectoryRepositoryImpl.java src/test/java/com/jm/simpleorgchart/mcp/McpDirectoryRepositoryTests.java
git commit -m "feat: query MCP organisation views"
```

### Task 5: Implement the read-only MCP facade

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpPersonReference.java`
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpTeamReference.java`
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpDirectoryService.java`
- Test: `src/test/java/com/jm/simpleorgchart/mcp/McpDirectoryServiceTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/mcp/McpDirectoryServiceComponentTests.java`

**Interfaces:**
- Consumes: Task 3 page/cursor types, Task 4 repository, `ApplicationSetupService.isComplete()`, and `OrganisationDataSnapshotReader.currentRevision()`.
- Produces: `McpPage<McpPersonView> searchPeopleByName(String query, Integer limit, String cursor)`, corresponding `searchPeopleByEmail` and `searchPeopleByTeam`; `McpPersonView getPersonByEmail(String email)`; `McpPersonView getPersonById(String personId)`; `McpPage<McpPersonView> listDirectReports(String personId, String email, Integer limit, String cursor)`; `List<McpPersonView> getReportingChain(String personId, String email)`; `McpPage<McpPersonView> listTeamMembers(String teamId, String teamName, Integer limit, String cursor)`; `McpTeamSizeView getTeamSize(String teamId, String teamName)`; and `McpPage<McpJobRoleView> listAllJobRoles(Integer limit, String cursor)`.

- [ ] **Step 1: Write failing input and setup tests**

Assert all methods first return `INSTALLATION_NOT_READY` until setup is complete. Assert searches require 3–200 characters, reject blank/leading whitespace, and normalize for matching/fingerprinting; exact email uses `EmailAddress`; malformed UUIDs/limits and zero-or-two alternative references produce `INVALID_ARGUMENT`; unknown exact people/teams produce the matching not-found code.

- [ ] **Step 2: Write failing behaviour and consistency tests**

Assert the ten method semantics from the spec, including incomplete profiles, top-level one-entry chains, no-report empty pages, exact whitespace-normalized case-insensitive team names, counts including incomplete people, and unused job roles.

For every page, assert revision is read before cursor verification/query and again after the query; the Review Focus revision race returns `STALE_CURSOR` and discards rows. Assert generated cursors use the resolved UUID for exact person/team subjects rather than a caller's spelling.

- [ ] **Step 3: Write graph-integrity tests**

Assert the chain returns requested person first through root; a cycle, dangling manager, repository cycle marker, or inconsistent terminal manager produces `ORGANISATION_STRUCTURE_INVALID` with no partial result; 1,001 reachable people produces `RESULT_LIMIT_EXCEEDED`; exactly 1,000 ending at a root succeeds.

- [ ] **Step 4: Run the service tests and verify they fail**

Run: `./mvnw -Dtest=McpDirectoryServiceTests,McpDirectoryServiceComponentTests test -ntp`

Expected: FAIL because the facade is absent.

- [ ] **Step 5: Implement the transactionally read-only facade**

Annotate the service `@Transactional(readOnly = true)`. Use sealed/validated person and team reference records to enforce exactly one identifier, fetch `limit + 1`, strip the extra row, and issue a cursor only when more data exists. Keep all normalisation and error mapping here so the transport has no database semantics.

- [ ] **Step 6: Run the service and repository tests**

Run: `./mvnw -Dtest=McpDirectoryServiceTests,McpDirectoryServiceComponentTests,McpDirectoryRepositoryTests test -ntp`

Expected: PASS.

- [ ] **Step 7: Commit the query facade**

```bash
git add src/main/java/com/jm/simpleorgchart/mcp/McpPersonReference.java src/main/java/com/jm/simpleorgchart/mcp/McpTeamReference.java src/main/java/com/jm/simpleorgchart/mcp/McpDirectoryService.java src/test/java/com/jm/simpleorgchart/mcp/McpDirectoryServiceTests.java src/test/java/com/jm/simpleorgchart/mcp/McpDirectoryServiceComponentTests.java
git commit -m "feat: implement MCP directory facade"
```

### Task 6: Register the exact MCP tool contracts and safe audit wrapper

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpToolSchemas.java`
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpToolResultFactory.java`
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpAuditLogger.java`
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpToolExecutor.java`
- Create: `src/main/java/com/jm/simpleorgchart/mcp/McpToolCatalog.java`
- Test: `src/test/java/com/jm/simpleorgchart/mcp/McpToolCatalogTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/mcp/McpToolExecutorTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/mcp/McpNonDisclosureTests.java`

**Interfaces:**
- Consumes: `McpDirectoryService`, authenticated `McpClientPrincipal`, Jackson `JsonMapper`, `Clock`, and a correlation-ID supplier.
- Produces: a conditional `List<McpServerFeatures.SyncToolSpecification>` bean containing exactly ten declarations; `<T> CallToolResult McpToolExecutor.execute(String toolName, Supplier<T> invocation, ToIntFunction<T> resultCount, Function<T, CallToolResult> responseFactory)`; and MCP `CallToolResult` values.

- [ ] **Step 1: Write failing catalogue and schema tests**

Assert the listed tool names are exact and complete, there are no resources/prompts/other capabilities, every input schema has `additionalProperties: false`, exact required/optional fields and UUID/email/string/integer constraints, and every output schema excludes role/admin fields. Assert read-only, non-destructive, idempotent, closed-world hints where the SDK supports them.

- [ ] **Step 2: Write failing result/error tests**

For representative scalar, person, page, and chain results, assert structured content matches the output schema and non-empty text states the same facts. Assert expected exceptions become `isError=true` with only `code`, safe `message`, and `correlationId`; unexpected exceptions become a generic safe error with no exception class/message, SQL, token, or employee data.

- [ ] **Step 3: Write failing audit and non-disclosure tests**

Capture logs for success, stable failure, and unexpected failure. Assert exactly timestamp, correlation ID, client ID, tool, outcome, duration, and optional result count; assert raw token/digest, arguments, cursor, search term, UUID, name, email, result text, and exception message are absent. Serialize every successful DTO and schema and assert `roles`, `USER`, `ADMIN`, `administrator`, session, setup-owner, and import fields are absent.

- [ ] **Step 4: Run the tool tests and verify they fail**

Run: `./mvnw -Dtest=McpToolCatalogTests,McpToolExecutorTests,McpNonDisclosureTests test -ntp`

Expected: FAIL because no tools are registered.

- [ ] **Step 5: Implement programmatic tool specifications**

Build `McpServerFeatures.SyncToolSpecification` instances rather than exposing controllers or domain entities. Parse tool arguments into the Task 5 typed methods, declare JSON Schema 2020-12 input/output documents, and build `CallToolResult` with structured content and a concise text content block. Wrap every handler with the executor so correlation, audit, and safe failures cannot be bypassed.

- [ ] **Step 6: Run the tool tests**

Run: `./mvnw -Dtest=McpToolCatalogTests,McpToolExecutorTests,McpNonDisclosureTests test -ntp`

Expected: PASS.

- [ ] **Step 7: Commit the tool surface**

```bash
git add src/main/java/com/jm/simpleorgchart/mcp/McpToolSchemas.java src/main/java/com/jm/simpleorgchart/mcp/McpToolResultFactory.java src/main/java/com/jm/simpleorgchart/mcp/McpAuditLogger.java src/main/java/com/jm/simpleorgchart/mcp/McpToolExecutor.java src/main/java/com/jm/simpleorgchart/mcp/McpToolCatalog.java src/test/java/com/jm/simpleorgchart/mcp/McpToolCatalogTests.java src/test/java/com/jm/simpleorgchart/mcp/McpToolExecutorTests.java src/test/java/com/jm/simpleorgchart/mcp/McpNonDisclosureTests.java
git commit -m "feat: expose read-only MCP tools"
```

### Task 7: Prove the Streamable HTTP protocol end to end

**Files:**
- Create: `src/test/java/com/jm/simpleorgchart/mcp/McpStreamableHttpEndToEndTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/mcp/McpReadOnlyBoundaryTests.java`

**Interfaces:**
- Consumes: a random-port Spring Boot/Testcontainers application, `HttpClientStreamableHttpTransport`, and `McpClient.sync(...)` from the MCP Java SDK.
- Produces: protocol-level evidence for initialize, tools/list, tools/call, bearer authentication on every request, pagination, errors, and capability non-disclosure.

- [ ] **Step 1: Write the failing official-client journey**

Create a client transport with base URL `http://127.0.0.1:<port>`, endpoint `/mcp`, and an `httpRequestCustomizer` that supplies the valid bearer header. Initialize, assert negotiated Streamable HTTP protocol, list exactly ten tools, and call all ten against seeded data. Follow at least one person and one job-role cursor and assert the combined ordered results.

- [ ] **Step 2: Add transport failure journeys**

Using raw `HttpClient` where initialization cannot proceed, assert 401/challenge for missing, malformed, unknown, disabled, and revoked tokens. With the official client, assert `PERSON_NOT_FOUND`, `TEAM_NOT_FOUND`, invalid arguments/cursors, stale cursor after a supported write, installation-not-ready, and no-store headers.

- [ ] **Step 3: Add the permanent read-only boundary test**

Snapshot all organisation tables and `organisation_revision`, invoke initialize, list tools, every tool, malformed tool names, and hostile extra arguments, then assert the snapshot and revision are byte-for-byte unchanged. Assert tool/list advertises no mutation/import/setup/admin/generic-query names and server capabilities advertise no resources, prompts, completions, sampling, elicitation, or tasks.

- [ ] **Step 4: Run the end-to-end tests and verify they fail**

Run: `./mvnw -Dtest=McpStreamableHttpEndToEndTests,McpReadOnlyBoundaryTests test -ntp`

Expected: FAIL until the transport wiring and tool results interoperate with the official client.

- [ ] **Step 5: Correct only protocol-integration defects**

Align Spring AI/MCP SDK types, HTTP request customization, schemas, session headers, and result encoding without weakening Task 1–6 contracts.

- [ ] **Step 6: Run the end-to-end and security suites**

Run: `./mvnw -Dtest=McpStreamableHttpEndToEndTests,McpReadOnlyBoundaryTests,McpSecurityComponentTests,SecurityComponentTests test -ntp`

Expected: PASS.

- [ ] **Step 7: Commit protocol verification**

```bash
git add src/test/java/com/jm/simpleorgchart/mcp/McpStreamableHttpEndToEndTests.java src/test/java/com/jm/simpleorgchart/mcp/McpReadOnlyBoundaryTests.java
git commit -m "test: verify MCP Streamable HTTP journeys"
```

### Task 8: Verify scale, payload budgets, and local ChatGPT/Codex setup

**Files:**
- Create: `src/test/java/com/jm/simpleorgchart/mcp/McpScaleComponentTests.java`
- Modify: `docker-compose.yml`
- Create: `.env.example`
- Modify: `README.md`
- Modify: `docs/superpowers/README.md`
- Modify: `docs/superpowers/specs/2026-11-15-read-only-mcp-prototype-design.md`

**Interfaces:**
- Consumes: the complete MCP server, a 10,000-person PostgreSQL fixture, macOS ChatGPT/Codex shared MCP configuration, and environment-only raw secrets.
- Produces: repeatable scale evidence, operator setup/rotation instructions, an acceptance-question checklist, and reconciled design status.

- [ ] **Step 1: Write the failing scale and payload tests**

Bulk-seed 10,000 people with 100-person teams and a 1,000-deep reporting chain. Assert first/middle/final keyset pages, direct reports, team members, and all job roles remain ordered and bounded to 101 repository rows; assert the recursive chain uses one data query and stops at 1,000. Serialize maximum-length ASCII and four-byte UTF-8 page/chain fixtures and assert the 768 KiB and 8 MiB budgets from Global Constraints.

- [ ] **Step 2: Record query-plan evidence**

For person order, manager order, team order, team substring search, and the recursive chain, capture `EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON)` in the test diagnostics. Assert exact/direct/team page queries use the intended indexes after `ANALYZE`; document that leading-wildcard team/name/email discovery can scan the 10,000-row catalogue and is the prototype's measured trade-off rather than adding PostgreSQL extensions.

- [ ] **Step 3: Run the scale tests and tune only demonstrated bottlenecks**

Run: `./mvnw -Dtest=McpScaleComponentTests test -ntp`

Expected: PASS with no N+1 queries, no unbounded collection load, and payloads within budget. If a plan assertion fails, adjust the fixed indexes/query shape and retain the failing case as regression coverage.

- [ ] **Step 4: Document safe local credentials and client configuration**

Add disabled-by-default Docker/environment examples using only digest/encryption-key placeholders. Document generating a disposable 32-byte token, computing its `sha256:` digest without echoing it, supplying the raw token only through a local environment reference/header helper, starting the app, configuring the macOS ChatGPT/Codex shared MCP URL `http://127.0.0.1:8080/mcp`, rotating by replacing the digest and restarting, and recreating the development database after the V1 checksum change. Never include a working raw token or cursor key in a tracked file.

- [ ] **Step 5: Add the manual acceptance checklist**

List the representative questions from the spec, expected tool combinations, cursor journeys, unknown/incomplete/not-ready cases, audit inspection, and a browser-login regression check. Mark the design implemented only after the automated suite and a real macOS ChatGPT/Codex session both pass; otherwise record the remaining acceptance gap explicitly.

- [ ] **Step 6: Run the complete verification suite**

Run: `./mvnw test -ntp`

Expected: PASS for backend, frontend verification phase, MCP component tests, and Testcontainers integration tests.

Run: `git diff --check`

Expected: no output.

- [ ] **Step 7: Commit scale and operator documentation**

```bash
git add src/test/java/com/jm/simpleorgchart/mcp/McpScaleComponentTests.java docker-compose.yml .env.example README.md docs/superpowers/README.md docs/superpowers/specs/2026-11-15-read-only-mcp-prototype-design.md
git commit -m "docs: add MCP local acceptance guide"
```

### Task 9: Final requirement and security verification

**Files:**
- Modify only files required to correct defects found by this task.

**Interfaces:**
- Consumes: the approved spec and all Tasks 1–8.
- Produces: final evidence that the built feature matches the approved tool, security, privacy, performance, and local-client contracts.

- [ ] **Step 1: Run the focused MCP suite as one gate**

Run: `./mvnw -Dtest='com.jm.simpleorgchart.mcp.*' test -ntp`

Expected: PASS.

- [ ] **Step 2: Run the complete project suite**

Run: `./mvnw test -ntp`

Expected: PASS.

- [ ] **Step 3: Review the diff against the permanent non-goals**

Run: `git diff --check && git diff --stat && rg -n "McpTool|SyncToolSpecification|McpResource|McpPrompt|ADMIN|app_user_role" src/main/java/com/jm/simpleorgchart/mcp`

Expected: clean diff; exactly ten tool specifications; no resource/prompt declarations; `ADMIN` and `app_user_role` absent from production MCP code.

- [ ] **Step 4: Inspect the dependency and configuration outcome**

Run: `./mvnw dependency:tree -Dincludes=org.springframework.ai,io.modelcontextprotocol.sdk -ntp`

Expected: Spring AI 2.0.2-managed MCP dependencies only, with no second MCP server implementation or preview version.

- [ ] **Step 5: Commit any verification-only corrections**

If Steps 1–4 required changes, commit only those corrections with a scoped message. If no corrections were required, do not create an empty commit.
