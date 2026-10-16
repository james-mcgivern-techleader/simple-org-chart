# Simple Org Chart

A Spring Boot application with a React frontend for exploring an organisation's people, teams, and reporting structure. The API and client ship together as one executable JAR.

## Prerequisite

- JDK 25
- PostgreSQL 17 or another supported PostgreSQL version when running outside Compose
- A Docker-compatible container runtime for tests, image packaging, and Compose

The Maven Wrapper downloads the required Maven version automatically. Maven also installs the project's pinned Node 24.21.0 and npm versions under `target/`; a system Node installation is not required for tests or packaging.

## Test

Start the Docker-compatible runtime, then run:

```shell
./mvnw test
```

The suite starts disposable PostgreSQL containers automatically and runs the frontend lint, type-check, and component tests. It does not use an embedded database.

## Run with Docker Compose

Package the application, including its `simple-org-chart:latest` OCI image, then start the application and PostgreSQL:

```shell
./mvnw package
docker-compose up
```

The PostgreSQL data is retained in a named volume. Open `http://localhost:8080` after the application starts. Stop the services with `Ctrl+C`; use `docker-compose down` to remove the containers while preserving the database volume.

Subsequent code changes require another `./mvnw package` before restarting Compose. The equivalent command with current Docker releases is `docker compose up`.

## Run without Compose

Create an empty PostgreSQL database, then provide its connection settings:

```shell
export DB_URL=jdbc:postgresql://localhost:5432/simple_org_chart
export DB_USERNAME=postgres
export DB_PASSWORD=postgres
./mvnw spring-boot:run
```

Flyway creates or upgrades the schema during startup, and Hibernate validates it.

Open `http://localhost:8080` for the frontend. Spring Boot serves the client and API from the same origin, including direct navigation to client-side routes.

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

This runs the frontend and backend build, creates `target/simple-org-chart-0.0.1-SNAPSHOT.jar`, and uses Cloud Native Buildpacks to create the local `simple-org-chart:latest` image. A Docker-compatible daemon must be running. To create only the executable JAR, skip image creation explicitly:

```shell
./mvnw package -Dspring-boot.build-image.skip=true
```

The JAR needs Java and PostgreSQL, but no Node runtime:

```shell
java -jar target/simple-org-chart-0.0.1-SNAPSHOT.jar
```

## Frontend development

Node 24 is optional for the faster frontend-only hot-reload workflow. Start Spring Boot on port 8080 in one terminal, using the database settings from the Run section:

```shell
./mvnw spring-boot:run
```

In another terminal, install the locked dependencies and start React Router's development server:

```shell
cd frontend
npm ci
npm run dev
```

The development server proxies relative `/api` requests to `http://localhost:8080`, matching the same-origin paths used by the packaged application.

Useful frontend-only commands from `frontend/` are:

```shell
npm run lint
npm run typecheck
npm test
npm run verify
npm run build
```

## Frontend architecture

The React 19 application uses React Router Framework Mode as a client-only SPA and Material UI for the visual foundation. Its source and JavaScript toolchain are isolated under `frontend/`.

During Maven's resource lifecycle, React Router writes generated client files to `frontend/build/client`, then Maven copies them to `target/classes/static` for Spring Boot packaging. Generated assets never enter `src/main/resources/static` and are not committed. The executable JAR serves those files, while a narrow fallback forwards only HTML browser navigations to the SPA entry point; `/api` requests and missing asset paths retain normal backend errors.
