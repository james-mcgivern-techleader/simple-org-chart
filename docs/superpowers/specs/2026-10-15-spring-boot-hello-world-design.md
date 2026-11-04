# Spring Boot Hello World Application Design

## Purpose

Create the initial foundation for `simple-org-chart` as a single deployable web application. The application will expose one Hello World REST endpoint now and will later host a frontend from the same Spring Boot process and artifact.

## Constraints and decisions

- Use JDK 25.
- Use Maven with the Maven Wrapper.
- Use the base package `com.jm.simpleorgchart`.
- Use Spring Boot 4.1.1, the current stable release, which officially supports Java versions through Java 26.
- Package the application as an executable JAR.
- Keep the initial dependency set minimal: Spring Web and Spring Boot Test only.
- Do not add persistence, authentication, observability extensions, or a frontend toolchain yet.

## Architecture

The project will be one Spring Boot MVC application. Spring MVC is the conventional synchronous web stack and is sufficient for the initial endpoint. The executable JAR will include the embedded servlet container.

The source tree will preserve Spring Boot's conventional `src/main/resources/static` location. When a frontend is introduced, its production build can be copied there so the REST API and browser application are served by the same process and origin. No frontend-specific Maven integration will be added until the frontend toolchain is chosen.

## Components and API contract

- `SimpleOrgChartApplication` is the Spring Boot entry point.
- `HelloController` owns the HTTP mapping and constructs the response.
- `HelloResponse` is an immutable Java record containing one `message` field.

`GET /api/hello` will return HTTP 200 with an `application/json` response equivalent to:

```json
{
  "message": "Hello, World!"
}
```

The endpoint accepts no input and has no expected domain failure path. Framework-standard error handling remains in place for unsupported routes or methods.

## Project generation

Generate the project using Spring Initializr conventions with:

- Project: Maven
- Language: Java
- Spring Boot: 4.1.1
- Group: `com.jm`
- Artifact and name: `simple-org-chart`
- Package: `com.jm.simpleorgchart`
- Packaging: JAR
- Java: 25
- Dependency: Spring Web

## Verification

An application-context HTTP test will exercise the public endpoint and verify:

- HTTP status 200;
- JSON content type; and
- exact response payload.

The Maven test suite must pass on JDK 25. A minimal README will document the prerequisites and wrapper commands for testing, running, and packaging the application.

## Future frontend integration

The future frontend will remain part of this repository and deployment unit. Its compiled static assets will be served by Spring Boot, while client-to-server calls use the `/api` namespace. Choosing a JavaScript framework, Node package manager, development proxy, and Maven frontend build integration is explicitly deferred.

## Current disposition

This design was implemented as the project bootstrap and then superseded at its endpoint boundary. The Spring Boot application and single-artifact deployment foundation remain current, while `/api/hello`, `HelloController`, and `HelloResponse` were retired after real application APIs replaced the bootstrap contract. The deferred frontend integration was subsequently delivered by the [React Frontend Foundation plan](../plans/2026-10-16-react-frontend-foundation.md).
