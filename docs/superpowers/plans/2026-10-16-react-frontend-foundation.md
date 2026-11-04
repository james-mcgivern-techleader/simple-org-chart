# React Frontend Foundation Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a tested React Router SPA with a Material UI landing page that Maven builds into the existing Spring Boot executable JAR.

**Architecture:** Keep the repository as one Maven module with an isolated `frontend/` workspace. React Router produces static client assets, Maven copies them into `target/classes/static`, and a narrow Spring filter forwards only browser navigation requests to the SPA entry point while preserving API and asset errors.

**Tech Stack:** React 19, React Router 7 Framework Mode, TypeScript, Vite, Material UI 9 with Emotion, Vitest, React Testing Library, Node 24.21.0 LTS, npm, frontend-maven-plugin 2.0.2, Spring Boot 4.1.1, Maven.

**Spec:** `docs/superpowers/specs/2026-10-16-react-frontend-foundation-design.md`

## Global Constraints

- Keep the existing single Maven module and executable-JAR deployment.
- Use React Router Framework Mode with `ssr: false`; production must not require Node.
- Pin Node to `v24.21.0` and `frontend-maven-plugin` to `2.0.2`.
- Use stable React 19, React Router 7, and Material UI 9 releases; commit the generated `package-lock.json`.
- Use Material UI's Emotion engine and a local system-font stack; do not add an icon package or remote font.
- Keep `/api` same-origin and proxy it to `http://localhost:8080` only during frontend development.
- Do not add API calls, query/state libraries, authentication, dark mode, Playwright, or product features.
- Do not write generated frontend assets into `src/main/resources/static` or commit generated build state.
- Use the approved copy: “Simple Org Chart”, “Foundation”, “Organisation clarity”, “See the shape of your team”, and “A practical home for people, reporting lines, and teams.”
- Use the approved palette: primary `#3157D5`, chrome/secondary `#17213B`, background `#F6F8FC`, and secondary text `#5F6B85`.

## Review Focus

- An HTML-preferring request below `/api` must remain a backend 404 rather than receiving the SPA document; Task 3 adds a component test.
- A missing dotted asset such as `/assets/missing.js` must remain a 404 rather than receiving `index.html`; Task 3 adds a component test.
- A nested client route, including a query string, must receive the SPA entry point; Task 3 adds a component test.
- A missing or malformed `Accept` header must pass through the filter without an exception; Task 3 adds focused filter tests.
- The People, Teams, and Structure motif must not imply unavailable actions; Task 1 asserts that the landing page has no links or buttons.

---

### Task 1: Managed frontend toolchain and product-frame landing page

**Files:**
- Modify: `.gitignore`
- Modify: `pom.xml`
- Create: `frontend/package.json`
- Create: `frontend/package-lock.json`
- Create: `frontend/tsconfig.json`
- Create: `frontend/eslint.config.js`
- Create: `frontend/vite.config.ts`
- Create: `frontend/react-router.config.ts`
- Create: `frontend/app/routes.ts`
- Create: `frontend/app/root.tsx`
- Create: `frontend/app/theme.ts`
- Create: `frontend/app/components/app-shell.tsx`
- Create: `frontend/app/routes/home.tsx`
- Create: `frontend/app/test/setup.ts`
- Create: `frontend/app/test/render.tsx`
- Test: `frontend/app/theme.test.ts`
- Test: `frontend/app/routes/home.test.tsx`

**Interfaces:**
- Consumes: Spring Boot's conventional classpath `/static` hosting and the existing Maven lifecycle.
- Produces: `appTheme: Theme`, `AppShell({ children }: { children: ReactNode }): ReactElement`, `HomeRoute(): ReactElement`, the `/` index route, npm scripts `dev`, `test`, `typecheck`, `lint`, `verify`, and `build`, and `frontend/build/client` as the production output contract.

- [ ] **Step 1: Add the frontend workspace and Maven build boundaries**

Add `/.superpowers/`, `/frontend/node_modules/`, `/frontend/build/`, `/frontend/.react-router/`, and Maven's managed Node directory under `/target/` to `.gitignore`. In `pom.xml`, declare properties for Node `v24.21.0`, the frontend working directory, and `frontend-maven-plugin` `2.0.2`.

Configure plugin executions in this order:

- `install-node-and-npm`, `npm ci`, and `npm run build` in `generate-resources`;
- `maven-resources-plugin:copy-resources` in `process-resources`, copying `frontend/build/client` to `${project.build.outputDirectory}/static`; and
- `npm run verify` in `test`.

Use `${project.build.directory}` as the Node install directory and `${project.basedir}/frontend` as the working directory. Do not configure a production Node server.

- [ ] **Step 2: Create the package manifest and tool configuration**

Create an ESM `package.json` with stable React 19, React DOM 19, React Router `7.18.4`, Material UI 9, Emotion, and the dev dependencies required by React Router Framework Mode, TypeScript, Vite, ESLint, Vitest 5, jsdom, and Testing Library. Do not add `@react-router/serve`, Tailwind, a query library, or an icon package.

Define the scripts exactly as `dev: react-router dev`, `test: vitest run`, `typecheck: react-router typegen && tsc --noEmit`, `lint: eslint .`, `verify: npm run lint && npm run typecheck && npm run test`, and `build: react-router build`.

Configure:

- `react-router.config.ts` with `ssr: false`;
- `vite.config.ts` with the React Router plugin, Vitest's jsdom environment and setup file, and a `/api` proxy to `http://localhost:8080`;
- `tsconfig.json` for strict TypeScript plus generated `.react-router/types`;
- `eslint.config.js` for TypeScript, React Hooks, browser globals, and ignores for `build/` and `.react-router/`; and
- `app/test/setup.ts` to register `@testing-library/jest-dom` and deterministic Testing Library cleanup.

Generate `package-lock.json` with the Maven-managed Node/npm installation and `npm install --package-lock-only`, then use `npm ci` for every repeatable build.

- [ ] **Step 3: Write failing theme and landing-page tests**

In `theme.test.ts`, assert that `appTheme` exposes the four approved colours, a system-font typography stack, and a `10` pixel shape radius.

In `home.test.tsx`, use `renderWithTheme` to render `AppShell` around `HomeRoute` and assert:

- `banner` contains “Simple Org Chart” and “Foundation”;
- `main` contains the `h1` “See the shape of your team”;
- “Organisation clarity”, the approved body copy, People, Teams, and Structure are visible; and
- `queryByRole("link")` and `queryByRole("button")` both return `null`.

- [ ] **Step 4: Run the focused tests to verify they fail**

With a compatible local Node 24 installation for this focused red/green loop, run: `cd frontend && npm test -- --run app/theme.test.ts app/routes/home.test.tsx`. The Maven resource check in Step 7 separately proves that no local Node installation is required by the project build.

Expected: FAIL because `appTheme`, `AppShell`, `HomeRoute`, and the test render helper do not exist.

- [ ] **Step 5: Implement the theme, application frame, and landing route**

Implement:

- `appTheme` with primary `#3157D5`, secondary/chrome `#17213B`, background `#F6F8FC`, text primary `#17213B`, text secondary `#5F6B85`, `shape.borderRadius = 10`, and `system-ui, -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif`;
- `renderWithTheme(ui: ReactElement): RenderResult`, wrapping Material UI `ThemeProvider` and `CssBaseline`;
- `AppShell`, using a compact secondary-colour `AppBar`, semantic `header` and `main`, and a responsive `Container`;
- `HomeRoute`, using Material UI layout and typography components for the approved copy and a non-interactive People/Teams/Structure motif;
- `routes.ts` with `index("routes/home.tsx")`; and
- `root.tsx` with the document shell, responsive viewport metadata, `ThemeProvider`, `CssBaseline`, `AppShell`, `Outlet`, `ScrollRestoration`, and `Scripts`.

Export route metadata so the built document title is `Simple Org Chart`.

- [ ] **Step 6: Run frontend verification and build**

Run: `cd frontend && npm run verify && npm run build`

Expected: lint, type-check, and Vitest pass; `build/client/index.html` exists; `build/server` does not exist; the built HTML contains `Simple Org Chart`.

- [ ] **Step 7: Run the Maven resource pipeline**

Run: `./mvnw process-resources`

Expected: Maven uses its managed Node/npm, runs `npm ci` and the SPA build, and creates `target/classes/static/index.html` plus hashed assets without modifying `src/main/resources/static`.

- [ ] **Step 8: Commit**

```bash
git add .gitignore pom.xml frontend
git commit -m "feat: add React frontend foundation"
```

### Task 2: Client not-found route and root error boundary

**Files:**
- Modify: `frontend/app/routes.ts`
- Modify: `frontend/app/root.tsx`
- Create: `frontend/app/routes/not-found.tsx`
- Create: `frontend/app/root-error.tsx`
- Test: `frontend/app/routes/not-found.test.tsx`
- Test: `frontend/app/root-error.test.tsx`

**Interfaces:**
- Consumes: `appTheme`, `renderWithTheme`, and `AppShell` from Task 1.
- Produces: `NotFoundRoute(): ReactElement`, `RootError({ error }: { error: unknown }): ReactElement`, a `*` client route, and the root route's `ErrorBoundary({ error }: Route.ErrorBoundaryProps)` adapter.

- [ ] **Step 1: Write the failing client error tests**

In `not-found.test.tsx`, render a `createRoutesStub` with a root component that composes `AppShell` and `Outlet`, plus a child `*` route using `NotFoundRoute`. Start at `/missing/page` and assert the application banner, an `h1` named “Page not found”, explanatory text, and a “Return home” link with `href="/"`.

In `root-error.test.tsx`, render `RootError` with `new Error("database password leaked")` and assert an `h1` named “Something went wrong”, the safe text “The application could not display this page.”, and absence of the exception message.

- [ ] **Step 2: Run the focused tests to verify they fail**

Run: `cd frontend && npm test -- --run app/routes/not-found.test.tsx app/root-error.test.tsx`

Expected: FAIL because both exported components are missing.

- [ ] **Step 3: Implement client error presentation and route wiring**

Implement `NotFoundRoute` inside `AppShell`'s existing outlet context, using Material UI typography and a React Router `Link` adapted through a Material UI link or button. Add `route("*", "routes/not-found.tsx")` after the index route.

Implement `RootError` with the safe production copy and no raw error detail. Make `root.tsx` export `ErrorBoundary({ error })` that renders `RootError` inside the same themed application frame.

- [ ] **Step 4: Run frontend verification**

Run: `cd frontend && npm run verify && npm run build`

Expected: all frontend checks pass and the SPA build still produces `build/client/index.html` without a server bundle.

- [ ] **Step 5: Commit**

```bash
git add frontend/app
git commit -m "feat: add frontend error routes"
```

### Task 3: Narrow Spring SPA forwarding and packaged-entry tests

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/web/SpaForwardingFilter.java`
- Test: `src/test/java/com/jm/simpleorgchart/web/SpaForwardingFilterTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/FrontendWebTests.java`

**Interfaces:**
- Consumes: `target/classes/static/index.html` and hashed assets from Task 1; existing `/api` controller mappings.
- Produces: `SpaForwardingFilter extends OncePerRequestFilter` with package-private `boolean shouldForward(HttpServletRequest request)` and a forward to `/index.html` only for eligible browser navigations.

- [ ] **Step 1: Write failing focused filter tests**

Use Spring's mock servlet request/response classes and a recording `FilterChain`. Add one test per condition:

- GET `/future/people` with `Accept: text/html` forwards to `/index.html` and does not invoke the chain;
- GET `/api/missing` with `Accept: text/html` invokes the chain;
- GET `/assets/missing.js` with `Accept: text/html` invokes the chain;
- POST `/future/people` with `Accept: text/html` invokes the chain;
- GET `/future/people` without `Accept` invokes the chain; and
- GET `/future/people` with malformed `Accept` invokes the chain without throwing.

Also create `FrontendWebTests` with `@SpringBootTest`, `@AutoConfigureMockMvc`, and `PostgresIntegrationTest`. Assert:

- GET `/` with `Accept: text/html` is `200`, has an HTML-compatible content type, and contains `<title>Simple Org Chart</title>`;
- GET `/future/people?view=compact` with `Accept: text/html` has the same successful entry document;
- GET `/api/missing` with `Accept: text/html` is `404` and does not contain the frontend title; and
- GET `/assets/missing.js` is `404` and does not contain the frontend title.

- [ ] **Step 2: Run the filter test to verify it fails**

Run: `./mvnw -Dtest='SpaForwardingFilterTests,FrontendWebTests' test`

Expected: FAIL because `SpaForwardingFilter` does not exist and the nested client route is not forwarded.

- [ ] **Step 3: Implement `SpaForwardingFilter`**

`shouldForward` returns true only when all conditions hold:

- method is GET;
- the request accepts `text/html` according to parsed `MediaType` values;
- the context-relative URI is not `/`, `/index.html`, `/api`, or below `/api/`;
- the last path segment contains no dot; and
- the request is not already a dispatcher forward.

Treat a missing or invalid `Accept` header as not eligible. In `doFilterInternal`, forward eligible requests with `request.getRequestDispatcher("/index.html").forward(request, response)`; otherwise invoke the chain.

- [ ] **Step 4: Run the focused filter and packaged-entry tests**

Run: `./mvnw -Dtest='SpaForwardingFilterTests,FrontendWebTests' test`

Expected: PASS for all forwarding, pass-through, and packaged-entry cases.

- [ ] **Step 5: Run backend regression tests**

Run: `./mvnw test`

Expected: frontend verification, frontend packaging tests, and all existing Java/PostgreSQL tests pass; existing `/api/users` behaviour is unchanged.

- [ ] **Step 6: Commit**

```bash
git add src/main/java/com/jm/simpleorgchart/web src/test/java/com/jm/simpleorgchart/web src/test/java/com/jm/simpleorgchart/FrontendWebTests.java
git commit -m "feat: serve frontend routes from Spring Boot"
```

### Task 4: Developer documentation and release verification

**Files:**
- Modify: `README.md`

**Interfaces:**
- Consumes: npm scripts from Task 1, Maven lifecycle integration from Task 1, and Spring routing behaviour from Task 3.
- Produces: documented setup, test, hot-reload, API proxy, package, and production-runtime workflows.

- [ ] **Step 1: Update README prerequisites and commands**

Document that:

- JDK 25, PostgreSQL 17, and a Docker-compatible runtime remain required;
- Maven installs pinned Node/npm automatically for `./mvnw test` and `./mvnw package`;
- Node 24 is optional for frontend-only hot reload;
- frontend development runs `npm run dev` from `frontend/` while Spring Boot runs on port 8080;
- the development server proxies `/api` to Spring;
- production is one executable JAR with no Node runtime; and
- generated client assets live under Maven output rather than `src/main/resources/static`.

Replace the old “Future frontend” section with the implemented architecture.

- [ ] **Step 2: Run the complete verification suite**

Run:

```bash
./mvnw clean test
./mvnw package
cd frontend && npm run verify && npm run build
```

Expected: every command exits `0`; Maven downloads and uses its pinned Node/npm after `clean`; all frontend and backend tests pass.

- [ ] **Step 3: Verify the deployable artifact and source-tree hygiene**

Run:

```bash
jar tf target/simple-org-chart-0.0.1-SNAPSHOT.jar | rg 'BOOT-INF/classes/static/(index.html|assets/)'
test ! -d frontend/build/server
test ! -d src/main/resources/static
git status --short
git diff --check
```

Expected: the JAR contains `index.html` and hashed assets; no React server bundle or generated source-resource directory exists; only intentional README/code changes appear; diff check is clean.

- [ ] **Step 4: Commit**

```bash
git add README.md
git commit -m "docs: document frontend workflow"
```

- [ ] **Step 5: Request final code review**

Review the complete branch against the design spec, with particular attention to Maven lifecycle ordering, generated-file hygiene, API/asset fallback exclusions, accessible semantics, and proof that production has no Node runtime.
