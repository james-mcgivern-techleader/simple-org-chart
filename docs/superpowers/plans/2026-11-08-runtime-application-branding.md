# Runtime Application Branding Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make the packaged application’s toolbar title/icon, document title, and favicon configurable at application startup without rebuilding the frontend.

**Architecture:** Spring binds environment-backed branding properties and serves a synchronous, safely serialized `/app-config.js` bootstrap. The document loads that script in its head before the application scripts; the script applies browser metadata immediately and exposes an immutable configuration object that React uses for the toolbar.

**Tech Stack:** Java 25, Spring Boot 4.1, Spring MVC/Security, Jackson 3, React 19, React Router 7, TypeScript 6, Material UI 9, Vitest 5.

**Spec:** `docs/superpowers/specs/2026-11-08-runtime-application-branding-design.md`

## Global Constraints

- Runtime environment variables are `APP_BRANDING_TITLE`, `APP_BRANDING_ICON_URL`, and `APP_BRANDING_FAVICON_URL`.
- Missing variables preserve the title `Simple Org Chart`, the existing CSS toolbar mark, and a packaged matching favicon.
- `/app-config.js` is public, presentation-only, synchronously loaded, safely JSON-encoded, and served with `Cache-Control: no-store`.
- Icon and favicon values are browser URLs; no new production dependency is required.
- Navigation labels, login marketing copy, OIDC identity, colours, and other product text remain unchanged.

## Review Focus

- A title containing quotes, a newline, or non-ASCII text must produce valid executable JavaScript rather than breaking the bootstrap; pin this in Task 1’s controller test.
- An absent or malformed browser global must retain usable default branding rather than crashing React; pin this in Task 2’s configuration tests.
- A blank toolbar icon URL must keep the CSS mark and never render an empty/broken image; pin this in Task 2’s shell tests.
- The bootstrap must execute after fallback metadata but before application scripts so it wins before React starts; pin the tag order in Task 2’s root test.
- Anonymous and setup-waiting users must be able to load the bootstrap without redirect or API authorization errors; pin anonymous access in Task 1’s security test.

---

### Task 1: Runtime branding bootstrap

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/branding/ApplicationBrandingProperties.java`
- Create: `src/main/java/com/jm/simpleorgchart/branding/BrowserApplicationConfig.java`
- Create: `src/main/java/com/jm/simpleorgchart/branding/ApplicationConfigController.java`
- Create: `src/test/java/com/jm/simpleorgchart/branding/ApplicationBrandingPropertiesTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/branding/ApplicationConfigControllerTests.java`
- Modify: `src/main/java/com/jm/simpleorgchart/SimpleOrgChartApplication.java`
- Modify: `src/main/java/com/jm/simpleorgchart/auth/SecurityConfiguration.java`
- Modify: `src/main/resources/application.properties`
- Modify: `src/test/java/com/jm/simpleorgchart/auth/SecurityComponentTests.java`

**Interfaces:**
- Consumes: Spring properties `app.branding.title`, `app.branding.icon-url`, and `app.branding.favicon-url`, populated by the three environment variables.
- Produces: `ApplicationBrandingProperties(String title, String iconUrl, String faviconUrl)`, `BrowserApplicationConfig`, and anonymous `GET /app-config.js` returning executable JavaScript.

- [ ] **Step 1: Write failing property-binding tests**

Add tests named `usesDefaultBrandingWhenEnvironmentValuesAreAbsent` and `bindsRuntimeBrandingOverrides`. Assert exact defaults `Simple Org Chart`, empty icon URL, and `/favicon.svg`, then exact overridden title/icon/favicon values.

- [ ] **Step 2: Run the property tests and verify RED**

Run: `./mvnw -Dtest=ApplicationBrandingPropertiesTests test`

Expected: FAIL because `ApplicationBrandingProperties` and its binding registration do not exist.

- [ ] **Step 3: Implement the branding properties**

Add `@ConfigurationProperties(prefix = "app.branding")` property binding, register configuration-property scanning on `SimpleOrgChartApplication`, and add these defaults to `application.properties`:

```properties
app.branding.title=${APP_BRANDING_TITLE:Simple Org Chart}
app.branding.icon-url=${APP_BRANDING_ICON_URL:}
app.branding.favicon-url=${APP_BRANDING_FAVICON_URL:/favicon.svg}
```

- [ ] **Step 4: Run the property tests and verify GREEN**

Run: `./mvnw -Dtest=ApplicationBrandingPropertiesTests test`

Expected: PASS.

- [ ] **Step 5: Write failing bootstrap controller and security tests**

In `ApplicationConfigControllerTests`, assert that `GET /app-config.js` returns `200`, a JavaScript-compatible content type, `Cache-Control: no-store`, a frozen `window.__APP_CONFIG__`, immediate `document.title` and favicon application, and correctly JSON-encoded configuration when the title is `James's \"Org\"\nCafé`. In `SecurityComponentTests`, add an unauthenticated request asserting `/app-config.js` returns `200` without redirect.

- [ ] **Step 6: Run the bootstrap tests and verify RED**

Run: `./mvnw -Dtest='ApplicationConfigControllerTests,SecurityComponentTests' test`

Expected: FAIL because `/app-config.js` is absent or protected.

- [ ] **Step 7: Implement the bootstrap response and public route**

Implement `ApplicationConfigController#getApplicationConfig(): ResponseEntity<String>`. Use the injected Jackson `JsonMapper` to serialize `BrowserApplicationConfig`; do not concatenate property values into JavaScript string literals. The returned script must freeze both `branding` and the outer config, assign `window.__APP_CONFIG__`, update `document.title`, and replace or create `link[rel~="icon"]` only when `faviconUrl` is non-blank. Permit `/app-config.js` explicitly in `SecurityConfiguration`.

- [ ] **Step 8: Run Task 1 tests and verify GREEN**

Run: `./mvnw -Dtest='ApplicationBrandingPropertiesTests,ApplicationConfigControllerTests,SecurityComponentTests' test`

Expected: PASS with no warnings or unexpected redirects.

- [ ] **Step 9: Commit Task 1**

```bash
git add src/main/java/com/jm/simpleorgchart/branding src/main/java/com/jm/simpleorgchart/SimpleOrgChartApplication.java src/main/java/com/jm/simpleorgchart/auth/SecurityConfiguration.java src/main/resources/application.properties src/test/java/com/jm/simpleorgchart/branding src/test/java/com/jm/simpleorgchart/auth/SecurityComponentTests.java
git commit -m "feat: serve runtime application branding"
```

### Task 2: Consume runtime branding in the document and toolbar

**Files:**
- Create: `frontend/app/application-config.ts`
- Create: `frontend/app/application-config.test.ts`
- Create: `frontend/app/root.test.tsx`
- Create: `frontend/public/favicon.svg`
- Modify: `frontend/app/root.tsx`
- Modify: `frontend/app/components/app-shell.tsx`
- Modify: `frontend/app/components/app-shell.test.tsx`
- Modify: `frontend/vite.config.ts`
- Modify: `src/test/java/com/jm/simpleorgchart/FrontendWebTests.java`

**Interfaces:**
- Consumes: synchronous `window.__APP_CONFIG__.branding` from Task 1 with `title`, `iconUrl`, and `faviconUrl` strings.
- Produces: `getApplicationConfig(): ApplicationConfig`, a head bootstrap tag, toolbar branding, fallback favicon asset, and Vite proxy route.

- [ ] **Step 1: Write failing browser-configuration tests**

Add tests named `readsValidRuntimeBranding` and `fallsBackWhenRuntimeBrandingIsMissingOrMalformed`. Assert valid configured values are returned unchanged; missing globals, non-object branding, blank title, and non-string URLs return `{ title: "Simple Org Chart", iconUrl: "", faviconUrl: "/favicon.svg" }` without throwing.

- [ ] **Step 2: Run the configuration tests and verify RED**

Run: `npm test -- app/application-config.test.ts`

Working directory: `frontend`

Expected: FAIL because `application-config.ts` does not exist.

- [ ] **Step 3: Implement the typed browser configuration boundary**

Declare the optional `Window.__APP_CONFIG__` shape and implement `getApplicationConfig(): ApplicationConfig`. Accept a runtime value only when the branding object has a non-blank string title plus string icon and favicon URLs; otherwise return the immutable default object.

- [ ] **Step 4: Run the configuration tests and verify GREEN**

Run: `npm test -- app/application-config.test.ts`

Working directory: `frontend`

Expected: PASS.

- [ ] **Step 5: Write failing toolbar and document-shell tests**

Extend `app-shell.test.tsx` with `rendersConfiguredToolbarBranding` and `keepsTheDefaultMarkWhenIconUrlIsBlank`. Set `window.__APP_CONFIG__` per test and assert the brand link’s accessible name/title, configured `<img src alt="">`, and the absence of an image for the fallback CSS mark. Add a root/document assertion that the fallback `<title>` and `/favicon.svg` link precede `<script src="/app-config.js">`, which in turn precedes React Router’s `<Scripts />`. Extend `FrontendWebTests` to assert packaged `index.html` contains `/app-config.js` and `/favicon.svg`.

- [ ] **Step 6: Run the shell tests and verify RED**

Run: `npm test -- app/components/app-shell.test.tsx app/root.test.tsx`

Working directory: `frontend`

Expected: FAIL because the shell still hard-codes its brand and the root has no bootstrap script.

- [ ] **Step 7: Implement document and toolbar branding**

Read `getApplicationConfig().branding` in `AppShell`; pass its title and icon URL into `Brand`. Render an image only for a non-blank icon URL and retain the current CSS mark otherwise. In `Layout`, keep fallback metadata/favicon first and add a synchronous `<script src="/app-config.js" />` after them but before body application scripts. Add `frontend/public/favicon.svg`, and proxy `/app-config.js` through the existing backend proxy in Vite.

- [ ] **Step 8: Run Task 2 tests and verify GREEN**

Run: `npm test -- app/application-config.test.ts app/components/app-shell.test.tsx app/root.test.tsx`

Working directory: `frontend`

Then run: `./mvnw -Dtest=FrontendWebTests test`

Expected: PASS; the packaged entry document includes the runtime bootstrap and fallback favicon.

- [ ] **Step 9: Commit Task 2**

```bash
git add frontend/app/application-config.ts frontend/app/application-config.test.ts frontend/app/root.tsx frontend/app/components/app-shell.tsx frontend/app/components/app-shell.test.tsx frontend/public/favicon.svg frontend/vite.config.ts src/test/java/com/jm/simpleorgchart/FrontendWebTests.java
git commit -m "feat: apply runtime branding in the frontend"
```

### Task 3: Operator documentation and full verification

**Files:**
- Modify: `README.md`
- Modify: `docs/superpowers/specs/2026-11-08-runtime-application-branding-design.md`
- Create: `docs/superpowers/plans/2026-11-08-runtime-application-branding.md`

**Interfaces:**
- Consumes: the environment-variable and URL contracts from Tasks 1–2.
- Produces: operator instructions and verified repository-wide behavior.

- [ ] **Step 1: Document the runtime branding contract**

Add all three variables to the README configuration table with their defaults and explain that icon/favicon values must be browser-reachable URLs. Note that `/app-config.js` is proxied in local Vite development and that environment changes require an application restart, not a frontend rebuild.

- [ ] **Step 2: Run frontend verification**

Run: `npm run verify && npm run build`

Working directory: `frontend`

Expected: lint, type checking, the full Vitest suite, and the production build all pass.

- [ ] **Step 3: Run the complete Maven suite**

Run: `./mvnw test`

Expected: all backend, packaged-frontend, and frontend lifecycle tests pass. Report any unrelated pre-existing failure by exact test name.

- [ ] **Step 4: Check the final diff**

Run: `git diff --check && git status --short`

Expected: no whitespace errors; only branding implementation, tests, documentation, and approved design/plan files are changed.

- [ ] **Step 5: Commit documentation**

```bash
git add README.md docs/superpowers/specs/2026-11-08-runtime-application-branding-design.md docs/superpowers/plans/2026-11-08-runtime-application-branding.md
git commit -m "docs: describe runtime application branding"
```
