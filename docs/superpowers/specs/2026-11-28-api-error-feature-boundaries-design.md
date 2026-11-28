# API Error Feature Boundaries Design

## Intent

Move HTTP error translation out of the application-wide `ApiExceptionHandler` and into the features that
own the controllers and exceptions. Preserve the existing response status, code, message, content type, and
path contracts while making future feature changes independent of a central dependency hub.

## Goals

- Keep only framework-level invalid-request handling in the central API advice.
- Put domain-exception and feature-specific response mappings beside their owning controllers.
- Share import protocol translation once without duplicating user-import and organisation-import mappings.
- Replace exception-message searches with structured database constraint extraction.
- Keep unknown integrity violations visible as unexpected failures rather than guessing an API response.
- Preserve current external API behaviour and test it through controller HTTP boundaries.

## Non-goals and Anti-goals

- Do not change error response schemas, status codes, codes, or user-facing messages.
- Do not redesign the domain exception hierarchy or couple domain exceptions to Spring HTTP types.
- Do not move every persistence operation behind a new repository abstraction.
- Do not add a dependency or retain free-text SQL/message matching as a compatibility fallback.
- Do not create one replacement advice class that still imports exceptions from unrelated features.

## Constraints

- JPA may surface a constraint violation during flush or transaction completion, after service-level
  pre-checks have passed.
- PostgreSQL's driver and Hibernate are already runtime dependencies and expose structured constraint names.
- User and organisation imports share `ImportProtocolException`, but their invalid-draft issue payloads are
  different feature contracts.
- Spring MVC advice must be scoped by controller package so a feature can only translate failures from its
  own HTTP boundary.

## Approaches Considered

### Chosen: feature-owned, controller-scoped advice

Create small `@RestControllerAdvice` classes in the relevant feature packages and scope each with
`basePackageClasses`. Each feature advice maps its domain exceptions and only the database constraints that
can arise from that feature's controllers. A shared import-workflow advice owns `ImportProtocolException`
for both import controller packages; user-import and organisation-import retain separate invalid-draft
handlers.

Add one small API-infrastructure utility that walks the cause chain and reads a constraint name from
Hibernate `ConstraintViolationException#getConstraintName()` or PostgreSQL
`PSQLException#getServerErrorMessage().getConstraint()`. Feature advice compares that structured value with
its owned constraint constants. It never examines exception messages. Unrecognised violations are rethrown.

The existing central advice remains only for Spring/Jakarta request-shape failures and common `ApiError`
construction. This is the smallest behaviour-preserving change that removes cross-feature dependencies.

### Typed API error descriptors

Make feature exceptions expose an HTTP status, code, and message, then use one generic advice. This would
reduce advice class count, but it would move transport concerns into domain exceptions and make non-HTTP
callers depend on API semantics. Rejected.

### Translate all integrity failures inside services or repositories

Catch and translate every persistence failure before it reaches MVC. This gives strong layering, but it
requires explicit flush boundaries and broader changes across ordinary writes and import transactions.
Existing services can continue translating race-safe delete failures where they already own a flush; a
complete persistence rewrite is disproportionate to this refactor. Rejected for this change.

## Ownership Split

- `api`: invalid request/framework exceptions, shared response construction, structured constraint-name
  extraction.
- `user`, `team`, `jobrole`, `position`, `setup`: their domain failures and owned constraint races.
- `orgchart` (including image controllers): chart validation and rendering failures.
- `importworkflow`: the shared import protocol error contract, scoped to both import feature controller
  packages.
- `userimport`: user invalid-draft issue projection.
- `orgimport`: organisation invalid-draft and export-specific responses.

## Verification

- First add focused tests proving structured Hibernate/PostgreSQL constraint extraction and proving that
  message-only constraint text is ignored.
- Update controller tests to throw structured violations and verify the existing HTTP contracts.
- Run the focused controller and error-boundary tests, then the complete Maven test suite.
- Confirm `ApiExceptionHandler` no longer imports feature packages and no production code searches exception
  messages for constraint names.
