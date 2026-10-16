# Simple Org Chart

A Spring Boot web application that will host both an organization-chart API and its future frontend in one deployable artifact.

## Prerequisite

- JDK 25
- PostgreSQL 17 or another supported PostgreSQL version
- A Docker-compatible container runtime for the Testcontainers test suite

The Maven Wrapper downloads the required Maven version automatically.

## Test

Start the Docker-compatible runtime, then run:

```shell
./mvnw test
```

The suite starts disposable PostgreSQL containers automatically. It does not use an embedded database.

## Run

Create an empty PostgreSQL database, then provide its connection settings:

```shell
export DB_URL=jdbc:postgresql://localhost:5432/simple_org_chart
export DB_USERNAME=postgres
export DB_PASSWORD=postgres
./mvnw spring-boot:run
```

Flyway creates or upgrades the schema during startup, and Hibernate validates it.

The health-check-style endpoint remains available at `http://localhost:8080/api/hello`:

```json
{
  "message": "Hello, World!"
}
```

The user CRUD API is available under `http://localhost:8080/api/users`:

| Method | Path | Purpose |
| --- | --- | --- |
| `POST` | `/api/users` | Create a user |
| `GET` | `/api/users` | List users |
| `GET` | `/api/users/{id}` | Get a user |
| `PUT` | `/api/users/{id}` | Replace a user |
| `DELETE` | `/api/users/{id}` | Delete a user |

Create and replace requests use this shape; `managerId` and `teamId` may be `null`:

```json
{
  "fullName": "Ada Lovelace",
  "email": "ada@example.com",
  "managerId": null,
  "teamId": null,
  "role": "Engineer"
}
```

## Package

```shell
./mvnw package
```

This creates an executable JAR under `target/`.

## Future frontend

The frontend will live in this repository and deploy with the Spring Boot application. Its production build output will be placed in `src/main/resources/static` so Spring Boot can serve it from the same process and origin as the `/api` endpoints.
