# Generated Browser API Contract Design

## Intent

Make the Spring browser API the single source of truth for transport contracts. The backend's controller signatures, request/response records, validation annotations, and explicit OpenAPI annotations will produce one canonical OpenAPI document. The frontend will generate TypeScript types and Zod runtime schemas from that document instead of maintaining handwritten response-shape decoders.

This change addresses two coupled failure modes in the current application:

- backend and frontend transport definitions can drift independently; and
- frontend decoders reject harmless additive fields or re-enforce backend business decisions, turning a valid response into a whole-screen load failure.

The backend and frontend still ship together. This work improves change safety and development feedback; it does not introduce API versioning or compatibility support for separately deployed clients.

## Goals

- Cover every JSON request and response used by the browser under `/api/**`, including session, CSRF, ordinary CRUD, setup, organisation health, org chart, and both import workflows.
- Document non-JSON browser endpoints in the same OpenAPI description where useful, including multipart uploads, organisation export, SVG export, and significant protocol headers.
- Generate TypeScript transport types and Zod runtime schemas during frontend build and verification.
- Remove handwritten runtime decoding of browser API payload shapes.
- Make additive response properties harmless to existing screens.
- Keep the existing authenticated `ApiRequest` transport, CSRF behaviour, ETag/idempotency protocol, feature APIs, user-visible failure states, and presentation models.
- Move aggregate consistency, graph consistency, workflow-state consistency, and classification thresholds out of transport decoding.
- Fail CI when the checked-in OpenAPI snapshot no longer matches the live Spring contract.

## Non-goals

- Generating Spring controllers, Java DTOs, or persistence/domain models from OpenAPI.
- Generating or adopting a new frontend HTTP client. The existing request wrapper owns same-origin credentials, CSRF, anonymous/access-denied classification, cancellation, response headers, downloads, and multipart requests.
- Publishing Swagger UI or API documentation in production.
- Describing the separate MCP JSON-RPC surface, OAuth endpoints, logout, static assets, or the JavaScript bootstrap format served by `/app-config.js`.
- Encoding cross-record or presentation invariants in OpenAPI or Zod refinements.
- Preserving the exported names of handwritten decoder functions when no non-API consumer needs them.
- Changing endpoint URLs, status codes, payloads, authorization, or product behaviour.

## Constraints and acceptance criteria

- Spring Boot remains at 4.1.1 and Java at 25.
- Node remains at 24.21.0 and TypeScript at 6.0.3.
- `./mvnw test` remains the repository-level verification command and must run frontend generation before lint, type checking, and frontend tests.
- The generated directory is machine-owned and must never contain handwritten code.
- At completion, no handwritten browser API response-body transport decoder remains. Runtime response validation must invoke generated schemas.
- Handwritten decoders may remain for browser-owned boundaries such as URL query parameters, `sessionStorage`, `window.__APP_CONFIG__`, and canvas/library adapters. When stored data is a persisted copy of an API response, it should reuse the generated schema before applying storage-specific policy.
- A frontend projection may reject data that cannot be represented safely by a specific view, but that check must be named as a projection or invariant and run after transport parsing. It must not masquerade as the API contract.
- Server-side business classifications are authoritative. In particular, the frontend must not redefine the organisation-health wide-span threshold or reject health data because independently computed totals disagree.

## Approaches considered

### Contract-first OpenAPI generating Java and TypeScript

Hand-author an OpenAPI file, then generate Spring interfaces/models and frontend artifacts from it. This makes the specification the literal source of truth, but it would force the current domain-oriented Java records and controllers behind generated server types. It also makes behavioral validation, generic import envelopes, response headers, and Spring Security integration more awkward without improving the product. The migration would be broader and less reversible than the contract problem requires.

### Code-first OpenAPI from Spring, then generated TypeScript and Zod (chosen)

Use Springdoc OpenAPI 3.x to derive the contract from the controller and DTO surface, supplementing inference only where Java cannot express the wire contract clearly. Check in a canonical OpenAPI snapshot, verify it against the running test application, and generate frontend artifacts from it. This preserves the backend as the implementation and contract authority, fits the existing Spring MVC architecture, and lets the frontend consume the exact same description.

Springdoc 3.x is the supported line for Spring Boot 4. The frontend generator will be `@hey-api/openapi-ts` with its TypeScript and Zod plugins because one generator can emit both static and runtime representations from the same input. Zod is used only at untrusted boundaries; local feature models remain ordinary TypeScript.

### JSON Schema for DTOs only

Generate JSON Schema from request/response records without describing operations. This would remove some duplicate field definitions but omit routes, status-specific bodies, content types, query/path parameters, multipart shapes, and headers such as ETag and idempotency keys. It would leave a second handwritten operation contract and therefore does not satisfy the source-of-truth goal.

## Authoritative contract and generated artifacts

The authority chain is:

1. Spring MVC controller signatures and browser-facing DTO records define operations and shapes.
2. Jakarta validation and narrowly applied OpenAPI annotations define transport constraints that Java types alone cannot express, such as UUID formats, integer bounds, nullable/optional distinctions, stable schema names, response statuses, media types, and protocol headers.
3. Springdoc emits the canonical OpenAPI document.
4. The committed OpenAPI snapshot is a derived build input for the frontend, not a hand-edited contract.
5. `@hey-api/openapi-ts` generates TypeScript transport types and Zod schemas into an ignored, machine-owned frontend directory.
6. Feature APIs parse untrusted JSON with the generated operation or component schema and then adapt the parsed value into any feature-owned view model.

The snapshot is committed so frontend-only development does not need a running JVM and so contract changes are reviewable. A backend contract test compares canonicalized live Springdoc output to the snapshot. Updating the contract is an explicit command that exports the live document and regenerates frontend artifacts; normal verification compares rather than silently rewriting tracked files.

The generated TypeScript directory is ignored and recreated deterministically by `npm run generate:api`. Frontend `dev`, `build`, `lint`, `typecheck`, `test`, and aggregate `verify` entry points must either generate once or depend on an aggregate script that does. This prevents a clean checkout from relying on stale local output.

## OpenAPI surface

All Spring MVC browser operations under `/api/**` are included. `/mcp`, OAuth/login/logout, error pages, static resources, and framework endpoints are excluded. `/app-config.js` remains outside the OpenAPI contract because it is executable JavaScript rather than a JSON API; its existing `window` boundary validation is frontend-owned.

The SVG chart export is documented as a binary/string response but does not need a Zod body schema. Multipart import uploads and the organisation JSON export are documented so their paths, media types, request parts, and response bodies live in the same operation catalogue even though their existing transport mechanics remain handwritten.

Every operation receives a stable, descriptive `operationId`. Browser DTO components receive stable schema names, especially nested records and the generic import-workflow envelopes whose inferred names would otherwise be unstable or collide. The schema distinguishes:

- absent properties from explicit `null`;
- arrays from page/envelope objects;
- integer counts from general numbers;
- UUID strings and constrained enums;
- request DTOs from response DTOs; and
- success bodies from reusable `ApiError` and import-protocol error bodies.

OpenAPI describes structural transport rules. It does not describe sums across collections, uniqueness across an entire response, reporting-tree parentage, whether a preview is logically confirmable, or why a manager appears in a server-classified attention list.

Production configuration disables the Springdoc endpoint. Contract export and verification enable it only in the contract-test profile, so this change does not add a production documentation surface.

## Frontend boundary design

The frontend keeps its feature-oriented layout and the existing request functions. A small shared adapter accepts a generated Zod schema and an `unknown` JSON value, returning the established nullable/result style without logging response contents. It centralizes safe parsing and avoids every feature inventing error handling, but it does not add validation beyond the generated schema.

Feature models fall into three categories:

1. **Transport aliases:** Types such as team, job role, profile, and organisation-health response can directly alias or select generated types.
2. **Presentation projections:** Org-chart graph data, options for pickers, and locally etagged workflow states are derived from parsed transport values. Projection functions may enforce requirements of the consumer, such as unique graph node identities, and their names/tests must make that ownership explicit.
3. **Frontend-owned state:** Form drafts, URL filters, pending-confirmation storage, navigation storage, branding defaults, and rendering-library data remain local types and validators.

The Zod schemas accept additional object properties according to normal OpenAPI object semantics and return the documented fields needed by the current client. The application must not use `.strict()` or generated equivalents unless the backend schema explicitly sets `additionalProperties: false` for a genuine protocol reason. Existing `exactKeys` checks are removed from API response handling.

Request bodies use generated TypeScript types where they correspond exactly to backend DTOs. Form state can remain a local type and be mapped to the generated request type at submission. This keeps UI concerns such as blank-string normalization outside the transport contract while allowing TypeScript to detect backend request changes.

## Invariants and business rules

Transport validation answers only: “Does this value have the documented wire shape?” It must not answer: “Did the server calculate the right business result?”

Organisation health therefore parses counts, positions, teams, and attention lists structurally but does not reject the response because:

- occupied plus vacant does not equal total positions;
- team counts do not add up to another aggregate;
- average values exceed maxima;
- root-candidate counts differ from another field;
- a manager in `wideManagerSpans` has ten or fewer reports; or
- an entry in `vacantManagers` is not independently classified as vacant.

The UI renders server classifications as supplied. If the product later needs to warn about inconsistent analytics, that becomes a separately named diagnostic with partial rendering, not a transport load failure.

For org-chart data, structural parsing is followed by a `buildPositionForest`/equivalent projection that protects G6 and the accessible hierarchy from duplicate IDs, duplicate occupants, cycles, or impossible parent relationships. A projection failure may retain the current chart error state because the view cannot safely represent the data, but tests and code must identify it as a graph-model failure rather than malformed JSON.

For import workflows, generated schemas validate envelopes, issues, rows, summaries, and receipts. Header-derived ETags remain combined with parsed bodies in the protocol adapter. Strong ETag and idempotency formats are described as reusable OpenAPI schemas so runtime validation also comes from generated code. Cross-field workflow rules, summary reconciliation, and confirmation eligibility are server-owned and no longer reject otherwise valid payloads. Frontend transition guards remain where they protect local asynchronous state rather than audit server calculations.

## Error and protocol handling

`ApiError` and the concrete user/organisation import error envelopes are reusable OpenAPI components. Feature APIs use their generated schemas before classifying known error codes. Unknown or extended error codes continue to fall back safely. Additive error fields are tolerated.

The existing request wrapper continues to classify HTTP 401 and 403 before feature parsing. Status-code decisions, ETag presence, optimistic concurrency, and idempotency remain explicit in feature/protocol adapters because they concern the HTTP exchange rather than a JSON object alone. Any runtime validation of documented header values uses generated component schemas, not duplicate regular expressions.

Malformed successful bodies continue to produce the feature's current safe failure/indeterminate outcome. Validation failures must not log whole payloads, because API responses may contain employee data.

## Testing and verification

The change is delivered in vertical, independently green stages while ending in a complete migration.

Backend contract coverage will:

- request the Springdoc document in a test application;
- assert the browser path catalogue excludes non-browser/framework routes;
- canonicalize and compare it with the committed snapshot;
- cover representative nullable, optional, enum, UUID, constrained-number, multipart, binary, generic-envelope, reusable-error, and header schemas; and
- provide an explicit export mode/command for intentional snapshot updates.

Frontend generation coverage will:

- generate from the committed snapshot on a clean checkout;
- compile generated types and schemas under the pinned TypeScript version;
- prove representative success and error payload schemas accept documented shapes and additive properties while rejecting missing/wrongly typed required fields; and
- ensure generation is deterministic.

Feature tests will migrate from testing handwritten field-by-field decoders to testing observable boundary behaviour:

- malformed structural payloads still produce safe load or mutation failures;
- additive response properties do not fail a screen;
- server-owned aggregate/classification changes do not fail organisation health or import screens;
- graph projection invariants still protect graph rendering;
- ETag and idempotency protocol failures keep their current indeterminate/stale outcomes; and
- request bodies remain assignable to generated request types.

A repository guard searches production frontend code for newly introduced API response decoders and exact-key transport checks. The guard is deliberately narrow: it allows parsing at browser-owned storage/URL/configuration boundaries and named presentation projections.

The final verification is `./mvnw test`. Focused backend and frontend commands run during development, but completion requires the entire Java and frontend suite.

## Delivery sequence

1. Add Springdoc in API-only mode, stable operation/schema metadata, the contract-test profile, canonical snapshot export, and snapshot drift verification.
2. Add the frontend generator, Zod, generated-directory lifecycle, shared parsing adapter, representative generation tests, and documentation.
3. Migrate session/CSRF and simple CRUD features (job roles, teams, positions, users, profile, setup), including generated request types and reusable generated errors.
4. Migrate organisation health, explicitly deleting aggregate and wide-span business-rule checks.
5. Migrate org-chart transport parsing and separate the graph/presentation invariant projection.
6. Migrate the shared import protocol plus user and organisation import payloads, errors, headers, and local adapters.
7. Remove obsolete handwritten transport types/decoders/tests, add the regression guard, reconcile documentation, and run the full suite.

Each stage keeps the application buildable. Temporary coexistence is allowed only while later stages still consume handwritten decoders; the final stage enforces the zero-handwritten-API-decoder acceptance criterion.

## Change safety and rollback

This is an internal build and frontend-boundary refactor with no database or wire-format migration. Commits should follow the delivery stages so a problematic feature migration can be reverted independently. The backend continues emitting the same payloads throughout.

The main risks are incomplete OpenAPI inference, generic/nullability differences, generated-name churn, and accidental weakening of a view-critical invariant. They are mitigated by snapshot review, stable annotations, representative schema tests, feature boundary tests, and keeping presentation projections explicit.

Rollback is code-only: revert the generator and feature migrations together to restore handwritten decoders. No persisted data or deployed API consumer requires migration.

## Documentation

The root README will document:

- the backend-to-OpenAPI-to-TypeScript/Zod authority chain;
- how to intentionally refresh the OpenAPI snapshot;
- how frontend generation runs in normal npm and Maven workflows;
- that generated files must not be edited; and
- where frontend-owned projection and storage validation belongs.

The design does not claim that OpenAPI proves backend business correctness. Backend service/controller tests continue to own that responsibility; OpenAPI owns the transport contract consumed by the browser.
