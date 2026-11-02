# Empty User Import Transition Boundary Design

## Intent

Close the remaining request-boundary gap on the two new user-import transition endpoints. A non-empty,
URL-encoded request with unknown content length must not become indistinguishable from an empty request after
Spring Security resolves a CSRF form parameter and consumes the servlet input stream.

The affected endpoints are:

- `POST /api/user-import-drafts/{draftId}/previews`
- `POST /api/user-import-previews/{previewId}/drafts`

The existing confirmation endpoint has the same empty-body contract and already avoids this failure mode by
accepting CSRF only through its request header:

- `POST /api/user-import-previews/{previewId}/confirmation`

## Goals

- Require all three empty-body user-import operations to resolve CSRF only from the configured CSRF header.
- Reject every detectable non-empty body before invoking a transition or confirmation service.
- Preserve the existing `400 INVALID_REQUEST` response messages and exact workflow state on rejection.
- Preserve ordinary SPA CSRF behaviour for every endpoint outside this three-route boundary.
- Keep route matching in one package-level definition so CSRF handling and body validation cannot drift apart.

## Non-goals

- Do not change ETag, idempotency, authorization, audit, or workflow-transition semantics.
- Do not add general request-body caching or make servlet request bodies replayable.
- Do not change CSRF handling for other application endpoints.
- Do not infer historical content from a stream that another component has already consumed.

## Constraints and invariants

- The browser client already supports `X-XSRF-TOKEN`; an empty-body operation cannot consistently carry a CSRF
  form parameter in its body.
- Unknown-length and chunked bodies must be inspected while their input stream is still unread.
- Multipart bodies must remain detectable after servlet multipart parsing.
- Invalid bodies must not invoke application services or mutate `UserImportWorkflowSession`.
- Confirmation-specific failure auditing remains enabled only for the confirmation route.

## Approaches considered

### Selected: header-only CSRF for every empty-body user-import route

Introduce a package-private route definition that owns each path matcher, invalid-body message, and confirmation
audit flag. Both the CSRF request handler and boundary filter consume this definition. For a matching route, the
CSRF handler reads only the token header; it never calls `getParameter`. The boundary filter can therefore inspect
known-length, unknown-length, URL-encoded, and multipart bodies without an earlier CSRF lookup draining the stream.

This is the smallest change that fixes the cause rather than attempting to reconstruct consumed input. Rename the
CSRF handler from its confirmation-specific name to reflect the widened responsibility.

### Rejected: move body validation before CSRF

Running the boundary filter earlier would expose the raw stream, but it would also change authentication,
authorization, CSRF, and error-ordering behaviour. The filter currently relies on an established security context
and role check, so this has a wider security impact than the defect requires.

### Rejected: cache and replay request bodies

A replayable wrapper would let multiple components read a body, but adds buffering limits, memory and denial-of-
service considerations, servlet edge cases, and unnecessary machinery for operations whose only valid body is an
empty one.

## Design

Create `UserImportEmptyBodyRoute` in the user-import package. It contains the three POST path matchers and exposes:

- `static UserImportEmptyBodyRoute match(HttpServletRequest request)`
- `String invalidBodyMessage()`
- `boolean audited()`

Rename `UserImportConfirmationCsrfTokenRequestHandler` to `UserImportEmptyBodyCsrfTokenRequestHandler`. Its token
resolution behaviour becomes:

1. If `UserImportEmptyBodyRoute.match(request)` is non-null, return only the configured CSRF header value.
2. Otherwise preserve the existing SPA behaviour: accept a plain header token, then a plain form parameter, then
   delegate to XOR token resolution.

Update `UserImportConfirmationBoundaryFilter` to use the shared route definition and remove its private route enum.
Keep the filter name because it still owns confirmation auditing as well as body enforcement; renaming the filter is
optional churn and is not required by the fix. Keep controller-level empty-body checks as defence in depth.

## Failure behaviour and compatibility

A matching route with a valid CSRF cookie/token header and a non-empty body reaches the boundary filter with its body
intact and returns its existing `400 INVALID_REQUEST` envelope. A matching route with a CSRF token supplied only as a
form parameter fails CSRF validation instead of treating the parameter body as empty. This is an intentional contract
clarification: these operations require both an empty body and header-carried CSRF.

Requests to all other endpoints retain their current header/form/XOR CSRF resolution. No persistence, schema, public
response, or dependency changes are required, and rollback is a single code commit.

## Verification

Use test-driven development to add a regression that reproduces the exact combined failure before changing production
code: unknown content length, `application/x-www-form-urlencoded`, a non-empty stream, and a valid form-parameter CSRF
token. Before the fix this parameter lookup consumes the stream and lets the transition service run. After the fix the
same request must fail CSRF validation without invoking a service or changing workflow state.

Add the complementary valid-header case for both transition routes and assert:

- `400 INVALID_REQUEST` with the route-specific message;
- the corresponding transition service is never called;
- the serialized workflow state is byte-for-byte unchanged.

Add focused CSRF-handler coverage proving that all three empty-body routes avoid parameter lookup while an unrelated
POST retains form-parameter support. Preserve existing known-length, multipart, unknown-length, authorization, ETag,
and confirmation-boundary tests. Finish with the complete Maven test suite and `git diff --check`.
