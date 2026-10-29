# Flyway Baseline Consolidation Design

## Intent

Replace the development-only Flyway history with one migration that creates the current database from an empty PostgreSQL database. This keeps the bootstrap schema easy to inspect while the project has no production or retained environments requiring upgrade compatibility.

## Goals

- Provide one `V1__initialise_db.sql` migration containing the complete current schema.
- Preserve the schema, constraints, indexes, defaults, and fresh-install setup state produced by the existing V1 and V2 migrations.
- Keep automated tests aligned with the fresh-database-only contract.
- Update developer documentation to describe a V1 baseline rather than a V2 upgrade history.

## Non-goals and anti-goals

- Do not preserve or migrate data from an existing database.
- Do not run Docker commands or delete the local database volume; the user will perform that reset.
- Do not change application persistence behaviour or unrelated source files.
- Do not retain upgrade-only SQL or tests that imply V1-to-V2 compatibility.

## Constraints

- Flyway's required filename uses a double underscore: `V1__initialise_db.sql`.
- Tables must be created in foreign-key dependency order.
- A fresh database must contain exactly one `application_setup` row in the `UNCLAIMED` state with organisation revision zero.
- Existing unrelated working-tree changes must remain untouched.

## Approaches

### Selected: clean current-schema baseline

Create the complete current schema in V1 and directly insert the fresh `UNCLAIMED` setup row. Remove the historical administrator-backfill SQL and its V1-to-V2 upgrade test because no pre-baseline data will exist. This makes the migration express the supported bootstrap contract without dead upgrade logic.

### Rejected: literal concatenation

Append the old V2 SQL unchanged after V1. Although mechanically simple, this would retain administrator discovery and conflict-handling logic that can never affect a blank database and would misleadingly suggest upgrade compatibility.

## Verification

- Run the focused `ApplicationSetupRepositoryTests` integration test class to prove Flyway builds the schema and creates the expected singleton row and constraints.
- Run the full Maven test suite if the focused test passes.
- Review the final diff and run Git's whitespace check.
