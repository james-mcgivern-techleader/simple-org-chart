# User CRUD API Implementation Plan

> **Status: Implemented.** The intended outcome was delivered and remains represented in the current product. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Deliver a PostgreSQL-backed REST API that creates, reads, lists, replaces, and deletes users with server-generated UUIDv7 identifiers and typed, case-insensitively unique email addresses.

**Architecture:** Keep the user feature together in `com.jm.simpleorgchart.user`: a JPA entity uses an `EmailAddress` value object persisted through an attribute converter, a Spring Data repository handles storage, a transactional service owns application behavior, and DTO-backed MVC endpoints own HTTP concerns. Flyway defines the PostgreSQL schema, and Testcontainers verifies the complete slice against the real database engine.

**Tech Stack:** Java 25, Spring Boot 4.1.1, Spring MVC, Bean Validation, Spring Data JPA/Hibernate, Flyway, PostgreSQL, JUnit 5, Mockito, MockMvc, Testcontainers.

**Spec:** `docs/superpowers/specs/2026-10-16-user-crud-api-design.md`

## Global Constraints

- Preserve the existing `/api/hello` endpoint.
- `User` has no username property.
- Generate IDs on the server as UUID version 7 and never accept IDs in request bodies.
- Represent email as a typed `EmailAddress` in Java but as a plain string in JSON and PostgreSQL.
- Normalize email by trimming and lowercasing with `Locale.ROOT`; enforce case-insensitive uniqueness in PostgreSQL.
- Permit null `managerId` and `teamId`; do not add foreign keys or placeholder tables.
- Use Flyway for schema creation and `spring.jpa.hibernate.ddl-auto=validate` for runtime verification.
- Keep pagination, filtering, PATCH, soft deletion, authentication, and audit fields out of scope.

## Review Focus

- Email with surrounding whitespace or mixed case normalizes once, persists lowercase, and conflicts with equivalent spellings.
- Replacing a user without changing their normalized email does not conflict with that same user.
- A concurrent duplicate that bypasses the service pre-check still returns `409`, not a database error or `500`.
- Invalid JSON, malformed path UUIDs, and invalid/blank fields return the stable `400` error shape.
- Reading, replacing, or deleting an absent UUID returns the stable `404` error shape.

---

### Task 1: Typed email and UUIDv7 domain primitives

**Files:**
- Modify: `pom.xml`
- Create: `src/main/java/com/jm/simpleorgchart/user/EmailAddress.java`
- Create: `src/main/java/com/jm/simpleorgchart/user/UuidV7Generator.java`
- Test: `src/test/java/com/jm/simpleorgchart/user/EmailAddressTests.java`
- Test: `src/test/java/com/jm/simpleorgchart/user/UuidV7GeneratorTests.java`

**Interfaces:**
- Consumes: Java `UUID`, `Instant`, `SecureRandom`, and Jakarta Validation's email semantics.
- Produces: `EmailAddress.of(String): EmailAddress`, `EmailAddress.value(): String`, and `UuidV7Generator.generate(): UUID`.

- [ ] **Step 1: Add persistence, validation, migration, database, and test dependencies**

Add Spring Boot starters for Data JPA and Validation, Flyway core plus its PostgreSQL database module, the PostgreSQL runtime driver, and JUnit/Testcontainers PostgreSQL dependencies. Retain the existing MVC dependencies.

- [ ] **Step 2: Write failing value-object and identifier tests**

In `EmailAddressTests`, assert `EmailAddress.of("  Ada.Lovelace@Example.COM ").value()` equals `ada.lovelace@example.com`; equality and hash codes match normalized equivalents; null, blank, and malformed values throw `IllegalArgumentException`.

In `UuidV7GeneratorTests`, generate multiple IDs and assert each has `version() == 7`, `variant() == 2`, and is unique; inject or expose a package-private time/random seam only if needed to assert the encoded timestamp.

- [ ] **Step 3: Run the primitive tests and confirm the expected failure**

Run: `./mvnw -Dtest='EmailAddressTests,UuidV7GeneratorTests' test`

Expected: FAIL because the domain types do not exist.

- [ ] **Step 4: Implement the domain primitives**

Implement immutable `EmailAddress` as a record with factory validation and normalized storage. Implement RFC 9562 UUIDv7 generation using the current Unix epoch milliseconds, cryptographically strong random bits, version bits `0111`, and RFC 4122 variant bits `10`; do not add a UUID library for this small operation.

- [ ] **Step 5: Run primitive tests**

Run: `./mvnw -Dtest='EmailAddressTests,UuidV7GeneratorTests' test`

Expected: PASS.

- [ ] **Step 6: Commit the domain primitives**

```bash
git add pom.xml src/main/java/com/jm/simpleorgchart/user/EmailAddress.java src/main/java/com/jm/simpleorgchart/user/UuidV7Generator.java src/test/java/com/jm/simpleorgchart/user/EmailAddressTests.java src/test/java/com/jm/simpleorgchart/user/UuidV7GeneratorTests.java
git commit -m "feat: add user domain primitives"
```

### Task 2: User persistence and PostgreSQL schema

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/user/EmailAddressConverter.java`
- Create: `src/main/java/com/jm/simpleorgchart/user/User.java`
- Create: `src/main/java/com/jm/simpleorgchart/user/UserRepository.java`
- Create: `src/main/resources/db/migration/V1__create_users.sql`
- Modify: `src/main/resources/application.properties`
- Create: `src/test/java/com/jm/simpleorgchart/PostgresIntegrationTest.java`
- Create: `src/test/java/com/jm/simpleorgchart/user/UserRepositoryTests.java`

**Interfaces:**
- Consumes: `EmailAddress`, `UuidV7Generator.generate()`, JPA, and PostgreSQL.
- Produces: `User.create(String, EmailAddress, UUID, UUID, String): User`, entity getters, `User.replaceDetails(...)`, and repository methods `existsByEmail(EmailAddress)`, `existsByEmailAndIdNot(EmailAddress, UUID)`, and `findAllByOrderByIdAsc()`.

- [ ] **Step 1: Write the failing PostgreSQL repository tests**

Create an inherited test base owning one static `PostgreSQLContainer<?>` and a `@DynamicPropertySource` that supplies datasource properties. Extend it from a `@DataJpaTest` that imports Flyway/JPA configuration as required by Spring Boot 4. Assert that saving a created user generates UUIDv7, round-trips a typed email as lowercase text, preserves nullable manager/team IDs, and lists by ID. Assert equivalent mixed-case email inserts violate the named unique index.

- [ ] **Step 2: Run the repository test and confirm the expected failure**

Run: `./mvnw -Dtest=UserRepositoryTests test`

Expected: FAIL because the entity, repository, and migration do not exist.

- [ ] **Step 3: Implement the converter, entity, and repository**

Map `User` to table `app_user` to avoid the SQL `USER` keyword. Use PostgreSQL `uuid` columns, an immutable assigned ID, required length-bounded text columns, and nullable manager/team columns. Keep the JPA no-argument constructor non-public and use explicit domain creation/update methods.

- [ ] **Step 4: Add the Flyway migration and runtime properties**

Create `app_user` plus the unique index `ux_app_user_email_lower` on `lower(email)`. Configure datasource URL, username, and password from `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD`, enable Flyway, and set Hibernate DDL mode to `validate`.

- [ ] **Step 5: Run repository tests**

Run: `./mvnw -Dtest=UserRepositoryTests test`

Expected: PASS with the PostgreSQL container, migration, and schema validation.

- [ ] **Step 6: Commit persistence**

```bash
git add src/main/java/com/jm/simpleorgchart/user src/main/resources src/test/java/com/jm/simpleorgchart/PostgresIntegrationTest.java src/test/java/com/jm/simpleorgchart/user/UserRepositoryTests.java
git commit -m "feat: persist users in PostgreSQL"
```

### Task 3: Transactional user service

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/user/UserCommand.java`
- Create: `src/main/java/com/jm/simpleorgchart/user/UserService.java`
- Create: `src/main/java/com/jm/simpleorgchart/user/UserNotFoundException.java`
- Create: `src/main/java/com/jm/simpleorgchart/user/DuplicateEmailException.java`
- Create: `src/test/java/com/jm/simpleorgchart/user/UserServiceTests.java`

**Interfaces:**
- Consumes: `UserRepository`, `User`, and `EmailAddress`.
- Produces: immutable record `UserCommand(String fullName, String email, UUID managerId, UUID teamId, String role)` plus `create(UserCommand): User`, `get(UUID): User`, `list(): List<User>`, `replace(UUID, UserCommand): User`, and `delete(UUID): void`.

- [ ] **Step 1: Write failing service tests**

With Mockito, assert create normalizes email and saves a UUIDv7 user; get and list delegate correctly; replace preserves ID and permits the current user's unchanged email; replace rejects an email owned by another ID; delete loads before deleting; and missing get/replace/delete operations throw `UserNotFoundException`. Verify read methods carry read-only transactions and writes carry regular transactions through reflection or Spring's transaction metadata.

- [ ] **Step 2: Run the service test and confirm the expected failure**

Run: `./mvnw -Dtest=UserServiceTests test`

Expected: FAIL because the service and exceptions do not exist.

- [ ] **Step 3: Implement the service and exceptions**

Use class-level read-only transaction management with method-level write overrides, build `EmailAddress` at the service boundary, perform pre-write uniqueness checks, and use deterministic repository ordering for list.

- [ ] **Step 4: Run service and domain tests**

Run: `./mvnw -Dtest='EmailAddressTests,UuidV7GeneratorTests,UserServiceTests' test`

Expected: PASS.

- [ ] **Step 5: Commit the service**

```bash
git add src/main/java/com/jm/simpleorgchart/user src/test/java/com/jm/simpleorgchart/user/UserServiceTests.java
git commit -m "feat: add transactional user service"
```

### Task 4: REST DTOs, controller, and stable errors

**Files:**
- Create: `src/main/java/com/jm/simpleorgchart/user/UserRequest.java`
- Create: `src/main/java/com/jm/simpleorgchart/user/UserResponse.java`
- Create: `src/main/java/com/jm/simpleorgchart/user/UserController.java`
- Create: `src/main/java/com/jm/simpleorgchart/api/ApiError.java`
- Create: `src/main/java/com/jm/simpleorgchart/api/ApiExceptionHandler.java`
- Test: `src/test/java/com/jm/simpleorgchart/user/UserControllerTests.java`

**Interfaces:**
- Consumes: `UserService` and its command/results/exceptions.
- Produces: the five `/api/users` routes and `ApiError(int status, String code, String message, String path)` JSON using codes `INVALID_REQUEST`, `USER_NOT_FOUND`, and `DUPLICATE_EMAIL`.

- [ ] **Step 1: Write failing MVC tests for successful routes**

Use `@WebMvcTest(UserController.class)` with a mocked service. Assert POST returns `201`, a `Location` header, and string email JSON; GET one and list return `200`; PUT returns the existing ID with replacement fields; DELETE returns `204`. Assert the command and response models contain no username and responses include only `id`, `fullName`, `email`, `managerId`, `teamId`, and `role`.

- [ ] **Step 2: Write failing MVC tests for validation and errors**

Assert blank required fields, invalid email, malformed JSON, and malformed path UUID produce `400` with `INVALID_REQUEST`; `UserNotFoundException` produces `404` with `USER_NOT_FOUND`; `DuplicateEmailException` produces `409` with `DUPLICATE_EMAIL`. Mock a write that throws a `DataIntegrityViolationException` rooted in `ux_app_user_email_lower` and assert the same duplicate-email `409`. For each, assert numeric `status`, nonblank `message`, and the exact request `path`.

- [ ] **Step 3: Run controller tests and confirm the expected failure**

Run: `./mvnw -Dtest=UserControllerTests test`

Expected: FAIL because the web layer does not exist.

- [ ] **Step 4: Implement DTOs and controller**

Use records with Bean Validation on required request strings, map request strings to `UserCommand`, map domain users to responses, and set the create `Location` header to `/api/users/{id}`.

- [ ] **Step 5: Implement centralized exception mapping**

Map domain exceptions plus request binding, validation, malformed UUID, and unreadable-body exceptions into the stable error schema. Add a constraint-violation fallback that recognizes `ux_app_user_email_lower` and returns the duplicate-email `409` for database races without exposing SQL details.

- [ ] **Step 6: Run controller tests**

Run: `./mvnw -Dtest=UserControllerTests test`

Expected: PASS.

- [ ] **Step 7: Commit the web API**

```bash
git add src/main/java/com/jm/simpleorgchart/api src/main/java/com/jm/simpleorgchart/user src/test/java/com/jm/simpleorgchart/user/UserControllerTests.java
git commit -m "feat: expose user CRUD API"
```

### Task 5: End-to-end component coverage and documentation

**Files:**
- Create: `src/test/java/com/jm/simpleorgchart/user/UserApiComponentTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/SimpleOrgChartApplicationTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/hello/HelloControllerTests.java`
- Modify: `README.md`

**Interfaces:**
- Consumes: the complete REST, service, repository, Flyway, and PostgreSQL slice.
- Produces: executable component coverage and documented local PostgreSQL configuration.

- [ ] **Step 1: Write failing component scenarios**

Extend `PostgresIntegrationTest` and use `@SpringBootTest` plus `MockMvc`. Through HTTP only, assert create/read/list/update/delete behavior, UUID version 7, nullable manager/team fields, canonical lowercase email, deterministic list order, same-user PUT with unchanged email, absent-resource `404`s, and case-insensitive duplicate `409`.

- [ ] **Step 2: Run the component tests and close any integration gaps**

Run: `./mvnw -Dtest=UserApiComponentTests test`

Expected before final adjustments: FAIL on any missing wiring or error translation. Make only the minimal production changes required for these scenarios, then rerun until PASS.

- [ ] **Step 3: Keep existing full-context tests PostgreSQL-backed**

Extend the shared PostgreSQL test base from `SimpleOrgChartApplicationTests` and `HelloControllerTests` so adding JPA does not leave either full-context test dependent on an unavailable developer database.

- [ ] **Step 4: Document runtime configuration**

Update `README.md` with PostgreSQL prerequisites and the exact `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` variables. Document that tests require a Docker-compatible Testcontainers runtime.

- [ ] **Step 5: Run focused and full verification**

Run: `./mvnw -Dtest='UserApiComponentTests,HelloControllerTests,SimpleOrgChartApplicationTests' test`

Expected: PASS.

Run: `./mvnw test`

Expected: BUILD SUCCESS with all unit, MVC, repository, component, context, and existing hello tests passing.

Run: `git diff --check`

Expected: no output.

- [ ] **Step 6: Commit component coverage and documentation**

```bash
git add src/main src/test README.md pom.xml
git commit -m "test: verify user API with PostgreSQL"
```
