# Generated Browser API Contracts Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make Spring-generated OpenAPI the single browser API contract and replace every handwritten API response decoder with generated TypeScript types and Zod schemas.

**Architecture:** Spring MVC controller signatures and browser DTOs remain authoritative. Springdoc emits a canonical, committed OpenAPI snapshot; `@hey-api/openapi-ts` generates ignored TypeScript and Zod artifacts from that snapshot for every frontend workflow. Feature APIs retain the existing authenticated transport and adapt structurally parsed values into explicitly named presentation/storage models only where required.

**Tech Stack:** Java 25, Spring Boot 4.1.1, Springdoc OpenAPI 3.2.1, Maven, Node 24.21.0, TypeScript 6.0.3, `@hey-api/openapi-ts` 0.99.0, Zod 4.6.7, Vitest 5.0.5.

**Spec:** `docs/superpowers/specs/2026-11-27-generated-api-contract-design.md`

## Global Constraints

- Preserve every endpoint URL, status, media type, authorization rule, payload, ETag/idempotency behaviour, and user-visible success/failure state.
- Keep Spring Boot at 4.1.1, Java at 25, Node at 24.21.0, and TypeScript at 6.0.3.
- Pin Springdoc at 3.2.1, `@hey-api/openapi-ts` at 0.99.0, and Zod at 4.6.7.
- Keep the existing `ApiRequest` wrapper; do not generate or adopt an HTTP client.
- Disable `/v3/api-docs` by default and enable it only through the `openapi` test/export profile.
- Treat `openapi/browser-api.json` as generated, committed input: update it only from live Springdoc output.
- Generate `frontend/app/api/generated/` on demand, ignore it in Git, and never put handwritten code there.
- Accept additive response properties; do not use exact-key checks or strict Zod objects for browser API responses.
- Keep browser-owned URL, `sessionStorage`, `window.__APP_CONFIG__`, and rendering-library validation local.
- Do not log payload contents or Zod issue values because responses may contain employee data.
- Completion means no handwritten browser API response-body decoder remains and `./mvnw test` passes.

## Review Focus

- **Absent versus explicit `null`:** session/setup and import-envelope tests must prove documented optional fields can be absent while documented nullable fields accept only `null` or their value type (Tasks 2, 4, 8, and 9).
- **Additive server fields:** representative simple, health, org-chart, and import responses with unknown object properties must still load successfully (Tasks 3, 6, 7, 8, and 9).
- **Import protocol mismatch:** malformed/missing/weak ETags, a body/header workflow mismatch, and a confirmation receipt for the wrong preview must remain indeterminate or fail safely (Task 8).
- **Recursive graph hazards:** duplicate position IDs, duplicate occupant IDs, cycles/mismatched parents, and embedded descendants in direct-report responses must fail the named graph projection without being treated as transport-shape failures (Task 7).
- **Malformed or extended errors:** known generated error envelopes classify correctly, extensions are tolerated, and malformed/unknown errors fall back without exposing response data (Tasks 3, 5, 8, and 9).

---

### Task 1: Add the Springdoc browser-contract endpoint and snapshot lifecycle

**Files:**
- Modify: `pom.xml`
- Modify: `src/main/resources/application.properties`
- Modify: `src/main/java/com/jm/simpleorgchart/auth/SecurityConfiguration.java`
- Create: `src/main/java/com/jm/simpleorgchart/api/BrowserOpenApiConfiguration.java`
- Create: `src/test/resources/application-openapi.properties`
- Create: `src/test/java/com/jm/simpleorgchart/api/OpenApiContractTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/api/OpenApiDisabledByDefaultTests.java`
- Create: `openapi/browser-api.json`

**Interfaces:**
- Produces: Springdoc JSON at `/v3/api-docs` only when profile `openapi` enables it.
- Produces: `BrowserOpenApiConfiguration.browserApi(): GroupedOpenApi`, matching `/api/**` and excluding non-browser/framework routes.
- Produces: canonical `openapi/browser-api.json` and update switch `-Dopenapi.snapshot.update=true`.

- [ ] **Step 1: Write the failing OpenAPI exposure and route-catalogue test**

Add `OpenApiContractTests` as a `@SpringBootTest`/`@AutoConfigureMockMvc` integration test using `PostgresIntegrationTest` and `@ActiveProfiles("openapi")`. Assert `/v3/api-docs` returns OpenAPI JSON whose paths include `/api/session`, `/api/csrf`, CRUD/setup/health/org-chart paths, both `/api/imports/users/**` and `/api/imports/organisation/**`, `/api/organisation-export`, and `/api/org-chart/image.svg`; assert no path begins `/mcp`, `/oauth2`, `/login`, or `/logout`.

- [ ] **Step 2: Run the focused test to verify it fails**

Run: `./mvnw -Dtest=OpenApiContractTests test -ntp`

Expected: FAIL because Springdoc is absent and `/v3/api-docs` is unavailable.

- [ ] **Step 3: Add API-only Springdoc and profile-gated configuration**

Add `org.springdoc:springdoc-openapi-starter-webmvc-api:3.2.1`. Set `springdoc.api-docs.enabled=false` in the main properties and enable it in `application-openapi.properties`. Add the grouped browser contract and an OpenAPI title/version. Permit `/v3/api-docs/**` in Spring Security; the endpoint remains absent unless explicitly enabled.

- [ ] **Step 4: Run the route-catalogue test to verify it passes**

Run: `./mvnw -Dtest=OpenApiContractTests test -ntp`

Expected: PASS for route inclusion/exclusion.

- [ ] **Step 5: Prove production-default OpenAPI exposure is disabled**

Add `OpenApiDisabledByDefaultTests` without the `openapi` profile. Assert the application context has no `OpenApiWebMvcResource` bean even though the security matcher exists.

Run: `./mvnw -Dtest=OpenApiDisabledByDefaultTests test -ntp`

Expected: PASS only after the main configuration disables API docs by default.

- [ ] **Step 6: Add a failing canonical snapshot assertion**

In `OpenApiContractTests`, canonicalize JSON by recursively sorting object keys while preserving array order. In normal mode compare live output with `openapi/browser-api.json`. In update mode write the canonical live document to that path. First run normal mode with no snapshot and assert the test fails with an actionable update command.

- [ ] **Step 7: Export the initial snapshot and verify drift detection**

Run: `./mvnw -Dtest=OpenApiContractTests -Dopenapi.snapshot.update=true test -ntp`

Then run: `./mvnw -Dtest=OpenApiContractTests test -ntp`

Expected: both commands PASS; the second compares rather than rewrites the tracked snapshot.

- [ ] **Step 8: Commit the contract foundation**

```bash
git add pom.xml src/main/resources/application.properties src/main/java/com/jm/simpleorgchart/api/BrowserOpenApiConfiguration.java src/main/java/com/jm/simpleorgchart/auth/SecurityConfiguration.java src/test/resources/application-openapi.properties src/test/java/com/jm/simpleorgchart/api/OpenApiContractTests.java src/test/java/com/jm/simpleorgchart/api/OpenApiDisabledByDefaultTests.java openapi/browser-api.json
git commit -m "build: generate browser OpenAPI contract"
```

### Task 2: Make operation, schema, error, and header metadata stable

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/auth/CsrfController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/auth/SessionController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/health/OrganisationHealthController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/jobrole/JobRoleController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgchart/OrgChartController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgchart/image/OrgChartImageController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationExportController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportDraftController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportDraftPreviewController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportPreviewDraftController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgimport/OrganisationImportWorkflowController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/position/PositionController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/setup/SetupController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/team/TeamController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserProfileController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportDraftController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportDraftPreviewController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportPreviewDraftController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportWorkflowController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/api/ApiError.java`
- Modify: `src/main/java/com/jm/simpleorgchart/api/BrowserOpenApiConfiguration.java`
- Modify: browser request/response DTOs referenced by those controllers, including `CsrfResponse.java`, `SessionResponse.java`, `OrganisationHealthResponse.java`, `JobRoleRequest.java`, `JobRoleResponse.java`, `OrgChartResponse.java`, `OrganisationDocumentV1.java`, organisation/user import request and response records, `PositionOccupantRequest.java`, `PositionRequest.java`, `PositionResponse.java`, `SetupResponse.java`, `TeamRequest.java`, `TeamResponse.java`, `TeamListResponse.java`, `UserRequest.java`, `UserResponse.java`, `UserListResponse.java`, `UserSearchResponse.java`, `UserProfileRequest.java`, `UserProfileResponse.java`, `ImportWorkflowResponse.java`, `ImportConfirmationRequest.java`, and `ImportApiError.java`
- Modify: `src/test/java/com/jm/simpleorgchart/api/OpenApiContractTests.java`
- Regenerate: `openapi/browser-api.json`

**Interfaces:**
- Produces: a unique descriptive `operationId` for every browser operation.
- Produces: stable component names for top-level and nested DTOs.
- Produces: reusable `ApiError`, concrete import error/envelope schemas, and `StrongEtag` header schema with the existing strong-ETag pattern.

Use these exact operation IDs so generated response-schema imports remain stable:

```text
getCsrf, getSession, getOrganisationHealth
createJobRole, getJobRole, listJobRoles, replaceJobRole, deleteJobRole
getFullOrgChart, getDefaultOrgChart, listOrgChartReports, getFocusedPositionOrgChart,
getFocusedUserOrgChart, getFocusedTeamOrgChart, renderOrgChartImage
exportOrganisation
createOrganisationImportDraft, getOrganisationImportDraft, updateOrganisationImportDraft,
createOrganisationImportPreview, getOrganisationImportPreview, revalidateOrganisationImportPreview,
confirmOrganisationImportPreview, returnOrganisationImportPreviewToDraft,
getOrganisationImportWorkflow
listPositions, getPosition, createPosition, replacePosition, deletePosition, assignPositionOccupant
createSetupJobRole, createSetupTeam, skipSetupTeam, completeSetupProfile
createTeam, searchTeams, getTeam, listTeams, replaceTeam, deleteTeam
createUser, getUser, searchUsers, listUsers, replaceUser, deleteUser
getProfile, replaceProfile
createUserImportDraft, getUserImportDraft, updateUserImportDraft,
createUserImportPreview, getUserImportPreview, revalidateUserImportPreview,
confirmUserImportPreview, returnUserImportPreviewToDraft, getUserImportWorkflow
```

- [ ] **Step 1: Write failing metadata contract assertions**

Extend `OpenApiContractTests` to assert:

```java
assertThat(operationIds).doesNotHaveDuplicates().allMatch(id -> !id.isBlank());
assertThat(components).containsKeys(
    "ApiError", "CsrfResponse", "SessionResponse", "TeamResponse", "PositionResponse",
    "UserResponse", "OrganisationHealthResponse", "OrgChartResponse",
    "UserImportDraftResponse", "UserImportPreviewResponse",
    "OrganisationImportDraftResponse", "OrganisationImportPreviewResponse", "StrongEtag");
```

Also assert representative UUID formats, enum values, integer minima, nullable/optional properties, multipart request parts, JSON/SVG content types, ETag response headers, `If-Match`/`Idempotency-Key` request headers, 204 bodies, and reusable error responses. Assert session/setup and import fields distinguish absent from explicit `null`.

- [ ] **Step 2: Run the focused test to verify it fails**

Run: `./mvnw -Dtest=OpenApiContractTests test -ntp`

Expected: FAIL on duplicate/inferred operation IDs, unstable nested/generic names, and missing header/error metadata.

- [ ] **Step 3: Add explicit transport metadata without business refinements**

Add `@Operation`, `@ApiResponse`, `@Parameter`, `@RequestBody`, and `@Schema` only where inference is incomplete. Name nested DTO components explicitly. Register `ApiError`, parameterized import shapes actually emitted by each controller, and `StrongEtag` through the OpenAPI configuration. Encode field-level transport facts (UUID, enum, nullability, non-negative integer, colour pattern) but do not encode aggregate sums, uniqueness, reporting parentage, confirmability, or the health wide-span threshold.

- [ ] **Step 4: Refresh and verify the canonical snapshot**

Run: `./mvnw -Dtest=OpenApiContractTests -Dopenapi.snapshot.update=true test -ntp`

Then run: `./mvnw -Dtest=OpenApiContractTests test -ntp`

Expected: PASS with stable operation/component/header/error assertions.

- [ ] **Step 5: Run representative controller regressions**

Run: `./mvnw -Dtest='SessionControllerTests,SecurityComponentTests,TeamControllerTests,UserControllerTests,OrganisationHealthControllerTests,OrgChartControllerTests,UserImportWorkflowControllerTests,OrganisationImportDraftControllerTests,OrganisationImportPreviewControllerTests' test -ntp`

Expected: PASS; annotations and configuration do not change wire behaviour.

- [ ] **Step 6: Commit stable contract metadata**

```bash
git add src/main/java src/test/java/com/jm/simpleorgchart/api/OpenApiContractTests.java openapi/browser-api.json
git commit -m "feat: describe the complete browser API contract"
```

### Task 3: Generate TypeScript and Zod artifacts on every frontend workflow

**Files:**
- Modify: `frontend/package.json`
- Modify: `frontend/package-lock.json`
- Modify: `.gitignore`
- Modify: `frontend/eslint.config.js`
- Create: `frontend/openapi-ts.config.ts`
- Create: `frontend/app/api/parse-response.ts`
- Create: `frontend/app/api/parse-response.test.ts`
- Generated/ignored: `frontend/app/api/generated/**`

**Interfaces:**
- Produces: `npm run generate:api` using `../openapi/browser-api.json` and output `app/api/generated`.
- Produces: generated TypeScript definitions plus Zod definition/request/response schemas; no SDK/client plugin.
- Produces: `parseApiResponse<T>(schema: z.ZodType<T>, value: unknown): T | null`.
- Produces: generated response symbols named `z<PascalCaseOperationId>Response` (for example `zListTeamsResponse`) and component symbols named `z<SchemaName>` through explicit generator naming configuration.

- [ ] **Step 1: Write failing generated-boundary tests**

Add tests importing the expected generated team success/error/request symbols and asserting:

```ts
expect(parseApiResponse(zListTeamsResponse, [{ id, name: "Platform", colour: "#123abc", teamSize: 1, added: true }]))
  .toEqual([{ id, name: "Platform", colour: "#123abc", teamSize: 1 }]);
expect(parseApiResponse(zListTeamsResponse, [{ id, name: "Platform", colour: 7, teamSize: 1 }]))
  .toBeNull();
expect(zApiError.safeParse({ status: 409, code: "X", message: "x", path: "/api/x", traceId: "new" }).success)
  .toBe(true);
```

Add a compile-only `satisfies TeamRequest` fixture for a generated request type.

- [ ] **Step 2: Run the focused frontend test to verify it fails**

Run: `cd frontend && npm test -- app/api/parse-response.test.ts`

Expected: FAIL because the generator, Zod, generated modules, and parser do not exist.

- [ ] **Step 3: Install pinned tools and configure deterministic generation**

Install exact `@hey-api/openapi-ts@0.99.0` as a dev dependency and `zod@4.6.7` as a runtime dependency. Configure only `@hey-api/typescript` and Zod plugins with definitions, requests, and responses enabled and object schemas non-strict. Add explicit source commands (`lint:source`, `typecheck:source`, `test:source`) so `dev`, `build`, `lint`, `typecheck`, `test`, and `verify` generate once before consuming output. Ignore the output directory and exclude it from direct linting.

- [ ] **Step 4: Implement the minimal safe parser**

Implement `parseApiResponse` with `safeParse`; return parsed documented fields or `null`, and never log input or Zod issues.

- [ ] **Step 5: Verify generation, parsing, and a clean build**

Run: `cd frontend && npm run generate:api && npm run test:source -- app/api/parse-response.test.ts && npm run typecheck:source`

Expected: PASS and `git status --short` does not list `frontend/app/api/generated`.

- [ ] **Step 6: Commit frontend generation**

```bash
git add .gitignore frontend/package.json frontend/package-lock.json frontend/eslint.config.js frontend/openapi-ts.config.ts frontend/app/api/parse-response.ts frontend/app/api/parse-response.test.ts
git commit -m "build: generate frontend API schemas"
```

### Task 4: Migrate session, CSRF, setup, teams, and job roles

**Files:**
- Modify: `frontend/app/auth/session.ts`
- Modify: `frontend/app/auth/session.test.ts`
- Modify: `frontend/app/features/setup/model.ts`
- Modify: `frontend/app/features/setup/model.test.ts`
- Modify: `frontend/app/features/setup/api.ts`
- Modify: `frontend/app/features/setup/api.test.ts`
- Modify: `frontend/app/features/teams/model.ts`
- Modify: `frontend/app/features/teams/model.test.ts`
- Modify: `frontend/app/features/teams/api.ts`
- Modify: `frontend/app/features/teams/api.test.ts`
- Modify: `frontend/app/features/job-roles/model.ts`
- Modify: `frontend/app/features/job-roles/model.test.ts`
- Modify: `frontend/app/features/job-roles/api.ts`
- Modify: `frontend/app/features/job-roles/api.test.ts`

**Interfaces:**
- Produces: generated transport aliases for team/job-role/request types.
- Produces: `toSessionState(SessionResponse): SessionState | null` and `toSetupState(SetupResponse): SetupState | null` as presentation discriminant adapters, not transport decoders.
- Consumes: generated operation schemas and `parseApiResponse` from Task 3.

- [ ] **Step 1: Rewrite boundary tests first**

Change tests to expect additive fields on session/setup/team/job-role payloads to succeed, missing or wrongly typed required fields to fail through generated schemas, and invalid session/setup discriminant combinations to fail only in `toSessionState`/`toSetupState`. Keep existing network/status and request assertions. Add known generated `ApiError` extensions to delete/conflict tests.

- [ ] **Step 2: Run the focused tests to verify the new expectations fail**

Run: `cd frontend && npm run generate:api && npm run test:source -- app/auth/session.test.ts app/features/setup/model.test.ts app/features/setup/api.test.ts app/features/teams/model.test.ts app/features/teams/api.test.ts app/features/job-roles/model.test.ts app/features/job-roles/api.test.ts`

Expected: FAIL because exact/manual decoders still reject extensions and APIs do not use generated schemas.

- [ ] **Step 3: Replace transport types and decoders**

Alias simple feature transport types to generated types, parse each operation with its generated response schema, and type request payloads with generated request types. Retain local picker/form types only when they intentionally differ. Replace session/setup field checks with generated parsing followed by the named local discriminant adapters. Remove handwritten `isRecord`, exact-key, enum, colour, list, and error-body decoding used solely for these API responses.

- [ ] **Step 4: Verify the migrated boundaries**

Run the Task 4 focused test command again, then run: `cd frontend && npm run typecheck`

Expected: PASS.

- [ ] **Step 5: Commit the first feature migration**

```bash
git add frontend/app/auth frontend/app/features/setup frontend/app/features/teams frontend/app/features/job-roles
git commit -m "refactor: use generated catalogue API contracts"
```

### Task 5: Migrate positions, users, profile, and reusable API errors

**Files:**
- Modify: `frontend/app/conflict-response.ts`
- Create: `frontend/app/conflict-response.test.ts`
- Modify: `frontend/app/features/positions/model.ts`
- Modify: `frontend/app/features/positions/model.test.ts`
- Modify: `frontend/app/features/positions/api.ts`
- Modify: `frontend/app/features/positions/api.test.ts`
- Modify: `frontend/app/features/users/model.ts`
- Modify: `frontend/app/features/users/model.test.ts`
- Modify: `frontend/app/features/users/api.ts`
- Modify: `frontend/app/features/users/api.test.ts`
- Modify: `frontend/app/features/profile/model.ts`
- Modify: `frontend/app/features/profile/model.test.ts`
- Modify: `frontend/app/features/profile/api.ts`
- Modify: `frontend/app/features/profile/api.test.ts`

**Interfaces:**
- Produces: generated aliases/adapters for `Position`, `User`, `UserPage`, `UserSearchOption`, and `Profile`.
- Produces: `parseApiError(response: Response): Promise<ApiError | null>` backed by generated `zApiError`.
- Retains: `normalizeSupplierName`, form/query types, and picker projections as frontend-owned logic.

- [ ] **Step 1: Write failing additive/aggregate/error tests**

Add tests proving position/user/profile additions are accepted, pagination totals inconsistent with `users.length` do not become a transport failure, malformed field types still fail, and extended generated errors still classify reporting cycles/in-use/admin conflicts. Preserve exact outgoing request assertions with payloads declared `satisfies` their generated request types.

- [ ] **Step 2: Run the focused tests to verify they fail**

Run: `cd frontend && npm run generate:api && npm run test:source -- app/conflict-response.test.ts app/features/positions/model.test.ts app/features/positions/api.test.ts app/features/users/model.test.ts app/features/users/api.test.ts app/features/profile/model.test.ts app/features/profile/api.test.ts`

Expected: FAIL against manual exact-key, pagination, role, UUID, and error checks.

- [ ] **Step 3: Migrate structural parsing and retain only local transformations**

Use generated operation schemas for every success/error body and generated request types for saves. Remove response-only validators and pagination arithmetic. Keep normalization and projection functions whose inputs are already parsed. Use generated `ApiError` parsing before classifying `code`; unknown/malformed bodies retain current safe fallback results.

- [ ] **Step 4: Verify feature and page regressions**

Run the Task 5 focused command, then: `cd frontend && npm run test:source -- app/features/users/users-page.test.tsx app/features/profile/profile-page.test.tsx app/features/positions/positions-page.test.tsx`

Expected: PASS.

- [ ] **Step 5: Commit the core CRUD migration**

```bash
git add frontend/app/conflict-response.ts frontend/app/conflict-response.test.ts frontend/app/features/positions frontend/app/features/users frontend/app/features/profile
git commit -m "refactor: use generated people API contracts"
```

### Task 6: Remove organisation-health business rules from transport parsing

**Files:**
- Modify: `frontend/app/features/organisation-health/model.ts`
- Modify: `frontend/app/features/organisation-health/model.test.ts`
- Modify: `frontend/app/features/organisation-health/api.ts`
- Modify: `frontend/app/features/organisation-health/api.test.ts`
- Modify if type imports change: `frontend/app/features/organisation-health/organisation-overview.tsx`
- Modify if type imports change: `frontend/app/features/organisation-health/organisation-attention.tsx`

**Interfaces:**
- Produces: organisation-health type aliases/selectors derived from generated `OrganisationHealthResponse`.
- Consumes: generated `zGetOrganisationHealthResponse` (stable operation ID from Task 2).

- [ ] **Step 1: Write the failing server-authority tests**

Replace decoder-internal assertions with API-boundary assertions. A payload with extra fields and deliberately inconsistent aggregate totals, average/max relationships, root counts, vacancy classifications, or a `wideManagerSpans.directReportCount` of 10 must still return `{ status: "success" }`. Wrong primitive/array/null shapes must still return `{ status: "failure" }`.

- [ ] **Step 2: Run the focused health tests to verify they fail**

Run: `cd frontend && npm run generate:api && npm run test:source -- app/features/organisation-health/model.test.ts app/features/organisation-health/api.test.ts`

Expected: FAIL because the handwritten decoder enforces aggregate consistency and the wide-span threshold.

- [ ] **Step 3: Replace the decoder with generated structural parsing**

Delete `exactKeys`, UUID/name/count/average helpers, uniqueness checks, aggregate arithmetic, vacancy cross-checks, and the `directReportCount > 10` rule. Alias/select generated types needed by the components and parse only with the generated operation response schema.

- [ ] **Step 4: Verify health loading and rendering**

Run: `cd frontend && npm run test:source -- app/features/organisation-health app/routes/home.test.tsx && npm run typecheck`

Expected: PASS; inconsistent-but-structural data renders rather than causing the dashboard load failure.

- [ ] **Step 5: Commit the health boundary**

```bash
git add frontend/app/features/organisation-health frontend/app/routes/home.test.tsx
git commit -m "refactor: trust generated organisation health contract"
```

### Task 7: Separate org-chart transport schemas from graph invariants

**Files:**
- Modify: `frontend/app/features/org-chart/api.ts`
- Modify: `frontend/app/features/org-chart/api.test.ts`
- Modify: `frontend/app/features/org-chart/model.ts`
- Modify: `frontend/app/features/org-chart/model.test.ts`
- Modify: `frontend/app/features/org-chart/vacancy.test.ts`
- Modify as required: `frontend/app/features/org-chart/org-chart-page.test.tsx`

**Interfaces:**
- Produces: `projectPositionForest(value: GeneratedOrgChartResponse[], rootManagerId: string | null | undefined): PositionTreeNode[] | null`.
- Produces: `projectFocusedPosition(value): PositionTreeNode | null` and `projectDirectReports(value, managerPositionId): PositionTreeNode[] | null`.
- Consumes: a generated operation-specific schema before any projection runs.

- [ ] **Step 1: Write failing transport-versus-projection tests**

Add one test proving an additive field survives transport parsing. Add separate projection tests for duplicate position IDs, duplicate occupant IDs, occupancy/occupant mismatches, cycles or manager-parent mismatches, `reportCount < reports.length`, a focused root with the wrong parent, and direct-report payloads containing embedded descendants. Assert structural type errors fail parsing, while graph hazards parse successfully and then fail the named projection.

- [ ] **Step 2: Run the focused tests to verify they fail**

Run: `cd frontend && npm run generate:api && npm run test:source -- app/features/org-chart/api.test.ts app/features/org-chart/model.test.ts app/features/org-chart/vacancy.test.ts`

Expected: FAIL because the current recursive decoder mixes both responsibilities.

- [ ] **Step 3: Parse first, then project**

Move recursive identity, occupancy, manager, and loaded-descendant checks into the named model projection functions. API loaders first call their generated response schema, then the appropriate projection. Keep current `{ status: "failure" }` outcomes and graph safety; remove all field-by-field transport decoding and exact-key checks from `api.ts`.

- [ ] **Step 4: Verify chart requests, incremental loading, and rendering failure states**

Run: `cd frontend && npm run test:source -- app/features/org-chart app/features/full-org-chart`

Expected: PASS, including focused/full/team/direct-report and vacancy cases.

- [ ] **Step 5: Commit the chart separation**

```bash
git add frontend/app/features/org-chart frontend/app/features/full-org-chart
git commit -m "refactor: separate org chart contract and projection"
```

### Task 8: Migrate the shared import protocol and user-import contracts

**Files:**
- Modify: `frontend/app/features/import-workflow/model.ts`
- Modify: `frontend/app/features/import-workflow/protocol.ts`
- Modify: `frontend/app/features/import-workflow/protocol.test.ts`
- Modify: `frontend/app/features/user-import/model.ts`
- Modify: `frontend/app/features/user-import/model.test.ts`
- Modify: `frontend/app/features/user-import/api.ts`
- Modify: `frontend/app/features/user-import/api.test.ts`
- Modify only for generated-schema reuse: `frontend/app/features/import-workflow/pending-confirmation.ts`
- Modify only for generated-schema reuse: `frontend/app/features/user-import/import-navigation-state.ts`

**Interfaces:**
- Produces: `parseImportError(schema, value, responseStatus)` using generated error schemas.
- Produces: `attachWorkflowEtag(parsedWorkflow, headerEtag): ImportWorkflow<D, P> | null` using generated `StrongEtag` validation.
- Produces: `requestImportConfirmation(request, path, previewId, etag, idempotencyKey, responseSchema)` with a Zod schema instead of a handwritten decoder callback.
- Retains: browser-owned pending-confirmation/navigation storage validation.

- [ ] **Step 1: Write failing generated protocol tests**

Use concrete generated user-import workflow/error/receipt schemas in protocol tests. Prove additive fields are accepted; missing/wrongly typed required fields are rejected; empty/draft/preview optional-null distinctions remain correct; weak/missing ETags fail; wrong confirmation preview IDs remain indeterminate; extended known errors classify; malformed/unknown errors fail safely. Add payloads whose summary totals or `valid`/`confirmable` combinations disagree and expect structural success.

- [ ] **Step 2: Run the focused tests to verify they fail**

Run: `cd frontend && npm run generate:api && npm run test:source -- app/features/import-workflow/protocol.test.ts app/features/user-import/model.test.ts app/features/user-import/api.test.ts`

Expected: FAIL because the shared protocol and user models still depend on handwritten decoders and cross-field rules.

- [ ] **Step 3: Refactor the shared protocol around generated schemas**

Replace decoder callbacks with generated Zod schemas, validate ETags through the generated component schema, attach header state after body parsing, and retain status/idempotency classifications. Parse user import drafts, previews, issues, workflow envelopes, mutation errors, and receipts with operation-specific generated schemas. Map to local etagged/state types only where the UI shape differs. Remove exact keys, summary arithmetic, enum replicas, and server transition assertions.

- [ ] **Step 4: Reuse generated schemas at stored-response boundaries**

Keep pending/navigation records local. Where session storage persists a server receipt or API-shaped identifier, compose its storage validator from the generated schema before applying storage-only version/step policy; do not reintroduce a second API shape definition.

- [ ] **Step 5: Verify the entire user-import workflow**

Run: `cd frontend && npm run test:source -- app/features/import-workflow app/features/user-import`

Expected: PASS, including upload, draft, preview, revalidation, stale, confirmation, resume, and storage cases.

- [ ] **Step 6: Commit the shared/user import migration**

```bash
git add frontend/app/features/import-workflow frontend/app/features/user-import
git commit -m "refactor: use generated user import contracts"
```

### Task 9: Migrate organisation-import contracts and stored confirmation results

**Files:**
- Modify: `frontend/app/features/organisation-data/model.ts`
- Modify: `frontend/app/features/organisation-data/model.test.ts`
- Modify: `frontend/app/features/organisation-data/api.ts`
- Modify: `frontend/app/features/organisation-data/api.test.ts`
- Modify: `frontend/app/features/organisation-data/confirmation-result.ts`
- Create: `frontend/app/features/organisation-data/confirmation-result.test.ts`
- Modify as required: `frontend/app/features/organisation-data/organisation-data-page.tsx`
- Modify as required: `frontend/app/features/organisation-data/organisation-data-page.test.tsx`

**Interfaces:**
- Consumes: Task 8's schema-driven shared import protocol.
- Produces: organisation-import generated transport aliases and local etagged presentation types.
- Produces: stored confirmation validation composed from the generated confirmation schema.

- [ ] **Step 1: Write failing additive and server-authority tests**

Add draft/preview/receipt tests with additive properties and inconsistent summary/catalogue/position totals that must parse. Keep wrong field types, unknown enum values, missing required fields, malformed ETags, and wrong confirmation preview IDs as safe failures. Prove stored receipts use the same generated response schema while rejecting unrelated storage values.

- [ ] **Step 2: Run the focused tests to verify they fail**

Run: `cd frontend && npm run generate:api && npm run test:source -- app/features/organisation-data/model.test.ts app/features/organisation-data/api.test.ts app/features/organisation-data/confirmation-result.test.ts`

Expected: FAIL because the organisation decoder duplicates shape, summary, action, and cross-field rules.

- [ ] **Step 3: Replace organisation transport decoding**

Parse concrete organisation workflow/mutation/error/receipt operation schemas, attach ETags through Task 8, and adapt parsed payloads to local feature state. Remove `record(...keys)`, manual arrays/enums/colours/counts, action before/after reconciliation, summary reconciliation, and confirmability assertions. Keep only browser-storage/navigation or presentation transforms with explicit names.

- [ ] **Step 4: Verify the complete organisation-data workflow**

Run: `cd frontend && npm run test:source -- app/features/organisation-data`

Expected: PASS across upload, resolution, preview, revalidation, confirmation, restoration, and stored receipt behaviour.

- [ ] **Step 5: Commit the organisation-import migration**

```bash
git add frontend/app/features/organisation-data
git commit -m "refactor: use generated organisation import contracts"
```

### Task 10: Enforce the boundary, remove dead code, document the workflow, and verify everything

**Files:**
- Create: `frontend/scripts/check-api-contract-boundaries.mjs`
- Create: `frontend/scripts/check-api-contract-boundaries.test.ts`
- Modify: `frontend/package.json`
- Modify: `README.md`
- Modify/delete: obsolete decoder tests and helpers reported by `rg`
- Modify if final metadata changed: `openapi/browser-api.json`

**Interfaces:**
- Produces: `findManualApiDecoders(sourceText, fileName): BoundaryViolation[]` using the TypeScript compiler API.
- Produces: `npm run check:api-boundaries`, included in `npm run verify`.
- Produces: documented `./mvnw -Dtest=OpenApiContractTests -Dopenapi.snapshot.update=true test -ntp` and `npm run generate:api` workflows.

- [ ] **Step 1: Write the failing guard unit test**

Using controlled source strings, assert the guard reports a production function such as `decodeTeam(value: unknown)` and an API exact-key helper, but does not report `decodeHealthFilter(value: string | null)`, allowlisted `sessionStorage`/URL/config validators, generated code, or named projection functions.

- [ ] **Step 2: Run the guard test to verify it fails**

Run: `cd frontend && npm run generate:api && npm run test:source -- scripts/check-api-contract-boundaries.test.ts`

Expected: FAIL because the guard does not exist.

- [ ] **Step 3: Implement the AST-based policy guard and scan production code**

Use the installed TypeScript compiler API rather than regex-only source checks. Report file/line and the forbidden decoder/exact-key construct. Add the repository scan command to `verify`. Allowlist only browser-owned state/configuration files named in the design; do not allowlist feature API/model files to make the current tree pass.

- [ ] **Step 4: Run the guard and remove every remaining transport decoder**

Run:

```bash
cd frontend
npm run check:api-boundaries
rg -n "decode[A-Z]|exactKeys|hasExactKeys|Object\.keys\(.*length" app --glob '*.ts' --glob '*.tsx'
```

Expected: the guard exits 0. Remaining `decode*` occurrences are only browser-owned URL/storage/configuration validation or tests; no browser API response-body field walker remains.

- [ ] **Step 5: Document contract ownership and update workflow**

Update the README with the authority chain, snapshot refresh command, generated-directory rule, frontend generation commands, additive-field policy, and distinction between transport parsing and presentation/storage projections.

- [ ] **Step 6: Verify deterministic contract and frontend generation**

Run:

```bash
./mvnw -Dtest=OpenApiContractTests test -ntp
cd frontend
npm run verify
git status --short
```

Expected: contract and frontend verification PASS; generated output is absent from Git status; only intentional tracked edits are present.

- [ ] **Step 7: Run the complete repository suite**

Run: `./mvnw test -ntp`

Expected: all Java tests, frontend lint, generated-code type checking, boundary guard, and frontend tests PASS with no warnings or omitted failures.

- [ ] **Step 8: Commit the enforcement and documentation**

```bash
git add README.md frontend/package.json frontend/package-lock.json frontend/scripts frontend/app openapi/browser-api.json
git commit -m "test: enforce generated API contracts"
```

## Self-review record

- **Spec coverage:** Tasks 1–3 establish the authority/generation chain; Tasks 4–9 migrate every current browser API decoder group; Task 10 enforces zero handwritten API transport decoders and documents operation.
- **Step scan:** Each task has a red test, focused implementation, focused green verification, and independently reviewable commit. Generated/configuration setup is folded into the first deliverable that consumes it.
- **Type consistency:** Feature tasks consume only generated schema/type names stabilized by Task 2 and `parseApiResponse` from Task 3. Import tasks share the schema-driven protocol introduced by Task 8.
- **Review focus:** Each of the five failure classes is pinned to named tests in the owning task.
- **Proportion:** The plan names boundaries, symbols, assertions, and commands without transcribing controller annotations, generated artifacts, or decoder replacements.
