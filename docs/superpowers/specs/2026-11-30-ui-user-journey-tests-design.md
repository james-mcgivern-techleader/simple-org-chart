# UI User-Journey Integration Tests Design

## Intent

Add default-on browser integration tests, written in Java, that exercise the packaged application through
the same PostgreSQL and development OIDC services used by local Docker Compose. The suite focuses only on
observable user journeys. Its first regression target is the broken Skills and Areas of expertise editing
experience: entering more than one comma-separated value currently loses the trailing separator because the
controlled input immediately splits, filters, and rejoins its array value.

Success means `mvn verify` builds the current application image, starts an isolated Compose environment,
drives a containerised Chromium browser with Selenide, and proves the important profile-to-directory
journeys. A developer may explicitly skip the browser suite, but does not have to opt in to run it.

## Confirmed decisions

- Use the existing Compose application, PostgreSQL, and development OIDC images and configuration as the
  basis of the environment.
- Add a pinned Selenium Chromium service for browser execution.
- Drive the browser from Java with Selenide and JUnit 5.
- Run the UI journeys by default in Maven's integration-test/verify lifecycle.
- Provide an explicit opt-out property that avoids only the browser Compose environment, not Docker for
  package-bound image creation, rather than an opt-in profile.
- Test user journeys only. Do not add performance, load, image-vulnerability, container-hardening, or
  infrastructure-security tests.
- Reproduce the Skills/Expertise failure in a browser journey before changing the field implementation.

## Approaches considered

### Selected: Compose environment plus containerised Chromium

Use Testcontainers' Compose support to start the packaged app image, PostgreSQL, the development OIDC
toolkit, and a test-only Selenium Chromium service on one Compose network. Selenide connects to Selenium's
remote WebDriver endpoint and browses the application through its internal Compose hostname.

This has the highest useful fidelity: it verifies the built frontend assets, Spring Boot image, migrations,
real OAuth redirect flow, PostgreSQL persistence, browser behaviour, and directory UI together. The browser
image removes any dependency on a developer's installed Chrome or matching driver.

### Rejected: in-JVM Spring Boot plus individual Testcontainers

Running the app under `@SpringBootTest` with PostgreSQL and browser containers would start faster and be
easier to debug, but it would not verify the packaged application image or current Compose/OIDC wiring.

### Rejected: current Compose stack plus host Chrome

Driving a host browser would require compatible local browser/driver installations and would retain fixed
host-port conflicts. That makes the suite less portable and less isolated.

## Compose topology

Refactor Compose files without changing the ordinary local-development experience:

- `docker-compose.yml` remains the shared base definition for `app`, `db`, and `oidc`, including current
  images, environment, dependencies, and health checks. It no longer owns host port publication.
- `docker-compose.override.yml` publishes the existing localhost ports (`8080`, `8081`, and `5432`). Docker
  Compose loads this override automatically for ordinary `docker compose up`, preserving current usage.
- `src/test/resources/ui/docker-compose.ui-tests.yml` adds the pinned Selenium Chromium service and replaces
  browser-facing OIDC/application URLs with Compose-network URLs such as `http://app:8080` and
  `http://oidc`. It does not publish app, database, or OIDC ports to the host.

The Java fixture starts only the base file plus the UI-test overlay under a unique Compose project name.
Testcontainers exposes Selenium's WebDriver port to the test JVM; the remote browser itself reaches the app
and OIDC provider by service name. A fresh project-scoped PostgreSQL volume is created for each suite and is
removed when the suite closes. No test reuses a developer's normal Compose database.

The fixture waits for PostgreSQL and OIDC health checks, Selenium readiness, and an HTTP response from the
app before opening the first page. Startup failures should report container logs and the failed wait rather
than surfacing later as an unexplained element timeout.

## Maven lifecycle and opt-out

Add Selenide and the Testcontainers Compose module as test dependencies. Selenium runs as the pinned Compose
service rather than through Testcontainers' separate Selenium module. Configure Maven Failsafe to run
classes named `*UiJourneyIT` during `integration-test` and `verify`.

The existing Spring Boot image build remains bound to `package`, so the order for `mvn verify` is:

1. build and verify the frontend;
2. run ordinary Java tests;
3. package the application and build `simple-org-chart:latest`;
4. start the UI Compose environment and run browser journeys;
5. stop the environment and let Failsafe verify the results.

The UI suite runs by default. `-DskipUiJourneyTests=true` skips only the Failsafe browser journeys. It does
not skip unit/component/frontend tests; the package-bound image build still requires Docker. Standard Maven
`-DskipTests` semantics remain unchanged. The README will document Docker as a `mvn verify` prerequisite and
the narrow opt-out command.

## Java test structure

Keep browser code under `src/test/java/com/jm/simpleorgchart/ui`:

- one suite fixture owns Compose lifecycle, Selenide remote configuration, screenshots/page-source capture,
  and failure diagnostics;
- small page objects model the login provider, setup wizard, profile editor, directory, person detail, and
  chart interactions;
- journey tests assert labels, actions, saved values, navigation, and user-visible absence/presence rather
  than React structure, CSS class names, database tables, or internal API calls;
- selectors prefer accessible roles, labels, and stable visible names. Add a test ID only where no durable
  user-facing selector exists.

Browser state is reset between tests. Data isolation comes from a fresh environment per test class; related
steps within one journey remain in a single test so the test describes one user goal and does not depend on
JUnit method ordering.

On failure, write the screenshot, browser page source, browser console entries when available, and relevant
container logs under `target/ui-journey-artifacts`. Do not record videos by default.

## Initial user journeys

### Owner setup and profile tag editing

Log in through the development OIDC provider as the initial owner, complete the required setup steps, open
Your profile, enter at least two Skills and at least two Areas of expertise, save, reload the page, and
assert all entered values remain visible. This journey is the red regression for the current defect.

### Employee directory discovery

Starting from a completed employee profile with distinct Skills and Expertise values, open Directory,
search by one value, open the matching person, and verify the Skills and expertise section shows the saved
values. This proves persistence, search projection, and presentation through the actual UI.

### Field privacy

Hide a populated, hideable Skills or Expertise field from Your profile, save, and verify another employee
cannot find that person by the hidden value and cannot see the value in the detail view. Re-enable visibility
and verify the value becomes discoverable again. This remains a functional privacy journey, not a security
penetration test.

### Org-chart navigation

Select an occupied node in the dynamic org chart, use View profile, and verify the matching directory detail
surface opens. This protects the supported route into the directory without exhaustively retesting chart
layout.

The initial suite intentionally does not automate every form field, admin operation, empty/error state, or
responsive breakpoint. Existing unit, component, and API tests remain responsible for those narrower cases.

## Skills and Expertise fix boundary

After the first browser journey demonstrates the failure, replace the duplicated tag-list text handling in
the owner and administrator profile editors with one shared comma-separated tag field. It keeps the raw text
being typed, including a trailing comma and spaces, while separately publishing normalized non-empty values
to the profile draft. A save/reload or new server ETag resets the raw display from the normalized server
value.

Focused frontend tests will prove:

- a trailing comma remains in the textbox while the user starts the next entry;
- multiple entries are normalized and submitted in order;
- empty entries and surrounding whitespace are ignored;
- a saved/reloaded server value resets the editor; and
- both self-service and administrator profile forms use the same behaviour.

Backend profile and search semantics remain unchanged unless the browser regression reveals a separate
server defect.

## Failure handling and cleanup

- Docker unavailable: fail `mvn verify` with a concise prerequisite message. The explicit UI skip property
  avoids starting the browser environment, but the existing packaged-image build still requires Docker.
  `mvn test` does not build the packaged image or start the Compose/Selenium UI journeys, but its existing
  Testcontainers-backed Java tests still require Docker.
- Image missing or stale: fail during Compose startup; do not pull an arbitrary app image.
- OIDC or app startup timeout: include service logs in the failure artifacts.
- Journey assertion failure: preserve browser diagnostics and always close WebDriver and Compose resources.
- Interrupted build: Testcontainers cleanup labels and Compose teardown remove containers, networks, and
  suite-owned volumes.

## Acceptance criteria

- A clean Docker-capable checkout passes `mvn verify` without enabling a Maven profile.
- `mvn verify -DskipUiJourneyTests=true` runs the existing package/verification pipeline without starting
  the UI Compose environment; its existing application-image build still requires Docker.
- The browser suite uses the packaged `simple-org-chart:latest` image and pinned PostgreSQL, OIDC, and
  Selenium images.
- No host browser, driver, application port, OIDC port, or database port is required.
- The multi-value Skills/Expertise journey fails against the current UI and passes after the focused fix.
- The directory search/detail, visibility, and org-chart navigation journeys pass through visible browser
  interactions.
- Failed runs retain useful diagnostics and successful runs remove their containers, network, and database
  volume.
- No performance, load, or container-security assertions are introduced.
