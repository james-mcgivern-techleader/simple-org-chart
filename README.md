# Simple Org Chart

A Spring Boot application with a React frontend for exploring an organisation's people, positions, teams, and reporting structure. The API and client ship together as one executable JAR.

Administrators can browse organisation change history, expand prior/new values, undo and redo strict
contiguous ranges, recover durable range receipts, and compare complete charts at two dates. History
starts at permanent Version 0 after setup and includes effective imports and profile changes.
See the [administrator guide](docs/administration.md),
[import history guide](docs/importing-organisation-data.md), and
[transactional semantic ledger decision](docs/adr/0014-use-a-transactional-semantic-event-ledger.md).

## Prerequisites

- JDK 25
- PostgreSQL 17 or another supported PostgreSQL version when running outside Compose
- A Docker-compatible container runtime for tests, image packaging, and Compose

The Maven Wrapper downloads the required Maven version automatically. Maven also installs the project's pinned Node 24.21.0 and npm versions under `target/`; a system Node installation is not required for tests or packaging.

## Test and browser verification

Use the ordinary Java and frontend verification gate when the packaged image and
Compose/Selenium UI journeys are not needed:

```shell
./mvnw test -ntp
```

`mvn test` does not build the packaged application image or start the Compose/Selenium UI
journeys. Existing Testcontainers-backed Java tests still require a Docker-compatible container
runtime. `mvn verify` is the default packaged browser gate: it runs the ordinary tests and frontend
verification, builds the `simple-org-chart:latest` application image, and then runs the UI journeys
in a disposable Compose environment:

```shell
./mvnw verify -ntp
```

The UI journeys are enabled by default. An environment that intentionally cannot run the browser Compose environment may skip only those journeys:

```shell
./mvnw verify -DskipUiJourneyTests=true -ntp
```

The opt-out does not skip ordinary Java tests or frontend verification. It still builds the application image, so it still requires a Docker-compatible container runtime. Failed UI journeys write a screenshot, page source when available, browser-console entries when available, and relevant service logs beneath `target/ui-journey-artifacts/<sanitized-test-id>/`. Diagnostics never include an environment dump or OIDC client secrets.

## Local authentication

Local development uses [dev-oidc-toolkit](https://github.com/BusinessSimulations/dev-oidc-toolkit), a disposable identity provider that lets you choose an account without a password. It is development and test infrastructure only and must never be exposed or used as a production identity provider.

The local client registration ID is `simple-org-chart`. Compose declares these accounts:

| Account | Base local roles | Purpose |
| --- | --- | --- |
| `admin@simple-org-chart.test` (Ada Admin) | `USER` | Convenient identity for completing first-run setup |
| `user@simple-org-chart.test` (Uma User) | `USER` | Additional user for testing the setup holding page and normal access |

Every authenticated identity is provisioned as a local application user. Automatic OIDC provisioning may temporarily create a user without a position. Profile completion creates an occupied position with the selected job role, optional team, and manager position. On a fresh installation, the first identity to complete a successful login also receives `ADMIN` and becomes the setup owner. This is determined by login order, not by email address or OIDC roles. `USER` permits reading users, positions, teams, job roles, and the org chart; `ADMIN` additionally permits managing those records and assigning occupants. Self-service profile updates may edit only the authenticated user and their own occupied position.

Only an unclaimed setup may contain no administrator. Administrators cannot demote or delete themselves, and another administrator must be assigned before removing the final administrator. If a claimed installation is invalid because it has no administrator, recover it explicitly in the database; the application does not assign an automatic replacement.

The setup owner must complete a resumable three-step wizard before the application opens normally: create a job role, optionally create a team, then complete their profile. Progress is stored in PostgreSQL, so logging out or restarting the application resumes at the last completed step. Other users who log in before setup finishes see a holding page asking them to speak to their administrator; they can log out or use **Check again** after the owner completes setup.

Setup profile completion atomically creates the owner’s occupied root position from the setup-selected job role and optional team. Later profile edits validate position reporting lines and reject cycles before changing either person or position.

The browser starts login at `/oauth2/authorization/simple-org-chart`. Spring Boot completes the confidential authorization-code flow, keeps all tokens server-side, and establishes the application session. Logout is a CSRF-protected `POST /logout`; it ends the application and toolkit sessions, returns to the public landing page, and allows another toolkit identity to be selected.

## Database migration

Flyway creates the complete schema from `src/main/resources/db/migration/V1__initialise_db.sql`. This unreleased application adopts positions with a **fresh database**: the baseline is rewritten in place, with no upgrade migration, backfill, dual writes, or old-contract compatibility. Existing databases must be discarded and recreated; Flyway checksum repair cannot convert an old schema. Deploy the backend and frontend together. Rollback requires the prior application and a fresh database for that prior baseline.

`org_position` owns required `job_role_id`, optional `team_id`, optional `manager_position_id`, and an optimistic row version. `app_user.position_id` is the sole occupancy reference. Its foreign key and unique, deferrable, initially immediate constraint enforce at most one occupant; only `PROVISIONED` users may have a null position. `PROFILE_PENDING` and `COMPLETE` users must occupy one. Positions retain their identity, structure, and reports when an occupant moves or is deleted. Person identity, supplier, roles, and onboarding remain user-owned.

All organisational writes use the revision guard. An effective no-op preserves the organisation revision. Manually created/imported users begin `PROFILE_PENDING`; OIDC-provisioned users begin `PROVISIONED`. Successful profile/setup completion moves either state to `COMPLETE`, idempotently. The public session exposes `profileComplete`, not these persistence states. Fresh databases start unclaimed and enter first-login setup.

To intentionally exercise setup again in local Compose development, remove the project database volume and all of its data:

```shell
docker compose down --volumes
```

For an external PostgreSQL instance, drop and recreate the application database only when a destructive fresh start is intentional.

## Employee directory and profile privacy

Every authenticated user can browse the read-only **Directory** and open a route-backed person
profile. **People** remains the administrator surface: it includes account, onboarding, role,
complete stored profile, archived-value, and visibility information that the employee Directory
must not expose. The visual organisation chart and its accessible hierarchy link occupied people to
the same Directory profile route.

Profile values are visible in the employee Directory by default when they are populated. An
employee may hide a populated field only when an administrator has made that global field
user-hideable. Empty values have no visibility override, and locked identity or structural fields
such as full name remain always visible. Hiding affects only the employee Directory and its search
projection; administrators can still inspect complete values in People. MCP and other integrations
have their own contracts and authorization boundaries and do not inherit a browser visibility
choice.

Administrators define custom fields globally, never per person. A fresh custom field is active and
user-hideable, has one of the supported typed value shapes, and appears on every editable profile.
The installation permits at most **100 active custom fields** and **100 active options per select
field**; inactive fields and options remain administrator-visible history and do not consume those
active limits. Consequential deactivation or hideability changes require explicit confirmation.

Directory search covers every value permitted for the requesting scope, including typed custom
values, using separate synchronously refreshed employee and administrator PostgreSQL projections.
A request is limited to 256 Unicode code points, eight non-empty terms, and 64 code points per term.
The prefix-AND query uses the stored scope-specific `simple` tsvector and GIN index; an update to a
value or privacy rule and its search projection commit atomically.

Profile photos accept JPEG or PNG uploads up to **5 MiB**. Decoding is rejected above 4,096 pixels
on either edge or 16 million total pixels. The application draws a fresh 512×512 RGB image, strips
metadata, stores only a quality-0.82 JPEG, and caps the stored result at **192 KiB**. At 10,000
maximum-size photos, plan for roughly **1.9–2.1 GiB** steady-state database storage and **2.5–3 GiB**
of operational disk once churn, WAL, replication, and backup headroom are included. Revisit object
storage before exceeding 10,000 people, a roughly 2 GiB steady-state photo budget, or the current
single-rendition requirement.

Directory definitions, enriched profile values, visibility overrides, and photo bytes are absent
from the user CSV contract and organisation JSON import/export contract. They are also absent from
the unchanged read-only MCP people schemas. Portable organisation data therefore remains structural
and account-oriented rather than silently becoming a profile or media export.

This feature follows the fresh-database adoption rule above. There is no backfill or mixed-version
rollback: deploy the backend and embedded frontend together. To reset an unreleased installation,
discard and recreate only the application database. To roll back, restore the prior application
against a fresh database created from that prior baseline; do not use Flyway checksum repair to
reinterpret a newer directory schema.

Accessibility automation covers keyboard opening/closing and focus restoration, route
announcements, non-modal narrow detail, photo and privacy controls, field-management dialogs, and
both visual and accessible chart profile actions. Buttons and icon buttons have a minimum 44-pixel
touch target. The repeatable evidence and the deliberately pending manual screen-reader checklist
are recorded in [the employee-directory accessibility acceptance](docs/accessibility/employee-directory.md).

The ordinary `./mvnw test -ntp` suite deliberately skips the machine-sensitive 10,000-person
latency profile. Run the complete controlled release gate explicitly:

```shell
./mvnw -Ddirectory.scale.enabled=true -Dtest='DirectoryScaleReleaseCheck,DirectoryScaleComponentTests' test -ntp
```

The separately selected release check fails if the opt-in property is omitted, preventing a skipped
profile from being mistaken for a passing gate. The profile uses synthetic data, enforces warm
search and detail p95 below 300 ms, asserts intended PostgreSQL indexes, and writes only sanitized
metrics and index names to `target/task16-scale/evidence.txt`.

## Packaged Compose workflow

Package the application, including its `simple-org-chart:latest` OCI image, then start the application, PostgreSQL, and the local OIDC toolkit:

```shell
./mvnw package
docker compose up
```

Wait for `db` and `oidc` to become healthy and for the application to start, then open `http://localhost:8080` and choose **Log in**. Stop the services with `Ctrl+C`; `docker compose down` removes the containers but retains the PostgreSQL volume. Use `docker compose down --volumes` only when you intentionally want a fresh database.

Ordinary `docker compose up` automatically applies the local override and retains the established host ports: application `8080`, OIDC toolkit `8081`, and PostgreSQL `5432`. The browser-test overlay does not publish these ports.

Subsequent backend or packaged-frontend changes require another `./mvnw package` before restarting Compose.

## Local Spring and Vite workflow

Start only PostgreSQL and the toolkit in one terminal:

```shell
docker compose up db oidc
```

Run Spring Boot from another terminal with host-reachable backchannel endpoints:

```shell
export DB_URL=jdbc:postgresql://localhost:5432/simple_org_chart
export DB_USERNAME=postgres
export DB_PASSWORD=postgres
export OIDC_ISSUER=http://localhost:8081/
export OIDC_AUTHORIZATION_URI=http://localhost:8081/connect/authorize
export OIDC_TOKEN_URI=http://localhost:8081/connect/token
export OIDC_USER_INFO_URI=http://localhost:8081/connect/user-info
export OIDC_JWK_SET_URI=http://localhost:8081/.well-known/jwks
export OIDC_END_SESSION_URI=http://localhost:8081/connect/logout
export OIDC_CLIENT_ID=simple-org-chart
export OIDC_CLIENT_SECRET=local-development-only-secret
export OIDC_SCOPES=openid,profile,email
export OIDC_REDIRECT_URI='{baseUrl}/login/oauth2/code/{registrationId}'
export SESSION_COOKIE_SECURE=false
./mvnw spring-boot:run
```

Then start the hot-reload frontend from a third terminal:

```shell
cd frontend
npm ci
npm run dev
```

Open `http://localhost:5173`. Vite proxies `/api`, `/oauth2`, `/login`, `/logout`, and `/app-config.js` to Spring Boot while preserving the browser-visible origin, so the callback and post-logout redirect return through port 5173 without CORS or browser-side OIDC code and runtime branding matches the packaged application.

## Read-only MCP prototype

MCP is disabled by default. When enabled, `/mcp` exposes ten read-only organisation tools to separately authenticated installation clients. Every accepted client can read the entire installation; browser login, user roles and browser cookies do not grant MCP access. Complete first-run setup before querying organisation data. Tool results exclude application roles and authentication data. The ten tool names and people-shaped schemas remain unchanged. Team, role, and reporting facts join through positions, but MCP does not expose position IDs or vacancy discovery tools. If a person's immediate manager position is vacant, `manager` is null and their reporting chain stops there; it never skips the vacancy to imply a different manager. Direct reports are occupants of immediate child positions, excluding vacant children. Team membership and team size count occupants, not positions. A positionless provisioned person remains discoverable with null structural facts.

The enabled MCP configuration installs `McpTransportLogPrivacyFilter` in the application's Logback context. It drops only `Failed to deserialize message:` diagnostics from `org.springframework.ai.mcp.server.webmvc.transport.WebMvcStreamableServerTransportProvider` before they reach any appender: Spring AI 2.0.2 includes the raw envelope in those exception messages. Other transport/application errors remain enabled. Malformed envelopes remain observable as HTTP 400 with the safe `Invalid message format` response; arguments and exception details are not logged. Recheck the authenticated raw-HTTP privacy regression when upgrading Spring AI or changing the logging backend/configuration.

### Local credentials and startup

Use the host Spring Boot workflow above for local HTTP acceptance, with PostgreSQL and OIDC in Compose. The endpoint is `http://127.0.0.1:8080/mcp`. Local HTTP requires both `MCP_ALLOW_INSECURE_LOOPBACK=true` and an actual loopback peer address. A Docker port published on loopback can still reach the application from a bridge address, so publishing port 8080 alone does not make container HTTP acceptable. Leave Compose MCP disabled unless configuring HTTPS or a trusted TLS proxy.

`.env.example` contains disabled flags and invalid placeholders only. If using an operator-owned `.env`, keep it local and private (`chmod 600 .env`); `.env` and `.env.local` are ignored. Never store the raw bearer token there or in project/client configuration. The following commands generate a disposable 32-byte random token and a separate 32-byte AES cursor key without printing either secret. Run with shell tracing disabled and do not run `env`, `set`, or configuration-dump commands in captured logs:

```shell
set +x
export SIMPLE_ORG_CHART_MCP_TOKEN="$(openssl rand -hex 32)"
export APP_MCP_CLIENTS_0_ID=local-codex
export APP_MCP_CLIENTS_0_TOKENDIGEST="sha256:$(printf %s "$SIMPLE_ORG_CHART_MCP_TOKEN" | shasum -a 256 | awk '{print $1}')"
export MCP_CURSOR_ENCRYPTION_KEY="$(openssl rand -base64 32 | tr '+/' '-_' | tr -d '=\n')"
export APP_MCP_CLIENTS_0_ENABLED=true
export MCP_ENABLED=true
export MCP_ALLOW_INSECURE_LOOPBACK=true
export SERVER_ADDRESS=127.0.0.1
```

Keep the database and OIDC exports from the host workflow, then start Spring from this shell, omitting the raw client credential from the server process:

```shell
(unset SIMPLE_ORG_CHART_MCP_TOKEN; ./mvnw spring-boot:run) &
```

The application receives only `sha256:` plus 64 lowercase digest characters, the stable non-secret client ID and the independent Base64URL cursor key. Use separate credentials and indexed `APP_MCP_CLIENTS_1_*` entries for additional clients. The optional cursor TTL is `MCP_CURSOR_TTL` (default `15m`, supported range `1m`–`24h`). Native clients need no `Origin`; browser origins are rejected unless explicitly listed in `MCP_ALLOWED_ORIGINS`.

To rotate a credential, generate a new token and digest, replace that client's digest, restart the application and restart/reconnect the client with the new environment. The previous token must then return HTTP 401. Disable or remove a client and restart to revoke it; if it is the last enabled client, also disable MCP. Cursor-key rotation requires a separately generated key and restart and invalidates outstanding cursors. Organisation writes invalidate cursors through the revision; restart the query after `STALE_CURSOR`. Do not reuse the bearer token as a cursor key. After the session, stop the server/client and unset the token, digest and key variables.

For non-loopback access, use HTTPS. Keep forwarded-header processing off on directly reachable HTTP deployments. Enable a servlet/container forwarding strategy only behind a trusted proxy that strips incoming forwarding headers, supplies its own values and is the only network path to the application. For example, `SERVER_FORWARD_HEADERS_STRATEGY=framework` trusts forwarded headers and therefore requires that external network boundary; it is not a remedy for the Docker loopback restriction. Never trust client-supplied `Forwarded` or `X-Forwarded-*` headers. The Compose example deliberately does not enable forwarding.

### Local ChatGPT/Codex configuration

The current [official MCP guide](https://learn.chatgpt.com/docs/extend/mcp?surface=cli) documents shared local MCP configuration for ChatGPT desktop, Codex CLI and the IDE on the same host. It is normally `~/.codex/config.toml`; ChatGPT web does not read this local file. The installed `codex-cli 0.146.0` also confirms `--url` and `--bearer-token-env-var` in `codex mcp add --help` (checked 2026-11-20).

From the shell holding the token environment, register the URL and environment-variable name only:

```shell
codex mcp add simple-org-chart \
  --url http://127.0.0.1:8080/mcp \
  --bearer-token-env-var SIMPLE_ORG_CHART_MCP_TOKEN
codex
```

The equivalent user-level configuration is:

```toml
[mcp_servers.simple-org-chart]
url = "http://127.0.0.1:8080/mcp"
bearer_token_env_var = "SIMPLE_ORG_CHART_MCP_TOKEN"
```

The client process must inherit the variable. A desktop app already running from Finder may not inherit a terminal export; do not paste the token into static `http_headers` to work around this. Use a supported local launch environment or the documented `http_headers_helper`, which runs a local command returning a JSON header object. For this local acceptance profile, a helper must obtain its raw token from its environment, never a file or checked-in literal, and its output must not be captured in logs. Helper authentication is an alternative to the bearer environment setting; explicit bearer credentials take precedence. See the [official configuration reference](https://learn.chatgpt.com/docs/config-file/config-reference). Restart the desktop MCP connection after changes and use `/mcp` to inspect connected tools. This prototype uses bearer authentication; no MCP OAuth login is required.

### Acceptance checklist and status

Automated server/client journeys cover all ten tools, rejection paths, audit non-disclosure and browser-security regressions. On 2026-11-20, `./mvnw test -ntp` passed all 1,670 Java tests, frontend lint/type checks and 1,083 frontend tests. The scale test below checks the 10,000-person target. **A real macOS ChatGPT/Codex acceptance session remains pending; the prototype is not yet fully accepted.** Record client/version, date, outcomes and any failures when completing this checklist. Do not record credentials, employee payloads or cursors in the acceptance report.

Use a disposable installation with known people, at least one multi-page team, a manager with multiple pages of reports, incomplete profiles and an unused job role. Match the names below to the fixture:

| Manual question or action | Expected tools / outcome | Status |
| --- | --- | --- |
| “Find people whose name contains Ada, email contains example, or team contains Platform.” | `search_people_by_name`, `search_people_by_email`, `search_people_by_team`; retain ambiguous matches and resolve IDs | Pending |
| “Show ada@example.test, then look up the same person by their UUID.” | `get_person_by_email`, `get_person_by_id`; identical person facts | Pending |
| “Who reports directly to Ada? Continue until everyone is listed.” | Exact person lookup + `list_direct_reports`; follow every cursor, no duplicates or descendants | Pending |
| “Show Ada's reporting chain.” | `get_reporting_chain`; requested person first, then each manager to the root | Pending |
| “Who is on Platform and how many people are on it?” | `search_people_by_team` if needed, then `list_team_members` + `get_team_size`; exhaust pages and compare count | Pending |
| “List every job role, including roles nobody currently holds.” | `list_all_job_roles`; exhaust cursors and retain unused roles | Pending |
| Unknown person/team, incomplete profile, empty search | `PERSON_NOT_FOUND`, `TEAM_NOT_FOUND`, explicit null fields, or empty page as appropriate | Pending |
| Reuse a cursor with changed inputs; modify organisation through the browser then continue | `INVALID_CURSOR` / `STALE_CURSOR`; restart query, do not guess omitted results | Pending |
| Query before first-run setup completes | `INSTALLATION_NOT_READY`, no organisation data | Pending |
| Remove token, disable one client while another stays enabled, rotate digest/restart | HTTP 401 for missing/disabled/old tokens; fresh token works, no browser login redirect | Pending |
| Inspect tool discovery, error output and audit logs; request a mutation | Exactly ten read-only tools; no mutation capability; audit only timestamp/correlation/client/tool/outcome/duration/count, no arguments or employee data | Pending |
| Browser login, setup, profile save and CSRF-protected logout with MCP enabled | Existing OIDC/browser behaviour still works | Pending |

### Repeatable scale diagnostics

```shell
./mvnw -Dtest=McpScaleComponentTests test -ntp
./mvnw test -ntp
```

The PostgreSQL fixture uses bulk SQL for 10,000 people, 100 teams of 100, 337 roles (37 unused) and a 1,000-person chain. Keyset journeys cover every page, including first/middle/final boundaries, with at most 101 repository rows per query and no JPA entity hydration. After `ANALYZE`, actual repository SQL is explained with `ANALYZE, BUFFERS, FORMAT JSON`; diagnostics are regenerated under `target/mcp-scale/` and are not employee-data logs. Exact, person-order, selective manager and team paths assert their intended indexes. Leading-wildcard discovery can scan the 10,000-person catalogue; this prototype accepts that measured trade-off without PostgreSQL search extensions. Timings are diagnostic, not machine-dependent pass/fail thresholds.

One PostgreSQL 17 test run on 2026-11-20 measured name/email substring misses as sequential scans rejecting all 10,000 people (3.156/3.661 ms, 1,924 shared buffer hits each). A selective team substring scanned 100 teams and fetched 100 members through the team index (0.346 ms); the recursive chain returned 1,000 people in 18.483 ms. A manager owning most of the catalogue used the general ordering index, while a selective 300-report manager used the manager index. These observations describe this fixture and environment, not a latency guarantee.

Payload tests include JSON-RPC overhead, full structured results, the fact-equivalent text fallback and a real encrypted continuation cursor. The representative maximum-length fixtures below satisfy 768 KiB per 100-person page and 8 MiB per 1,000-person chain, preserving every field through a wire round trip. Name/supplier/team/role limits are the application's 200 UTF-16-unit limits; emails are valid maximum-length 320-character ASCII addresses. Four-byte Unicode uses surrogate pairs within those limits. The text fallback for person collections is a JSON object containing `format: "csv"`, explicit `columns`, CSV `items`, and optional zero-based `[row, column]` coordinates in `nullCells`; these distinguish absent values from empty strings. Pagination metadata is retained. Structured output keeps its normal objects and explicit nulls.

| Maximum-field fixture | 100-person page (budget 786,432 bytes) | 1,000-person chain (budget 8,388,608 bytes) |
| --- | ---: | ---: |
| ASCII | 383,170 bytes | 3,803,370 bytes |
| Four-byte Unicode within application limits | 583,704 bytes | 5,803,370 bytes |
| Three-byte BMP Unicode within application limits | 784,238 bytes | 7,803,370 bytes |
| Backslash ASCII (JSON escaping) | 783,704 bytes | 7,803,370 bytes |

These are observed serialized UTF-8 sizes, not compressed sizes; cursor timestamp precision can vary the page count slightly between runs. They are **representative fixture budgets, not a mathematical bound for every accepted control-character string**: JSON escaping can enlarge such values further. Before production adoption, constrain supported display characters or revisit the byte budgets. No fields are truncated. Direct SQL data exceeding application validation limits is also outside this evidence.

## Application branding

One packaged application image can be rebranded at startup. Changes take effect after restarting the Spring Boot application; rebuilding the frontend is not required.

| Environment variable | Purpose | Default |
| --- | --- | --- |
| `APP_BRANDING_TITLE` | Toolbar brand and browser document title | `Simple Org Chart` |
| `APP_BRANDING_ICON_URL` | Toolbar icon URL; an empty value keeps the built-in mark | Empty |
| `APP_BRANDING_FAVICON_URL` | Browser favicon URL | `/favicon.svg` |

Icon and favicon values are URLs resolved by the browser. They may be same-origin paths, externally hosted URLs, or data URLs, but the deployment must make them reachable and permit them in any content-security policy. Spring exposes the values through the public, non-cacheable `/app-config.js` bootstrap, which the document loads before the React application starts.

## OIDC configuration

Production configuration remains provider-neutral. Set every required value for the chosen provider; the local values below describe the toolkit configuration only.

| Environment variable | Purpose | Local value or default |
| --- | --- | --- |
| `OIDC_ISSUER` | Exact issuer expected in provider responses | `http://localhost:8081/` |
| `OIDC_AUTHORIZATION_URI` | Browser-facing authorization endpoint | `http://localhost:8081/connect/authorize` |
| `OIDC_TOKEN_URI` | Server-side token endpoint | Compose: `http://oidc:80/connect/token`; local Spring: `http://localhost:8081/connect/token` |
| `OIDC_USER_INFO_URI` | Server-side user-info endpoint | Compose: `http://oidc:80/connect/user-info`; local Spring: `http://localhost:8081/connect/user-info` |
| `OIDC_JWK_SET_URI` | Server-side signing-key endpoint | Compose: `http://oidc:80/.well-known/jwks`; local Spring: `http://localhost:8081/.well-known/jwks` |
| `OIDC_END_SESSION_URI` | Browser-facing provider logout endpoint | `http://localhost:8081/connect/logout` |
| `OIDC_CLIENT_ID` | Confidential client ID | `simple-org-chart` |
| `OIDC_CLIENT_SECRET` | Confidential client secret | Local-only value in Compose; supply a secret externally in production |
| `OIDC_SCOPES` | Requested scopes | `openid,profile,email` |
| `OIDC_REDIRECT_URI` | Spring callback template | `{baseUrl}/login/oauth2/code/{registrationId}` |
| `SESSION_COOKIE_SECURE` | Require HTTPS for the session cookie | `false` locally; must be `true` in production |

The toolkit client allows these exact browser URLs:

| Workflow | Login callback | Post-logout redirect |
| --- | --- | --- |
| Packaged Compose | `http://localhost:8080/login/oauth2/code/simple-org-chart` | `http://localhost:8080/` |
| Spring + Vite | `http://localhost:5173/login/oauth2/code/simple-org-chart` | `http://localhost:5173/` |

The issuer comparison is exact, including the trailing slash. Browser-facing endpoints use `localhost:8081`; only server-side backchannel endpoints use the Compose service name. In production, use HTTPS and leave `SESSION_COOKIE_SECURE=true`.

### Authentication scope and recovery

Account eligibility and disabling are managed by the configured identity provider. The application has no separate local enabled/disabled flag: disabling or deleting an identity-provider account prevents future authentication once the provider rejects it. This does not immediately revoke an application session that is already active. In v1, an existing `JSESSIONID` remains valid until the user logs out, the session expires, the application restarts, or the deployment invalidates it. The application has no back-channel logout listener, central session registry, or administrator endpoint for revoking another user's active session. Normal application logout invalidates the current HTTP session, clears authentication, deletes the session and CSRF cookies, and initiates provider logout.

V1 supports one configured identity provider and at most one OIDC identity link per local user. Administrator-created and imported users may remain unlinked until their first successful login, when the application attaches the provider identity to the matching local user. The environment-based OIDC configuration is provider-neutral, but it does not enable multiple providers at the same time. Once linked, the stored issuer and subject form the external identity key, and changing provider or identity-link strategy requires an explicit migration rather than silently attaching another identity to the same user.

HTTP sessions are ordinary in-memory servlet sessions in v1. They are neither durable across application restarts nor shared between application instances. Persistent or distributed sessions are a possible v2 capability if multi-instance deployment, rolling-upgrade continuity, failover, or observed session-loss costs justify the added infrastructure and lifecycle complexity.

Production identity-provider setup remains a deployment responsibility. An operator must register the confidential client, configure the exact login callback and post-logout redirect, supply credentials and endpoints securely, request the required claims and scopes, and apply the provider's account, authentication, and access policies. The application remains provider-neutral within its single-provider v1 constraint.

V1 does not automate browser end-to-end tests against a real external identity provider. Authentication, provisioning, authorization, CSRF, logout, and failure behavior are covered at deterministic Spring Security, PostgreSQL integration, and frontend boundaries; packaged and Vite OIDC flows retain documented manual smoke verification. Real-provider browser orchestration can be reconsidered if provider integration becomes a frequent source of regressions.

Supported application writes prevent administrators from demoting or deleting themselves and prevent removal of the final administrator. **Administrator recovery** is the separate break-glass case where no usable administrator can authenticate despite those safeguards—for example, the sole administrator's provider account was disabled or deleted, its issuer or subject changed, an identity link was damaged, or unsupported direct database changes removed the last `ADMIN` role. V1 provides no automatic promotion or public recovery endpoint because either could grant elevated access to the wrong person. An authorized operator must restore access through a controlled database intervention: validate the intended person and identity link, restore an `ADMIN` role, record the intervention in the deployment's audit process, and verify a successful login afterwards. A production deployment should turn this policy into an environment-specific break-glass runbook before relying on the application for retained organisational data.

## Data import and export

Administrators open **Data** (`/organisation-data`) from the primary navigation and choose one of two workflows:

- **CSV** (`/organisation-data/csv`) imports people from a spreadsheet, with mapping and review before confirmation.
- **JSON** (`/organisation-data/json`) downloads or imports teams, job roles, positions, and people as one portable organisation document.

The JSON document is **portable organisation data, not a database backup**: it preserves position UUIDs but cannot restore other entity IDs, authentication state, setup, or operational history. Import merges into the target organisation and never deletes records omitted from the document. Unused declared teams and job roles are included too.

### Version 1 document

`orgVersion` remains `1`; this rewrites the unreleased format rather than introducing a second version. This example has an occupied root, a vacant manager, and a vacant leaf:

```json
{
  "orgVersion": 1,
  "teams": [{ "name": "Engineering", "colour": "#4f46e5" }],
  "jobRoles": [{ "name": "Software Engineer" }, { "name": "Engineering Manager" }],
  "positions": [
    {
      "id": "018f09e0-7c21-7a12-9c4e-1f41d80e1490",
      "jobRole": "Engineering Manager",
      "team": "Engineering",
      "managerPositionId": null,
      "occupantEmail": "ada@example.com"
    },
    {
      "id": "018f09e0-7c21-7a12-9c4e-1f41d80e1491",
      "jobRole": "Engineering Manager",
      "team": "Engineering",
      "managerPositionId": "018f09e0-7c21-7a12-9c4e-1f41d80e1490",
      "occupantEmail": null
    },
    {
      "id": "018f09e0-7c21-7a12-9c4e-1f41d80e1492",
      "jobRole": "Software Engineer",
      "team": "Engineering",
      "managerPositionId": "018f09e0-7c21-7a12-9c4e-1f41d80e1491",
      "occupantEmail": null
    }
  ],
  "people": [
    { "fullName": "Ada Lovelace", "email": "ada@example.com", "supplierName": null, "administrator": false }
  ]
}
```

All properties shown are required except optional position `team`, whose omission means no team. Required nullable properties (`managerPositionId`, `occupantEmail`, and person `supplierName`) must be present even when null. `orgVersion` must be the JSON integer `1` (not `1.0`, a string, or a boolean). The four arrays may be empty; entries must be objects. Unknown properties at every level, duplicate object keys, comments, trailing commas, and trailing documents are rejected. People contain only person-owned fields; position records carry structure and occupancy.

| Field | Accepted value |
| --- | --- |
| Team/job-role `name`, position `jobRole` | Nonblank string, at most 200 characters after stripping surrounding whitespace |
| Team `colour` | Exactly `#` plus six hexadecimal digits, normalized to lowercase; no surrounding whitespace |
| Position `id` | Required stable UUID, unique within the document |
| Position `team` | String of at most 200 characters after stripping, or explicit `null`; blank normalizes to no team |
| Position `managerPositionId` | UUID of a declared or existing position, or explicit `null` for a root |
| Position `occupantEmail` | Valid normalized email of a declared or existing person, or explicit `null` for vacancy |
| Person `fullName` | Nonblank string, at most 200 characters; retained as supplied |
| Person `email` | Valid email, trimmed and lowercased, at most 320 characters after normalization |
| Person `supplierName` | String of at most 200 characters after supplier whitespace normalization, or explicit `null`; blank normalizes to `null` |
| Person `administrator` | JSON boolean; every imported person has `USER`, with `ADMIN` when true |

Length limits use UTF-16 code units. Team/job-role references match stripped names case-insensitively; existing catalogue spelling is preserved. People match normalized email, while positions match UUID. Duplicate normalized keys are invalid. Partial documents may reference retained target records, but every reference must resolve and the complete final graph must be acyclic. Every non-provisioned person must occupy exactly one position, and each position has at most one occupant. Self-management, invalid occupancy, acting-administrator self-demotion, and loss of the final administrator block the whole confirmation.

A declared position is authoritative for its structure and occupant regardless of the person conflict policy. A person may be moved by position records even when omitted from `people` or retained under `SKIP`. To vacate an old position while moving its occupant, declare the resulting occupancy of both positions. Conflicting assignments are errors, never an implicit winner. Omitted positions are retained. Stable UUIDs prevent duplicate vacancies on reimport; reimporting an unchanged export with `REPLACE` is a no-op.

### Export and identity boundaries

Export requires a known local administrator and completed setup. It includes all teams, job roles, positions (including vacancies), and eligible people. If any provisioned person has no position, the whole export returns `409 ORGANISATION_EXPORT_INCOMPLETE_PROFILES` with `incompleteProfiles` (a count, without names or emails); complete those profiles first.

Export enforces the same v1 bounds as import: at most **1,000 teams, 1,000 job roles, 1,000 positions, and 1,000 people**, and **5,000,000 serialized UTF-8 bytes**, including the trailing newline. Array limits are checked before serialization; the final byte length is checked before a download is returned. Exceeding either bound returns `409 ORGANISATION_EXPORT_LIMIT_EXCEEDED` with the fixed message “Organisation export exceeds the portable JSON limits” and only the aggregate `people`, `teams`, `jobRoles`, and `positions` counts alongside the ordinary error fields. No partial or unimportable document is downloaded.

The response is pretty-printed UTF-8 JSON with one trailing newline, `Content-Type: application/json; charset=UTF-8`, `Cache-Control: no-store`, and an attachment filename such as `simple-org-chart-2026-11-06T142530Z.json` (UTC). Teams and job roles are ordered by case-insensitive name then exact name; positions by UUID; people by normalized email. No timestamp is embedded in the document, so unchanged exports have stable bytes. Export does not change the organisation revision. The browser uses a safe filename and falls back to `organisation-data.json` if the attachment header is missing or unsafe.

Position UUIDs are included and preserved; user, team, and job-role UUIDs, row versions, onboarding state, OIDC issuers/subjects/identity links, tokens, sessions, setup state, receipts, and organisation revision are excluded. Existing identity links are preserved during imports. On another installation, imported people have no carried-over identity link: their first successful login must relink through the configured provider and matching email under the normal [authentication rules](#authentication-scope-and-recovery). Newly imported people await profile completion; replacing a person preserves their existing onboarding state.

### Merge and review

The upload policy applies to **all existing emails**, with `ERROR` selected by default:

| Policy | Result for an existing email |
| --- | --- |
| `ERROR` | A review error blocks confirmation |
| `SKIP` | Preserve person-owned fields; declared positions still govern occupancy |
| `REPLACE` | Replace full name, supplier, and administrator flag; email remains the match key |

Effective identical replacements appear as **No changes** and do not dirty rows or increase update counts. Missing people, positions, and catalogue entries are created. Position review shows before/after structure, occupancy changes, and resulting vacancies separately from person replacements. Same-colour teams and matching job roles are reused. Every differing team colour needs an explicit `KEEP_CURRENT` or `USE_IMPORTED` choice, independent of the people policy. The UI shows both swatches and hex text and offers **Keep all current** / **Use all imported** as conveniences.

A saved choice repeats the exact comparison tuple, for example:

```json
{
  "existingEmailStrategy": "REPLACE",
  "teamColourDecisions": [
    {
      "teamName": "Engineering",
      "currentColour": "#2563eb",
      "importedColour": "#4f46e5",
      "resolution": "USE_IMPORTED"
    }
  ]
}
```

No colour decision is silently defaulted. Unknown, duplicate, or mismatched tuples are rejected. Regeneration preserves a decision only when its normalized team name and both displayed colours still match.

The wizard moves through Upload, colour decisions when needed, catalogue review when applicable, people and position review, confirmation, and summary. Review shows exact declared/action counts, effective overwrite fields, relationships, and structured issues with JSON Pointer locations (zero-based indexes). Invalid entries remain reviewable but cannot be confirmed. Corrections require replacement JSON or a return to editable policy/colour decisions. **Change people policy** is available from both review steps, including when there are no colour conflicts. It returns to a draft where the policy and any colour decisions are saved together before **Review import** explicitly generates a new preview. Starting another upload warns before replacing the current JSON workflow; the CSV workflow is independent. A confirmed workflow discovered in another tab shows an explicit confirmed state with navigation and **Import another JSON**. Without that tab’s saved receipt, it does not invent committed counts or a revision.

### Shared import workflow protocol

User CSV and organisation JSON imports use one HTTP protocol. Replace `{type}` with `users` or `organisation`:

| Method | Path | Purpose / success |
| --- | --- | --- |
| `GET` | `/api/imports/{type}/workflow` | Discover the current workflow (`200`) |
| `POST` | `/api/imports/{type}/drafts` | Upload one `file` and one JSON `settings` multipart part (`201`) |
| `GET` | `/api/imports/{type}/drafts/{draftId}` | Read a draft (`200` / `304`) |
| `PUT` | `/api/imports/{type}/drafts/{draftId}` | Replace the editable domain settings with `If-Match` (`200`) |
| `POST` | `/api/imports/{type}/drafts/{draftId}/previews` | Generate a preview with `If-Match` and an empty body (`201`) |
| `GET` | `/api/imports/{type}/previews/{previewId}` | Read a preview and its current staleness (`200` / `304`) |
| `POST` | `/api/imports/{type}/previews/{previewId}/drafts` | Return to an editable draft (`201`) |
| `POST` | `/api/imports/{type}/previews/{previewId}/revalidations` | Re-evaluate against current organisation state (`201`) |
| `POST` | `/api/imports/{type}/previews/{previewId}/confirmations` | Confirm atomically using `If-Match` and `Idempotency-Key` (`200`) |

Organisation export remains `GET /api/organisation-export`. Direct user-preview creation is not supported: user imports always begin with a draft.

Discovery always returns JSON. An empty workflow is exactly `{"kind":"empty"}`. Draft and preview representations use lowercase envelopes:

```json
{"kind":"draft","draft":{"id":"…"}}
{"kind":"preview","preview":{"id":"…"}}
```

The strong ETag exists only in the response `ETag` header, never inside the JSON representation. Uploads and resource transitions also return `Location`. Existing-resource mutations require exactly one strong `If-Match`; missing values return `428 IF_MATCH_REQUIRED`, while weak, wildcard, repeated, malformed, or blank values return `400 INVALID_REQUEST`. Empty-body transitions and confirmation require the CSRF token in `X-XSRF-TOKEN`, never form data.

Errors share `{status, code, message, path}` and may add only documented `issues` or `workflow` fields:

| Status | Code | Meaning |
| --- | --- | --- |
| `400` | `INVALID_REQUEST` | Malformed ID/header/body or an unexpected field/part |
| `404` | `IMPORT_DRAFT_NOT_FOUND` / `IMPORT_PREVIEW_NOT_FOUND` | Missing, foreign, or superseded resource |
| `409` | `IMPORT_WORKFLOW_CHANGED` | Upload raced with a different active workflow |
| `409` | `IMPORT_PREVIEW_NOT_CONFIRMABLE` | Preview is invalid, stale, or already confirmed under another key |
| `409` | `IDEMPOTENCY_KEY_REUSED` | Actor/key already identifies another confirmation tuple |
| `412` | `IMPORT_PRECONDITION_FAILED` | `If-Match` no longer identifies the current representation |
| `422` | `IMPORT_DRAFT_INVALID` | Upload/settings are invalid; `issues` or the authoritative draft `workflow` may be present |
| `428` | `IF_MATCH_REQUIRED` | Required precondition header is absent |
| `500` | `IMPORT_CONFIRMATION_FAILED` | Confirmation failed and its transaction rolled back |

One actor-bound workflow of each type occupies an HTTP session. Successful transitions allocate a new UUID and supersede the prior resource. Drafts and previews are resumable working state, not import history, and disappear on session expiry, logout, or restart.

The embedded frontend uses separate concrete XState machines for user CSV and organisation JSON imports over the shared protocol and pending-confirmation primitives. A definitive changed/precondition result is always reported as failure, although rediscovery still adopts current server truth. A network, malformed-success, or `5xx` result is indeterminate: it is credited only when the domain machine's operation-specific proof confirms the intended transition.

Before confirmation, clients preserve the exact `(previewId, accepted ETag, Idempotency-Key)` tuple in `sessionStorage`. Retry an ambiguous result with that identical tuple, even if a later GET exposes a confirmed-state ETag. Durable receipt lookup happens before session access, so the same actor can replay the identical response after session loss or restart. Receipts contain request identity, fingerprint, counts, revision, and timestamp—not imported values—and have no listing API.

Confirmation responses use a common outer shape with a domain-specific summary:

```json
{
  "previewId": "019a2c5e-7d41-7b83-9c54-2f198e37d6a1",
  "organisationRevision": 43,
  "summary": {
    "createdUsers": 12,
    "updatedUsers": 4,
    "createdJobRoles": 2,
    "createdTeams": 1
  }
}
```

Organisation summaries instead contain `createdPeople`, `updatedPeople`, `createdTeams`, `recolouredTeams`, `createdJobRoles`, `createdPositions`, `updatedPositions`, and `vacantPositions`. The last value is the resulting organisation vacancy count. A changing confirmation advances the organisation revision once; a no-op returns zero mutation counts, preserves entity versions and revision, and still records a replayable receipt.

### Organisation JSON details

JSON input is limited to **5,000,000 bytes** and **1,000 entries per array**. Use uncompressed UTF-8 JSON. The parser accepts an optional UTF-8 byte-order mark; rejects malformed UTF-8, UTF-16/32, invalid structure/types, and excess nesting; and discards raw bytes after parsing. Spring's 6 MB file and 7 MB request ceilings do not increase the JSON limit.

Upload `settings` is `{ "existingEmailStrategy": "ERROR" }`. Draft updates send `existingEmailStrategy` plus complete team-colour comparison decisions. Structurally readable entry errors remain reviewable, but invalid previews cannot be confirmed. Revalidation may return a replacement draft when colour decisions need attention or a replacement preview otherwise.

### User CSV details

CSV remains a **people-only** format with no position UUID column and cannot round-trip vacancies. A new person creates one occupied UUIDv7 position. `REPLACE` updates the existing person's position in place; `SKIP` leaves person and position unchanged. Use organisation JSON for portable structural data and vacancies. `test-data/user-import-100-balanced.csv` remains the people-only sample.

Draft upload `settings` contains `firstRow` (`HEADER` or `DATA`) plus optional `inheritFromDraftId` or `inheritFromPreviewId`. Draft updates contain mappings and `existingEmailStrategy` (`ERROR`, `REPLACE`, or `SKIP`). Template mappings accept case-insensitive header references such as `{Email}`, one-based positional references such as `#{3}`, and escaped braces `{{` / `}}`. Full name, email, job role, and administrator mappings are required; manager email, team, and supplier mappings may be `null`.

Preview rows use `CREATE`, `REPLACE`, `SKIP`, or `INVALID`. `valid` means evaluation produced a complete proposal; `stale` means the current organisation revision differs from the captured revision; and a stale preview is not `confirmable`. Parsed source is retained for return-to-draft and revalidation. The CSV parser limit is 5,000,000 bytes within Spring's 6 MB file and 7 MB request limits.

## User API

The user CRUD API is available under `/api/users`:

| Method | Path | Purpose |
| --- | --- | --- |
| `POST` | `/api/users` | Create a user |
| `GET` | `/api/users` | List users |
| `GET` | `/api/users/search?query=<name fragment>` | Search users by full name |
| `GET` | `/api/users/{id}` | Get a user |
| `PUT` | `/api/users/{id}` | Replace a user |
| `DELETE` | `/api/users/{id}` | Delete a user |

Authenticated users may read; mutations require `ADMIN` and a valid CSRF token. Create/replace requests contain person-owned fields and a required vacant `positionId` (or the user's existing position on replacement):

```json
{
  "fullName": "Ada Lovelace",
  "email": "ada@example.com",
  "positionId": "018f09e0-7c21-7a12-9c4e-1f41d80e1490",
  "supplierName": null,
  "roles": ["USER", "ADMIN"]
}
```

Individual responses contain `id`, `fullName`, `email`, `positionId`, `supplierName`, and `roles`. Listing returns `{ users, page, size, totalElements, totalPages }`, defaulting to `page=0&size=25&sort=fullName&direction=asc`. Supported sizes are 25, 50, and 100; sort/search fields are `fullName`, `email`, `team`, `jobRole`, and `supplierName`. Team and role queries resolve through positions. Supply `searchField` and a 1–200 character `query` together; optional health filters are `without-team` and `incomplete-profile`. Only provisioned users may have a null position. Assignment atomically vacates the previous position without moving its reports. Deleting a user leaves their position vacant even if it manages reports; self-deletion and last-administrator safeguards still apply.

Search requires `USER` and uses a case-insensitive literal substring of full name. The raw query has 3–200 characters, no leading whitespace, and significant trailing whitespace; URL-encode it. Results are ordered by full name, email, and ID, and contain only `id`, `fullName`, `email`, and nullable `positionId`. The profile manager picker displays people but submits the selected person's position UUID.

## Position API

Administrators manage structure at `/positions`. The API is:

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/api/positions` | List positions in UUID order |
| `GET` | `/api/positions/{id}` | Get a position |
| `POST` | `/api/positions` | Create a vacant position (`201`) |
| `PUT` | `/api/positions/{id}` | Replace structure |
| `PUT` | `/api/positions/{id}/occupant` | Assign `{ "userId": "<user UUID>" }` |
| `DELETE` | `/api/positions/{id}` | Delete a vacant leaf (`204`) |

Reads require `USER`; mutations require `ADMIN` and CSRF. Create/replace accepts exactly these fields; job role is required, team and manager position are nullable:

```json
{
  "managerPositionId": null,
  "teamId": null,
  "jobRoleId": "018f09e0-7c21-7a12-9c4e-1f41d80e1482"
}
```

The server generates a UUIDv7 on ordinary creation; caller-selected IDs are accepted only by the JSON import workflow. Responses add `id` and `occupant`, either null or `{ "id": "<user UUID>", "fullName": "Ada Lovelace", "email": "ada@example.com" }`. Vacancy is derived from absence of an occupant, not a stored status.

Assigning an occupied target to someone else returns `409 POSITION_OCCUPIED`; assigning its existing occupant is a no-op. Moving an occupant vacates their previous position in the same transaction and preserves both positions' reports. There is no standalone remove-occupant endpoint: vacate by moving the person or deleting them. Deletion requires a vacant position with no reports; occupancy returns `POSITION_OCCUPIED`, reports return `POSITION_IN_USE` (both `409`). Missing references return `404` with `POSITION_NOT_FOUND`, `TEAM_NOT_FOUND`, `JOB_ROLE_NOT_FOUND`, or `USER_NOT_FOUND`. Malformed IDs and self-management return `400 INVALID_REQUEST`; cycles return `409 POSITION_REPORTING_CYCLE` before any change.

For a local vacancy smoke check after first-run setup, open **Positions**, create a vacant management position under the owner's position, then create a vacant leaf reporting to it. Both appear in the chart. Fill the manager with a test person, move that person to another vacancy, and verify the former manager remains vacant with its leaf still attached. Export JSON to preserve these positions; the CSV sample cannot represent them.

## Profile API

`GET /api/profile` returns the authenticated user's person fields, `positionId`, and their resolved `managerPositionId`, `teamId`, and `jobRoleId`. `PUT /api/profile` accepts only:

```json
{
  "fullName": "Ada Lovelace",
  "managerPositionId": null,
  "teamId": null,
  "jobRoleId": "018f09e0-7c21-7a12-9c4e-1f41d80e1482",
  "supplierName": null
}
```

The session selects the user. Email, roles, user ID, and position assignment are not editable through this endpoint. A valid CSRF token is required. Name/supplier update the person; manager/team/job role update their occupied position atomically. A positionless provisioned user instead creates one occupied position on profile completion. Job role is required; all supplied references must exist. Self-management returns `400 INVALID_REQUEST`; cycles return `409 POSITION_REPORTING_CYCLE` with no partial update. The self-service manager picker offers occupied positions through people search; administrators can select vacant managers on Manage Positions.

## Job Role API

Job roles are managed catalogue entries with only an `id` and `name`. IDs are generated as UUIDv7 values. The API is available under `/api/job-roles`:

| Method | Path | Purpose |
| --- | --- | --- |
| `POST` | `/api/job-roles` | Create a job role from `{ "name": "Engineer" }` |
| `GET` | `/api/job-roles` | List job roles |
| `GET` | `/api/job-roles/{id}` | Get a job role |
| `PUT` | `/api/job-roles/{id}` | Replace a job role's name |
| `DELETE` | `/api/job-roles/{id}` | Delete an unassigned job role |

The two `GET` operations require the local `USER` role. Create, replace, and delete require `ADMIN` and a valid CSRF token. Names are unique without regard to case. Deleting a role still referenced by any position (occupied or vacant) is rejected with HTTP `409` and error code `JOB_ROLE_IN_USE`; reassign those positions first.

## Team API

Teams are catalogue entries with an `id`, unique `name`, and six-digit lowercase hexadecimal `colour` such as `#123456`:

| Method | Path | Purpose |
| --- | --- | --- |
| `POST` | `/api/teams` | Create a team |
| `GET` | `/api/teams` | List teams |
| `GET` | `/api/teams/search?query=<name fragment>` | Search teams by name |
| `GET` | `/api/teams/{id}` | Get a team |
| `PUT` | `/api/teams/{id}` | Replace a team |
| `DELETE` | `/api/teams/{id}` | Delete an unassigned team |

The read operations require the local `USER` role. Mutations require `ADMIN` and a valid CSRF token. Team search uses the same raw-query rules as user search: 3–200 characters, no leading whitespace, literal case-insensitive substring matching, and significant trailing whitespace. Results are ordered by team name and ID and use the normal team representation:

```json
[
  {
    "id": "018f09e0-7c21-7a12-9c4e-1f41d80e1480",
    "name": "Platform",
    "colour": "#123456"
  }
]
```

Deleting a team that is still assigned to one or more positions (occupied or vacant) is rejected with HTTP `409` and error code `TEAM_IN_USE`. Clear those team assignments or reassign the positions to another team before retrying the delete.

## Org Chart API

Every chart endpoint requires the local `USER` role. Nodes are **positions**, with optional occupant details. `jobRole` is required and `team` is nullable:

```json
[
  {
    "id": "018f09e0-7c21-7a12-9c4e-1f41d80e1491",
    "managerPositionId": null,
    "occupancy": "VACANT",
    "occupant": null,
    "team": { "id": "018f09e0-7c21-7a12-9c4e-1f41d80e1480", "name": "Platform", "colour": "#123456" },
    "jobRole": { "id": "018f09e0-7c21-7a12-9c4e-1f41d80e1482", "name": "Engineering Manager" },
    "reportCount": 0,
    "reports": []
  }
]
```

An occupied node has `occupancy: "OCCUPIED"` and an `occupant` containing `id` (user UUID), `fullName`, `email`, nullable `supplierName`, and `roles`. `id` and `managerPositionId` on the node always identify positions. `reports` uses the same shape recursively; `reportCount` can exceed loaded reports in progressive/focused views.

| Path under `/api/org-chart` | Result |
| --- | --- |
| Empty suffix | Complete forest |
| `/default` | Roots and their immediate reports |
| `/positions/{positionId}/reports` | Immediate reports, each with its child count but no loaded descendants |
| `/focused-position/{positionId}` | One tree: ancestor path plus the selected position's complete subtree |
| `/focused-user/{userId}` | Same focus after resolving the person's position |
| `/focused-team/{teamId}` | Forest of positions in the selected team, including vacancies |

Team focus nests a node only under a manager in the same team. Otherwise it becomes a root while retaining its real `managerPositionId`; omitted managers are not bypassed. A known empty team returns `[]`; unknown teams return `404 TEAM_NOT_FOUND`. Unknown positions return `404 POSITION_NOT_FOUND`; unknown or positionless focused users return `404 USER_NOT_FOUND`. Invalid graph references, cycles, duplicate positions/occupants, or inconsistent report parents fail with `409 ORG_CHART_INVALID`, rather than partial success. The complete graph is validated before team filtering.

Browser links accept exactly one of `/org-chart?positionId=<uuid>`, `?userId=<uuid>`, or `?teamId=<uuid>`. Combining focus parameters is a recoverable error. User/Team search remains people/team-based; vacancy search is deferred. **Reset search** removes focus. Occupied cards show the person; vacant cards show **Vacant**, job role, team, a dashed border, and accessible report counts. Both support expansion/collapse. Administrator card edit actions open Manage Positions for that position; People handles person edits.

## Organisation health

`GET /api/organisation-health` returns an overview to `USER`s and additional attention details to `ADMIN`s. The home page uses the same definitions:

- `totalPositions` counts all positions; `occupiedPositions` counts their occupants; `vacantPositions` is the difference. `vacancyRate` is vacant/all positions as a percentage, or zero for an empty graph.
- `totalPeople` counts all users, including positionless provisioned users. Contractor count is person-based. Team sizes count occupied people, never vacancies.
- Managers are positions with direct-report positions, whether occupied or vacant. Average span divides reporting edges by manager positions; maximum span counts direct reports. Reporting depth counts edges from a root at depth zero and includes every position. Averages and vacancy percentage round half-up to one decimal; empty denominators yield zero.
- Administrator attention lists additional root positions, positions without teams, incomplete people by onboarding state, one-person teams, similar roles, spans greater than ten, and vacant management positions with direct-report counts. A vacant root is labelled as such. An all-vacant organisation is structurally nonempty.

## Full org chart image

**Show full org** on `/org-chart` opens `/full-org-chart`, a separate full-organisation image view. It renders on demand when opened or retried; it does not render in the background or cache images. The image preserves its natural dimensions, scrolls horizontally and vertically, and can be downloaded as SVG or PNG. Cards show occupied-person details or a dashed **Vacant** card with job role and team, without interactive report counts or expand/collapse controls. The existing `/org-chart` view remains interactive.

`GET /api/org-chart/image.svg` requires the local `USER` role and returns the complete forest as `image/svg+xml`, with `Cache-Control: no-store`. Renderer failures return a structured API error and can be retried from the image page; they do not disable the interactive chart or JSON APIs.

The packaged image includes Graphviz and DejaVu Sans in its Apt launch layer and needs no host Graphviz or fonts. For `./mvnw spring-boot:run` or a standalone JAR, install Graphviz and DejaVu Sans locally; `dot -V` must succeed in the application's environment. A missing renderer is reported at startup without preventing the application from starting.

| Environment variable | Purpose | Default |
| --- | --- | --- |
| `GRAPHVIZ_DOT_EXECUTABLE` | Graphviz executable name or absolute path | `dot` |
| `APP_ORGCHART_IMAGE_TIMEOUT` | Maximum duration of one render | `10s` |
| `APP_ORGCHART_IMAGE_MAXSVGBYTES` | Maximum SVG size, including presentation styles | `16777216` (16 MiB) |
| `APP_ORGCHART_IMAGE_MAXSTDERRBYTES` | Maximum captured renderer diagnostics | `65536` |
| `APP_ORGCHART_IMAGE_MAXCONCURRENTRENDERS` | Maximum renders per application instance | `2` |
| `APP_ORGCHART_IMAGE_TERMINATIONGRACE` | Grace period before forced process termination | `250ms` |

After packaging, verify the actual image:

```shell
scripts/verify-org-chart-graphviz-image.sh simple-org-chart:latest
```

The script requires Docker, JDK 25 and Python 3.9+, uses the packaged Java card builder, and runs Graphviz inside the image. It checks the packaged version and font, a minimal card, mixed occupied/vacant positions including a vacant manager, multiple roots, wide glyphs and contractor markers, 999 positions across four ranks, and a ten-level hierarchy. Each render must complete within ten seconds and produce at most 16 MiB. Structural and geometry checks cover card/text bounds, ranks, edge attachment, and natural oversized dimensions; both orthogonal and polyline routing are rendered for comparison. DOT, SVG, layout JSON, diagnostics and timing summaries are written only beneath `target/graphviz-verification/`. Inspect those SVGs visually after changing Graphviz, fonts or card layout.

## Package

```shell
./mvnw package
```

This runs the frontend and backend build, creates `target/simple-org-chart-0.0.2-SNAPSHOT.jar`, and uses Cloud Native Buildpacks to create the local `simple-org-chart:latest` image. A Docker-compatible daemon must be running. To create only the executable JAR, skip image creation explicitly:

```shell
./mvnw package -Dspring-boot.build-image.skip=true
```

Packaging pins the Noble builder to `paketobuildpacks/ubuntu-noble-builder:0.0.205`, with `paketobuildpacks/apt:0.3.0` before `paketobuildpacks/java:22.5.0`. Apt installs `graphviz fonts-dejavu-core` into the launch image. The local `buildpacks/graphviz-runtime` step between them prepares Graphviz's plugin cache and fontconfig in its own launch layer: Apt extracts packages without running their installation scripts, and their relocated plugin/font paths require explicit configuration. This preparation happens at build time; no Dockerfile or runtime installation is required.

The JAR needs Java and PostgreSQL, plus local Graphviz and DejaVu Sans for image rendering, but no Node runtime:

```shell
java -jar target/simple-org-chart-0.0.2-SNAPSHOT.jar
```

## Frontend development commands

Node 24 is optional for frontend-only work; Maven installs the pinned toolchain automatically for full builds. Useful commands from `frontend/` are:

```shell
npm run generate:api
npm run check:api-boundaries
npm run format
npm run format:check
npm run lint
npm run typecheck
npm test
npm run verify
npm run build
```

`npm run verify` enforces Prettier formatting and the production TypeScript/TSX complexity ratchet:
cyclomatic complexity 15, nesting depth 4, and 150 non-blank/non-comment lines per function. Generated
API sources, dependency trees, and build output are excluded. Narrow line-local suppressions identify
pre-existing legacy debt; they are not precedent for new production code.

## Browser API contracts

Spring MVC controller signatures, browser-facing DTO records, Jakarta validation, and explicit OpenAPI annotations own the browser transport contract. Springdoc derives the OpenAPI document from them. The committed `openapi/browser-api.json` snapshot is the frontend's build input; `@hey-api/openapi-ts` generates TypeScript transport types and Zod runtime schemas from it. Feature APIs validate untrusted JSON with these generated schemas through `parseApiResponse` before projecting values into their view models. The existing authenticated request wrapper still owns credentials, CSRF, HTTP status handling, cancellation, downloads, and multipart requests.

For an intentional API contract change, update the backend declarations first, then run from the repository root:

```shell
./mvnw -Dtest=OpenApiContractTests -Dopenapi.snapshot.update=true test -ntp
cd frontend
npm run generate:api
npm run verify
```

Review and commit the resulting `openapi/browser-api.json` diff alongside the backend and consuming frontend changes. Do not hand-edit the snapshot. Ordinary `./mvnw -Dtest=OpenApiContractTests test -ntp` compares live Springdoc output with the snapshot without rewriting it; `./mvnw test -ntp` runs that comparison, the full Java suite, and frontend verification. The OpenAPI endpoint is enabled only by the contract-test/export profile and remains disabled in production.

`frontend/app/api/generated/` is ignored, deterministic, and machine-owned: never edit it or commit it. `npm run generate:api` recreates it from the committed snapshot without a running backend. The `dev`, `build`, `lint`, `typecheck`, `test`, and `verify` entry points generate before consuming these files; Maven uses those same build and verification entry points. The `*:source` scripts are internal steps for an already-generated tree.

Response schemas accept additive server properties and retain the documented fields needed by the client. Do not add exact-key checks or strict object schemas to API response handling. Missing or incorrectly typed required fields still fail safely. Business calculations and classifications, including health totals, wide-manager spans, and import confirmability, remain server-owned.

Keep presentation projections separate and named for their purpose: graph projections may reject duplicate identities or unsafe parent relationships after generated parsing, and session/setup adapters may select supported UI states. URL filters, `sessionStorage` recovery/navigation state, `window.__APP_CONFIG__`, and rendering-library adapters are browser-owned boundaries. A stored copy of an API response must reuse its generated schema before applying storage-specific identity or extra-field policy.

`npm run check:api-boundaries`, also included in `verify`, uses the TypeScript AST to report unknown-body `decode*` functions and exact-key checks in production code with their file and line. Its path-exact exceptions are limited to the configuration, URL-filter, and dedicated storage modules listed in `frontend/scripts/check-api-contract-boundaries.mjs`; feature API/model/page files are not exempt. Generated output and test sources are excluded. This narrow regression guard supports code review; it does not establish ownership for arbitrary renamed validation code.

## Frontend architecture

The React 19 application uses React Router Framework Mode as a client-only SPA and Material UI for the visual foundation. Its source and JavaScript toolchain are isolated under `frontend/`.

During Maven's resource lifecycle, React Router writes generated client files to `frontend/build/client`, then Maven copies them to `target/classes/static` for Spring Boot packaging. Generated assets never enter `src/main/resources/static` and are not committed. The executable JAR serves those files, while a narrow fallback forwards only HTML browser navigations to the SPA entry point; `/api` requests and missing asset paths retain normal backend errors.

## Authentication troubleshooting

- **Issuer validation fails:** compare `OIDC_ISSUER` byte-for-byte with the discovery document at `http://localhost:8081/.well-known/openid-configuration`. The toolkit advertises `http://localhost:8081/` with a trailing slash. Do not use `http://oidc` as the issuer.
- **The provider rejects the callback:** use the same browser origin throughout the flow. Only the two callback URLs listed above are registered; mixing ports 8080 and 5173 causes a redirect URI mismatch.
- **An unsafe API request returns `403`:** load `/api/csrf`, keep the session cookies, and return the token in `X-XSRF-TOKEN` (or submit the logout form's CSRF field). A valid login does not disable CSRF protection.
- **Flyway reports a checksum mismatch or the local schema differs from the current baseline:** the database predates the current `V1`. Follow [Database migration](#database-migration) and recreate it; repairing Flyway metadata does not update an incompatible schema.
- **Login or logout cannot reach the provider:** check that the toolkit is healthy with `curl --fail http://localhost:8081/healthz/ready` and that browser-facing URLs use `localhost:8081` while Compose backchannel URLs use `oidc:80`.
