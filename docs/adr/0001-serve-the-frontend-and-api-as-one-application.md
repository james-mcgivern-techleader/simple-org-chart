# ADR-0001 - Serve the frontend and API as one application

  * Date: 2026-10-16
  * Status: ACCEPTED
  * Decision owner: James
  * Recorded retrospectively: 2026-11-04
  * Contributors: Codex (retrospective drafting and source reconciliation)

## Decision

Build the client-only React application as part of the Maven lifecycle and package its generated
static assets inside the Spring Boot executable application. In production, one Spring Boot process
serves both the browser application and the `/api` endpoints from one origin. A separate Vite server
and proxy are development conveniences, not a production deployment boundary.

## Context

Simple Org Chart began as a small Spring MVC application intended to gain a browser frontend. It has
one product team, one browser client, and no requirement to deploy or scale the frontend and API
independently. The application needs reproducible builds without requiring a system Node installation
and needs client-side routes to work when opened or refreshed directly.

The deployment shape affects authentication, request routing, release coordination, local
development, and the production runtime. Leaving it implicit would invite later agents to introduce
a second deployment or Node production process without recognising the same-origin and operational
assumptions built on this choice.

## Options considered

### Option 1 (SELECTED): One Spring Boot deployment containing the React build

Maven installs the pinned Node toolchain, verifies and builds the React Router SPA, copies only the
generated client assets into the build output, and packages them with the Spring application.

#### Consequences

  * Adopted because: the browser and API share an origin, so normal relative `/api` URLs, session
    cookies, and CSRF protection do not require a production CORS boundary.
  * Adopted because: one build and one deployable artifact keep releases and rollback coherent.
  * Adopted because: Node is build tooling only; the production runtime remains one Java process.
  * Adopted because: Maven provides the reproducible top-level build without requiring a system Node
    installation.
  * Adopted despite: frontend-only changes and backend-only changes share one build and release
    lifecycle.
  * Adopted despite: the frontend and API cannot be scaled or deployed independently without a new
    architectural decision.

### Option 2: Deploy the static frontend separately

Publish the React assets to a static host or independent web server and deploy Spring Boot as an API
service.

#### Consequences

  * Rejected because: it adds a second deployment, cross-origin configuration, and release
    coordination without a current product or scaling need.
  * Rejected because: it weakens the simple session-based same-origin boundary used by the browser
    application.
  * Rejected despite: it would allow independent frontend delivery, caching, and scaling.

### Option 3: Run React through a Node production server

Use a Node process for server-side rendering or production request handling and keep Spring Boot as
a separate API runtime.

#### Consequences

  * Rejected because: the product does not require server-side rendering, and a second production
    runtime would add failure modes and operational ownership.
  * Rejected because: React Router's client-only mode already supports the required routes and code
    splitting.
  * Rejected despite: server rendering could improve initial HTML delivery and support future
    server-side route behaviour.

## Advice

No contemporaneous advice record exists. This ADR reconstructs the accepted decision from the
approved designs and implemented source; Codex did not participate in the original decision as a
recorded adviser.

## Supporting material

  * [Spring Boot foundation design](../superpowers/specs/2026-10-15-spring-boot-hello-world-design.md)
  * [React frontend foundation design](../superpowers/specs/2026-10-16-react-frontend-foundation-design.md)
  * [Maven build configuration](../../pom.xml)
  * [React Router configuration](../../frontend/react-router.config.ts)
  * [SPA forwarding filter](../../src/main/java/com/jm/simpleorgchart/web/SpaForwardingFilter.java)

