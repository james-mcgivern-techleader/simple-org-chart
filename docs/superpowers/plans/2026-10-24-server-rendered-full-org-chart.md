# Server-Rendered Full Org Chart Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a supplemental `/full-org-chart` page that displays an on-demand, server-rendered Graphviz SVG of the complete organisation without changing the existing interactive chart.

**Architecture:** The existing `OrgChartService.getOrgChart()` supplies the validated full forest to a pure DOT builder. A small Graphviz policy renderer delegates process mechanics to an Apache Commons Exec command adapter, and a dedicated authenticated controller returns the resulting SVG; React fetches it as a blob, displays it at intrinsic size in a two-axis scroll container, and keeps navigation, errors, download, and the team key outside the image.

**Tech Stack:** Java 25, Spring Boot 4.1.1, Apache Commons Exec 1.6.0, Graphviz `dot`, Maven/Spring Boot Cloud Native Buildpacks, React 19, React Router 7, Material UI 9, Vitest, JUnit 5, Mockito, Testcontainers PostgreSQL.

**Spec:** `docs/superpowers/specs/2026-10-24-full-org-chart-design.md`

## Global Constraints

- Preserve `/org-chart`, its G6 renderer, search, focused views, progressive expansion, accessible hierarchy, and all existing JSON endpoint contracts.
- The only existing user journey replaced is `Show full org`: it must navigate to `/full-org-chart`, not activate `full=true`.
- Render a fresh image for every successful request; do not add an SVG cache, database state, background job, or invalidation mechanism.
- Support 1–999 employees and at most 10 reporting levels, with no separate direct-report fan-out cap.
- Employee cards are 260×172 CSS-equivalent pixels and contain name, optional contractor diamonds, optional role, email, optional supplier, and team colour; never show report counts or expand/collapse language.
- Truncate displayed card text at 34 characters with a terminal ellipsis and use DejaVu Sans for deterministic measurement.
- Invoke Graphviz through Apache Commons Exec 1.6.0 with fixed arguments and no shell; use `PumpStreamHandler` and `ExecuteWatchdog`, while retaining application-owned bounds for time, stdout, stderr, and concurrent processes.
- Default limits are a 10-second render timeout, 16 MiB SVG output, 64 KiB stderr, two concurrent renders, and a 250 ms graceful-termination interval; all must be positive validated properties.
- Return `503 ORG_CHART_RENDER_UNAVAILABLE` for unavailable/start/non-zero/malformed/overflow/saturation failures and `504 ORG_CHART_RENDER_TIMEOUT` for timeouts, without exposing DOT, PII, executable paths, or stderr.
- Successful SVG responses use `image/svg+xml`, `Cache-Control: private, no-store`, `X-Content-Type-Options: nosniff`, and `Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; sandbox`; the sole inline style is the fixed card-shadow rule added by the server.
- Never inject SVG into the React DOM; render a blob URL through `<img>` and revoke every created object URL.
- Continue building `simple-org-chart:latest` without a Dockerfile. Use `paketobuildpacks/ubuntu-noble-builder:0.0.204`, `docker.io/paketobuildpacks/apt:0.3.0`, and `docker.io/paketobuildpacks/java:22.5.0`; install `graphviz` and `fonts-dejavu-core` with `BP_APT_PACKAGES`.
- A local `dot` executable is required only when manually exercising the endpoint through `spring-boot:run`; renderer-policy tests fake the command executor, adapter tests launch a test-only Java child process, and controller tests fake the renderer.

## Review Focus

- Labels containing quotes, backslashes, HTML metacharacters, newlines, and non-ASCII text must remain one inert card label; Task 2 adds an injection-focused DOT test.
- A process that fills stdout and stderr concurrently must not deadlock, and overflow must kill it; Task 1 runs the real Commons Exec adapter against a test-only Java child process and separately tests the bounded sink.
- A third simultaneous request when the configured limit is two must fail immediately and must not start another process; Task 1 adds a semaphore saturation test.
- An aborted, superseded, or unmounted frontend request must not publish a stale blob URL and every prior URL must be revoked; Task 5 adds lifecycle tests.
- Broad 999-person and deep 10-level fixtures must render within 10 seconds with attached, non-overlapping geometry; Task 6 adds packaged-image stress and visual checks.

---

## File Map

### Backend rendering boundary

- Create `src/main/java/com/jm/simpleorgchart/orgchart/image/OrgChartImageProperties.java` — validated process and resource limits.
- Create `src/main/java/com/jm/simpleorgchart/orgchart/image/OrgChartImageConfiguration.java` — property registration and production renderer bean wiring.
- Create `src/main/java/com/jm/simpleorgchart/orgchart/image/OrgChartRenderException.java` — typed `UNAVAILABLE`/`TIMEOUT` failure without sensitive diagnostics.
- Create `src/main/java/com/jm/simpleorgchart/orgchart/image/GraphvizRenderer.java` — renderer/probe abstraction used by orchestration and tests.
- Create `src/main/java/com/jm/simpleorgchart/orgchart/image/GraphvizCommandExecutor.java` — narrow request/result port between Graphviz policy and process mechanics.
- Create `src/main/java/com/jm/simpleorgchart/orgchart/image/GraphvizCommandException.java` — process-mechanics failure categories without command, stderr, or employee data.
- Create `src/main/java/com/jm/simpleorgchart/orgchart/image/CommonsExecGraphvizCommandExecutor.java` — Commons Exec command, pumps, watchdog, exit, and cleanup integration.
- Create `src/main/java/com/jm/simpleorgchart/orgchart/image/BoundedByteArrayOutputStream.java` — independently testable stdout/stderr byte cap.
- Create `src/main/java/com/jm/simpleorgchart/orgchart/image/ProcessTerminator.java` — captured-process normal then forced termination after the configured grace interval.
- Create `src/main/java/com/jm/simpleorgchart/orgchart/image/ProcessGraphvizRenderer.java` — small semaphore, fixed-command, SVG-validation, failure-mapping, and safe-log policy facade.
- Create `src/main/java/com/jm/simpleorgchart/orgchart/image/GraphvizAvailabilityReporter.java` — non-fatal startup `dot -V` probe and safe availability/version log.
- Create `src/main/java/com/jm/simpleorgchart/orgchart/image/OrgChartDotBuilder.java` — deterministic forest-to-DOT conversion and complete card labels.
- Create `src/main/java/com/jm/simpleorgchart/orgchart/image/OrgChartSvgDecorator.java` — add a fixed card-shadow style to validated Graphviz SVG without using organisation data.
- Create `src/main/java/com/jm/simpleorgchart/orgchart/image/OrgChartImageService.java` — compose hierarchy retrieval, DOT building, and rendering.
- Create `src/main/java/com/jm/simpleorgchart/orgchart/image/OrgChartImageController.java` — authenticated SVG representation and response headers.
- Modify `src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java` — stable 503/504 renderer errors.
- Modify `src/main/resources/application.properties` — explicit renderer defaults and environment override for the executable.
- Modify `pom.xml` — add the pinned Apache Commons Exec 1.6.0 dependency.

### Frontend

- Create `frontend/app/features/org-chart/team-colour-key.tsx` — shared presentational team-key component.
- Create `frontend/app/features/full-org-chart/api.ts` — authenticated SVG blob loader.
- Create `frontend/app/features/full-org-chart/full-org-chart-page.tsx` — loading, scrolling image, retry, download, team key, and navigation.
- Create `frontend/app/routes/full-org-chart.tsx` — route module.
- Modify `frontend/app/routes.ts` — register `/full-org-chart`.
- Modify `frontend/app/features/org-chart/org-chart-page.tsx` — link to the new route and remove client-side `full=true` mode.
- Modify `frontend/app/features/org-chart/use-org-chart.ts` — remove the now-unused full-mode switch while preserving default/focused loading.

### Packaging and documentation

- Modify `pom.xml` — pinned Noble builder, Apt then Java buildpacks, and Apt packages.
- Create `scripts/verify-org-chart-graphviz-image.sh` — repeatable packaged-image version, minimal, broad, and deep fixture checks.
- Modify `README.md` — page/API behavior, local Graphviz prerequisite, configuration, and packaged verification command.

## Task 1: Bounded Graphviz Process Adapter

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/orgchart/image/OrgChartImageProperties.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgchart/image/OrgChartImageConfiguration.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgchart/image/OrgChartRenderException.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgchart/image/GraphvizRenderer.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgchart/image/GraphvizCommandExecutor.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgchart/image/GraphvizCommandException.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgchart/image/CommonsExecGraphvizCommandExecutor.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgchart/image/BoundedByteArrayOutputStream.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgchart/image/ProcessTerminator.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgchart/image/ProcessGraphvizRenderer.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgchart/image/GraphvizAvailabilityReporter.java`
- Modify: `pom.xml`
- Modify: `src/main/resources/application.properties`
- Test: `src/test/java/com/jm/simpleorgchart/orgchart/image/OrgChartImagePropertiesTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgchart/image/BoundedByteArrayOutputStreamTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgchart/image/CommonsExecGraphvizCommandExecutorTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgchart/image/ProcessGraphvizRendererTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgchart/image/GraphvizAvailabilityReporterTests.java`
- Test fixture: `src/test/java/com/jm/simpleorgchart/orgchart/image/GraphvizCommandFixtureMain.java`

**Interfaces:**
- Produces: `GraphvizRenderer.render(byte[] dot) -> byte[]` and `GraphvizRenderer.version() -> String`.
- Produces: `GraphvizCommandExecutor.execute(Request) -> Result`, where `Request` contains the fixed argument vector, stdin bytes, deadline, stdout/stderr limits, and termination grace; `Result` contains exit code, separate stdout/stderr bytes, and elapsed time.
- Produces: `GraphvizCommandException.reason() -> Reason`, where `Reason` is `START_FAILED`, `TIMED_OUT`, `STDOUT_LIMIT`, `STDERR_LIMIT`, `INTERRUPTED`, or `IO_FAILED`.
- Produces: `OrgChartRenderException.reason() -> Reason`, where `Reason` is `UNAVAILABLE` or `TIMEOUT`.
- Consumes: `ProcessGraphvizRenderer` depends only on `GraphvizCommandExecutor`, never Apache Commons Exec or `Process`.
- Consumes later: `OrgChartImageService` depends only on `GraphvizRenderer`.

- [ ] **Step 1: Write failing property-binding tests.** Assert valid defaults bind to executable `dot`, 10 seconds, 16 MiB, 64 KiB, concurrency 2, and 250 ms; parameterize zero/negative values and blank executable as startup validation failures.
- [ ] **Step 2: Run the property tests and confirm they fail because `OrgChartImageProperties` does not exist.**

Run: `./mvnw -Dtest=OrgChartImagePropertiesTests test`

- [ ] **Step 3: Add Apache Commons Exec 1.6.0 and the validated properties.** Add `org.apache.commons:commons-exec:1.6.0` to `pom.xml`; add `@ConfigurationProperties("app.org-chart.image")` with Jakarta validation, register it through `OrgChartImageConfiguration`, and add the exact defaults in `application.properties`. Allow `GRAPHVIZ_DOT_EXECUTABLE` to override only the executable name/path; keep every process argument fixed in Java.
- [ ] **Step 4: Run the property tests and confirm they pass.**
- [ ] **Step 5: Write failing bounded-sink and real adapter tests.** Test exact-limit success and one-byte overflow independently. Use `java.home/bin/java` to run `GraphvizCommandFixtureMain` modes that echo valid bytes, fill stdout and stderr concurrently, sleep/block with stdin open, and exit non-zero. Assert separate capture, no pipe deadlock, start failure, exit status, timeout, stdout/stderr overflow, bounded normal-then-forced termination, and interruption with the caller interrupt flag restored. These tests must not invoke a shell or require Graphviz.
- [ ] **Step 6: Write failing renderer-policy tests with a fake `GraphvizCommandExecutor`.** Cover render success, `dot -V`, fixed command vectors, non-zero exit, timeout mapping, all other executor-failure mappings, empty output, non-SVG output, safe diagnostics, and a third render rejected before executor invocation when two fair-semaphore permits are occupied. Cover the non-fatal startup reporter separately.
- [ ] **Step 7: Run the adapter and policy tests and confirm they fail because the boundaries are absent.**

Run: `./mvnw -Dtest=BoundedByteArrayOutputStreamTests,CommonsExecGraphvizCommandExecutorTests,ProcessGraphvizRendererTests,GraphvizAvailabilityReporterTests test`

- [ ] **Step 8: Implement the Commons Exec adapter.** `CommonsExecGraphvizCommandExecutor` configures `DefaultExecutor`, `PumpStreamHandler`, and `ExecuteWatchdog`; gives stdin to the stream handler; captures stdout/stderr in distinct `BoundedByteArrayOutputStream` instances; and uses asynchronous execution plus a caller-side bounded wait so interruption remains observable. A small `DefaultExecutor` subclass captures the launched `Process` for `ProcessTerminator`; the adapter tracks active handles until completion and terminates them from `@PreDestroy`. On deadline, overflow callback, interruption, or shutdown, request normal destruction, wait no more than the configured grace interval, then call `destroyForcibly()` if the process is still alive. Restore the caller's interrupt flag before throwing `INTERRUPTED`, never return partial bytes after failure, and keep command text and captured stderr out of exception messages.
- [ ] **Step 9: Implement the small Graphviz policy facade.** `ProcessGraphvizRenderer` executes only `[executable, "-Tsvg"]` for rendering and `[executable, "-V"]` for probing, uses a fair `Semaphore.tryAcquire()`, maps only `TIMED_OUT` to `OrgChartRenderException.TIMEOUT` and every other executor/non-zero failure to `UNAVAILABLE`, requires the first document element after Graphviz's optional XML declaration/doctype/comments to be `<svg`, and logs only category, elapsed milliseconds, byte counts, and exit code. For `version()`, prefer non-empty stdout and otherwise use stderr because Graphviz commonly reports its version there; normalize control characters and enforce the stderr byte bound before returning or logging it.
- [ ] **Step 10: Implement the non-fatal startup reporter.** Log the bounded `version()` result when available; catch typed failures and log renderer unavailable without preventing Spring startup or gating later retry attempts.
- [ ] **Step 11: Run the Task 1 tests and confirm they pass without a local Graphviz installation.**
- [ ] **Step 12: Commit.**

```bash
git add pom.xml src/main/java/com/jm/simpleorgchart/orgchart/image src/main/resources/application.properties src/test/java/com/jm/simpleorgchart/orgchart/image
git commit -m "feat: add bounded Graphviz process adapter"
```

## Task 2: Deterministic Detailed-Card DOT Generation

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/orgchart/image/OrgChartDotBuilder.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgchart/image/OrgChartSvgDecorator.java`
- Create: `src/main/java/com/jm/simpleorgchart/orgchart/image/OrgChartImageService.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgchart/image/OrgChartDotBuilderTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgchart/image/OrgChartImageServiceTests.java`

**Interfaces:**
- Consumes: `OrgChartService.getOrgChart() -> List<OrgChartNode>` and `GraphvizRenderer.render(byte[]) -> byte[]`.
- Produces: `OrgChartDotBuilder.build(List<OrgChartNode>) -> String`.
- Produces: `OrgChartSvgDecorator.decorate(byte[] svg) -> byte[]` and `OrgChartImageService.renderSvg() -> byte[]`.

- [ ] **Step 1: Write failing DOT tests using a multi-root fixture.** Assert stable UUID-derived IDs; deterministic root/report ordering; one employee node each; one visible incoming edge per non-root; an invisible synthetic root and invisible root edges; top-to-bottom ranking; DejaVu Sans; fixed 260×172 CSS-equivalent card geometry; rounded border; team/white backgrounds; luminance-derived text; bold name; contractor diamonds; optional role/supplier omission; right-aligned supplier; 34-character ellipsis; unadorned edges; and no report-count or expand/collapse text.
- [ ] **Step 2: Add the Review Focus escaping test.** Use `"`, `\\`, `<`, `>`, `&`, newlines, and non-ASCII characters in every displayed field and assert HTML-label escaping plus newline normalization cannot create a node, edge, tag, or attribute.
- [ ] **Step 3: Run the builder tests and confirm they fail because `OrgChartDotBuilder` is absent.**

Run: `./mvnw -Dtest=OrgChartDotBuilderTests test`

- [ ] **Step 4: Implement `OrgChartDotBuilder`.** Flatten the already-validated forest iteratively, render HTML-like labels with 195×129 point tables (260×172 CSS pixels at 96 dpi), attach the fixed `employee-card` class, set `rankdir=TB`, natural canvas sizing, edge-first output, unadorned reporting edges, and G6-equivalent 50 px node/70 px rank separation. Start with orthogonal routing; Task 6 may switch only to polyline if the fixture criteria require it.
- [ ] **Step 5: Run the builder tests and confirm they pass.**
- [ ] **Step 6: Write failing decorator and orchestration tests.** Assert the decorator inserts one fixed drop-shadow rule inside a validated SVG, never interpolates card data, rejects a missing `<svg>` opening tag, and rejects decoration that would exceed the configured 16 MiB final-image bound; capture the exact DOT bytes passed to a fake `GraphvizRenderer`, return decorated fixture SVG bytes, and verify renderer/decorator exceptions propagate without fallback or partial output.
- [ ] **Step 7: Implement `OrgChartSvgDecorator` and `OrgChartImageService.renderSvg()` as: load complete forest, build DOT, render UTF-8 bytes, add the fixed shadow style.** Add structured completion timing and aggregate sizes without logging card data.
- [ ] **Step 8: Run all Task 2 tests and confirm they pass.**
- [ ] **Step 9: Commit.**

```bash
git add src/main/java/com/jm/simpleorgchart/orgchart/image/OrgChartDotBuilder.java src/main/java/com/jm/simpleorgchart/orgchart/image/OrgChartSvgDecorator.java src/main/java/com/jm/simpleorgchart/orgchart/image/OrgChartImageService.java src/test/java/com/jm/simpleorgchart/orgchart/image/OrgChartDotBuilderTests.java src/test/java/com/jm/simpleorgchart/orgchart/image/OrgChartImageServiceTests.java
git commit -m "feat: build detailed full org chart DOT"
```

## Task 3: Authenticated SVG API and Stable Errors

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/orgchart/image/OrgChartImageController.java`
- Modify: `src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgchart/image/OrgChartImageControllerTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgchart/image/OrgChartImageApiComponentTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/orgchart/OrgChartControllerTests.java`

**Interfaces:**
- Consumes: `OrgChartImageService.renderSvg() -> byte[]` and `OrgChartRenderException.reason()`.
- Produces: authenticated `GET /api/org-chart/image.svg`.

- [ ] **Step 1: Write failing MVC tests.** Assert `USER` and `ADMIN` receive exact SVG bytes plus the required media type, cache, nosniff, and CSP headers; anonymous callers follow the established authentication response; authenticated local users without `USER` receive the established denial; existing `/api/org-chart` remains JSON.
- [ ] **Step 2: Write failing error-contract tests.** Assert `UNAVAILABLE` becomes generic `503 ORG_CHART_RENDER_UNAVAILABLE`, `TIMEOUT` becomes generic `504 ORG_CHART_RENDER_TIMEOUT`, both retain the established `ApiError` shape/path, and neither body contains exception detail, stderr, executable, or employee text.
- [ ] **Step 3: Run the controller/component tests and confirm the endpoint is missing.**

Run: `./mvnw -Dtest=OrgChartImageControllerTests,OrgChartImageApiComponentTests,OrgChartControllerTests test`

- [ ] **Step 4: Add the dedicated controller.** Keep it outside `OrgChartController` so the latter retains class-level JSON production; apply the same `USER` authorization expression and construct the exact successful headers.
- [ ] **Step 5: Extend `ApiExceptionHandler` with the two stable renderer mappings and generic messages.** Branch only on `reason()` and never interpolate the underlying exception message.
- [ ] **Step 6: Run Task 3 tests and confirm they pass.**
- [ ] **Step 7: Commit.**

```bash
git add src/main/java/com/jm/simpleorgchart/orgchart/image/OrgChartImageController.java src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java src/test/java/com/jm/simpleorgchart/orgchart
git commit -m "feat: expose authenticated org chart SVG"
```

## Task 4: Replace the Existing Full-Org Link Without Disturbing G6

**Files:**
- Create: `frontend/app/features/org-chart/team-colour-key.tsx`
- Modify: `frontend/app/features/org-chart/org-chart-page.tsx`
- Modify: `frontend/app/features/org-chart/use-org-chart.ts`
- Modify: `frontend/app/features/org-chart/org-chart-page.test.tsx`
- Modify: `frontend/app/features/org-chart/use-org-chart.test.tsx`

**Interfaces:**
- Produces: `TeamColourKey({ teams: Pick<Team, "id" | "name" | "colour">[] })` for both chart pages.
- Produces: `Show full org` link with exact destination `/full-org-chart`.

- [ ] **Step 1: Update tests first.** Assert the link is present after the G6 chart, targets `/full-org-chart` without forwarding search parameters, and does not request `/api/org-chart`; delete tests whose only behavior is entering/leaving `full=true`, while retaining progressive, focused, expansion, search, accessibility, and team-key assertions.
- [ ] **Step 2: Add a focused shared-component test or retain the existing page assertions while extracting `TeamColourKey`.** It must render no section for an empty list and preserve alphabetical labels, colour swatches, and accessible names.
- [ ] **Step 3: Run the affected frontend tests and confirm the old link/full-mode behavior fails the new assertions.**

Run: `npm --prefix frontend test -- app/features/org-chart/org-chart-page.test.tsx app/features/org-chart/use-org-chart.test.tsx`

- [ ] **Step 4: Extract the team key and remove only client-side full mode.** Delete `full` query parsing, `fullOrgParams`, all-expansion switching, and the full-forest branch from `useOrgChart`; retain the backend `/api/org-chart` endpoint and its contract even if the browser helper becomes unused.
- [ ] **Step 5: Point the normal React Router link directly to `/full-org-chart`; do not attach prior location state or query parameters.**
- [ ] **Step 6: Run the affected tests and the G6 contract tests.**

Run: `npm --prefix frontend test -- app/features/org-chart`

- [ ] **Step 7: Commit.**

```bash
git add frontend/app/features/org-chart
git commit -m "feat: route full org link to server-rendered view"
```

## Task 5: Full-Chart React Page, Blob Lifecycle, Retry, and Download

**Files:**
- Create: `frontend/app/features/full-org-chart/api.ts`
- Create: `frontend/app/features/full-org-chart/api.test.ts`
- Create: `frontend/app/features/full-org-chart/full-org-chart-page.tsx`
- Create: `frontend/app/features/full-org-chart/full-org-chart-page.test.tsx`
- Create: `frontend/app/routes/full-org-chart.tsx`
- Modify: `frontend/app/routes.ts`

**Interfaces:**
- Consumes: existing `ApiRequest`, `listTeams(request)`, and shared `TeamColourKey`.
- Produces: `loadFullOrgChartImage(request, signal) -> Promise<{status: "success"; image: Blob} | {status: "failure"}>`.
- Produces: authenticated route `/full-org-chart`.

- [ ] **Step 1: Write failing API tests.** Assert `GET /api/org-chart/image.svg` sends `Accept: image/svg+xml` and the abort signal, accepts only a successful non-empty SVG response, returns a Blob, and safely rejects anonymous/access-denied, non-OK, missing/wrong content type, empty body, thrown request, and abort outcomes.
- [ ] **Step 2: Implement the blob loader and run its tests.**

Run: `npm --prefix frontend test -- app/features/full-org-chart/api.test.ts`

- [ ] **Step 3: Write failing page tests.** Assert heading `Full Org Chart`, explanatory scrolling copy, `/org-chart` back link, loading indicator until image `load`, concise alt text, independent team-catalogue key, generic retryable image error, secondary team-key warning, and download filename `full-org-chart.svg`.
- [ ] **Step 4: Add layout assertions.** The chart region must have `overflow: auto` in both axes and a bounded height; the `<img>` must use intrinsic dimensions with `display: block`, `width: auto`, `height: auto`, and `max-width: none`; assert the G6 component is never imported/instantiated by this page.
- [ ] **Step 5: Add the Review Focus lifecycle tests.** Assert Retry aborts the old request, stale completion cannot replace the current image, unmount aborts loading, replacement/unmount revokes old object URLs exactly once, image decode failure enters the retry state, and Retry loads both the SVG and a previously failed team key.
- [ ] **Step 6: Run the page tests and confirm they fail because the page is absent.**

Run: `npm --prefix frontend test -- app/features/full-org-chart/full-org-chart-page.test.tsx`

- [ ] **Step 7: Implement `FullOrgChartPage`.** Start SVG and team requests together under one generation-scoped `AbortController`; keep their states independent; create the object URL only for the winning SVG response; keep loading until `<img onLoad>`; create and click a temporary download anchor using the already-authenticated current Blob; and clean up anchors/object URLs.
- [ ] **Step 8: Register the route and run all frontend verification.**

Run: `npm --prefix frontend run verify`

- [ ] **Step 9: Commit.**

```bash
git add frontend/app/features/full-org-chart frontend/app/routes/full-org-chart.tsx frontend/app/routes.ts
git commit -m "feat: add scrollable full org chart page"
```

## Task 6: Package Graphviz and Prove the Supported Envelope

**Files:**
- Modify: `pom.xml`
- Create: `scripts/verify-org-chart-graphviz-image.sh`
- Modify: `README.md`
- Modify if fixture evidence requires it: `src/main/java/com/jm/simpleorgchart/orgchart/image/OrgChartDotBuilder.java`
- Modify if selected routing changes: `src/test/java/com/jm/simpleorgchart/orgchart/image/OrgChartDotBuilderTests.java`

**Interfaces:**
- Consumes: `simple-org-chart:latest` built by `./mvnw package`.
- Produces: repeatable verification artifacts under `target/graphviz-verification/` and a non-zero exit on any version, timeout, size, or structural failure.

- [ ] **Step 1: Add a failing packaging assertion to the verification script.** It must inspect/run `simple-org-chart:latest`, require `dot -V`, require `DejaVuSans.ttf` in the Apt launch layer, and render a minimal fixed-card DOT fixture through the container rather than using host Graphviz.
- [ ] **Step 2: Configure the Spring Boot image.** Set `paketobuildpacks/ubuntu-noble-builder:0.0.204`, order `docker.io/paketobuildpacks/apt:0.3.0` before `docker.io/paketobuildpacks/java:22.5.0`, and set `BP_APT_PACKAGES` to `graphviz fonts-dejavu-core`; do not add a Dockerfile or change the output image name.
- [ ] **Step 3: Build the full application and OCI image.**

Run: `./mvnw package`

Expected: backend tests, frontend verification, packaging, and `simple-org-chart:latest` creation all succeed.

- [ ] **Step 4: Complete the packaged-image script.** Generate deterministic card-equivalent fixtures for multiple roots, a 999-person broad hierarchy, and a 10-level hierarchy; render each inside the image under 10 seconds; reject SVG larger than 16 MiB; assert one node group per employee, expected visible edge counts, non-empty natural `viewBox`, and output dimensions larger than a normal viewport for the broad fixture.
- [ ] **Step 5: Run the script.**

Run: `scripts/verify-org-chart-graphviz-image.sh simple-org-chart:latest`

Expected: Graphviz and DejaVu checks pass; all SVGs are written to `target/graphviz-verification/`; each reports elapsed time below 10 seconds and correct counts.

- [ ] **Step 6: Perform the routing comparison and visual release check.** Render the representative multi-root fixture once with orthogonal and once with polyline routing. Choose orthogonal only if every line terminates on a card boundary with no card/text crossings or orphan segments; otherwise choose polyline. Inspect the chosen SVG plus broad/deep outputs for separated cards, unclipped text/shadows, stable ranks, and complete edges, then encode the chosen `splines` value in the builder test.
- [ ] **Step 7: Update README.** Document `/full-org-chart`, `/api/org-chart/image.svg`, on-demand rendering, local `dot` requirement for `spring-boot:run`, configuration environment variables, packaged no-host-dependency behavior, and the verification script.
- [ ] **Step 8: Run final regression and whitespace checks.**

Run: `./mvnw test`

Run: `git diff --check`

Expected: all tests pass and `git diff --check` prints nothing.

- [ ] **Step 9: Commit.**

```bash
git add pom.xml scripts/verify-org-chart-graphviz-image.sh README.md src/main/java/com/jm/simpleorgchart/orgchart/image/OrgChartDotBuilder.java src/test/java/com/jm/simpleorgchart/orgchart/image/OrgChartDotBuilderTests.java
git commit -m "build: package and verify Graphviz runtime"
```

## Final Acceptance

- [ ] Start the packaged Compose stack with `docker compose up` and authenticate as both configured local accounts.
- [ ] Confirm the existing `/org-chart` workflows remain interactive and `Show full org` opens `/full-org-chart`.
- [ ] Confirm the full image can exceed both viewport dimensions, scrolls in both axes, downloads as SVG, retries after a simulated renderer failure, and never shows report counts.
- [ ] Confirm a render failure leaves `/org-chart` and every existing JSON API usable.
- [ ] Record representative employee count, SVG size, and render duration from safe structured logs for the initial performance baseline; do not add caching unless those measurements justify a separate design.
