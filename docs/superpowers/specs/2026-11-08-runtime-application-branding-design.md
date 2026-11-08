# Runtime Application Branding Design

## Intent

Allow operators to rebrand one packaged Simple Org Chart application image at startup. The toolbar title and icon, browser document title, and favicon will be configurable through environment variables without rebuilding the frontend.

## Goals and constraints

- Read branding from `APP_BRANDING_TITLE`, `APP_BRANDING_ICON_URL`, and `APP_BRANDING_FAVICON_URL` at Spring Boot startup.
- Preserve the current “Simple Org Chart” title and toolbar mark when variables are absent, and provide a matching default favicon.
- Make branding available before the React bundle starts so the initial title and favicon do not flash stale build-time values.
- Keep the configuration public, presentation-only, immutable in the browser, safely encoded, and usable in both the packaged application and Vite development workflow.
- Do not make navigation labels, login-page marketing copy, OIDC client identity, colours, or other product text configurable in this change.

## Approaches

1. A public JSON endpoint was considered. It is conventional and simple, but the frontend would learn branding only after startup, allowing the build-time title or favicon to appear briefly.
2. A runtime JavaScript bootstrap was selected. Spring serves `/app-config.js`; the document loads it synchronously in `<head>` after its fallback metadata and before application scripts. It stores a frozen branding object on `window`, then applies the configured document title and favicon immediately. React reads the same object for the toolbar.
3. Rewriting generated `index.html` responses was rejected because it couples Spring to generated markup and makes escaping and caching more fragile.

## Design

Spring configuration properties will own the title, toolbar icon URL, and favicon URL with safe defaults. A public, no-store JavaScript response will serialize those values with a real JSON encoder rather than string concatenation. The generated script will expose a narrowly typed `window.__APP_CONFIG__.branding` object, update `document.title`, and create or update the favicon link.

The React root will include `/app-config.js` synchronously in the document head. A small frontend configuration module will validate the global shape and fall back to the existing defaults when running component tests or when the bootstrap is unavailable. `AppShell` will render the configured title and, when an icon URL is supplied, an image with the configured title as its accessible brand-link label; otherwise it will retain the existing CSS mark. Vite will proxy `/app-config.js` to Spring during local development.

A default SVG favicon will be packaged as a frontend public asset. The configured icon and favicon values are browser URLs, supporting same-origin paths, externally hosted assets, or data URLs; deployment remains responsible for making those URLs reachable and compatible with its content-security policy.

## Verification

Backend tests will cover defaults, environment/property binding, JavaScript content type and cache policy, safe serialization, and anonymous access. Frontend tests will cover configured toolbar branding, default fallback branding, document-head bootstrap ordering, and the favicon/title bootstrap contract. The README environment-variable table and development notes will document the new settings and URL semantics.
