# Simple Org Chart

A Spring Boot web application that will host both an organization-chart API and its future frontend in one deployable artifact.

## Prerequisite

- JDK 25

The Maven Wrapper downloads the required Maven version automatically.

## Test

```shell
./mvnw test
```

## Run

```shell
./mvnw spring-boot:run
```

The initial API endpoint is available at `http://localhost:8080/api/hello`:

```json
{
  "message": "Hello, World!"
}
```

## Package

```shell
./mvnw package
```

This creates an executable JAR under `target/`.

## Future frontend

The frontend will live in this repository and deploy with the Spring Boot application. Its production build output will be placed in `src/main/resources/static` so Spring Boot can serve it from the same process and origin as the `/api` endpoints.
