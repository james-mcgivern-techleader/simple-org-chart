# ADR-0006 - Use server-generated UUIDv7 entity identifiers

  * Date: 2026-10-16
  * Status: ACCEPTED
  * Decision owner: James
  * Recorded retrospectively: 2026-11-04
  * Contributors: Codex (retrospective drafting and source reconciliation)

## Decision

Generate identifiers for product-facing organisation entities created through the application—users,
teams, and job roles—on the server as RFC 9562 UUID version 7 values. Store them in PostgreSQL native
`uuid` columns, keep them immutable, expose them as opaque UUID strings in API paths and
representations, and do not accept an entity ID in its create request body.

This decision applies to domain entity identity such as users, teams, and job roles. It does not
require UUIDv7 for every UUID-shaped value: persistence-only identity-link and operational records,
OIDC subjects, actor-supplied idempotency keys, request correlation values, and other protocol
identifiers retain their own contracts. Singleton control rows may also use identifiers appropriate
to their fixed cardinality.

## Context

The first persisted user API needed an identifier that the application could allocate before
persistence, return consistently through HTTP, and use across nullable and later foreign-key-backed
relationships. Subsequent team and job-role catalogues adopted the same identifier type and shared
generator, making the choice part of the domain and API contract rather than a repository detail.

The identifier format must remain opaque to clients even though UUIDv7 contains a timestamp prefix.
Uniqueness comes from the complete versioned UUID value; clients must not infer ordering, creation
authorization, or business meaning from it.

## Options considered

### Option 1 (SELECTED): Application-generated UUIDv7 identifiers

Use one small application generator that combines the current Unix epoch milliseconds with secure
random bits and sets the standard version and variant fields. Construct entities with their final
identifier before persistence and store the value using PostgreSQL's UUID type.

#### Consequences

  * Adopted because: services can create and relate entities without first obtaining an identifier
    from a database sequence.
  * Adopted because: one native UUID representation works consistently in Java, PostgreSQL, and
    JSON/HTTP contracts.
  * Adopted because: UUIDv7 preserves an opaque globally unique identifier while avoiding the fully
    random leading bits of UUIDv4.
  * Adopted despite: the application owns correct UUID generation and must test version, variant,
    and uniqueness properties.
  * Adopted despite: UUID keys and indexes are larger than numeric sequence keys.
  * Adopted despite: UUIDv7 values reveal an approximate generation time and must not be treated as
    secrets or authorization evidence.

### Option 2: Database-generated numeric identifiers

Use PostgreSQL sequences or identity columns and return numeric primary keys after insertion.

#### Consequences

  * Rejected because: an entity would not have its final identifier until the database insert,
    coupling identity allocation to persistence.
  * Rejected because: replacing the established UUID API and relationship contracts with numeric
    keys would expose storage-oriented identifiers across system boundaries.
  * Rejected despite: numeric keys are smaller and naturally ordered by their allocating sequence.

### Option 3: Application-generated UUIDv4 identifiers

Keep application-side UUID allocation but use fully random version 4 UUIDs.

#### Consequences

  * Rejected because: the accepted UUIDv7 contract already provides the required application-side
    allocation while giving identifiers a time-ordered prefix.
  * Rejected despite: UUIDv4 generation is familiar, widely available, and does not encode an
    approximate generation timestamp.

## Advice

No contemporaneous advice record exists. This ADR reconstructs the accepted decision from the
approved user and job-role designs, current generator, persistence mappings, and tests; Codex did
not participate in the original decision as a recorded adviser.

## Supporting material

  * [User CRUD API design](../superpowers/specs/2026-10-16-user-crud-api-design.md)
  * [Job roles and enriched org chart design](../superpowers/specs/2026-10-20-job-role-and-org-chart-design.md)
  * [UUIDv7 generator](../../src/main/java/com/jm/simpleorgchart/id/UuidV7Generator.java)
  * [UUIDv7 generator tests](../../src/test/java/com/jm/simpleorgchart/id/UuidV7GeneratorTests.java)
  * [User aggregate](../../src/main/java/com/jm/simpleorgchart/user/User.java)
