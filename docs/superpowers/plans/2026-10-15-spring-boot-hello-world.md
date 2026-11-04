# Spring Boot Hello World Implementation Plan

> **Status: Implemented and superseded.** This plan established the Spring Boot application, but its defining `/api/hello` bootstrap endpoint was later retired. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Create a JDK 25 Maven-based Spring Boot application that exposes one JSON Hello World endpoint and can later serve a frontend from the same executable JAR.

**Architecture:** Generate one conventional Spring Boot MVC application from Spring Initializr, then keep the API boundary in a focused controller and immutable response record. Reserve Spring Boot's static-resource directory for the future frontend without selecting or integrating a JavaScript toolchain yet.

**Tech Stack:** JDK 25, Maven Wrapper, Spring Boot 4.1.1, Spring MVC, JUnit 5, Spring Boot Test, MockMvc

**Spec:** `docs/superpowers/specs/2026-10-15-spring-boot-hello-world-design.md`

## Global Constraints

- Use JDK 25.
- Use Maven with the Maven Wrapper.
- Use the base package `com.jm.simpleorgchart`.
- Use Spring Boot 4.1.1.
- Package the application as an executable JAR.
- Add only Spring Web and Spring Boot Test dependencies.
- Preserve the existing `.gitignore` and design documentation.
- Do not add persistence, authentication, observability extensions, a frontend toolchain, or frontend build integration.

## Review Focus

- A normal `GET /api/hello` request returns status 200 and exactly `{"message":"Hello, World!"}` as JSON.
- An explicit JSON `Accept` header is supported and returns a JSON content type.
- An unsupported XML `Accept` header is rejected with status 406 rather than returning a misleading representation.
- A non-GET request to `/api/hello` is rejected with status 405 and does not invoke another handler.
- An unknown route under `/api` returns status 404 rather than being captured by the Hello World mapping.

---

### Task 1: Spring Boot application and Hello World endpoint

**Files:**

- Create: `pom.xml`
- Create: `.gitattributes`
- Create: `mvnw`
- Create: `mvnw.cmd`
- Create: `.mvn/wrapper/maven-wrapper.properties`
- Create: `src/main/java/com/jm/simpleorgchart/SimpleOrgChartApplication.java`
- Create: `src/main/java/com/jm/simpleorgchart/hello/HelloController.java`
- Create: `src/main/java/com/jm/simpleorgchart/hello/HelloResponse.java`
- Create: `src/main/resources/application.properties`
- Create: `src/main/resources/static/.gitkeep`
- Create: `src/test/java/com/jm/simpleorgchart/SimpleOrgChartApplicationTests.java`
- Create: `src/test/java/com/jm/simpleorgchart/hello/HelloControllerTests.java`
- Create: `README.md`
- Preserve without modification: `.gitignore`

**Interfaces:**

- Consumes: HTTP requests handled by Spring MVC.
- Produces: `GET /api/hello`; `HelloResponse(String message)` serialized as JSON; executable application entry point `SimpleOrgChartApplication.main(String[] args)`.

- [ ] **Step 1: Generate the minimal application foundation with Spring Initializr**

Request a Maven/Java/JAR project with Spring Boot 4.1.1, Java 25, group `com.jm`, artifact `simple-org-chart`, package `com.jm.simpleorgchart`, and the Spring Web dependency. Copy only the generated Maven configuration, Maven Wrapper, application entry point, application properties, and context-load test into the repository; do not replace `.gitignore` or anything under `docs/`.

Generate into a temporary directory rather than extracting over the repository:

```bash
INITIALIZR_DIR="$(mktemp -d)"
curl -fsSLG https://start.spring.io/starter.zip \
  --data-urlencode type=maven-project \
  --data-urlencode language=java \
  --data-urlencode bootVersion=4.1.1 \
  --data-urlencode groupId=com.jm \
  --data-urlencode artifactId=simple-org-chart \
  --data-urlencode name=simple-org-chart \
  --data-urlencode packageName=com.jm.simpleorgchart \
  --data-urlencode packaging=jar \
  --data-urlencode javaVersion=25 \
  --data-urlencode dependencies=web \
  --output "$INITIALIZR_DIR/simple-org-chart.zip"
```

Include the generated `.gitattributes`; omit generated help documentation.

- [ ] **Step 2: Verify the generated application context test passes**

Run: `./mvnw test -Dtest=SimpleOrgChartApplicationTests`

Expected: `BUILD SUCCESS`, with the context-load test passing on JDK 25.

- [ ] **Step 3: Write the failing public-contract tests**

Create `HelloControllerTests` as a full Spring Boot application-context test using MockMvc. Add these test methods and assertions:

```java
@Test
void getHelloReturnsExpectedJson() {
  // GET /api/hello
  // status 200, content type compatible with application/json
  // JSON has exactly one field and $.message == "Hello, World!"
}

@Test
void getHelloSupportsJsonAcceptHeader() {
  // GET /api/hello with Accept: application/json
  // status 200 and content type compatible with application/json
}

@Test
void getHelloRejectsXmlAcceptHeader() {
  // GET /api/hello with Accept: application/xml
  // status 406
}

@Test
void postHelloIsNotAllowed() {
  // POST /api/hello
  // status 405
}

@Test
void unknownApiRouteIsNotFound() {
  // GET /api/unknown
  // status 404
}
```

- [ ] **Step 4: Run the endpoint tests to verify the red state**

Run: `./mvnw test -Dtest=HelloControllerTests`

Expected: FAIL because no handler exists for `GET /api/hello`; the expected 200 responses are 404.

- [ ] **Step 5: Implement the immutable response contract**

Create `com.jm.simpleorgchart.hello.HelloResponse` with this exact public signature:

```java
public record HelloResponse(String message) {}
```

- [ ] **Step 6: Implement the controller**

Create `com.jm.simpleorgchart.hello.HelloController` as a REST controller with a `GET /api/hello` mapping. Add this exact handler signature:

```java
public HelloResponse hello()
```

Return a response whose `message` is exactly `Hello, World!`; do not add service abstractions or mutable state.

- [ ] **Step 7: Run the endpoint tests to verify the green state**

Run: `./mvnw test -Dtest=HelloControllerTests`

Expected: `BUILD SUCCESS`, with all five endpoint contract tests passing.

- [ ] **Step 8: Reserve the future static frontend location**

Add an empty `src/main/resources/static/.gitkeep`. Do not add an index page, Node configuration, or Maven frontend plugin.

- [ ] **Step 9: Document local development**

Create `README.md` covering JDK 25 as the prerequisite, `./mvnw test`, `./mvnw spring-boot:run`, `./mvnw package`, the `GET /api/hello` contract, and the intended future use of `src/main/resources/static` for compiled frontend assets.

- [ ] **Step 10: Verify the complete deliverable**

Run: `java -version`

Expected: Java 25.

Run: `./mvnw clean verify`

Expected: `BUILD SUCCESS`, all tests pass, and `target/simple-org-chart-0.0.1-SNAPSHOT.jar` is created.

Run: `git diff --check`

Expected: no output.

- [ ] **Step 11: Commit the application**

Stage only the application files listed in this task, leaving any unrelated pre-existing staged changes untouched.

```bash
git commit -m "feat: add Spring Boot Hello World application"
```
