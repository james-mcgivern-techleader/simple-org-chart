# Frontend Feature Architecture Refactor Design

## Intent

Refactor the frontend so route modules are small application entry points rather than the primary home of API contracts, asynchronous workflows, domain transformations, and large component trees. Preserve the current product behaviour, visual design, backend contracts, authentication model, accessibility, and client-only deployment architecture.

Success means a developer can locate each feature's types, response validation, API operations, stateful workflows, components, and tests together; route modules primarily compose feature pages; and future changes to users, teams, job roles, profiles, or the org chart do not require duplicating API and lifecycle logic across route files.

## Goals

- Organise frontend code into cohesive feature directories with explicit ownership.
- Keep route modules focused on route integration and page composition.
- Centralise each backend resource's TypeScript types and runtime response decoders.
- Place API calls behind typed feature functions that accept the authenticated request function as an explicit dependency.
- Extract repeated or complex asynchronous workflows into focused React hooks.
- Separate large presentational areas and dialogs from page orchestration where doing so creates a meaningful responsibility boundary.
- Move existing non-route modules out of `app/routes` without changing their behaviour.
- Preserve the existing behavioural test coverage and add focused tests at the newly created boundaries.
- Keep every intermediate change working, reviewable, and straightforward to revert.

## Non-goals

- Changing any backend endpoint, payload, validation rule, authorization rule, or error contract.
- Changing the product's visual design, copy, navigation, accessibility semantics, or user-visible behaviour.
- Introducing Redux, Zustand, React Query, or another state-management or server-state dependency.
- Migrating route data or mutations to React Router loaders and actions.
- Adding cross-route caching, optimistic updates, offline support, or background synchronization.
- Building a generic repository framework, generic CRUD framework, global `types` directory, or speculative design system.
- Rewriting existing tests solely to enforce a preferred internal implementation.
- Refactoring the Spring Boot backend or Maven frontend integration.

## Constraints

- Retain React 19, TypeScript, React Router 7 Framework Mode with `ssr: false`, Material UI 9, Vitest, and React Testing Library.
- Retain `SessionProvider` as the owner of authentication state, CSRF state, and authorization-response handling.
- Retain `useSession().request` as the application request boundary used by feature hooks and commands.
- Keep transient view state such as open dialogs, drafts, filters, sorting, and selection local to the feature component that owns it.
- Treat all API JSON as untrusted and validate it at the feature boundary before exposing typed values to components.
- Preserve the current fail-closed and safe-error behaviour; do not expose raw response or exception details.
- Preserve current request concurrency and unmount safety. New hooks must either abort their own requests or prevent stale completions from updating state.
- Do not add a production or development dependency for this refactor.
- Use the Maven-managed Node 24.21.0 toolchain for authoritative verification.

## Approaches considered

### Typed feature APIs and focused React hooks — selected

Create vertical feature directories containing resource models, decoders, API functions, hooks, components, and tests. Feature API functions accept the authenticated request function explicitly. Hooks own reusable remote-state workflows, while pages retain local UI state and compose focused components.

This directly addresses the current coupling while preserving the established session and CSRF boundary. It supports an incremental, behaviour-preserving refactor and does not introduce a new dependency or force unrelated routing changes.

### React Router loaders and actions

Move initial reads and form mutations into route-module loaders and actions, using router revalidation and pending/error state.

This would make route data dependencies explicit and reduce component effects, but loaders and actions cannot directly use `useSession()`. The request and CSRF architecture, route tests, and form submission patterns would all need to change at the same time. It was rejected for this refactor because it combines decomposition with a second architectural migration and does not replace interactive hooks such as manager search.

### Central client store such as Redux

Move resource and UI state into a shared store with actions, reducers, and selectors.

This would provide a uniform state mechanism, but the application does not have complex client-owned state shared across distant features. Most current data is server-owned or local transient UI state. It was rejected because it adds ceremony without fixing feature ownership and component boundaries.

## Design

### Ownership and directory structure

Organise code by feature rather than by broad technical category:

```text
frontend/app/
  auth/
    session.ts
    session-context.tsx
    ...
  components/
    app-shell.tsx
    admin-only.tsx
    page-header.tsx
  features/
    users/
      api.ts
      model.ts
      use-users.ts
      user-dialog.tsx
      users-table.tsx
      users-page.tsx
      manager-search.ts
      use-manager-search.ts
      manager-picker.tsx
      *.test.ts(x)
    teams/
      api.ts
      model.ts
      use-teams.ts
      team-dialog.tsx
      team-picker.tsx
      teams-page.tsx
      *.test.ts(x)
    job-roles/
      api.ts
      model.ts
      use-job-roles.ts
      job-role-dialog.tsx
      job-role-picker.tsx
      job-roles-page.tsx
      *.test.ts(x)
    profile/
      api.ts
      model.ts
      use-profile.ts
      profile-page.tsx
      *.test.ts(x)
    org-chart/
      api.ts
      model.ts
      graph.tsx
      graph-node.ts
      org-chart-page.tsx
      *.test.ts(x)
  routes/
    home.tsx
    users.tsx
    teams.tsx
    job-roles.tsx
    profile.tsx
    org-chart.tsx
    not-found.tsx
```

The exact file split remains proportional to each feature. Small modules are not split merely to reduce line count. A component or hook is extracted when it owns a distinct responsibility, is independently testable, or substantially reduces the page's cognitive load.

Route files retain the default export React Router expects and render the corresponding feature page. They do not own resource decoders, API paths, mutation payload construction, or complex interaction state.

### Request interface

Export a named `ApiRequest` function type alongside `ApiRequestResult` from `auth/session.ts`. Feature API functions depend on this narrow type rather than importing React context or calling global `fetch` directly.

For example, the users feature owns operations equivalent to:

- listing users;
- reading a user for manager resolution;
- searching manager candidates;
- creating a user; and
- updating a user.

Teams, job roles, profile, and org chart own their corresponding operations. Each operation validates successful JSON before returning domain values. HTTP status interpretation that is specific to a feature, such as `JOB_ROLE_IN_USE`, remains inside that feature's API boundary. Session-wide interpretation of `401` and `403` remains in `SessionProvider`.

API modules return explicit success/failure results suitable for their feature rather than throwing for expected HTTP, decoding, or domain failures. Hooks translate transport failures into the existing safe UI states. Unexpected rejected promises are caught at the hook or command boundary without exposing their details.

### Models and runtime decoding

Each backend resource has one canonical frontend model and decoder in its owning feature. Shared consumers import the narrow type they need from that feature instead of redeclaring it.

- `users/model.ts` owns the editable user, user draft/input, manager-search option, and their decoders.
- `teams/model.ts` owns `Team`, the lightweight `TeamOption` projection, colour validation, and decoders.
- `job-roles/model.ts` owns `JobRole`, `JobRoleOption`, and decoders.
- `profile/model.ts` owns the authenticated user's editable profile shape while reusing shared role and catalogue types.
- `org-chart/model.ts` owns the recursive validated tree and existing pure graph transformation types and functions.

Decoders remain atomic: one invalid item invalidates the response rather than leaking partially trusted data. Feature-specific projections may deliberately expose fewer fields, but they are derived from the canonical decoded value or validated by an explicitly named narrow decoder.

There will be no global `types.ts` or `models` directory. Types remain next to the feature that owns their meaning.

### Hooks and remote-state workflows

Hooks receive or obtain `request` through `useSession()` and expose discriminated state plus feature operations. They do not render UI.

- `useUsers` owns list loading and applying successful create/update results to the loaded list.
- `useTeams` owns team loading and applying successful create/update results.
- `useJobRoles` owns job-role loading and applying successful create/update/delete results, including the in-use failure.
- `useProfile` owns profile loading and saving; successful save continues to refresh the session display name.
- `useOrgChart` owns loading and validating the complete forest.
- `useManagerSearch` owns initial manager resolution, seeded search, cancellation, stale-result protection, retry, and its local cache.

Catalogue hooks may be called by both profile and users pages. This design does not add a global cache, so separate mounted pages may fetch the same catalogue independently, matching current behaviour. Where a page needs users, teams, and job roles, the hooks start independently so one slow request does not block the others.

Hooks abort in-flight work on unmount when the underlying request supports `AbortSignal`, and ignore abort failures. Generation checks remain where multiple requests can overlap and an older completion must not win.

### Page and component responsibilities

Feature pages compose data hooks and present page-level loading, empty, error, and authorization states. Local page state owns filters, sorting, open-dialog identity, and drafts where those values have no meaning outside the mounted feature.

The users feature is split along existing behavioural boundaries:

- `UsersPage` coordinates catalogue/user hooks, admin access, filtering/sorting state, and dialog selection.
- `UsersTable` renders search controls, sort controls, resolved catalogue labels, empty search results, and edit affordances.
- `UserDialog` owns create/edit form rendering and transient draft updates, while delegating persistence through a typed callback.
- `ManagerPicker` renders the autocomplete and delegates asynchronous manager behaviour to `useManagerSearch`.

Teams and job roles receive dedicated dialog components because each dialog has independent validation and mutation states. Their pages keep catalogue/table composition. Profile remains one cohesive form page but delegates all remote work to `useProfile` and imports shared picker components from the owning catalogue features.

The existing org-chart model, graph, custom node, and graph contract tests move together into the org-chart feature. The page retains visual failure handling and the complete accessible hierarchy, while its data request and decoder move to the feature API/hook boundary.

`AdminOnly` centralises the repeated authenticated-admin check and existing access-denied presentation for users, teams, and job roles. It is a user-interface guard only; backend authorization remains authoritative. `PageHeader` centralises the repeated back link, title, description, and optional primary action only if the extracted usages remain structurally identical; feature-specific content is not forced into it.

### State ownership

State follows the narrowest useful owner:

- Session, CSRF, and global access-denied state remain in `SessionProvider`.
- Remote feature state and commands live in feature hooks.
- Manager-resolution and search state live in `useManagerSearch`.
- Form drafts, open/closed dialogs, filters, sorting, graph selection, and graph viewport state remain local to their owning page or component.
- Pure sorting, filtering, validation, colour, and graph transformations remain ordinary functions rather than hook or context state.

No feature imports another feature's hook merely to mutate its internal state. Cross-feature reuse occurs through public types, API-independent components, or explicit callbacks.

### Error and concurrency behaviour

All current loading, empty, malformed-response, failed-request, save-error, delete-error, unresolved-reference, anonymous-session, and access-denied presentations remain unchanged.

Mutations remain pessimistic: local lists update only after a successful, decoded server response. Dialogs remain open on failure and retain the user's draft. Repeated submission remains disabled while a mutation is in flight. Existing manager-search cache and raw three-character seed semantics remain unchanged.

Feature hooks prevent state updates after unmount. Search and manager resolution continue to ensure a late response cannot overwrite a newer query or cleared selection. The org-chart imperative graph lifecycle retains its existing generation and cleanup protection.

## Testing strategy

Tests move with the code they exercise, preserving observable behaviour rather than old file boundaries.

- Model/API tests cover valid and malformed JSON, exact request paths and methods, request payloads, feature-specific error interpretation, and atomic decoding.
- Hook tests cover loading, success, failure, unmount cleanup, overlapping requests where applicable, mutation state, and list reconciliation.
- Component tests cover the same accessible user interactions and visible states as today through public props and callbacks.
- Thin route tests verify that each route renders the correct feature page and retains its expected route export; detailed feature behaviour belongs with the feature tests.
- The graph model, graph adapter, G6 contract, accessibility, and lifecycle tests move without weakening their current assertions.
- Authentication/session tests remain in `auth` and continue to cover CSRF, same-origin handling, `401`, and `403` behaviour.

Test-first extraction should establish the new public boundary before moving implementation. Where an existing test already proves the behaviour through a public interface, move or adapt it rather than duplicating it. Avoid tests that assert hook call sequences or internal component structure.

Authoritative verification runs, in order:

1. focused tests for the feature being changed;
2. `npm run lint`;
3. `npm run typecheck`;
4. `npm run test`;
5. `npm run build`;

The final four commands use the Maven-managed Node 24.21.0 runtime or the Maven lifecycle.

## Delivery sequence

The refactor proceeds as independently reviewable vertical increments:

1. Establish the shared request type and catalogue feature models/APIs.
2. Refactor teams, including its page hook, dialog, and route adapter.
3. Refactor job roles, including deletion error interpretation.
4. Extract manager search and refactor users into API, hook, table, dialog, picker, and thin route.
5. Refactor profile to consume the catalogue features and its own API/hook.
6. Move and isolate the org-chart feature without changing graph behaviour.
7. Introduce only the shared admin/page components justified by the extracted pages, then run full verification and remove obsolete route-local modules.

Each increment preserves the existing route and can be committed or reverted independently. Temporary compatibility re-exports are allowed only when they let tests and consumers migrate safely within an increment; they are removed before final verification.

## Risks and mitigations

- **A structural move accidentally changes behaviour:** preserve the current observable tests, extract one feature at a time, and compare exact loading, failure, and mutation states.
- **Canonical models become broader than consumers need:** expose intentional projections such as `TeamOption` and `JobRoleOption` rather than making UI components depend on irrelevant fields.
- **Hooks become a new monolith:** keep transport/decoding in API modules, pure transformations in models, and rendering in components; hooks coordinate those pieces only.
- **Generic abstractions hide feature differences:** share only stable, repeated UI or request types. Keep feature-specific error and mutation behaviour in the owning feature.
- **Request races regress during extraction:** retain abort controllers and generation checks, and pin overlapping-request and unmount behaviour with tests.
- **Moving tests weakens coverage:** preserve each current behaviour assertion and add boundary tests before deleting the old test location.
- **Large change sets become difficult to review:** deliver vertical feature increments and avoid repository-wide mechanical moves in a single commit.

## Rollback

No backend contract, database state, dependency, or deployment format changes. Each feature increment can be reverted to its previous route-local implementation independently. Because mutations remain pessimistic and API-compatible, rollback does not require data migration or cache invalidation.

## Decisions left to the implementer

- Exact internal names for private state types and small pure helpers.
- Whether a page-level hook returns one object or a tuple, provided its public state remains discriminated and tests remain readable.
- Whether a component test remains in one file or is split by behaviour after extraction.
- Whether `PageHeader` is introduced, based on whether the final three usages remain genuinely identical after feature extraction.

