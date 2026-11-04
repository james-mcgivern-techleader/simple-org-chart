# Empty User Import Transition Boundary Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Prevent CSRF parameter resolution from consuming unknown-length bodies and bypassing the empty-body contract on user-import workflow transitions.

**Architecture:** Define the three empty-body user-import POST routes once and consume that definition from both CSRF token resolution and request-body validation. Matching routes accept CSRF only from the configured header; all other routes retain the existing SPA header/form/XOR resolution sequence.

**Tech Stack:** Java 25, Spring Boot 4.1.1, Spring Security 7, Spring MVC/MockMvc, JUnit 5, AssertJ, Mockito, Maven

**Spec:** `docs/superpowers/specs/2026-11-02-empty-user-import-transition-boundary-design.md`

## Global Constraints

- Keep ETag, idempotency, authorization, confirmation auditing, and workflow-transition behaviour unchanged.
- Preserve `400 INVALID_REQUEST` and the existing route-specific message when a header-authenticated request contains a body.
- A matching route carrying CSRF only as a form parameter must fail CSRF validation without invoking application services or mutating workflow state.
- Preserve existing SPA CSRF behaviour for every route outside the three empty-body user-import POST routes.
- Add no dependency, persistence, schema, or public response changes.

## Review Focus

- Unknown-length URL-encoded body plus valid form-parameter CSRF must return `403`, avoid both transition services, and preserve exact workflow state; covered in Task 1 component tests.
- Unknown-length URL-encoded body plus valid header CSRF must return `400 INVALID_REQUEST`, avoid both transition services, and preserve exact workflow state; covered in Task 1 component tests.
- Confirmation, draft-to-preview, and preview-to-draft must all avoid CSRF parameter lookup; covered in Task 1 request-handler tests.
- An unrelated state-changing endpoint must retain form-parameter and XOR CSRF compatibility; covered in Task 1 request-handler tests and the full suite.
- Known-length, multipart, missing-CSRF, non-admin, stale-ETag, and confirmation-audit behaviour must remain unchanged; covered by Task 1 focused boundary suites and the full suite.

---

### Task 1: Enforce a shared header-only CSRF boundary for empty-body routes

**Files:**

- Create: `src/main/java/com/jm/simpleorgchart/userimport/UserImportEmptyBodyRoute.java`
- Rename: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationCsrfTokenRequestHandler.java` to `src/main/java/com/jm/simpleorgchart/userimport/UserImportEmptyBodyCsrfTokenRequestHandler.java`
- Modify: `src/main/java/com/jm/simpleorgchart/userimport/UserImportConfirmationBoundaryFilter.java`
- Modify: `src/main/java/com/jm/simpleorgchart/auth/SecurityConfiguration.java`
- Create: `src/test/java/com/jm/simpleorgchart/userimport/UserImportEmptyBodyCsrfTokenRequestHandlerTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/userimport/UserImportDraftApiComponentTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportConfirmationBoundaryFilterTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/userimport/UserImportConfirmationBoundaryComponentTests.java`

**Interfaces:**

- Produces: package-private `UserImportEmptyBodyRoute.match(HttpServletRequest) -> UserImportEmptyBodyRoute | null`.
- Produces: package-private `UserImportEmptyBodyRoute.invalidBodyMessage() -> String` and `audited() -> boolean`.
- Produces: public `UserImportEmptyBodyCsrfTokenRequestHandler implements CsrfTokenRequestHandler`.
- Preserves: `UserImportEmptyBodyRequest.hasNonEmptyBody(HttpServletRequest) -> boolean` and all controller/service interfaces.

- [ ] **Step 1: Write request-handler RED tests for shared route matching**

Create `UserImportEmptyBodyCsrfTokenRequestHandlerTests` with parameterized tests for the confirmation, draft-to-preview, and preview-to-draft paths. Use a tracking `MockHttpServletRequest` and `DefaultCsrfToken("X-XSRF-TOKEN", "_csrf", "token")`; assert that matching routes return only the header value and never call `getParameter`. Add an unrelated POST assertion that a valid `_csrf` parameter is still resolved. For the initial RED run, instantiate the current `UserImportConfirmationCsrfTokenRequestHandler`; update the reference to the renamed class in Step 3 without changing the assertions.

- [ ] **Step 2: Extend component RED tests with the combined unknown-length form case**

In `UserImportDraftApiComponentTests`, make the custom CSRF-consuming form request builder report both content lengths as `-1`. Split the transition-body cases so both endpoints assert that a valid form-parameter CSRF request with a non-empty URL-encoded body returns `403`, never invokes `UserImportDraftPreviewService.generate(...)` or `UserImportPreviewDraftService.resume(...)`, and leaves `GET /api/user-import-workflow` byte-for-byte unchanged. Add the complementary builder/request case using `csrf().asHeader()` and assert the existing route-specific `400 INVALID_REQUEST` response, no service call, and unchanged workflow.

- [ ] **Step 3: Run the focused tests and verify RED for the intended reason**

Run: `./mvnw -Dtest=UserImportEmptyBodyCsrfTokenRequestHandlerTests,UserImportDraftApiComponentTests test -ntp`

Expected: FAIL because the two transition routes still call `getParameter`; the unknown-length form request can pass CSRF and reach a transition service. Confirm that existing unrelated-route CSRF coverage passes.

- [ ] **Step 4: Introduce the shared empty-body route definition**

Create package-private enum `UserImportEmptyBodyRoute` with constants `CONFIRMATION`, `DRAFT_PREVIEW`, and `PREVIEW_DRAFT`. Move the exact POST `PathPatternRequestMatcher`, invalid-body message, and audit flag values out of the filter's private enum. Implement the three interfaces listed above and no additional public API.

- [ ] **Step 5: Make matching routes header-only during CSRF resolution**

Rename the handler class/file to `UserImportEmptyBodyCsrfTokenRequestHandler`, replace its confirmation-only matcher with `UserImportEmptyBodyRoute.match(request) != null`, and return `request.getHeader(csrfToken.getHeaderName())` before any parameter lookup. Preserve the existing plain-header, plain-parameter, and XOR fallback sequence for unmatched routes. Update `SecurityConfiguration` to construct the renamed handler and update the new tests to use its final name.

- [ ] **Step 6: Consume the shared definition from the boundary filter**

Replace `UserImportConfirmationBoundaryFilter.EmptyBodyRoute` with `UserImportEmptyBodyRoute`. Use `invalidBodyMessage()` when writing `INVALID_REQUEST` and retain `audited()` checks exactly around confirmation failure logging. Do not change filter ordering, role checks, or `UserImportEmptyBodyRequest`.

- [ ] **Step 7: Run focused tests and verify GREEN**

Run: `./mvnw -Dtest=UserImportEmptyBodyCsrfTokenRequestHandlerTests,UserImportDraftApiComponentTests,UserImportConfirmationBoundaryFilterTests,UserImportConfirmationBoundaryComponentTests test -ntp`

Expected: PASS. The form-token unknown-length requests stop at CSRF with `403`; header-token non-empty requests reach the boundary filter and return `400` without service invocation or state mutation.

- [ ] **Step 8: Run all user-import and security regression tests**

Run: `./mvnw -Dtest='com.jm.simpleorgchart.userimport.*Tests,com.jm.simpleorgchart.auth.*Tests' test -ntp`

Expected: PASS with confirmation auditing, ordinary SPA CSRF, authorization, ETags, multipart detection, and workflow concurrency unchanged.

- [ ] **Step 9: Run complete verification**

Run: `./mvnw test -ntp`

Expected: PASS for the complete Java and frontend test suites.

Run: `git diff --check`

Expected: no output.

- [ ] **Step 10: Commit the boundary correction**

```bash
git add src/main/java/com/jm/simpleorgchart/auth/SecurityConfiguration.java \
  src/main/java/com/jm/simpleorgchart/userimport \
  src/test/java/com/jm/simpleorgchart/userimport \
  docs/superpowers/specs/2026-11-02-empty-user-import-transition-boundary-design.md \
  docs/superpowers/plans/2026-11-02-empty-user-import-transition-boundary.md
git commit -m "fix: preserve empty user import transition boundaries"
```
