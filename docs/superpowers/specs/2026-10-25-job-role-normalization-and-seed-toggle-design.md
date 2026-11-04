# Job role normalization and development seed toggle

> **Status: Partially superseded.** The job-role normalization and duplicate-feedback decisions remain current. Commit `069f8e4` later removed `DevDataSeeder`, its fixtures and tests, the `app.dev-data.enabled` / `APP_DEV_DATA_ENABLED` opt-in setting, and its Compose wiring after the CSV bulk-import workflow became available. The seeder-retention goals below are preserved as historical context and no longer describe current functionality.

## Intent

Prevent whitespace from bypassing job-role duplicate detection, explain duplicate names clearly in the setup wizard, and temporarily disable development seed data so a fresh local instance exercises the real first-login setup path.

## Goals

- Trim leading and trailing whitespace before job-role duplicate checks and persistence.
- Treat `CTO`, `cto`, and `CTO ` as the same name for duplicate detection.
- Keep the setup owner on the Job Role step and show a specific duplicate-name message when the API returns `DUPLICATE_JOB_ROLE_NAME`.
- Keep `DevDataSeeder` and its tests, but make seeding opt-in and disabled by default.
- Allow seed data to be restored later with one configuration setting.

## Non-goals

- Reuse an existing job role during setup.
- Delete the seed implementation or its fixture definitions.
- Automatically rewrite historical job-role rows that already contain surrounding whitespace.
- Change team-name behavior in this fix.

## Constraints

- The database's case-insensitive unique index remains the final concurrency guard.
- API validation and setup workflow ordering remain unchanged.
- Existing production behavior must not start seeding data accidentally.

## Approaches

Two approaches were considered. Reusing an existing matching role would let seeded `CTO` advance setup, but it conflicts with the requirement that this step create a role and could hide an unintended duplicate. The selected approach is to normalize the submitted name and return a clear duplicate validation error. Because the collision came from test fixtures, development seeding will be made opt-in instead of changing setup semantics.

## Design

`JobRoleService` will canonicalize names with surrounding whitespace removed before querying for duplicates, creating a role, or replacing one. The entity will also preserve the invariant when constructed or updated directly. Setup API decoding will distinguish the existing `DUPLICATE_JOB_ROLE_NAME` conflict from an unknown failure, and the wizard will display a targeted message.

`DevDataSeeder` will be guarded by `app.dev-data.enabled=true` in addition to the `dev` profile. The property defaults to disabled because no default value will match. Documentation will show how to opt in with `APP_DEV_DATA_ENABLED=true`. Direct seeder tests remain valid; application-context tests will cover the disabled default and enabled opt-in.

## Verification

- Regression tests first demonstrate that surrounding whitespace currently persists and bypasses duplicate detection.
- API and wizard tests cover the normalized duplicate response and specific message.
- Context tests cover seed data being absent by default and available only when enabled.
- Run focused backend/frontend tests, then the full Maven test suite.
