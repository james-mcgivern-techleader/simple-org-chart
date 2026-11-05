# ADR-0005 - Use PostgreSQL with a Flyway-owned schema

  * Date: 2026-10-16
  * Status: ACCEPTED
  * Decision owner: James
  * Recorded retrospectively: 2026-11-04
  * Contributors: Codex (retrospective drafting and source reconciliation)

## Decision

Use PostgreSQL as the supported relational database. Define and evolve its schema through Flyway
migrations, and configure Hibernate to validate that migrated schema rather than create or update it.
Verify database-dependent behaviour with automated tests against PostgreSQL through Testcontainers;
do not substitute an embedded database for those integration tests.

This decision establishes ownership of the schema and database engine. It does not decide whether a
particular release supports upgrading an existing database or adopts a fresh-install-only policy;
that is a separate migration-support decision.

## Context

The first persistent domain slice needed durable users, native UUID columns, case-insensitive email
uniqueness, transaction boundaries, and predictable constraint failures. Later organisation
features also rely on named foreign keys, check constraints, row locks, and PostgreSQL transaction
semantics. The production schema therefore needs to be explicit, repeatable, and reviewable rather
than an incidental result of ORM startup.

Tests must exercise the same constraint and transaction behaviour on which production correctness
depends. An embedded database can make tests quicker to start, but it cannot establish that
PostgreSQL-specific SQL, types, locking, or error translation behave as required.

## Options considered

### Option 1 (SELECTED): PostgreSQL, Flyway migrations, and Hibernate validation

Keep schema definition in versioned SQL migrations. Run Flyway during application startup, have
Hibernate validate its mappings against the resulting schema, and use PostgreSQL containers for
repository and component tests that depend on the real engine.

#### Consequences

  * Adopted because: schema changes, constraints, indexes, and initial records are explicit and can
    be reviewed independently of ORM implementation details.
  * Adopted because: production and integration tests use the same database engine and therefore
    exercise native UUIDs, constraint enforcement, locking, and PostgreSQL error behaviour.
  * Adopted because: Hibernate still detects mapping/schema drift without owning schema mutation.
  * Adopted despite: local development and database integration tests require a PostgreSQL service
    or container runtime rather than an in-process database.
  * Adopted despite: the application is intentionally coupled to PostgreSQL behaviour and SQL, so a
    different database engine would require a new architectural decision and migration work.
  * Adopted despite: developers must keep Flyway SQL and JPA mappings consistent.

### Option 2: Target a database-neutral model and test with an embedded database

Avoid PostgreSQL-specific schema features and use an embedded relational database for most or all
persistence tests.

#### Consequences

  * Rejected because: an embedded substitute would not verify the production engine's native UUID,
    index, constraint, locking, or transaction behaviour.
  * Rejected because: avoiding engine-specific behaviour would weaken or duplicate invariants that
    PostgreSQL can enforce authoritatively.
  * Rejected despite: tests could start without containers and a future database-engine change
    might involve less PostgreSQL-specific SQL.

### Option 3: Let Hibernate create or update the production schema

Use ORM mapping metadata as the schema authority through Hibernate `create` or `update` modes.

#### Consequences

  * Rejected because: generated schema mutation would make the exact production DDL and upgrade
    sequence less explicit and less reviewable.
  * Rejected because: named indexes, constraints, and seed records remain operational schema
    concerns that are clearer in migrations.
  * Rejected despite: entity changes could require less hand-written migration SQL during early
    development.

## Advice

No contemporaneous advice record exists. This ADR reconstructs the accepted decision from the
approved persistence design, build and runtime configuration, integration tests, and current
schema; Codex did not participate in the original decision as a recorded adviser.

## Supporting material

  * [User CRUD API design](../superpowers/specs/2026-10-16-user-crud-api-design.md)
  * [Maven dependencies](../../pom.xml)
  * [Runtime persistence configuration](../../src/main/resources/application.properties)
  * [Flyway baseline](../../src/main/resources/db/migration/V1__initialise_db.sql)
  * [PostgreSQL integration-test base](../../src/test/java/com/jm/simpleorgchart/PostgresIntegrationTest.java)
