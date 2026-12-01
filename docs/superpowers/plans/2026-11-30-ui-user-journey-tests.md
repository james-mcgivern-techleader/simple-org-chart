# UI User-Journey Integration Tests Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add default-on Java/Selenide browser journeys around the packaged Compose application and fix multi-value Skills and Expertise editing.

**Architecture:** Maven Failsafe starts a Testcontainers `ComposeContainer` containing the packaged app, PostgreSQL, development OIDC provider, and pinned Selenium Chromium service. Small Java page objects drive real user journeys over the Compose network; a shared React tag field preserves raw comma-separated input while publishing normalized arrays to both profile editors.

**Tech Stack:** Java 25, JUnit 5, Maven Failsafe, Testcontainers 2.0.5, Selenide 7.19.0/Selenium 4.51.0, `selenium/standalone-chromium:4.51.0-20261010`, Docker Compose, React 19, Vitest/Testing Library

**Spec:** `docs/superpowers/specs/2026-11-30-ui-user-journey-tests-design.md`

## Global Constraints

- Browser tests are default-on in `mvn verify`; `-DskipUiJourneyTests=true` is the narrow opt-out.
- The opt-out skips only Failsafe browser tests. The existing image build in `package` still requires Docker. `mvn test` does not build the packaged image or start the Compose/Selenium UI journeys, but its existing Testcontainers-backed Java tests still require Docker.
- Use `simple-org-chart:latest`, `postgres:17-alpine`, `ghcr.io/businesssimulations/dev-oidc-toolkit:0.7.0`, and pinned `selenium/standalone-chromium:4.51.0-20261010`.
- Do not require host Chrome, WebDriver binaries, or published app/database/OIDC ports.
- Assertions cover user-visible journeys only; do not add performance, load, vulnerability, or container-hardening checks.
- First demonstrate the current Skills/Expertise failure through the real browser before implementing its fix.
- Preserve ordinary `docker compose up` behaviour and its existing localhost ports through the default override.
- Do not delete or reset an existing developer Compose volume while testing.

## Review Focus

- A raw value ending in a comma or comma-plus-space must stay visible while the next tag is typed; Task 2 pins this in focused and browser tests.
- Repeated commas, empty segments, and surrounding whitespace must not produce empty tags; Task 2 pins normalization.
- OIDC issuer, authorization URL, callback host, and backchannel URLs must all work from their respective containers; Task 1 proves a complete login/setup redirect.
- Failed tests and failed startup must still close Selenide and Compose and retain useful diagnostics; Task 1 adds a failure-path extension test and Task 5 verifies artifacts.
- The UI opt-out must not suppress Surefire or frontend verification; Task 5 runs a sentinel ordinary test and the full skipped-UI verify gate.

---

### Task 1: Compose browser harness and owner-setup smoke journey

**Files:**
- Modify: `pom.xml`
- Modify: `docker-compose.yml`
- Create: `docker-compose.override.yml`
- Create: `src/test/resources/ui/docker-compose.ui-tests.yml`
- Create: `src/test/java/com/jm/simpleorgchart/ui/UiJourneyEnvironment.java`
- Create: `src/test/java/com/jm/simpleorgchart/ui/UiJourneyEnvironmentTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/ui/pages/LoginPage.java`
- Create: `src/test/java/com/jm/simpleorgchart/ui/pages/SetupWizardPage.java`
- Create: `src/test/java/com/jm/simpleorgchart/ui/OwnerSetupUiJourneyIT.java`

**Interfaces:**
- Consumes: root `docker-compose.yml`, `simple-org-chart:latest`, configured OIDC users `admin@simple-org-chart.test` and `user@simple-org-chart.test`.
- Produces: `UiJourneyEnvironment implements BeforeAllCallback, AfterAllCallback, TestWatcher`; page methods `LoginPage.loginAs(String fullName)` and `SetupWizardPage.complete(String roleName, String teamName)`.

- [ ] **Step 1: Add the environment lifecycle tests**

  In `UiJourneyEnvironmentTests`, use injected/fake close actions rather than Docker and assert that `afterAll` closes Selenide before Compose, a test failure creates `target/ui-journey-artifacts/<test-id>/`, and duplicate cleanup is harmless. Keep production construction package-private so the test does not expose infrastructure internals.

- [ ] **Step 2: Run the lifecycle test and verify red**

  Run: `./mvnw -Dtest=UiJourneyEnvironmentTests test -ntp`

  Expected: FAIL because `UiJourneyEnvironment` does not exist.

- [ ] **Step 3: Add default-on Failsafe and browser dependencies**

  In `pom.xml`, add property `selenide.version=7.19.0` and default `skipUiJourneyTests=false`; add test dependency `com.codeborne:selenide`; use the already managed Testcontainers core dependency that contains `ComposeContainer`; configure `maven-failsafe-plugin` to include `**/*UiJourneyIT.java` and bind `integration-test` plus `verify`, with `<skipITs>${skipUiJourneyTests}</skipITs>`.

- [ ] **Step 4: Split local port publication from the shared Compose topology**

  Remove all `ports` blocks from `docker-compose.yml`. Recreate the exact existing bindings in `docker-compose.override.yml`: app `127.0.0.1:8080:8080`, db `5432:5432`, and OIDC `127.0.0.1:8081:80`. Run `docker compose config` and assert those bindings and the three original service images remain present.

- [ ] **Step 5: Add the UI-test Compose overlay**

  Add `src/test/resources/ui/docker-compose.ui-tests.yml` with Selenium service `selenium/standalone-chromium:4.51.0-20261010`, `shm_size: 2gb`, Selenium readiness health check, and no host port. Override the app's browser-facing OIDC values to `http://oidc/` and the toolkit issuer/client callbacks to `http://oidc/` and `http://app:8080/login/oauth2/code/simple-org-chart`. Keep app backchannel endpoints on `oidc:80` and make Selenium depend on app readiness only through the Java wait, not a circular Compose dependency.

- [ ] **Step 6: Implement `UiJourneyEnvironment`**

  Construct a local-mode Testcontainers `ComposeContainer` from the absolute root base file and test overlay, use a unique project identifier, expose only Selenium port `4444`, and wait for Selenium plus the app. Configure Selenide with remote WebDriver URL, `browser=chrome`, `baseUrl=http://app:8080`, `timeout=10s`, and reports folder `target/ui-journey-artifacts`. On failure capture screenshot, page source, available browser console entries, and app/OIDC/Selenium logs; always call `closeWebDriver()` before `compose.stop()`.

- [ ] **Step 7: Run the lifecycle tests green**

  Run: `./mvnw -Dtest=UiJourneyEnvironmentTests test -ntp`

  Expected: PASS without connecting to Docker.

- [ ] **Step 8: Add login/setup page objects and a smoke journey**

  `OwnerSetupUiJourneyIT.ownerCanCompleteFirstRunSetup()` registers the environment, logs in as Ada Admin, completes setup with role `Engineering Lead` and team `Platform`, and asserts the authenticated application navigation and Ada's occupied chart node are visible. This proves the Compose network, OAuth redirects, packaged frontend, migrations, and browser connection before testing the known defect.

- [ ] **Step 9: Run the packaged smoke journey green**

  Run: `./mvnw -Dit.test=OwnerSetupUiJourneyIT verify -ntp`

  Expected: PASS after successful Compose startup, OAuth login, and first-run setup.

- [ ] **Step 10: Commit the green harness**

  ```bash
  git add pom.xml docker-compose.yml docker-compose.override.yml src/test/resources/ui src/test/java/com/jm/simpleorgchart/ui
  git commit -m "test: add compose browser journey harness"
  ```

### Task 2: Shared comma-separated tag editor and green regression

**Files:**
- Create: `frontend/app/features/profile/comma-separated-tag-field.tsx`
- Create: `frontend/app/features/profile/comma-separated-tag-field.test.tsx`
- Create: `src/test/java/com/jm/simpleorgchart/ui/pages/ProfilePage.java`
- Create: `src/test/java/com/jm/simpleorgchart/ui/ProfileSkillsUiJourneyIT.java`
- Modify: `frontend/app/features/profile/profile-form-sections.tsx`
- Modify: `frontend/app/features/profile/profile-form.test.tsx`
- Modify: `frontend/app/features/users/admin-person-profile.tsx`
- Modify: `frontend/app/features/users/admin-person-profile.test.tsx`

**Interfaces:**
- Consumes: `values: readonly string[]`, a server-resource `resetKey`, and ordinary MUI `TextField` presentation props.
- Produces: `CommaSeparatedTagField({ label, values, resetKey, disabled, onValuesChange }): ReactElement`, where raw text is preserved locally and `onValuesChange(string[])` receives trimmed, ordered, non-empty entries.

- [ ] **Step 1: Add the packaged failing profile journey**

  `ProfileSkillsUiJourneyIT.ownerCanEnterAndReloadMultipleSkillsAndExpertise()` registers a fresh environment, logs in as Ada Admin, completes setup with role `Engineering Lead` and team `Platform`, opens Your profile, types `Java, PostgreSQL` and `Architecture, Delivery` character-by-character, saves, refreshes, and expects both normalized lists to remain in their labelled textboxes. Immediately after typing the first comma, assert the textbox still contains that comma so the failure is specific.

- [ ] **Step 2: Run the packaged browser journey and verify red**

  Run: `./mvnw -Dit.test=ProfileSkillsUiJourneyIT verify -ntp`

  Expected: FAIL at the trailing-comma assertion or the final multi-value assertion against the current `TextField` split/filter/join behaviour, after successful Compose startup, OAuth login, and setup.

- [ ] **Step 3: Write focused failing tag-editor tests**

  Cover: typing `Java, ` leaves that exact raw value visible; adding ` PostgreSQL` emits `['Java','PostgreSQL']`; ` Java ,, PostgreSQL, ` emits no empty values; changing `resetKey` replaces raw text with the new joined server values; and a same-key parent rerender does not erase a trailing delimiter.

- [ ] **Step 4: Add failing owner/admin integration assertions**

  Extend `profile-form.test.tsx` and `admin-person-profile.test.tsx` to type multiple Skills and Expertise values character-by-character and assert submitted request arrays preserve order. Assert both forms render the same field semantics.

- [ ] **Step 5: Run focused frontend tests and verify red**

  Run: `cd frontend && npm test -- app/features/profile/comma-separated-tag-field.test.tsx app/features/profile/profile-form.test.tsx app/features/users/admin-person-profile.test.tsx`

  Expected: FAIL because the shared component does not exist and the current controlled inputs discard trailing delimiters.

- [ ] **Step 6: Implement `CommaSeparatedTagField`**

  Keep the displayed string in component state; normalize only the value sent to `onValuesChange`. Reset local text only when `resetKey` changes, not whenever the normalized `values` prop changes during typing. Render the existing helper text `Separate entries with commas.` and preserve accessibility through the supplied label.

- [ ] **Step 7: Replace both duplicated field implementations**

  In the self-service form pass `draft.etag` as `resetKey` and `updateStandard(key, nextValues)` as the callback. In the admin form change `StandardFields.onChange` to accept `string | string[] | Link[]`, pass `resource.etag` as `resetKey`, and let `changeStandard` accept already-normalized tag arrays without reparsing `String(value)`.

- [ ] **Step 8: Run focused frontend tests green**

  Run: `cd frontend && npm test -- app/features/profile/comma-separated-tag-field.test.tsx app/features/profile/profile-form.test.tsx app/features/users/admin-person-profile.test.tsx`

  Expected: PASS.

- [ ] **Step 9: Re-run the packaged browser regression green**

  Run: `./mvnw -Dit.test=ProfileSkillsUiJourneyIT verify -ntp`

  Expected: PASS; the reloaded textboxes contain `Java, PostgreSQL` and `Architecture, Delivery`.

- [ ] **Step 10: Commit the fix**

  ```bash
  git add frontend/app/features/profile frontend/app/features/users/admin-person-profile.tsx frontend/app/features/users/admin-person-profile.test.tsx src/test/java/com/jm/simpleorgchart/ui
  git commit -m "fix: preserve multi-value profile input"
  ```

### Task 3: Directory discovery and privacy journey

**Files:**
- Create: `src/test/java/com/jm/simpleorgchart/ui/pages/Navigation.java`
- Create: `src/test/java/com/jm/simpleorgchart/ui/pages/DirectoryPage.java`
- Create: `src/test/java/com/jm/simpleorgchart/ui/DirectoryPrivacyUiJourneyIT.java`
- Modify: `src/test/java/com/jm/simpleorgchart/ui/pages/LoginPage.java`
- Modify: `src/test/java/com/jm/simpleorgchart/ui/pages/ProfilePage.java`

**Interfaces:**
- Consumes: Task 1 environment/setup pages and the fixed tag editor from Task 2.
- Produces: `LoginPage.logout()`, `ProfilePage.setFieldHidden(String label, boolean hidden)`, `DirectoryPage.search(String)`, `DirectoryPage.openPerson(String)`, `DirectoryPage.assertTagVisible(String)`, and `DirectoryPage.assertNoPerson(String)`.

- [ ] **Step 1: Write the directory/privacy journey**

  `DirectoryPrivacyUiJourneyIT.employeeCanDiscoverOnlyVisibleExpertise()` uses a fresh environment. Complete setup as Ada, save unique skill `Quarkus-Discovery-Needle`, log out, log in as Uma User, complete the ordinary first-login profile, search Directory for the needle, open Ada, and assert it appears in Skills and expertise. Then as Ada hide Skills, save, return as Uma, and assert the search has no Ada result and the detail no longer contains the needle; unhide it and assert discovery returns.

- [ ] **Step 2: Run the journey and verify red for missing page-object behaviour**

  Run: `./mvnw -Dit.test=DirectoryPrivacyUiJourneyIT verify -ntp`

  Expected: FAIL to compile or at the first unimplemented page-object method.

- [ ] **Step 3: Implement accessible page interactions**

  Use visible navigation labels, textbox labels, person names, `Hidden from directory`/`Visible in directory` controls, and drawer headings. Do not call application APIs or inspect the database. Make logout wait for the Log in link before choosing the next OIDC identity.

- [ ] **Step 4: Run the directory/privacy journey green**

  Run: `./mvnw -Dit.test=DirectoryPrivacyUiJourneyIT verify -ntp`

  Expected: PASS through both OIDC identities, search projection updates, and detail redaction.

- [ ] **Step 5: Commit the journey**

  ```bash
  git add src/test/java/com/jm/simpleorgchart/ui
  git commit -m "test: cover directory discovery and privacy journey"
  ```

### Task 4: Org-chart profile-navigation journey

**Files:**
- Create: `src/test/java/com/jm/simpleorgchart/ui/pages/OrgChartPage.java`
- Create: `src/test/java/com/jm/simpleorgchart/ui/OrgChartDirectoryUiJourneyIT.java`
- Modify if required for a durable accessible selector: `frontend/app/features/org-chart/**` or the actual chart component located by `rg -n "View profile" frontend/app`
- Test if frontend selector changes: the co-located existing chart test discovered by the same `rg` command

**Interfaces:**
- Consumes: Task 1 environment and setup pages, plus `DirectoryPage` from Task 3.
- Produces: `OrgChartPage.openPersonProfile(String fullName)` using the visible selected-node action.

- [ ] **Step 1: Write the chart navigation journey**

  `OrgChartDirectoryUiJourneyIT.occupiedChartNodeOpensDirectoryProfile()` completes owner setup, opens the dynamic org chart, selects Ada Admin's occupied node, chooses `View profile`, and asserts the directory detail surface has Ada's heading and current job role.

- [ ] **Step 2: Run the journey and verify red**

  Run: `./mvnw -Dit.test=OrgChartDirectoryUiJourneyIT verify -ntp`

  Expected: FAIL because `OrgChartPage` is not implemented or because the visible action needs a durable accessible selector.

- [ ] **Step 3: Implement the page object and only the minimum selector improvement**

  Prefer the existing accessible name. If the canvas/SVG action cannot be selected durably, add one semantic label or test ID to the existing `View profile` control and pin it in the co-located frontend accessibility test; do not expose chart internals or coordinates to Java.

- [ ] **Step 4: Run focused chart and browser tests green**

  Run the discovered frontend chart test if production markup changed, then run: `./mvnw -Dit.test=OrgChartDirectoryUiJourneyIT verify -ntp`

  Expected: PASS with route/drawer navigation driven from the selected occupied node.

- [ ] **Step 5: Commit the journey**

  ```bash
  git add src/test/java/com/jm/simpleorgchart/ui frontend/app
  git commit -m "test: cover chart to directory navigation"
  ```

### Task 5: Operator documentation, skip contract, and diagnostics

**Files:**
- Modify: `README.md`
- Modify: `src/test/java/com/jm/simpleorgchart/ui/UiJourneyEnvironmentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/ui/UiJourneyEnvironment.java`
- Modify: `docs/superpowers/specs/2026-11-30-ui-user-journey-tests-design.md` only if implementation evidence requires a factual correction

**Interfaces:**
- Consumes: all journeys and Maven configuration from Tasks 1–4.
- Produces: documented commands `./mvnw verify -ntp`, `./mvnw verify -DskipUiJourneyTests=true -ntp`, and artifact location `target/ui-journey-artifacts`.

- [ ] **Step 1: Pin failure diagnostics in unit tests**

  Assert sanitized test IDs form artifact directories, missing console-log support does not hide the original failure, and service-log collection failure still proceeds to cleanup. Never include OIDC client secrets or environment dumps in artifacts.

- [ ] **Step 2: Run lifecycle tests green**

  Run: `./mvnw -Dtest=UiJourneyEnvironmentTests test -ntp`

  Expected: PASS.

- [ ] **Step 3: Update README workflows**

  Document that `mvn test` does not build the packaged app image or start the Compose/Selenium UI journeys, while existing Testcontainers-backed Java tests still require Docker; `mvn verify` is the default packaged browser gate; the explicit UI opt-out skips only Failsafe browser journeys while still building the app image and requiring Docker; ordinary `docker compose up` retains its current ports; and failed UI runs write diagnostics under `target/ui-journey-artifacts`.

- [ ] **Step 4: Verify ordinary Compose resolution**

  Run: `docker compose config`

  Expected: app, db, and oidc use the original images and publish `8080`, `8081`, and `5432` exactly as before.

- [ ] **Step 5: Verify the opt-out does not suppress ordinary tests**

  Run: `./mvnw -DskipUiJourneyTests=true -Dtest=PersonProfileTests verify -ntp`

  Expected: `PersonProfileTests` and frontend verification run; no `*UiJourneyIT` starts and no Selenium service is created. The packaged image still builds.

- [ ] **Step 6: Commit documentation and hardening**

  ```bash
  git add README.md src/test/java/com/jm/simpleorgchart/ui docs/superpowers/specs/2026-11-30-ui-user-journey-tests-design.md
  git commit -m "docs: describe default browser verification"
  ```

### Task 6: Full verification and branch review

**Files:**
- Modify only defects found by verification or review
- Verify: all files changed by Tasks 1–5

**Interfaces:**
- Consumes: complete implementation.
- Produces: passing default verification and review evidence suitable for integration.

- [ ] **Step 1: Run formatting and diff checks**

  Run: `git diff --check`

  Expected: no output.

- [ ] **Step 2: Run the full Java/frontend test gate**

  Run: `./mvnw test -ntp`

  Expected: all Java unit/component tests and all frontend verification pass.

- [ ] **Step 3: Run the full default packaged browser gate**

  Run: `./mvnw verify -ntp`

  Expected: image build, all ordinary tests, and all four `*UiJourneyIT` classes pass without an opt-in property; Compose resources are removed afterward.

- [ ] **Step 4: Inspect cleanup and artifacts**

  Run read-only Docker listings filtered by the unique test project prefix and inspect `target/ui-journey-artifacts`.

  Expected: no journey containers, networks, or volumes remain; successful runs contain no unexpected failure artifacts.

- [ ] **Step 5: Request whole-branch code review**

  Use `superpowers:requesting-code-review` with the design, plan, full diff, and verification output. Address findings with focused red/green tests and rerun affected journeys.

- [ ] **Step 6: Re-run final evidence after review fixes**

  Run: `git diff --check`, affected focused tests, `./mvnw test -ntp`, and `./mvnw verify -ntp`.

  Expected: all pass on the final tree.

- [ ] **Step 7: Commit any review fixes**

  ```bash
  git add <reviewed-files>
  git commit -m "test: harden UI journey coverage"
  ```
