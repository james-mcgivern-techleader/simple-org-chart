# Server-Rendered Full Organisation Chart Design

## Intent

Provide a complete organisation-chart view that is laid out and rendered on the Java server rather than in the browser. The result may be substantially larger than the browser viewport: preserving readable, detailed employee cards and every reporting line is more important than fitting the chart on one screen.

This is a supplementary view. The existing interactive `/org-chart` experience remains the normal way to search, focus on users or teams, progressively expand managers, and use the accessible hierarchy. Its existing `Show full org` link will navigate to the new view instead of asking G6 to render every employee.

## Goals

- Add an authenticated React route at `/full-org-chart`.
- Add an authenticated Spring endpoint at `/api/org-chart/image.svg` that returns a complete server-rendered SVG.
- Render the SVG at its natural dimensions inside a two-axis scroll container; do not shrink it to the viewport.
- Preserve the visual identity of the existing detailed G6 employee cards.
- Package Graphviz and an explicit font in the Spring Boot-generated OCI image so the packaged application has no host Graphviz dependency.
- Keep rendering failure bounded, diagnosable, and safe.
- Preserve a team-colour key as ordinary React UI outside the SVG.
- Provide navigation back to `/org-chart`, a retry action, and an SVG download action.
- Support complete organisations containing 1–999 employees and up to 10 reporting levels without imposing a separate direct-report fan-out limit.

## Non-goals

- Replacing or redesigning the current `/org-chart` page.
- Removing G6, the progressive-loading endpoints, search, focused-user views, or focused-team views.
- Adding interaction inside the SVG, including selection, expand/collapse, tooltips, or hyperlinks.
- Making the full SVG fit the initial viewport.
- Adding PNG generation in the first implementation.
- Adding a rendering cache before representative measurements show that one is needed.
- Embedding the team-colour key inside the SVG.

## Anti-goals

- Do not silently fall back to browser-side or JavaScript rendering when Graphviz is unavailable.
- Do not inject returned SVG markup directly into the React DOM.
- Do not expose a shell command assembled from organisation data.
- Do not add report counts or expand/collapse language to static employee cards.
- Do not alter the behaviour or contracts of the existing JSON org-chart endpoints.

## Existing System Context

- `OrgChartService.getOrgChart()` already loads and validates the complete recursive organisation forest.
- `OrgChartController` currently serves JSON from `/api/org-chart` and related progressive/focused endpoints.
- `OrgChartPage` currently changes to complete client-side rendering when `full=true`; its `Show full org` link is the only existing UI behaviour being replaced.
- The G6 card is 260 by 172 logical pixels and displays name, optional contractor markers, job role, email, optional supplier, team background colour, and computed contrasting text.
- The application is packaged with the Spring Boot Maven plugin and Cloud Native Buildpacks and run by Compose as `simple-org-chart:latest`.
- Client routes are declared in `frontend/app/routes.ts`; Spring's SPA forwarding filter already forwards extensionless authenticated routes such as `/full-org-chart` to the packaged frontend.

## Approaches Considered

### 1. React page plus dedicated SVG API — selected

`/full-org-chart` remains part of the authenticated React application and embeds the response from `/api/org-chart/image.svg` as an external image. This keeps page layout, navigation, loading, errors, retry, download, and the team key in React while Java owns graph creation and rendering.

This provides the cleanest separation, keeps SVG content out of the application DOM, and retains the normal application experience.

### 2. Raw SVG at `/full-org-chart`

Spring could return the SVG as the whole browser document. This is smaller but loses the application shell, navigation, useful loading/error treatment, and the team key. It also overloads a user-facing page URL with an image representation.

### 3. Fetch and inject inline SVG

React could inject the server SVG into the DOM to enable element interaction. That adds sanitisation and content-security risk and reintroduces client-side graph behaviour that is outside the requirement.

## User Experience

### Existing page

- Keep `/org-chart`, its search, focused views, progressive expansion, G6 rendering, accessible hierarchy, and team key unchanged.
- Change `Show full org` to a normal application link targeting `/full-org-chart`.
- Remove the `full=true` navigation path and its use by this link. Existing query parameters unrelated to the destination are not forwarded.

### Full-chart page

- Route: `/full-org-chart`.
- Heading: `Full Org Chart`.
- Supporting copy explains that the complete chart is shown and can be explored with horizontal and vertical scrolling.
- A `Back to org chart` link targets `/org-chart`.
- A bounded viewport uses `overflow: auto` in both axes.
- The image is displayed at intrinsic dimensions with no `width: 100%`, `max-width: 100%`, `object-fit: contain`, or equivalent shrinking rule.
- A loading indicator is visible until the SVG loads.
- A generic render error replaces the image when it fails and exposes a Retry action that requests the image again without reloading the application.
- A `Download SVG` action retrieves the same authenticated representation with a user-friendly filename.
- The existing team catalogue supplies a team-colour key below the chart viewport. The key is page-only and is not part of the downloaded SVG.
- The full-chart view is supplemental to the accessible interactive chart. The image has concise alternative text and the page points users back to the interactive org chart; it does not attempt to reproduce the entire hierarchy in one alt attribute.

## SVG Layout and Appearance

- Use Graphviz `dot` with top-to-bottom ranking.
- Preserve the complete forest. When multiple users have no manager, join them to one invisible synthetic root and make its connecting edges invisible so the visible roots share a stable first rank.
- Use orthogonal or polyline routing chosen by the renderer implementation after fixture comparison; the selected routing must terminate at card boundaries and must not obscure card text.
- Do not apply a target image size or aspect-ratio scaling. Let Graphviz emit the natural SVG canvas dimensions.
- Configure explicit node and rank separation using values derived from the current G6 horizontal and vertical gaps.
- Use stable node identifiers derived from user UUIDs, never names or emails.
- Give every non-root employee exactly one visible incoming reporting edge.
- Do not add visible arrowheads unless fixture review shows they improve reporting-line comprehension; the default design uses unadorned reporting lines like the G6 view.

### Employee cards

- Fixed logical size: 260 by 172.
- Rounded rectangle with the same approximate radius, border, and shadow as the detailed G6 card.
- Team colour as the card background; white for users without a team.
- Text colour computed with the existing relative-luminance threshold so team-coloured cards remain readable.
- Full card content:
  - employee full name;
  - contractor diamond markers around the displayed name when `supplierName` is present;
  - job-role name when present;
  - email;
  - supplier name, right-aligned, when present.
- Apply the existing maximum displayed text length of 34 characters with a terminal ellipsis so fixed-size cards do not grow with content.
- Omit report counts and all expand/collapse language.
- Use DejaVu Sans, packaged with the image, as the explicit Graphviz font for deterministic server text measurement. The frontend G6 font family is not required to be byte-identical; size, weight, spacing, colours, and information hierarchy should make the card visibly equivalent.

## Backend Boundaries

Keep domain data retrieval, DOT construction, process execution, and HTTP representation separate.

- The existing `OrgChartService` remains the source of the complete hierarchy and is not coupled to Graphviz.
- A DOT builder maps `List<OrgChartNode>` to a deterministic DOT string. This component owns identifiers, card attributes, escaping, truncation, colour contrast, and reporting edges but performs no I/O.
- A Graphviz renderer accepts DOT bytes and returns SVG bytes. It owns the fixed `dot` commands, concurrency bulkhead, SVG validation, safe diagnostics, and translation into rendering failures but knows nothing about users or teams.
- A narrow command-executor port separates that Graphviz policy from generic process mechanics. Its Apache Commons Exec implementation owns stdin/stdout/stderr pumping, watchdog timeout, exit status, bounded capture, and process cleanup.
- An image service composes the org-chart service, DOT builder, and Graphviz renderer.
- A dedicated image controller serves `GET /api/org-chart/image.svg`; the existing JSON controller retains its class-level JSON media type and existing contracts.

The endpoint requires the same local `USER` membership as the JSON org-chart endpoints. On success it returns `200`, `Content-Type: image/svg+xml`, UTF-8 SVG bytes, `Cache-Control: private, no-store`, `X-Content-Type-Options: nosniff`, and a restrictive content security policy suitable for a generated static image. A download query or dedicated content-disposition parameter is not required: the React page may create an authenticated blob download and choose the filename client-side.

Expected domain validation failures retain the established API error mapping. Renderer unavailable, process start failure, non-zero exit, malformed/empty output, output overflow, and concurrency saturation return HTTP `503` with code `ORG_CHART_RENDER_UNAVAILABLE`. A render timeout returns HTTP `504` with code `ORG_CHART_RENDER_TIMEOUT`. Both use the established JSON API error envelope and a generic message without DOT, employee data, executable paths, or stderr. The frontend treats both as retryable. Logs retain a safe failure category, exit status where available, elapsed time, and aggregate input/output sizes.

## Process Safety and Resource Bounds

- Use Apache Commons Exec 1.6.0 for external-process execution. Its `PumpStreamHandler` owns concurrent stdin/stdout/stderr pumping and its `ExecuteWatchdog` owns the primary timeout termination path; do not implement those mechanisms directly with raw `ProcessBuilder` threads.
- Invoke Graphviz as a direct fixed argument vector such as `dot -Tsvg`; never invoke a shell and never interpolate organisation data into the command.
- Write DOT to standard input and close it through the Commons Exec stream handler.
- Capture standard output and standard error separately through small application-owned bounded output streams. Commons Exec does not replace the application limits or error contract.
- Enforce configurable but bounded defaults for render timeout, maximum SVG bytes, maximum stderr bytes, and maximum concurrent renders.
- On timeout, cancellation, output overflow, or application shutdown, let the watchdog perform normal destruction and use a small command-executor-local fallback to escalate to forced termination after the configured grace interval when the captured process remains alive. The singleton adapter tracks active process handles only for this cleanup window and removes each handle on completion.
- Treat interruption correctly by restoring the Java thread's interrupted status.
- Verify successful exit, non-empty output, and an SVG document prefix before returning bytes.
- Do not include raw DOT or personally identifiable card text in logs.

`ProcessGraphvizRenderer` must remain a small Graphviz-specific policy class. It delegates execution to `GraphvizCommandExecutor`, uses a fair semaphore for the rendering bulkhead, validates returned SVG, maps command failures to `UNAVAILABLE` or `TIMEOUT`, and records safe metrics. `CommonsExecGraphvizCommandExecutor` is the only class that depends on Apache Commons Exec. A separate bounded byte sink keeps output-limit code independently testable.

### Process-library alternatives

- Apache Commons Exec 1.6.0 is selected because it is a focused Apache-licensed process library with stream pumping, watchdog timeout, exit handling, and lifecycle cleanup while still allowing application-owned bounded sinks.
- `guru.nidi:graphviz-java` was considered but not selected. Its graph DSL and multiple native/JavaScript rendering engines add breadth that this application does not need, while the application would still need its own concurrency, byte-limit, error, and no-fallback policy.
- `org.zeroturnaround:zt-exec` was considered but not selected. It offers a smaller fluent wrapper, but its stream implementation is derived from Commons Exec and does not remove the application-specific controls; using Commons Exec directly is the simpler dependency boundary.
- Raw JDK `ProcessBuilder` remains the underlying platform mechanism but is not used directly by application code because reimplementing concurrent stream pumping and watchdog behavior adds avoidable correctness risk.

The first release renders fresh on every successful request. The implementation records duration and output size in structured logs. Add caching only after representative measurements justify it and an invalidation boundary is deliberately designed.

The representative performance envelope is 1–999 employees and no more than 10 reporting levels. Test data must include a broad organisation with very high direct-report fan-out and a deep organisation at the 10-level boundary. The renderer defaults are accepted only after the packaged-image spike renders both within the configured timeout and output limit. The target initial timeout is 10 seconds; if representative packaged-image evidence cannot meet it reliably, stop and revisit rendering or caching rather than silently raising an unbounded limit.

## Container Packaging

- Continue producing `simple-org-chart:latest` from the Spring Boot Maven plugin; do not introduce a hand-written Dockerfile.
- Replace the default tiny builder with a pinned Ubuntu Noble base builder that contains a shell and Apt support.
- Run the Paketo Apt buildpack before the Paketo Java buildpack.
- Configure the Apt buildpack to install `graphviz` and `fonts-dejavu-core` into launch layers.
- Pin builder and Apt buildpack image versions or digests in committed configuration rather than relying on mutable `latest` tags.
- Continue selecting Java 25 from the existing Maven property.
- Verify the packaged image can execute `dot -V` and render a minimal DOT fixture without any host Graphviz installation.

For `./mvnw spring-boot:run`, Graphviz remains an explicit local runtime prerequisite if the image endpoint is exercised. Unit and controller tests do not require a local Graphviz executable: renderer-policy tests fake the command executor, process-adapter tests launch a test-only Java child process, and controller tests fake the renderer. The documented packaged Compose workflow is the supported no-local-Graphviz path.

## Failure Behaviour and Operability

- Rendering failure does not affect existing JSON org-chart or interactive G6 functionality.
- The frontend shows one generic failure message and Retry action; technical details stay in server logs.
- The renderer emits structured completion/failure logs with no names, emails, supplier names, or generated DOT.
- A startup availability check reports whether the configured executable can run and emits its version. Absence should produce a clear unhealthy/unavailable renderer state rather than stopping unrelated application functionality; calls to the image endpoint fail predictably until corrected.
- The implementation should expose render timeout and resource limits as application properties with validated positive values and conservative defaults.

## Testing Strategy

### Pure Java tests

- DOT output is deterministic for a representative forest.
- Every employee becomes one card and every non-root employee becomes one reporting edge.
- Multiple roots use an invisible synthetic root without visible synthetic edges.
- Team/no-team colours and contrasting text match the existing threshold.
- Optional role and supplier fields are omitted cleanly.
- Contractor markers and 34-character truncation match the G6 rules.
- Quotes, backslashes, angle brackets, ampersands, newlines, and non-ASCII text cannot break or inject DOT/HTML labels.

### Process-adapter tests

- Success returns bounded SVG bytes.
- Non-zero exit, timeout, interruption, empty output, invalid prefix, stdout overflow, and stderr overflow produce typed failures and terminate the process.
- A test-only Java child process exercises real Commons Exec input/output behavior without requiring local Graphviz: simultaneous stdout/stderr production cannot deadlock, blocking input is timed out, and forced termination is bounded.
- Concurrency limits reject or bound excess simultaneous rendering rather than spawning unbounded processes.

### Spring tests

- Authenticated `USER` and `ADMIN` members can request the SVG.
- Anonymous and locally unauthorised callers receive the established errors.
- Success has the exact SVG media type and expected security/cache headers.
- Renderer failure maps to the stable rendering error without internal details.
- Existing JSON endpoints retain their media types and response contracts.

### Frontend tests

- `Show full org` points to `/full-org-chart` and no longer enables `full=true`.
- The new route renders heading, navigation, loading state, natural-size image container, team key, download action, failure state, and retry behaviour.
- The page does not load or instantiate G6.
- The image is not constrained to viewport width and the container permits both-axis overflow.

### Packaged-image and visual verification

- Build the OCI image and verify `dot -V` inside it.
- Render a minimal fixture and a representative multi-level/multi-root organisation from inside the image.
- Render stress fixtures covering 999 employees in a broad hierarchy and a 10-level hierarchy within the configured 10-second timeout and selected output bound.
- Inspect representative SVG fixtures for separated cards, unclipped shadows/text, reporting lines that terminate at card boundaries, absence of orphan edges, stable top-to-bottom ranks, and natural canvas dimensions larger than a normal viewport.
- Treat visual fixture inspection as a release check because geometry quality cannot be established fully by unit assertions.

## Rollout and Rollback

The change is additive except for one link destination. Deploy the new route, endpoint, and image contents together. Existing `/org-chart` remains the functional fallback if Graphviz rendering fails.

Rollback is removal of the `/full-org-chart` route and SVG endpoint plus restoration of the old `full=true` link. No data or database migration is involved.

## Builder Decisions

The implementer may choose:

- exact Java class names consistent with the local package conventions;
- exact validated timeout, byte, and concurrency defaults after a representative fixture spike;
- orthogonal versus polyline Graphviz edges based on fixture quality;
- whether frontend image loading uses a direct authenticated `<img>` URL with a cache-busting retry value or an authenticated blob request, provided loading, error, retry, and download behaviour meet this design;
- whether Graphviz availability is represented through an Actuator health contributor if Actuator is otherwise introduced deliberately; logging plus typed endpoint failure is sufficient for the initial version.

These choices must not change the public routes, card content, static nature of the image, natural-size scrolling, security boundary, or existing interactive org-chart behaviour.
