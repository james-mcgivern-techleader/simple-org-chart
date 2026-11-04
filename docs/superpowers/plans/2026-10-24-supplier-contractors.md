# Supplier Contractors Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Persist an optional supplier name on users, let administrators and users maintain it, expose it in Manage Users, and identify contractors consistently on the org chart.

**Architecture:** Extend the existing `User` aggregate with one normalized nullable string and derive contractor status from it. Carry that value through the existing admin, profile, and org-chart API contracts; each frontend feature keeps its strict runtime decoder and normalizes outgoing form values independently. The Manage Users table remains a client-side field-specific table, while the G6 org chart receives supplier data in its flattened node model and renders a fixed five-line detailed card.

**Tech Stack:** Java 25, Spring Boot 4.1, Jakarta Validation/JPA, PostgreSQL, Flyway base schema, React 19, TypeScript 6, MUI 9, AntV G6 5, JUnit/Mockito/MockMvc/Testcontainers, Vitest/React Testing Library

**Spec:** `docs/superpowers/specs/2026-10-24-supplier-contractors-design.md`

## Global Constraints

- `supplierName` is the only source of contractor status; do not persist or serialize a separate Boolean.
- Normalize `null` to `null`, strip leading/trailing whitespace, and normalize an empty result to `null` at the UI and API boundaries; the domain repeats the invariant check.
- Reject a normalized supplier name longer than 200 characters; never truncate persisted or submitted data.
- Update `src/main/resources/db/migration/V1__create_users.sql`; do not add a Flyway migration.
- Administrators and the authenticated user may edit the field only through their existing authorized endpoints.
- Missing Supplier table values render as `—` and sort after populated values in both directions.
- Org-chart contractors render as `◆ Full Name ◆`; detailed supplier text is unlabelled, right-aligned on line four, and the report control remains on line five.
- Preserve the user's unrelated changes in `frontend/app/components/app-shell.tsx`, `frontend/app/components/app-shell.test.tsx`, and `frontend/app/routes/home.test.tsx`.

## Review Focus

- Whitespace-only input of any practical length must become `null`, not fail length validation or create a contractor; pinned by admin/profile controller tests in Task 2 and API serialization tests in Tasks 3–4.
- A self-service save that changes another field must preserve the existing supplier unless the user edits or clears it; pinned by `ProfilePage` tests in Task 4.
- Null supplier values must stay last for both ascending and descending Supplier sorts; pinned by `UsersTable` tests in Task 3.
- Contractor decoration must remain visible in compact and detailed graph states without being duplicated or losing both diamonds during truncation; pinned by graph-node tests in Task 5.
- A manager who is also a contractor must show non-overlapping supplier and report controls on separate lines; pinned by graph-node attribute assertions in Task 5.

---

## File structure

- `src/main/java/com/jm/simpleorgchart/user/SupplierNames.java` owns the backend normalization and maximum-length invariant without introducing a value-object field.
- `src/main/java/com/jm/simpleorgchart/user/User.java` owns persisted supplier state and the derived contractor rule.
- Existing admin/profile request, command, service, and response classes transport the new field through their current boundaries.
- `frontend/app/features/users/model.ts` owns the shared admin user type plus frontend normalization helper; the users API, dialog, and table consume it.
- `frontend/app/features/profile/model.ts` and `api.ts` keep the profile contract explicit and normalize profile writes.
- Existing org-chart response, decoder/model, Canvas node, graph adapter, and accessible hierarchy transport and present supplier information.

### Task 1: Domain invariant and base-schema persistence

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/user/SupplierNames.java`
- Modify: `src/main/resources/db/migration/V1__create_users.sql:17-27`
- Modify: `src/main/java/com/jm/simpleorgchart/user/User.java:25-155`
- Test: `src/test/java/com/jm/simpleorgchart/user/UserServiceTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/user/UserRepositoryTests.java`

**Interfaces:**
- Produces: `SupplierNames.normalize(String value) -> String` (package-private; returns normalized nullable string or throws `IllegalArgumentException` above 200 characters).
- Produces: `User.create(String fullName, EmailAddress email, UUID managerId, UUID teamId, JobRole jobRole, String supplierName, Set<UserRole> roles)`.
- Produces: `User.replaceDetails(String fullName, EmailAddress email, UUID managerId, UUID teamId, JobRole jobRole, String supplierName, Set<UserRole> roles)`.
- Produces: `User.replaceProfile(String fullName, UUID managerId, UUID teamId, JobRole jobRole, String supplierName)`.
- Produces: `User.getSupplierName() -> String` and `User.isContractor() -> boolean`.
- Compatibility: retain existing overloads without `supplierName`; `create` delegates with `null`, while replacement overloads preserve the current supplier value so authentication synchronization and unchanged fixtures cannot clear it.

- [ ] **Step 1: Write failing domain and repository tests**

Add tests named `normalizesSupplierNameAndDerivesContractorStatus`, `rejectsSupplierNameLongerThanTwoHundredCharacters`, and extend `persistsAndRestoresUserDomainValues`/`replacesMutableDetailsWithoutChangingIdentifier` with assertions equivalent to:

```java
User contractor = User.create(/* existing fields */, "  External Partners Ltd  ", Set.of(UserRole.USER));
assertThat(contractor.getSupplierName()).isEqualTo("External Partners Ltd");
assertThat(contractor.isContractor()).isTrue();

contractor.replaceProfile(/* existing fields */, "   ");
assertThat(contractor.getSupplierName()).isNull();
assertThat(contractor.isContractor()).isFalse();

assertThatThrownBy(() -> User.create(/* existing fields */, "x".repeat(201), Set.of(UserRole.USER)))
    .isInstanceOf(IllegalArgumentException.class);
```

Persist a contractor, clear the persistence context, and assert `supplier_name`, `getSupplierName()`, and `isContractor()` round-trip; then replace the value with whitespace and assert the restored column is null.

- [ ] **Step 2: Run the focused tests and verify the expected compile/test failure**

Run: `./mvnw -Dtest=UserServiceTests,UserRepositoryTests test`

Expected: FAIL because the supplier overloads/getters do not exist and the base schema has no `supplier_name` column.

- [ ] **Step 3: Implement normalization, entity state, and base schema**

Create a non-instantiable package-private `SupplierNames` utility with `MAX_LENGTH = 200` and `normalize(String)`. Use `String.strip()`, return null for an empty normalized value, and throw `IllegalArgumentException("Supplier name must be at most 200 characters")` for a meaningful overlong value.

Add `supplier_name VARCHAR(200)` directly to the `app_user` declaration in `V1__create_users.sql`. Add `@Column(name = "supplier_name", length = 200)` to `User`, normalize in every supplier-aware mutation, and implement `isContractor()` as exactly `supplierName != null`.

- [ ] **Step 4: Run the focused tests**

Run: `./mvnw -Dtest=UserServiceTests,UserRepositoryTests test`

Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add src/main/resources/db/migration/V1__create_users.sql src/main/java/com/jm/simpleorgchart/user/SupplierNames.java src/main/java/com/jm/simpleorgchart/user/User.java src/test/java/com/jm/simpleorgchart/user/UserServiceTests.java src/test/java/com/jm/simpleorgchart/user/UserRepositoryTests.java
git commit -m "feat: persist contractor supplier names"
```

### Task 2: Admin and self-service backend contracts

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserRequest.java:13-31`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserCommand.java:1-14`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserService.java:24-72`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserProfileRequest.java:11-25`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserProfileCommand.java:1-10`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserProfileService.java:36-46`
- Modify: `src/main/java/com/jm/simpleorgchart/user/UserResponse.java:1-31`
- Test: `src/test/java/com/jm/simpleorgchart/user/UserControllerTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/user/UserServiceTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/user/UserProfileControllerTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/user/UserProfileServiceTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/user/UserApiComponentTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/user/UserProfileApiComponentTests.java`

**Interfaces:**
- Consumes: Task 1 `SupplierNames.normalize`, supplier-aware `User` mutations, getter, and persistence.
- Produces: `UserCommand(..., UUID jobRoleId, String supplierName, Set<UserRole> roles)`.
- Produces: `UserProfileCommand(..., UUID jobRoleId, String supplierName)`.
- Compatibility: give both command records an auxiliary constructor with the old signature that delegates with `supplierName = null`, so seed-data and unrelated test builders remain source-compatible until they intentionally opt into supplier data.
- Produces: request JSON field `supplierName: string | null` on `/api/users` POST/PUT and `/api/profile` PUT.
- Produces: response JSON field `supplierName: string | null` in `UserResponse` for user and profile endpoints.

- [ ] **Step 1: Write failing request, service, and response tests**

Extend controller JSON helpers and response shape counts. Add admin/profile cases that capture the command passed to the service and assert:

```java
assertThat(command.supplierName()).isEqualTo("External Partners Ltd"); // raw JSON had surrounding spaces
assertThat(blankCommand.supplierName()).isNull();                     // raw JSON contained whitespace only
```

Assert a 201-character meaningful value returns `400 INVALID_REQUEST`, while a whitespace-only value longer than 200 characters is normalized to null and accepted. Extend service tests to assert create, replace, and self-profile update forward the normalized supplier into `User`; extend response assertions to expect the eighth `UserResponse` field and its null/non-null value.

In component tests, create/update a supplier-backed user through each endpoint, reload it, and assert `supplierName` round-trips; then clear it with whitespace and assert JSON and persistence both contain null.

- [ ] **Step 2: Run the focused backend contract tests**

Run: `./mvnw -Dtest=UserControllerTests,UserServiceTests,UserProfileControllerTests,UserProfileServiceTests,UserApiComponentTests,UserProfileApiComponentTests test`

Expected: FAIL because request/command/response records do not yet carry `supplierName`.

- [ ] **Step 3: Implement the admin and profile contracts**

Add `@Size(max = 200) String supplierName` to both request records. Use each record's compact canonical constructor to assign `supplierName = SupplierNames.normalize(supplierName)` before validation/command conversion. Add the field and compatibility constructor to both command records, pass the field through `UserService.create/replace` and `UserProfileService.update`, and add it to `UserResponse.from(User)`.

Keep the profile request's unknown-field rejection intact; `supplierName` is now explicitly allowed while email and roles remain forbidden.

- [ ] **Step 4: Run focused and package-wide backend tests**

Run: `./mvnw -Dtest='com.jm.simpleorgchart.user.*Tests' test`

Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add src/main/java/com/jm/simpleorgchart/user src/test/java/com/jm/simpleorgchart/user
git commit -m "feat: expose supplier names in user APIs"
```

### Task 3: Admin user form and searchable/sortable Supplier column

**Files:**
- Modify: `frontend/app/features/users/model.ts:3-69`
- Modify: `frontend/app/features/users/api.ts:25-59`
- Modify: `frontend/app/features/users/user-dialog.tsx:32-150`
- Modify: `frontend/app/features/users/users-table.tsx:23-222`
- Test: `frontend/app/features/users/api.test.ts`
- Test: `frontend/app/features/users/user-dialog.test.tsx`
- Test: `frontend/app/features/users/users-table.test.tsx`
- Test: `frontend/app/features/users/use-users.test.tsx`
- Test: `frontend/app/features/users/users-page.test.tsx`

**Interfaces:**
- Consumes: Task 2 `UserResponse.supplierName` and admin request field.
- Produces: `User.supplierName: string | null` and `UserInput.supplierName: string | null`.
- Produces: `normalizeSupplierName(value: string | null) -> string | null` in `users/model.ts` for admin request serialization.
- Produces: `SortField`/`SearchField` member `supplierName`.

- [ ] **Step 1: Write failing model/API and dialog tests**

Update the canonical user fixture with `supplierName`. Assert `decodeUser` accepts string/null and rejects missing, numeric, or overlong values. Add API serialization cases:

```ts
expect(JSON.parse(String(init?.body))).toMatchObject({ supplierName: "External Partners Ltd" });
// input "   "
expect(JSON.parse(String(blankInit?.body))).toMatchObject({ supplierName: null });
```

In `UserDialog` tests, assert edit initialization, create default `null`, `maxLength: 200`, and that typing a supplier reaches `onSubmit` without affecting the USER role invariant. Update hook/page fixtures so strict decoding continues to cover the complete contract.

- [ ] **Step 2: Write failing table tests**

Give the three table fixtures supplier values `null`, `"Zulu Supplier"`, and `"Alpha Supplier"`. Extend the missing-value sort parameterization with `Supplier`, and extend the field-search matrix with a case-insensitive Supplier query. Assert null renders `—`, ascending is Alpha/Zulu/null, and descending is Zulu/Alpha/null.

- [ ] **Step 3: Run the focused frontend tests and verify failure**

Run from `frontend/`: `npm test -- app/features/users/api.test.ts app/features/users/user-dialog.test.tsx app/features/users/users-table.test.tsx app/features/users/use-users.test.tsx app/features/users/users-page.test.tsx`

Expected: FAIL because the frontend user contract and admin controls do not contain `supplierName`.

- [ ] **Step 4: Implement the admin model, API, dialog, and table**

Add the nullable field and strict decoder check. Implement frontend normalization with `trim()`, null for blank, and no truncation. Serialize the normalized value in `saveUser`; add an optional `Supplier name` `TextField` with `maxLength: 200` to both dialog modes.

Add `{ field: "supplierName", label: "Supplier" }` to the table columns, return `user.supplierName ?? ""` from `userFieldValue`, include Supplier in the existing missing-last branch, and render the value or `—`.

- [ ] **Step 5: Run the focused frontend tests**

Run from `frontend/`: `npm test -- app/features/users/api.test.ts app/features/users/user-dialog.test.tsx app/features/users/users-table.test.tsx app/features/users/use-users.test.tsx app/features/users/users-page.test.tsx`

Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add frontend/app/features/users
git commit -m "feat: manage user supplier names"
```

### Task 4: Self-service supplier editing

**Files:**
- Modify: `frontend/app/features/profile/model.ts:5-49`
- Modify: `frontend/app/features/profile/api.ts:17-45`
- Modify: `frontend/app/features/profile/profile-page.tsx:22-139`
- Test: `frontend/app/features/profile/model.test.ts`
- Test: `frontend/app/features/profile/api.test.ts`
- Test: `frontend/app/features/profile/profile-page.test.tsx`
- Test: `frontend/app/features/profile/use-profile.test.tsx`

**Interfaces:**
- Consumes: Task 2 profile response/request field.
- Consumes: Task 3 frontend `normalizeSupplierName` helper.
- Produces: `Profile.supplierName: string | null`; `ProfileInput` includes `supplierName`.

- [ ] **Step 1: Write failing profile model and API tests**

Add `supplierName` to the canonical profile fixture. Assert decoding accepts null/string and rejects missing, numeric, and overlong values. Assert `saveProfile` sends a trimmed meaningful value and sends null for blank input while preserving all existing editable fields.

- [ ] **Step 2: Write failing profile-page preservation and clearing tests**

Assert the loaded `Supplier name` field contains the server value and has `maxLength=200`. Change only the full name and assert the PUT retains the supplier. Then enter whitespace and assert the PUT contains `supplierName: null`; return the normalized server response and assert the field displays empty after save.

- [ ] **Step 3: Run focused profile tests and verify failure**

Run from `frontend/`: `npm test -- app/features/profile/model.test.ts app/features/profile/api.test.ts app/features/profile/profile-page.test.tsx app/features/profile/use-profile.test.tsx`

Expected: FAIL because the profile contract and form do not contain `supplierName`.

- [ ] **Step 4: Implement profile editing and normalized serialization**

Add the field to `Profile`, `ProfileInput`, `decodeProfile`, and `toInput`. Render an optional `Supplier name` `TextField` with `maxLength: 200`; update it through the existing draft mechanism. In `saveProfile`, import and apply Task 3's normalization helper before JSON serialization.

- [ ] **Step 5: Run focused profile tests**

Run from `frontend/`: `npm test -- app/features/profile/model.test.ts app/features/profile/api.test.ts app/features/profile/profile-page.test.tsx app/features/profile/use-profile.test.tsx`

Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add frontend/app/features/profile
git commit -m "feat: let users edit supplier affiliation"
```

### Task 5: Contractor-aware org-chart API, cards, and accessibility

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/orgchart/OrgChartResponse.java:10-45`
- Test: `src/test/java/com/jm/simpleorgchart/orgchart/OrgChartControllerTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgchart/OrgChartApiComponentTests.java`
- Modify: `frontend/app/features/org-chart/api.ts:1-87`
- Modify: `frontend/app/features/org-chart/model.ts:3-162`
- Modify: `frontend/app/features/org-chart/graph-node.ts:14-121`
- Modify: `frontend/app/features/org-chart/graph.tsx:223-265`
- Modify: `frontend/app/features/org-chart/org-chart-page.tsx:25-81`
- Test: `frontend/app/features/org-chart/api.test.ts`
- Test: `frontend/app/features/org-chart/model.test.ts`
- Test: `frontend/app/features/org-chart/graph-node.test.ts`
- Test: `frontend/app/features/org-chart/graph.test.tsx`
- Test: `frontend/app/features/org-chart/g6-contract.test.ts`
- Test: `frontend/app/features/org-chart/org-chart-page.test.tsx`
- Test: `frontend/app/features/org-chart/use-org-chart.test.tsx`

**Interfaces:**
- Consumes: Task 1 `User.getSupplierName()` / `isContractor()`.
- Produces: org-chart JSON `supplierName: string | null` on every recursive node.
- Produces: `UserTreeNode.supplierName: string | null` and `OrgChartEmployeeNodeData.supplierName: string | null`.
- Produces: Canvas node attributes `supplierName: string` and `contractor: boolean`.

- [ ] **Step 1: Write failing backend org-chart contract tests**

Create one contractor manager and one employee report. Update exact response shape counts and assert `supplierName` contains the normalized supplier for the manager and null for the report in both full and focused responses. Extend the component test to persist and round-trip the contractor value.

- [ ] **Step 2: Run the backend org-chart tests and verify failure**

Run: `./mvnw -Dtest=OrgChartControllerTests,OrgChartApiComponentTests test`

Expected: FAIL because `OrgChartResponse` omits `supplierName`.

- [ ] **Step 3: Add supplier name to `OrgChartResponse`**

Add `String supplierName` after `email` and map it from `user.getSupplierName()`. Do not add `isContractor` JSON.

- [ ] **Step 4: Run backend org-chart tests**

Run: `./mvnw -Dtest=OrgChartControllerTests,OrgChartApiComponentTests test`

Expected: PASS.

- [ ] **Step 5: Write failing frontend decoder and flattened-model tests**

Add supplier values to every canonical org-chart fixture/helper. Assert recursive decoding requires string/null, rejects missing/malformed values atomically, and `flattenOrgChart` carries the exact nullable value into employee data.

- [ ] **Step 6: Write failing Canvas-node and accessibility tests**

Upgrade the fake Canvas `upsert` recorder so tests can inspect `name`, `supplier`, and `report-affordance` attributes. Assert:

```ts
expect(shapes.name.text).toBe("◆ External Contractor ◆");
expect(shapes.supplier).toMatchObject({ text: "External Partners Ltd", textAlign: "right" });
expect(shapes.supplier.y).not.toBe(shapes["report-affordance"].y);
```

Cover compact and detailed states, non-contractors, long decorated names, and a contractor manager with both supplier and report shapes. In page tests, assert the hidden hierarchy exposes contractor status and supplier words rather than relying on diamonds.

- [ ] **Step 7: Run focused frontend org-chart tests and verify failure**

Run from `frontend/`: `npm test -- app/features/org-chart/api.test.ts app/features/org-chart/model.test.ts app/features/org-chart/graph-node.test.ts app/features/org-chart/graph.test.tsx app/features/org-chart/g6-contract.test.ts app/features/org-chart/org-chart-page.test.tsx app/features/org-chart/use-org-chart.test.tsx`

Expected: FAIL because supplier data and five-line card rendering are absent.

- [ ] **Step 8: Implement decoder, model, graph adapter, Canvas rendering, and accessible copy**

Require and return nullable `supplierName` in `decodeUserTreeNode`; carry it into flattened data. Increase `ORG_CHART_NODE_HEIGHT` enough for five lines and update name/role/email/supplier/report y-coordinates as one coherent layout. For contractors, truncate the inner full name to the reduced available length before wrapping it as `◆ ${truncatedName} ◆`, so both markers survive; keep the existing truncation behaviour for employees. Pass `contractor: supplierName !== null`, and upsert the supplier only when `detailed && supplierName` with `x: ORG_CHART_NODE_WIDTH / 2 - 16` and `textAlign: "right"`.

Pass the new attributes from `graph.tsx`. Update `AccessibleUser` so contractors are announced as contractors with their supplier name; keep non-contractor accessible text unchanged.

- [ ] **Step 9: Run focused frontend org-chart tests**

Run from `frontend/`: `npm test -- app/features/org-chart/api.test.ts app/features/org-chart/model.test.ts app/features/org-chart/graph-node.test.ts app/features/org-chart/graph.test.tsx app/features/org-chart/g6-contract.test.ts app/features/org-chart/org-chart-page.test.tsx app/features/org-chart/use-org-chart.test.tsx`

Expected: PASS.

- [ ] **Step 10: Commit**

```bash
git add src/main/java/com/jm/simpleorgchart/orgchart/OrgChartResponse.java src/test/java/com/jm/simpleorgchart/orgchart frontend/app/features/org-chart
git commit -m "feat: identify contractors on org chart"
```

### Task 6: Cross-stack regression verification

**Files:**
- Modify only if verification exposes a feature-related defect.

**Interfaces:**
- Consumes: all preceding task interfaces.
- Produces: verified backend, frontend, build, and formatting state.

- [ ] **Step 1: Run the complete backend and integrated frontend verification**

Run: `./mvnw test`

Expected: BUILD SUCCESS with all Maven, Spring, Testcontainers, frontend lint, typecheck, and Vitest checks passing.

- [ ] **Step 2: Run the production frontend build explicitly**

Run from `frontend/`: `npm run build`

Expected: React Router production build completes successfully.

- [ ] **Step 3: Check formatting and scope**

Run: `git diff --check`

Expected: no output.

Run: `git status --short`

Expected: only the user's three pre-existing frontend modifications remain outside the feature commits; no generated or unrelated files are staged.

- [ ] **Step 4: Commit any verification-only fixes**

If verification required feature-related edits, stage only those exact files and commit:

```bash
git commit -m "fix: complete supplier contractor integration"
```
