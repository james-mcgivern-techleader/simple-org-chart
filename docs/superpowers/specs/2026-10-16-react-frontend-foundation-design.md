# React Frontend Foundation Design

## Purpose

Add the frontend foundation for Simple Org Chart without implementing user management or an org-chart experience. The result will be a minimal, branded landing page that proves the React application, routing, testing, Maven build integration, Spring Boot static hosting, and single-JAR deployment model.

Success means a developer can run the complete test or package build through the Maven Wrapper without installing Node, the executable JAR serves the React entry point and supports client-side routes, and frontend-focused development retains a fast hot-reload workflow.

## Scope

This change includes:

- a TypeScript application under `frontend/`;
- React 19 with React Router v7 Framework Mode configured as a client-only SPA;
- Material UI v9 with its default Emotion styling engine;
- a small branded light theme and responsive application frame;
- a minimal landing page and themed not-found experience;
- frontend linting, type-checking, component tests, and production build;
- Maven-managed Node/npm installation and frontend lifecycle integration;
- Spring Boot hosting and narrowly scoped SPA route fallback;
- component tests that verify the packaged frontend entry point; and
- setup, test, development, and packaging documentation.

The following remain out of scope:

- user CRUD screens;
- org-chart rendering or editing;
- API calls, caching, or frontend state management;
- authentication or authorization;
- dark mode or a theme switcher;
- server-side React rendering;
- browser automation with Playwright; and
- separate frontend deployment or a Node production runtime.

## Technology decisions

React Router v7 Framework Mode will provide routing, route modules, error boundaries, and code splitting. It will use `ssr: false`, producing static client assets that Spring Boot can serve without a Node runtime. This follows the current React recommendation to start new routed applications with a framework while preserving the existing single-artifact constraint.

Material UI v9 will provide the component foundation. The application will use the supported Emotion engine and a local system-font stack, avoiding a runtime font download. No icon package or broader component abstraction will be added until product features require it.

The frontend build will use Node 24.21.0 LTS and the npm version supplied with that Node distribution. JavaScript dependency versions will be fixed by a committed `package-lock.json`; stable React 19, React Router 7, and Material UI 9 release lines will be used rather than prereleases.

`frontend-maven-plugin` 2.0.2 will install Node/npm locally and run npm commands. Its use is limited to build-time tooling; production remains the existing Spring Boot process.

## Repository and source structure

The existing Maven project remains a single module. The frontend is isolated beneath `frontend/`:

```text
frontend/
  app/
    components/
    routes/
    root.tsx
    routes.ts
    theme.ts
  public/
  package.json
  package-lock.json
  react-router.config.ts
  tsconfig.json
  vite.config.ts
```

The exact number of component files should remain proportionate to the small UI. Theme creation, the reusable application frame, and route content will be separate responsibilities; speculative design-system layers will not be introduced.

Generated files will be excluded from Git, including `frontend/node_modules/`, React Router build output, Maven's managed Node installation, and `.superpowers/` visual-companion state.

## Build and packaging architecture

The normal Maven lifecycle will own the reproducible frontend build:

1. `frontend-maven-plugin` installs pinned Node/npm beneath Maven's build area.
2. It runs `npm ci` in `frontend/`, using the committed lockfile.
3. It runs the production React Router build early enough for Maven resource processing.
4. Maven copies only the generated client output into `target/classes/static`.
5. Frontend verification runs during the normal Maven test lifecycle.
6. Spring Boot packages the static output into the executable JAR.

Generated frontend assets will never be written to `src/main/resources/static`. Keeping them exclusively under build output prevents stale files and accidental commits while preserving Spring Boot's conventional classpath static-resource hosting.

A failed npm install, lint, type-check, test, or production build will fail Maven immediately. `./mvnw test` and `./mvnw package` require a JDK but no system Node installation.

## Runtime and development flow

Production has one process and one origin:

```text
Browser ── / and static assets ──> Spring Boot classpath resources
        └─ /api/... ─────────────> Spring MVC controllers
```

Frontend code will use relative `/api/...` paths when API integration is introduced. It will not embed an environment-specific backend base URL.

For frontend-focused development, React Router's Vite-based development server will run separately and proxy `/api` to Spring Boot on port 8080. Developers may use a compatible local Node 24 installation for the fastest hot-reload loop. This local convenience does not change Maven or CI requirements.

## Routing and Spring fallback

The SPA initially contains:

- `/` for the landing page; and
- a catch-all client route for the themed not-found experience.

Spring Boot will add a narrowly scoped SPA fallback for browser navigation. A GET request that accepts HTML, does not begin with `/api`, and does not resolve to a real static asset will forward to `/index.html`. API requests, non-HTML requests, and missing asset requests will retain their normal Spring behaviour.

This separation ensures direct navigation and refreshes work for future client routes without converting API or asset failures into successful HTML responses.

## UI structure and visual system

The selected visual direction is **Product frame**. The root application frame will provide:

- a compact deep-navy Material UI app bar;
- the product name, “Simple Org Chart”;
- a subtle “Foundation” context label;
- a responsive main-content container; and
- the React Router outlet.

The landing page will include:

- an “Organisation clarity” eyebrow;
- the headline “See the shape of your team”;
- concise copy describing the intended product direction; and
- a restrained visual motif for People, Teams, and Structure.

The motif is informational and non-interactive. The page will not contain disabled controls, links to unavailable features, dashboards, forms, or API-driven state.

The theme will define deep-navy chrome, an indigo primary colour, a quiet near-white background, accessible foreground and secondary text, restrained radii and elevation, and a system-font typography stack. Material UI's `CssBaseline` will provide consistent browser defaults.

The layout must work at mobile widths, use semantic landmarks and heading order, preserve visible keyboard focus, respect reduced-motion preferences, and never rely on colour alone to convey meaning.

## Error handling

Error cases remain distinct:

- an unknown client URL renders the themed not-found route;
- an unexpected route rendering failure uses the root React Router error boundary;
- missing backend routes and assets retain Spring's normal error handling; and
- frontend toolchain failures stop the Maven build with the originating command's error.

Because the landing page has no runtime data, the design introduces no API client, global state container, query library, loading state, or retry policy.

## Verification

The frontend will provide these scripts:

- `dev` for the local development server;
- `test` for a one-shot Vitest run;
- `typecheck` for TypeScript validation;
- `lint` for ESLint validation;
- `verify` to run linting, type-checking, and tests; and
- `build` for the production SPA build.

Vitest will use jsdom with React Testing Library. Tests will verify observable behaviour through semantic roles and accessible text:

- the application name, landing-page heading, and intended content render;
- the Material UI provider and application frame compose correctly;
- an unknown client route renders the not-found experience; and
- an unexpected route failure renders the root error fallback.

A Spring MVC component test will verify:

- `/` returns the frontend HTML;
- a representative client route receives the SPA entry point; and
- `/api/...` remains excluded from SPA forwarding.

The README will document prerequisites, the Maven-owned workflow, the optional frontend hot-reload workflow, proxy behaviour, tests, and packaging.

## Current-source rationale

The design was checked against current primary documentation on 2026-10-16:

- React recommends a framework for new applications and lists React Router v7 as a supported choice: <https://react.dev/learn/creating-a-react-app>
- React Router Framework Mode supports SPA builds with `ssr: false`: <https://reactrouter.com/how-to/spa>
- Material UI's current stable release line is v9 and supports React 19: <https://mui.com/material-ui/getting-started/versions/>
- `frontend-maven-plugin` is intended to pin and run project-local Node/npm tooling: <https://github.com/eirslett/frontend-maven-plugin>
- Node 24 is an LTS release suitable for production build tooling: <https://nodejs.org/en/about/previous-releases>
- Spring Boot serves classpath `/static` content and uses `index.html` as its welcome page: <https://docs.spring.io/spring-boot/reference/web/servlet.html#web.servlet.spring-mvc.static-content>

## Current disposition

The frontend foundation remains current: the application is still a client-only React Router SPA built by Maven and served from the Spring Boot artifact. The user, catalogue, profile, setup, import, and org-chart screens that were outside this increment were delivered by later plans. Authentication and authorization followed in the [OIDC Authentication plan](../plans/2026-10-18-oidc-authentication.md). Server-side rendering, a separate Node production runtime, and real-browser automation remain outside the v1 architecture rather than unfinished foundation work.
