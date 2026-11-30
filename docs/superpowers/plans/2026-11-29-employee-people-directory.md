# Employee People Directory Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a privacy-safe employee people directory with global typed custom fields, profile photo upload, self-service visibility, administrator oversight, comprehensive search, organisational relationships, and dynamic-org-chart navigation.

**Architecture:** Keep standard person and position concepts strongly typed, add a global profile-field policy registry plus relational typed custom values, and build separate employee-filtered and administrator-complete projections. PostgreSQL owns bounded search/photo persistence; Spring services enforce privacy before serialization or search; React feature modules consume generated contracts and keep route/search/drawer state local.

**Tech Stack:** Java 25, Spring Boot 4.1.1, Spring MVC/Security/Data JPA, PostgreSQL/Flyway, OpenAPI/springdoc, React 19, TypeScript 6, React Router 7, Material UI 9, Zod 4, Vitest/Testing Library, Maven-managed Node 24.21.0.

**Spec:** `docs/superpowers/specs/2026-11-28-employee-people-directory-design.md`

## Global Constraints

- Preserve `app_user` ownership of identity/security and `org_position` ownership of role, team, manager, and vacancy structure.
- All populated active fields are employee-visible by default; only a legal `HIDDEN_FROM_DIRECTORY` override hides a value.
- Full name, job role, team, manager chain, occupied direct reports, and occupied peers are never hideable.
- Employee-directory filtering applies even when an administrator uses Directory; administrator People remains complete.
- Hidden values must not affect employee payloads, search matches/ranking/counts/snippets, charts, pickers, photos, errors, logs, or caches.
- New profile/custom fields do not enter MCP, CSV, or organisation JSON contracts in this delivery.
- Custom types are exactly short text, long text, decimal, boolean, calendar date, HTTPS URL, email, phone, single select, and multi-select; no arbitrary JSON or rich/executable content.
- Limit installations to 100 active custom fields, 100 active options per select, and 50 selected options per multi-select value.
- Accept only bounded decoded/re-encoded JPEG/PNG avatars; do not retain originals or add an object store/image dependency.
- Keep generated frontend API code machine-owned and ignored; update `openapi/browser-api.json` through the documented snapshot command.
- Rewrite consolidated Flyway `V1`; this unreleased application uses a fresh database and coordinated frontend/backend deployment.
- Use `OrganisationWriteGuard`, preserve effective no-op revisions, and use ETags/optimistic versions for profile/definition replacement.
- Do not add React Query, Redux, a global form engine, a search service, another deployable, or production analytics.

## Review Focus

- A value hidden immediately after being searchable must disappear atomically from result membership, rank, snippets, detail, charts, and photo access; Task 4 and Task 6 pin this.
- Deactivating/reactivating selected options or making a field non-hideable must preserve archives without silently retaining illegal privacy overrides; Task 3 pins this.
- Same-name people must remain distinguishable in structural pickers after ordinary-user email disclosure is removed; Task 6 and Task 13 pin this.
- Corrupt, oversized, high-pixel, metadata-bearing, animated, or content-type-mismatched photos must fail without storing bytes or leaking diagnostics; Task 8 pins this.
- A stale profile/definition save from a second tab must fail as a whole and preserve the browser draft; Task 7, Task 9, and Task 14 pin this.

---

## Planned File Ownership

### Backend

- `profilefield/` owns global system/custom field metadata, options, typed custom-value commands, invariants, and administrator definition lifecycle.
- `personprofile/` owns optional standard profile facts, ordered skills/expertise/links, privacy overrides, photo storage, and self/admin profile commands.
- `directory/` owns privacy-filtered read DTOs, search projection, relationship reads, directory authorization, and directory/photo controllers.
- `user/` continues to own identity, roles, onboarding, administrator People, and the existing atomic self-profile/position workflow; it delegates enrichment to `personprofile`.
- `orgchart/` and `position/` retain structural reads but expose only their newly defined narrow employee-safe contracts.

### Frontend

- `features/directory/` owns directory models, API adapters, search lifecycle, cards, detail surface, relationships, and route state.
- `features/profile/` owns self-editing, dynamic value editors, visibility controls, ETag conflict handling, and photo commands.
- `features/profile-fields/` owns administrator global-definition management.
- `features/users/` owns the complete administrator person profile and keeps roles/onboarding out of directory code.
- `features/org-chart/` owns the explicit selected-node **View profile** action but no directory state.

## Task 1: Global field-policy registry and baseline schema

**Files:**
- Modify: `src/main/resources/db/migration/V1__initialise_db.sql`
- Create: `src/main/java/com/jm/simpleorgchart/profilefield/ProfileFieldOrigin.java`
- Create: `src/main/java/com/jm/simpleorgchart/profilefield/SystemFieldShape.java`
- Create: `src/main/java/com/jm/simpleorgchart/profilefield/CustomFieldType.java`
- Create: `src/main/java/com/jm/simpleorgchart/profilefield/SystemProfileField.java`
- Create: `src/main/java/com/jm/simpleorgchart/profilefield/ProfileFieldDefinition.java`
- Create: `src/main/java/com/jm/simpleorgchart/profilefield/ProfileFieldDefinitionRepository.java`
- Create: `src/main/java/com/jm/simpleorgchart/profilefield/ProfileFieldCatalogue.java`
- Test: `src/test/java/com/jm/simpleorgchart/profilefield/ProfileFieldDefinitionTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/profilefield/ProfileFieldDefinitionRepositoryTests.java`

**Interfaces:**
- Produces: `SystemProfileField` as the authority for stable system keys, shapes, seed IDs, initial hideability, and locks.
- Produces: `ProfileFieldCatalogue.require(UUID)`, `requireSystem(SystemProfileField)`, and `listActive()` for later services.
- Produces: schema tables `profile_field_definition` and `profile_field_option` with optimistic row versions and origin/shape/type checks.

- [ ] **Step 1: Write failing domain and repository tests**

  Add tests named `systemFieldsMatchTheSeededPrivacyMatrix`, `systemDefinitionsRejectIllegalShapeOrTypeCombinations`, `customDefinitionsRequireCustomTypes`, and `activeLabelsAreCaseInsensitivelyUnique`. Assert the six mandatory definitions are locked non-hideable, the thirteen optional system definitions start hideable, and a custom definition cannot carry a system shape.

- [ ] **Step 2: Run the focused tests and confirm schema/domain failures**

  Run: `./mvnw -Dtest='ProfileFieldDefinitionTests,ProfileFieldDefinitionRepositoryTests' test -ntp`

  Expected: FAIL because the tables and profile-field types do not exist.

- [ ] **Step 3: Add the metadata schema and field-definition domain**

  Implement immutable system keys and seed rows for `fullName`, `preferredName`, `pronouns`, `email`, `supplierName`, `photo`, `location`, `timeZone`, `phone`, `workingPattern`, `responsibilities`, `skills`, `expertise`, `links`, `jobRole`, `team`, `managerChain`, `directReports`, and `teamPeers`. Add database checks so `SYSTEM` has only a system shape and `CUSTOM` has only a custom type.

- [ ] **Step 4: Implement `ProfileFieldCatalogue` and make the focused tests pass**

  Keep catalogue reads transactional/read-only, fail on missing/inconsistent seed definitions, and return deterministic display order.

- [ ] **Step 5: Verify and commit**

  Run: `./mvnw -Dtest='ProfileFieldDefinitionTests,ProfileFieldDefinitionRepositoryTests' test -ntp`

  Expected: PASS.

  Commit: `feat: add global profile field policy registry`

## Task 2: Standard person profile and visibility invariants

**Files:**
- Modify: `src/main/resources/db/migration/V1__initialise_db.sql`
- Create: `src/main/java/com/jm/simpleorgchart/personprofile/PersonProfile.java`
- Create: `src/main/java/com/jm/simpleorgchart/personprofile/PersonProfileLink.java`
- Create: `src/main/java/com/jm/simpleorgchart/personprofile/ProfileLinkType.java`
- Create: `src/main/java/com/jm/simpleorgchart/personprofile/PersonProfileRepository.java`
- Create: `src/main/java/com/jm/simpleorgchart/personprofile/PersonFieldVisibility.java`
- Create: `src/main/java/com/jm/simpleorgchart/personprofile/PersonFieldVisibilityRepository.java`
- Create: `src/main/java/com/jm/simpleorgchart/personprofile/StandardProfileCommand.java`
- Create: `src/main/java/com/jm/simpleorgchart/personprofile/PersonProfileService.java`
- Test: `src/test/java/com/jm/simpleorgchart/personprofile/PersonProfileTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/personprofile/PersonProfileServiceTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/personprofile/PersonProfileRepositoryTests.java`

**Interfaces:**
- Consumes: field definitions from Task 1.
- Produces: `PersonProfileService.getOrCreate(UUID personId)` and `replaceStandard(UUID, StandardProfileCommand, Set<UUID> hiddenDefinitionIds, long expectedVersion)`.
- Produces: `PersonProfileSnapshot` containing standard values, ordered tags/links, legal hidden field IDs, and version for later assemblers.

- [ ] **Step 1: Write failing profile/value/privacy tests**

  Cover trimmed optional scalars, valid IANA zone IDs, ordered case-insensitively unique skills/expertise, HTTPS-only links, safe phone grammar/digits search form, visible-by-default, illegal structural hiding, empty-value override deletion, and no-op version/revision preservation.

- [ ] **Step 2: Run the focused tests and confirm failures**

  Run: `./mvnw -Dtest='PersonProfileTests,PersonProfileServiceTests,PersonProfileRepositoryTests' test -ntp`

  Expected: FAIL because standard profile/visibility persistence is absent.

- [ ] **Step 3: Add relational standard-profile persistence**

  Add `person_profile`, ordered skill, expertise, link, and `person_field_visibility` tables with foreign keys, uniqueness, bounds, row versions, and cascade semantics. Do not add nullable enrichment columns to `app_user`.

- [ ] **Step 4: Implement standard replacement and privacy validation**

  Validate fields through `ProfileFieldCatalogue`; accept only populated, active, user-hideable definition IDs; delete overrides when values clear; use `OrganisationWriteGuard`; reject stale `expectedVersion` without partial mutation.

- [ ] **Step 5: Verify and commit**

  Run: `./mvnw -Dtest='PersonProfileTests,PersonProfileServiceTests,PersonProfileRepositoryTests' test -ntp`

  Expected: PASS.

  Commit: `feat: persist standard directory profiles and privacy`

## Task 3: Typed custom definitions, options, and person values

**Files:**
- Modify: `src/main/resources/db/migration/V1__initialise_db.sql`
- Create: `src/main/java/com/jm/simpleorgchart/profilefield/ProfileFieldOption.java`
- Create: `src/main/java/com/jm/simpleorgchart/profilefield/CustomFieldDefinitionCommand.java`
- Create: `src/main/java/com/jm/simpleorgchart/profilefield/CustomFieldDefinitionService.java`
- Create: `src/main/java/com/jm/simpleorgchart/personprofile/CustomProfileValue.java`
- Create: `src/main/java/com/jm/simpleorgchart/personprofile/CustomProfileValueCommand.java`
- Create: `src/main/java/com/jm/simpleorgchart/personprofile/PersonCustomFieldValue.java`
- Create: `src/main/java/com/jm/simpleorgchart/personprofile/PersonCustomFieldValueRepository.java`
- Create: `src/main/java/com/jm/simpleorgchart/personprofile/CustomProfileValueService.java`
- Test: `src/test/java/com/jm/simpleorgchart/profilefield/CustomFieldDefinitionServiceTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/personprofile/CustomProfileValueServiceTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/personprofile/CustomProfileValueRepositoryTests.java`

**Interfaces:**
- Consumes: Task 1 catalogue and Task 2 visibility repository.
- Produces: definition create/replace/activate/deactivate/delete commands with expected versions.
- Produces: sealed `CustomProfileValue` variants and `CustomProfileValueService.replaceActiveValues(UUID, List<CustomProfileValueCommand>)` that preserve employee-invisible archived selections.

- [ ] **Step 1: Write failing type/limit/lifecycle tests**

  Exercise every custom type, `NUMERIC(30,10)` canonical string rules, phone bounds, HTTPS/email parsing, option ownership, 100/100/50 limits, immutable key/type, delete-only-when-unused, and definition no-ops.

- [ ] **Step 2: Add the option-retirement Review Focus tests**

  Assert deactivating a selected single option archives it and removes an otherwise orphaned hidden override; mixed multi-select retains active choices and its field override; reactivating the sole archived choice republishes it visible; employee replacement preserves inactive choices it never received.

- [ ] **Step 3: Run focused tests and confirm failures**

  Run: `./mvnw -Dtest='CustomFieldDefinitionServiceTests,CustomProfileValueServiceTests,CustomProfileValueRepositoryTests' test -ntp`

  Expected: FAIL because custom persistence/services are absent.

- [ ] **Step 4: Implement typed schema and lifecycle services**

  Use `(definition_id, custom_value_type)` foreign keys and exactly-one-value checks for scalar rows; definition-owned options for selects; a unique child table for multi-select choices; archived rows for inactive definitions/options. Keep decimal wire/domain values as canonical strings/`BigDecimal`.

- [ ] **Step 5: Verify and commit**

  Run: `./mvnw -Dtest='CustomFieldDefinitionServiceTests,CustomProfileValueServiceTests,CustomProfileValueRepositoryTests' test -ntp`

  Expected: PASS.

  Commit: `feat: add typed custom profile fields`

## Task 4: Atomic privacy-aware search projection

**Files:**
- Modify: `src/main/resources/db/migration/V1__initialise_db.sql`
- Create: `src/main/java/com/jm/simpleorgchart/directory/DirectorySearchQuery.java`
- Create: `src/main/java/com/jm/simpleorgchart/directory/DirectorySearchDocument.java`
- Create: `src/main/java/com/jm/simpleorgchart/directory/DirectorySearchDocumentRepository.java`
- Create: `src/main/java/com/jm/simpleorgchart/directory/DirectorySearchProjector.java`
- Create: `src/main/java/com/jm/simpleorgchart/directory/DirectorySearchRefreshService.java`
- Test: `src/test/java/com/jm/simpleorgchart/directory/DirectorySearchQueryTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/directory/DirectorySearchProjectionComponentTests.java`

**Interfaces:**
- Consumes: profile snapshots and custom values from Tasks 2–3 plus current user/position/team/job-role facts.
- Produces: `refreshPerson(UUID)`, `refreshDefinition(UUID)`, `removePerson(UUID)`, and search repository methods for `DIRECTORY` and `ADMIN` scopes.
- Produces: one `directory_person_search` row with indexed `directory_document` and `admin_document` plus stable display ordering fields.

- [ ] **Step 1: Write failing query grammar and projection tests**

  Cover Unicode/case, escaped punctuation, bounded tokens/query length, names, emails, phone digits, URLs, prose, option labels, job role/team/immediate manager, and exclusion of peers/reports as transitive terms.

- [ ] **Step 2: Add atomic privacy regression tests**

  In one committed mutation, hide a previously matching field and assert it disappears from membership, rank, count, and snippet; then unhide, clear, deactivate, rename an option, and make a field non-hideable, asserting both documents change exactly as designed.

- [ ] **Step 3: Run focused tests and confirm failures**

  Run: `./mvnw -Dtest='DirectorySearchQueryTests,DirectorySearchProjectionComponentTests' test -ntp`

  Expected: FAIL because the projection and refresh integration are absent.

- [ ] **Step 4: Implement indexed PostgreSQL search and synchronous refresh**

  Use `simple` `tsvector` documents with GIN indexes, prefix-safe `to_tsquery` construction, relevance then folded name/person-ID ordering, and bounded page sizes. Call refresh inside the same organisation-write transaction for every affected profile, privacy, definition/option, structural, create/delete/import path.

- [ ] **Step 5: Verify and commit**

  Run: `./mvnw -Dtest='DirectorySearchQueryTests,DirectorySearchProjectionComponentTests' test -ntp`

  Expected: PASS.

  Commit: `feat: add privacy-aware directory search projection`

## Task 5: Directory query service and position-derived relationships

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/directory/DirectoryReadScope.java`
- Create: `src/main/java/com/jm/simpleorgchart/directory/DirectoryPageRequest.java`
- Create: `src/main/java/com/jm/simpleorgchart/directory/DirectoryPersonSummary.java`
- Create: `src/main/java/com/jm/simpleorgchart/directory/DirectoryPersonDetail.java`
- Create: `src/main/java/com/jm/simpleorgchart/directory/DirectoryFieldValue.java`
- Create: `src/main/java/com/jm/simpleorgchart/directory/DirectoryRelationshipPage.java`
- Create: `src/main/java/com/jm/simpleorgchart/directory/DirectoryRepository.java`
- Create: `src/main/java/com/jm/simpleorgchart/directory/DirectoryRepositoryImpl.java`
- Create: `src/main/java/com/jm/simpleorgchart/directory/DirectoryService.java`
- Test: `src/test/java/com/jm/simpleorgchart/directory/DirectoryServiceTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/directory/DirectoryRepositoryComponentTests.java`

**Interfaces:**
- Consumes: Task 4 search results and Tasks 1–3 values/policies.
- Produces: `search(DirectoryPageRequest)`, `get(UUID)`, `directReports(UUID, DirectoryPageRequest)`, `peers(UUID, DirectoryPageRequest)`, and bounded `managerChain(UUID)`.
- Produces: typed directory fields with hidden/inactive/empty fields omitted rather than marked null/hidden; summaries include stable person and occupied-position IDs so chart focus never depends on email.

- [ ] **Step 1: Write failing population and redaction tests**

  Assert positioned `COMPLETE`/`PROFILE_PENDING` employees, contractors, and admins appear; positionless `PROVISIONED` identities and vacancies do not; preferred name falls back to mandatory full name; hidden/archived values leave no marker.

- [ ] **Step 2: Write failing relationship-integrity tests**

  Assert manager chains stop at a vacancy and never skip it, occupied direct reports exclude vacant child positions, peers share the team and exclude self, collections are deterministically bounded, and cycles/dangling positions fail safely.

- [ ] **Step 3: Run focused tests and confirm failures**

  Run: `./mvnw -Dtest='DirectoryServiceTests,DirectoryRepositoryComponentTests' test -ntp`

  Expected: FAIL because the read facade is absent.

- [ ] **Step 4: Implement repository projections and service validation**

  Keep administrative and directory assemblers explicit; do not hydrate `UserResponse` and redact it after serialization. Validate recursive chains with the existing position semantics and the 1,000-person ceiling.

- [ ] **Step 5: Verify and commit**

  Run: `./mvnw -Dtest='DirectoryServiceTests,DirectoryRepositoryComponentTests' test -ntp`

  Expected: PASS.

  Commit: `feat: add directory person and relationship reads`

## Task 6: Employee HTTP API and closure of browser disclosure bypasses

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/directory/DirectoryController.java`
- Create: `src/main/java/com/jm/simpleorgchart/directory/DirectoryApiExceptionHandler.java`
- Create: `src/main/java/com/jm/simpleorgchart/directory/DirectoryListResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/position/PositionController.java`
- Create: `src/main/java/com/jm/simpleorgchart/position/PositionOptionResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/position/PositionResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgchart/OrgChartResponse.java`
- Modify: `src/main/java/com/jm/simpleorgchart/orgchart/image/OrgChartDotBuilder.java`
- Modify: `src/main/java/com/jm/simpleorgchart/auth/SecurityConfiguration.java`
- Test: `src/test/java/com/jm/simpleorgchart/directory/DirectoryControllerTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/directory/DirectoryApiComponentTests.java`
- Modify test: `src/test/java/com/jm/simpleorgchart/auth/SecurityComponentTests.java`
- Modify test: `src/test/java/com/jm/simpleorgchart/user/UserApiComponentTests.java`
- Modify test: `src/test/java/com/jm/simpleorgchart/position/PositionApiComponentTests.java`
- Modify test: `src/test/java/com/jm/simpleorgchart/orgchart/OrgChartControllerTests.java`
- Modify test: `src/test/java/com/jm/simpleorgchart/orgchart/image/OrgChartImageApiComponentTests.java`

**Interfaces:**
- Consumes: Task 5 service.
- Produces: the four `/api/directory/people...` JSON endpoints preceding photo, using operation IDs `listDirectoryPeople`, `getDirectoryPerson`, `listDirectoryDirectReports`, and `listDirectoryPeers`.
- Produces: `/api/position-options` as the ordinary-user structural picker; `/api/positions` and all `/api/users` reads become explicitly `ADMIN`.

- [ ] **Step 1: Write failing authorization and exact-payload tests**

  Cover anonymous/setup-incomplete/USER/ADMIN access; bound page/query errors; unavailable positioned/person IDs; and exact omission of roles, onboarding, versions, hidden IDs, and hidden/null/inactive values.

- [ ] **Step 2: Add cross-surface non-disclosure tests**

  Hide email/supplier and assert absence from directory, dynamic chart, SVG text, ordinary position options, ordinary user search, error bodies, and logs. Assert administrator `/api/users` still returns complete data.

- [ ] **Step 3: Add the same-name picker regression**

  Create two same-name occupants with hidden emails and assert `/api/position-options` distinguishes them by job role/team plus stable position identity without returning email.

- [ ] **Step 4: Run focused tests and confirm failures**

  Run: `./mvnw -Dtest='DirectoryControllerTests,DirectoryApiComponentTests,SecurityComponentTests,UserApiComponentTests,PositionApiComponentTests,OrgChartControllerTests,OrgChartImageApiComponentTests' test -ntp`

  Expected: FAIL on missing routes and current broad user/chart/position payloads.

- [ ] **Step 5: Implement endpoints and narrow all ordinary browser projections**

  Remove application roles from chart DTOs. Return only mandatory structural facts plus policy-projected optionals. Replace ordinary `/api/users/search` consumers with directory search and self-profile position consumers with `/api/position-options`; do not weaken administrator mutations.

- [ ] **Step 6: Verify and commit**

  Run the focused command from Step 4.

  Expected: PASS.

  Commit: `feat: expose privacy-safe employee directory API`

## Task 7: Versioned self-service profile values and privacy

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserProfileController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserProfileService.java`
- Replace/modify: `src/main/java/com/jm/simpleorgchart/user/UserProfileRequest.java`
- Replace/modify: `src/main/java/com/jm/simpleorgchart/user/UserProfileResponse.java`
- Create: `src/main/java/com/jm/simpleorgchart/personprofile/ProfileEtag.java`
- Create: `src/main/java/com/jm/simpleorgchart/personprofile/ProfileDocumentRequest.java`
- Create: `src/main/java/com/jm/simpleorgchart/personprofile/ProfileDocumentResponse.java`
- Create: `src/main/java/com/jm/simpleorgchart/personprofile/ProfileApiExceptionHandler.java`
- Modify test: `src/test/java/com/jm/simpleorgchart/user/UserProfileControllerTests.java`
- Modify test: `src/test/java/com/jm/simpleorgchart/user/UserProfileServiceTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/personprofile/ProfileConcurrencyComponentTests.java`

**Interfaces:**
- Consumes: Tasks 2–4 standard/custom/privacy services and existing position profile commands.
- Produces: `GET /api/profile` with strong ETag and editable definitions/values/visibility; `PUT /api/profile` requiring `If-Match` and atomically replacing structure, standard fields, active custom values, and legal overrides.
- Produces: `428` for missing precondition and `412 PROFILE_STALE` for a stale ETag.

- [ ] **Step 1: Write failing response/request contract tests**

  Assert complete self values include hidden values and hideability state, decimals remain strings, inactive archived values are not editable, non-hideable fields say so, additive response fields remain acceptable, and request unknown fields fail.

- [ ] **Step 2: Write stale two-tab and atomic-failure tests**

  Read ETag A twice; save tab 1; assert tab 2 receives `412 PROFILE_STALE`, no position/standard/custom/privacy partial write occurs, and effective no-op PUT retains ETag/revision.

- [ ] **Step 3: Run focused tests and confirm failures**

  Run: `./mvnw -Dtest='UserProfileControllerTests,UserProfileServiceTests,ProfileConcurrencyComponentTests' test -ntp`

  Expected: FAIL because current profile contracts lack enrichment and ETags.

- [ ] **Step 4: Implement one transaction over existing structure and enrichment**

  Parse a canonical strong ETag, lock through `OrganisationWriteGuard`, validate all commands before mutation, preserve archived selections, refresh search in the same transaction, and return the new ETag only after success.

- [ ] **Step 5: Verify and commit**

  Run the focused command from Step 3.

  Expected: PASS.

  Commit: `feat: add versioned profile values and privacy controls`

## Task 8: Safe profile photo storage, upload, and reads

**Files:**
- Modify: `src/main/resources/db/migration/V1__initialise_db.sql`
- Create: `src/main/java/com/jm/simpleorgchart/personprofile/PersonPhoto.java`
- Create: `src/main/java/com/jm/simpleorgchart/personprofile/PersonPhotoRepository.java`
- Create: `src/main/java/com/jm/simpleorgchart/personprofile/ProcessedPhoto.java`
- Create: `src/main/java/com/jm/simpleorgchart/personprofile/ProfilePhotoProcessor.java`
- Create: `src/main/java/com/jm/simpleorgchart/personprofile/ProfilePhotoService.java`
- Create: `src/main/java/com/jm/simpleorgchart/personprofile/ProfilePhotoController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/directory/DirectoryController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/personprofile/ProfileApiExceptionHandler.java`
- Test: `src/test/java/com/jm/simpleorgchart/personprofile/ProfilePhotoProcessorTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/personprofile/ProfilePhotoApiComponentTests.java`

**Interfaces:**
- Produces: `ProfilePhotoProcessor.process(InputStream, String contentType, long contentLength): ProcessedPhoto`.
- Produces: self `PUT/DELETE /api/profile/photo`, directory `GET /api/directory/people/{personId}/photo`, and later administrator replace/delete commands.
- Produces: `photoUrl` only in permitted directory/profile DTOs and a digest-based ETag on photo reads.

- [ ] **Step 1: Write failing safe-image tests with generated fixtures**

  Assert valid JPEG/PNG decode/re-encode and metadata removal; reject signature/content-type mismatch, SVG, GIF/animation, corrupt/truncated bytes, request-byte limit, dimension/pixel limit, and decompression-bomb shape without storing an original.

- [ ] **Step 2: Write failing authorization/cache/privacy tests**

  Assert CSRF on upload/delete, owner-only self mutation, hidden/absent/positionless photo returns indistinguishable 404, administrator Directory remains filtered, `nosniff`, `private, no-cache`, conditional ETag, and no filenames/bytes in errors/logs.

- [ ] **Step 3: Run focused tests and confirm failures**

  Run: `./mvnw -Dtest='ProfilePhotoProcessorTests,ProfilePhotoApiComponentTests' test -ntp`

  Expected: FAIL because photo persistence/endpoints are absent.

- [ ] **Step 4: Implement bounded Java ImageIO processing and transactional replacement**

  Pick and document processed dimensions/byte ceiling within the spec's 10,000-person bound. Decode before trusting metadata, render into a new buffered image, encode only the processed result, compute SHA-256 ETag, and refresh the photo field/search state atomically.

- [ ] **Step 5: Verify and commit**

  Run the focused command from Step 3.

  Expected: PASS.

  Commit: `feat: add safe directory profile photos`

## Task 9: Administrator field management and complete person profiles

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/profilefield/ProfileFieldDefinitionController.java`
- Create: `src/main/java/com/jm/simpleorgchart/profilefield/ProfileFieldDefinitionRequest.java`
- Create: `src/main/java/com/jm/simpleorgchart/profilefield/ProfileFieldDefinitionResponse.java`
- Create: `src/main/java/com/jm/simpleorgchart/profilefield/ProfileFieldApiExceptionHandler.java`
- Create: `src/main/java/com/jm/simpleorgchart/personprofile/AdminPersonProfileController.java`
- Create: `src/main/java/com/jm/simpleorgchart/personprofile/AdminPersonProfileRequest.java`
- Create: `src/main/java/com/jm/simpleorgchart/personprofile/AdminPersonProfileResponse.java`
- Create: `src/main/java/com/jm/simpleorgchart/personprofile/AdminPersonProfileService.java`
- Test: `src/test/java/com/jm/simpleorgchart/profilefield/ProfileFieldDefinitionApiComponentTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/personprofile/AdminPersonProfileApiComponentTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/personprofile/AdminPersonProfileConcurrencyTests.java`

**Interfaces:**
- Produces: `POST /api/profile-field-definitions` and ETag-protected `PUT/DELETE /api/profile-field-definitions/{definitionId}`; definition replacement carries the complete ordered option set, so options need no second public CRUD surface.
- Produces: `GET/PUT /api/users/{personId}/profile` and `PUT/DELETE /api/users/{personId}/profile/photo`, returning all active/archived values and `hiddenFromDirectory` markers.
- Consumes: Tasks 3–4 services so definition/policy changes refresh affected search documents in the same transaction.

- [ ] **Step 1: Write failing administrator authorization and complete-view tests**

  Assert USER receives 403; ADMIN sees hidden and archived values without exposing them through Directory; system locks cannot be changed; custom definition limits and safe errors are exact.

- [ ] **Step 2: Write failing consequential-transition and stale-save tests**

  Assert hideable-to-non-hideable requires an explicit confirmation flag, removes overrides/rebuilds search atomically, option/definition deactivation follows Task 3, and stale profile/definition ETags return 412 without partial mutation.

- [ ] **Step 3: Run focused tests and confirm failures**

  Run: `./mvnw -Dtest='ProfileFieldDefinitionApiComponentTests,AdminPersonProfileApiComponentTests,AdminPersonProfileConcurrencyTests' test -ntp`

  Expected: FAIL because administrator endpoints are absent.

- [ ] **Step 4: Implement scoped controllers/advice and complete projection**

  Keep field management separate from user role/onboarding commands; reuse typed commands and search refresh; expose archived values only here; add administrator photo commands through the same processor/service.

- [ ] **Step 5: Verify and commit**

  Run the focused command from Step 3.

  Expected: PASS.

  Commit: `feat: add administrator directory profile management`

## Task 10: Canonical OpenAPI and generated-contract boundary

**Files:**
- Modify: `src/test/java/com/jm/simpleorgchart/api/OpenApiContractTests.java`
- Modify: `src/main/java/com/jm/simpleorgchart/api/BrowserOpenApiConfiguration.java`
- Modify: `openapi/browser-api.json`
- Modify: `frontend/scripts/check-api-contract-boundaries.test.ts`

**Interfaces:**
- Consumes: final backend DTOs from Tasks 6–9.
- Produces: stable operation/component names, typed custom-value discriminators, decimal strings, ETag/precondition headers, multipart photo requests, and generated Zod schemas for frontend tasks.

- [ ] **Step 1: Extend failing OpenAPI catalogue/shape tests**

  Add exact required paths/operation IDs; assert directory DTOs omit admin fields; custom values use a discriminated union; decimal is a patterned string; photo is binary multipart; ETag, `If-Match`, 412, and 428 are documented.

- [ ] **Step 2: Run and confirm the snapshot fails**

  Run: `./mvnw -Dtest=OpenApiContractTests test -ntp`

  Expected: FAIL with live/snapshot and catalogue differences.

- [ ] **Step 3: Complete annotations/configuration and refresh the canonical snapshot**

  Run: `./mvnw -Dtest=OpenApiContractTests -Dopenapi.snapshot.update=true test -ntp`

  Then run: `cd frontend && npm run generate:api && npm run check:api-boundaries`

  Expected: snapshot refreshed; generation and boundary check PASS without editing `frontend/app/api/generated` by hand.

- [ ] **Step 4: Verify and commit**

  Run: `./mvnw -Dtest=OpenApiContractTests test -ntp`

  Expected: PASS.

  Commit: `feat: publish directory browser API contracts`

## Task 11: Directory navigation, search lifecycle, and people cards

**Files:**
- Modify: `frontend/app/routes.ts`
- Create: `frontend/app/routes/directory.tsx`
- Modify: `frontend/app/components/app-shell.tsx`
- Create: `frontend/app/features/directory/model.ts`
- Create: `frontend/app/features/directory/api.ts`
- Create: `frontend/app/features/directory/use-directory-search.ts`
- Create: `frontend/app/features/directory/directory-page.tsx`
- Create: `frontend/app/features/directory/people-search.tsx`
- Create: `frontend/app/features/directory/person-card.tsx`
- Create tests: matching `*.test.ts(x)` files in `frontend/app/features/directory/`
- Modify test: `frontend/app/components/app-shell.test.tsx`
- Modify test: `frontend/app/routes.test.ts`

**Interfaces:**
- Consumes: generated `DirectoryListResponse` and `DirectoryPersonSummary` from Task 10.
- Produces: `DirectoryPage`, `useDirectorySearch({query,page,size})`, and `/directory?query=&page=` URL state for Task 12.
- Produces: card links to `/directory/people/:personId` without owning detail data.

- [ ] **Step 1: Write failing API/model/hook tests**

  Assert exact URL encoding, generated-Zod parsing, malformed response fail-closed, query debounce, abort/supersession, stable empty browsing, page reset on query change, and safe retries.

- [ ] **Step 2: Write failing route/navigation/card tests**

  Assert Directory is visible to USER and ADMIN while People remains ADMIN-only; cards show photo-or-initials, preferred/full-name fallback, role/team, permitted facts, and no placeholder for omitted hidden fields.

- [ ] **Step 3: Run frontend focused tests and confirm failures**

  Run: `cd frontend && npm run test:source -- app/features/directory app/components/app-shell.test.tsx app/routes.test.ts`

  Expected: FAIL because the feature and route do not exist.

- [ ] **Step 4: Implement the thin route, API projection, hook, search, and cards**

  Use `useSession().request`, generated response validators, local URL state, abort controllers, and Material UI components consistent with the accepted mockup. Do not cache complete person records in card state.

- [ ] **Step 5: Verify and commit**

  Run the focused command from Step 3 plus `cd frontend && npm run lint:source && npm run typecheck:source`.

  Expected: PASS.

  Commit: `feat: add searchable employee directory cards`

## Task 12: Route-backed person detail and relationship navigation

**Files:**
- Create: `frontend/app/routes/directory-person.tsx`
- Modify: `frontend/app/routes.ts`
- Modify: `frontend/app/features/directory/api.ts`
- Create: `frontend/app/features/directory/use-directory-person.ts`
- Create: `frontend/app/features/directory/person-detail.tsx`
- Create: `frontend/app/features/directory/person-field-value.tsx`
- Create: `frontend/app/features/directory/person-relationships.tsx`
- Modify: `frontend/app/features/directory/directory-page.tsx`
- Create/modify tests: matching directory `*.test.ts(x)` files

**Interfaces:**
- Consumes: Task 11 cards/URL search state and Task 10 detail/relationship types.
- Produces: `/directory/people/:personId`, desktop right-hand detail surface, narrow full-width surface, relationship person links, and close/back focus restoration.

- [ ] **Step 1: Write failing detail API and typed-renderer tests**

  Assert every custom union variant renders safely, HTTPS links use `noopener noreferrer`, omitted sections stay absent, malformed union values fail closed, and relationship page failures do not erase core detail.

- [ ] **Step 2: Write failing navigation/accessibility tests**

  Cover direct deep link, card open, browser back, close restoring originating card focus, heading focus on open, Escape on temporary narrow layout, unavailable person, loading/retry, manager/report/peer links, and announcements without a focus trap.

- [ ] **Step 3: Run focused tests and confirm failures**

  Run: `cd frontend && npm run test:source -- app/features/directory app/routes/directory-person.tsx`

  Expected: FAIL because detail routing/components are absent.

- [ ] **Step 4: Implement the accepted card-plus-detail experience**

  Keep the person ID in the route, not transient modal state. Render structural and visible profile sections from server projections; paginate reports/peers; link manager-chain entries; keep initials fallback independent of hidden photo state.

- [ ] **Step 5: Verify and commit**

  Run the focused command from Step 3 plus frontend lint/typecheck.

  Expected: PASS.

  Commit: `feat: add directory person detail and relationships`

## Task 13: Org-chart profile action and privacy-safe structural pickers

**Files:**
- Modify: `frontend/app/features/org-chart/model.ts`
- Modify: `frontend/app/features/org-chart/api.ts`
- Modify: `frontend/app/features/org-chart/graph.tsx`
- Modify: `frontend/app/features/org-chart/graph-node.ts`
- Modify: `frontend/app/features/org-chart/org-chart-page.tsx`
- Modify: `frontend/app/features/org-chart/org-chart-search.tsx`
- Modify tests: `frontend/app/features/org-chart/*.test.ts(x)`
- Modify: `frontend/app/features/positions/model.ts`
- Modify: `frontend/app/features/positions/api.ts`
- Modify: `frontend/app/features/positions/position-picker.tsx`
- Modify tests: `frontend/app/features/positions/*.test.ts(x)`

**Interfaces:**
- Consumes: narrowed chart/position generated contracts and Task 12 directory route.
- Produces: selected occupied node `onViewProfile(personId)` secondary action that navigates to `/directory/people/:personId` and stops graph propagation; org-chart people search consumes directory summaries instead of the administrator users feature.
- Produces: ordinary position picker labels based on name, job role, team, and stable position identity without email.

- [ ] **Step 1: Update failing transport/projection tests for narrowed DTOs**

  Remove role/email/supplier assumptions unless the server explicitly returns a permitted optional. Assert chart and picker projections reject unexpected identity/structure but do not require admin-only fields.

- [ ] **Step 2: Write failing profile-action interaction tests**

  Assert the action appears only for selected occupied nodes, not vacancies/unselected nodes; it is keyboard accessible; stops propagation; preserves focus/report/admin edit behaviour; and navigates by person ID.

- [ ] **Step 3: Pin same-name picker behaviour without email**

  Assert two same-name managers have distinct readable labels using role/team and a stable short position discriminator, and selecting one submits its full position UUID.

- [ ] **Step 4: Run focused tests and confirm failures**

  Run: `cd frontend && npm run test:source -- app/features/org-chart app/features/positions`

  Expected: FAIL against current broad DTOs and missing action.

- [ ] **Step 5: Implement and verify**

  Run the focused command from Step 4 plus frontend lint/typecheck.

  Expected: PASS.

  Commit: `feat: link occupied org chart nodes to directory profiles`

## Task 14: Self-service dynamic fields, privacy controls, conflicts, and photo UI

**Files:**
- Modify: `frontend/app/features/profile/model.ts`
- Modify: `frontend/app/features/profile/api.ts`
- Modify: `frontend/app/features/profile/use-profile.ts`
- Modify: `frontend/app/features/profile/profile-page.tsx`
- Modify: `frontend/app/features/profile/profile-form.tsx`
- Create: `frontend/app/features/profile/profile-field-editor.tsx`
- Create: `frontend/app/features/profile/profile-visibility-control.tsx`
- Create: `frontend/app/features/profile/profile-photo-editor.tsx`
- Modify/create tests: `frontend/app/features/profile/*.test.ts(x)`

**Interfaces:**
- Consumes: Task 10 generated profile/custom union/photo contracts.
- Produces: `ProfileDraft` with ETag, standard/custom values, active visibility, and separate photo state.
- Produces: one atomic text/value/privacy save and independent photo upload/remove commands.

- [ ] **Step 1: Write failing generated-contract/API tests**

  Assert `If-Match`, 428/412 classification, canonical decimal strings, type-correct request bodies, inactive values not resubmitted, photo multipart body, remove command, and safe response parsing.

- [ ] **Step 2: Write failing form/privacy tests**

  Cover every custom editor, standard sections, visible-by-default after adding a value, no control for empty values, **Always visible** for locked fields, hidden toggle only when legal, exact directory-scope copy, and admin/integration caveat.

- [ ] **Step 3: Add stale-draft and photo-state tests**

  Assert 412 keeps the draft and offers reload, no automatic retry/overwrite, photo failure leaves text draft intact, preview/replace/remove/progress/errors/initials are accessible, and photo object URLs are revoked.

- [ ] **Step 4: Run focused tests and confirm failures**

  Run: `cd frontend && npm run test:source -- app/features/profile`

  Expected: FAIL against the current fixed profile form.

- [ ] **Step 5: Implement dynamic profile UI and verify**

  Keep type renderers focused, drafts local, photo lifecycle separate, success/error announcements deliberate, and session full-name refresh compatible with current behaviour.

  Run the focused command from Step 4 plus frontend lint/typecheck.

  Expected: PASS.

  Commit: `feat: add self-service directory profile privacy`

## Task 15: Administrator field and complete-profile UI

**Files:**
- Create: `frontend/app/routes/profile-fields.tsx`
- Modify: `frontend/app/routes.ts`
- Create: `frontend/app/features/profile-fields/model.ts`
- Create: `frontend/app/features/profile-fields/api.ts`
- Create: `frontend/app/features/profile-fields/use-profile-fields.ts`
- Create: `frontend/app/features/profile-fields/profile-fields-page.tsx`
- Create: `frontend/app/features/profile-fields/profile-field-dialog.tsx`
- Create tests: `frontend/app/features/profile-fields/*.test.ts(x)`
- Modify: `frontend/app/features/users/users-page.tsx`
- Modify: `frontend/app/features/users/api.ts`
- Modify: `frontend/app/features/users/user-dialog.tsx`
- Create: `frontend/app/features/users/admin-person-profile.tsx`
- Modify tests: `frontend/app/features/users/*.test.ts(x)`

**Interfaces:**
- Consumes: Task 10 administrator definitions/profile contracts and shared profile field renderers where semantics match.
- Produces: administrator-only `/directory-fields`, **Manage directory fields** link from People, and complete person values/archived values/hidden markers in administrator edit.

- [ ] **Step 1: Write failing field-management tests**

  Cover ADMIN-only route, list/order/system locks, custom creation for every type, select option lifecycle, 100/100 limits, ETag stale preservation, delete-versus-deactivate, and consequence confirmation for non-hideable/deactivation changes.

- [ ] **Step 2: Write failing complete-person tests**

  Assert hidden/archived values appear only in People, hidden markers are clear, admin edits do not leak into Directory responses, roles/onboarding remain in admin code, and admin photo replace/remove uses the safe endpoint.

- [ ] **Step 3: Run focused tests and confirm failures**

  Run: `cd frontend && npm run test:source -- app/features/profile-fields app/features/users`

  Expected: FAIL because field management and complete admin profile are absent.

- [ ] **Step 4: Implement administrator UI and verify**

  Keep `/directory-fields` out of primary navigation; link from People. Reuse only stable typed value controls, not employee privacy copy/state. Preserve drafts on 412 and require explicit confirmation flags for consequential writes.

  Run the focused command from Step 3 plus frontend lint/typecheck.

  Expected: PASS.

  Commit: `feat: add administrator directory field management`

## Task 16: Scale evidence, accessibility journeys, documentation, and release verification

**Files:**
- Create: `src/test/java/com/jm/simpleorgchart/directory/DirectoryScaleComponentTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/directory/DirectoryNonDisclosureTests.java`
- Modify/create frontend accessibility journey tests in `frontend/app/features/directory/`, `profile/`, and `profile-fields/`
- Modify: `README.md`
- Create: `docs/adr/0013-separate-employee-directory-from-administrator-people.md`
- Modify: `docs/adr/README.md`

**Interfaces:**
- Consumes: the complete feature.
- Produces: repeatable 10,000-person search/detail/query-plan evidence, whole-browser-boundary non-disclosure coverage, operator limits, reset/rollback guidance, and the architectural decision record.

- [ ] **Step 1: Add the representative scale test before tuning**

  Seed 10,000 positioned people, 100 definitions, representative visible/hidden values, maximum select cardinality, and relationship outliers. Assert warm search/detail p95 under 300 ms and capture `EXPLAIN (ANALYZE, BUFFERS)` showing intended indexes without printing queries/values.

- [ ] **Step 2: Add the complete non-disclosure matrix**

  Programmatically enumerate every ordinary browser endpoint and assert sentinel hidden values/roles never occur in JSON, SVG, errors, logs, photo bytes/headers, search results, or generated accessible text; assert admin People still contains its sentinel.

- [ ] **Step 3: Add automated and manual accessibility acceptance**

  Run automated checks available in the current test stack, keyboard journeys for directory/detail/profile/field management/chart action, and a documented screen-reader pass. Fix focus order, announcements, labels, touch targets, and narrow layout regressions found.

- [ ] **Step 4: Document operation and architectural consequences**

  Update README with visible-by-default scope, admin/integration distinction, upload limits/storage estimate, custom-field limits, search behaviour, fresh-database adoption, and the explicit fact that profile enrichment/photos are absent from CSV/JSON export. Record the dedicated directory/projection decision in ADR-0013.

- [ ] **Step 5: Run focused final checks**

  Run: `./mvnw -Dtest='DirectoryScaleGateTests,DirectoryScaleComponentTests,DirectoryNonDisclosureTests' test -ntp`

  Run the opt-in latency gate separately: `./mvnw -Ddirectory.scale.enabled=true -Dtest='DirectoryScaleReleaseCheck,DirectoryScaleComponentTests' test -ntp`

  Run: `cd frontend && npm run verify && npm run build`

  Expected: PASS, with documented performance/query-plan evidence and no real employee data.

- [ ] **Step 6: Run the authoritative full suite**

  Run: `./mvnw test -ntp`

  Run: `git diff --check`

  Expected: all Java tests, frontend generation/boundaries/format/lint/typecheck/tests/build integration, and diff checks PASS.

- [ ] **Step 7: Complete a final privacy/security review and commit**

  Review the whole diff against the approved spec, concentrating on server-side redaction, search atomicity, image processing, IDOR, stale writes, cache headers, logs, and separate MCP/export boundaries.

  Commit: `feat: add privacy-safe employee people directory`

## Self-Review Record

- **Spec coverage:** Tasks 1–3 cover policies/types/values; 4 covers atomic search; 5–6 cover directory/relationships/disclosure; 7–9 cover self/photo/admin writes; 10 covers generated contracts; 11–15 cover all accepted browser surfaces; 16 covers performance, accessibility, documentation, rollout, and whole-boundary regressions.
- **Step scan:** Each task establishes failing public-behaviour tests, a focused implementation boundary, verification, and a reviewable commit; algorithm bodies remain with implementers except where privacy/type contracts fix behaviour.
- **Type consistency:** `ProfileFieldCatalogue`, `PersonProfileSnapshot`, sealed `CustomProfileValue`, `DirectoryService`, ETags, and generated DTOs flow forward in task order; frontend tasks start only after the canonical OpenAPI task.
- **Review Focus:** Atomic hiding is tested in Tasks 4/6, option retirement in Task 3, same-name redaction in Tasks 6/13, image safety in Task 8, and stale writes in Tasks 7/9/14.
- **Proportion:** Sixteen review gates reflect distinct rejectable boundaries; no task is scaffolding-only, and the plan remains comparable in size to the approved system design.
