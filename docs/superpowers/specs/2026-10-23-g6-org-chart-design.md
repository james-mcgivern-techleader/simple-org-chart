# G6 Org Chart Design

## Intent

Replace the SVG and `foreignObject`-based `react-d3-tree` org chart with one AntV G6 Canvas diagram that can navigate a larger organisation forest without creating a DOM subtree for every visible employee. Preserve the existing organisation data contract, visual team identity, report expansion, loading and error states, and complete screen-reader hierarchy.

Success means that all roots are presented in one pannable and zoomable viewport, the initial view remains understandable on a large forest, and richer employee information is available on demand without paying its rendering cost on every node.

## Goals

- Flatten the validated recursive `/api/org-chart` response into G6 node and edge records in one pure transformation.
- Render all reporting roots in one graph and one viewport.
- Introduce one internal synthetic root so the tree layout treats the forest as a single hierarchy, while never rendering or exposing that root to users.
- Use native G6 Canvas shapes for employee nodes; do not use G6 HTML or React nodes.
- Initially show roots and their direct reports. Nodes below that depth remain in the graph data but start collapsed at their manager.
- At overview zoom, show a compact card containing the employee name and team colour.
- When a node is selected or the viewport crosses the detail zoom threshold, also show job role, email, and a report-state affordance for managers.
- Allow managers to expand and collapse their reports and recompute the visible layout without rebuilding the API model.
- Retain one visually hidden nested list containing the complete, uncollapsed forest for assistive technology.
- Retain response validation, readable foreground colours, loading, empty, malformed-response, request-error, navigation, and authorization behaviour.

## Non-goals

- Changing the `/api/org-chart` response or backend forest construction.
- Lazy or server-side subtree loading in this migration.
- Editing reporting lines by dragging nodes.
- Reusing MUI or arbitrary React components inside graph nodes.
- Introducing employee search, minimap, export, or overview controls beyond pan, zoom, selection, and report expansion.
- Claiming a particular maximum supported employee count without a representative performance benchmark.

## Constraints and important choices

- The frontend remains React 19, TypeScript, MUI, Vitest, and React Testing Library.
- Add an exact compatible AntV G6 5.x version as a pinned production dependency and remove `react-d3-tree`. Implement against that version's v5 API and do not use legacy v4 registration or viewport APIs.
- Use the G6 default Canvas renderer. WebGL is deferred because the requested cards need custom text and interaction, and Canvas removes the current SVG/DOM bottleneck without adding a renderer package.
- G6 is an imperative resource owned by a React effect. The component creates one graph per mounted viewport and destroys it during cleanup.
- The existing modified `DevDataSeeder.java` is unrelated user work and must not be changed or committed with this feature.
- The hidden accessible hierarchy remains the semantic source of truth. Canvas graphics are not duplicated into focusable pseudo-DOM controls.
- The graph viewport itself is a labelled region with concise keyboard-independent instructions. Node selection and expand/collapse are pointer interactions in this increment; the complete hierarchy remains available to screen readers.

## Approaches considered

### Native Canvas nodes with a synthetic root — selected

Flatten the forest, add a non-rendered synthetic root and synthetic edges, and use a custom G6 node built from Canvas shapes. Selection, zoom, and collapse state drive a small number of visual states.

This provides the intended scaling improvement, keeps every root in one layout, and permits level-of-detail rendering. It requires a small adapter around G6 and custom Canvas node code, but keeps graph-specific concerns outside route loading and validation.

### G6 React or HTML nodes

This would preserve the current employee-card JSX and make button semantics easy. It was rejected because it would recreate a DOM element tree for the graph and remove much of the performance benefit sought by the migration. G6 itself recommends native nodes for efficient rendering beyond roughly 2,000 nodes.

### Multiple disconnected components without a synthetic root

This would model the forest literally and rely on component packing. It was rejected for the first increment because tree-layout and collapse behaviour are simpler and more deterministic with one hidden parent. The adapter will keep the synthetic identifier private so component packing can replace it later without changing the API decoder.

## Design

### Module boundaries

`org-chart.tsx` continues to own request state, response decoding, page states, and accessible markup. Graph-specific model and view logic move into focused modules:

- `org-chart-model.ts` defines the validated employee type, flattened G6-facing node/edge data, the collision-safe synthetic root identifier, initial collapse policy, and pure model transformations.
- `org-chart-graph.tsx` owns the viewport ref, G6 lifecycle, custom Canvas employee node registration, layout configuration, zoom/selection/collapse event handling, and detail-state updates.
- `org-chart.tsx` renders one graph component for the complete forest and one visually hidden accessible forest.

The graph module accepts already validated roots. It does not fetch, decode API values, or mutate the domain model.

### Flattened graph model

Traversal produces exactly one employee node for every user and one reporting edge for every manager/report relationship. Every employee node carries the values required to draw it without consulting the recursive tree: `id`, `fullName`, `email`, nullable `jobRoleName`, effective `cardColour`, readable text colour, `hasReports`, and depth.

An internal synthetic node connects to every real root using internal synthetic edges. Its identifier is selected so it cannot collide silently with a real employee identifier. A reserved-identifier collision or duplicate real employee identifier is treated as invalid graph input because G6 identifiers must be unique. The synthetic node and edges participate in layout but use invisible styles and are excluded from selection and accessibility.

The initial collapse policy keeps depth-zero roots and depth-one direct reports visible. A real node at depth one is initially collapsed when it has reports, which hides depth two and below. Roots are not initially collapsed because their direct reports must remain visible.

### Layout and viewport

Use G6's top-to-bottom compact tree layout with fixed employee node dimensions and spacing comparable to the current chart. The synthetic root sits above the real roots but has zero visual size and transparent connecting edges. After the first non-zero viewport measurement and render, fit the visible graph to the viewport with padding and an upper zoom bound so small organisations are not enlarged excessively. Later resizes update the graph dimensions but preserve a viewport the user has already panned or zoomed.

Enable canvas drag, canvas zoom, click selection, and viewport-transform optimisation. Employee nodes are not draggable because positions express reporting structure rather than user-authored coordinates. Do not enable whole-node collapse/expand as the primary interaction: the custom report affordance owns that action and calls G6 collapse/expand APIs, preventing ordinary selection from changing report visibility.

### Level of detail

The compact state renders a rounded rectangle, team background colour, readable employee name, and a subtle selected outline when applicable. The detailed state additionally renders role and email plus a manager affordance showing whether reports are expanded.

All visible nodes enter the detailed state at or above one exported named zoom threshold. A selected node is detailed at any zoom. Crossing the threshold updates node state/styles without reconstructing the graph or re-fetching data. Selecting blank canvas clears selection. Node dimensions, layout gaps, zoom range, fit padding, maximum initial zoom, and text truncation are also exported named constants so threshold and boundary behaviour can be tested without magic values.

Register the custom Canvas node once at module scope under a stable application-specific type, making it safe under React Strict Mode, tests, and hot reload. Node clicks select the employee. A child-shape click listener on the report affordance stops propagation and expands or collapses that manager; ordinary node selection must not accidentally change report visibility.

### Accessibility

The visual graph is one `role="region"` labelled `Organisation reporting forest`. Instructions explain drag, zoom, selection, and report expansion without suggesting that Canvas content is keyboard-readable.

Alongside it, a single visually hidden `<ul aria-label="Organisation reporting hierarchy">` contains every root and recursively contains all reports, including branches visually collapsed on initial load. Each item includes name, optional role, and email, preserving the current semantic content and ordering.

### Failure and lifecycle behaviour

API validation failures continue to produce the existing route error state before G6 is created. If graph construction or rendering rejects, the visual region reports a chart-rendering failure while the route remains mounted; implementation should surface this through a callback to the route rather than throwing from an effect.

The graph is destroyed on unmount and before replacement. Resize observation coalesces bursts, updates the graph size, and refits only on the first usable measurement before user viewport interaction; it must not create duplicate graph instances or listeners. A graph-instance generation token guards render, collapse/expand, state, and fit operations so asynchronous completion or rejection cannot update a destroyed graph. Cleanup disconnects the observer and graph listeners before calling synchronous `destroy()`.

## Testing

Pure model tests cover flattening multiple roots, reporting edges, synthetic relationships, derived colours, initial depth collapse, empty forests, and identifier collision.

Graph component tests replace G6 with a narrow fake at the external boundary. They assert the configuration and observable lifecycle: one graph receives every root, Canvas-native node configuration is used, initial collapse is applied, detail state follows zoom or selection, manager expansion delegates correctly, resize updates the graph without erasing user navigation, and destroy runs on cleanup. Constructor failure, rejected render, late post-destroy completion, listener/observer cleanup, and direct interaction calls are covered. The fake tests our adapter calls and callbacks rather than G6 layout internals.

Route tests continue to cover request count, validation, loading, empty and error states, complete accessible content, and a single labelled visual region. Styling assertions that currently inspect `foreignObject` DOM are replaced by pure model/node-style assertions.

Final verification runs frontend lint, typecheck, unit tests, and production build. A manual browser smoke check is desirable if the local authentication environment is available, but automated verification does not depend on it.

## Risks and mitigations

- **G6 API or jsdom incompatibility:** isolate G6 behind one component and mock only that package in component tests; verify a production Vite build.
- **Synthetic-root layout artefact:** keep its dimensions and edges invisible and assert that user-facing node/edge records exclude its semantics.
- **Canvas text crowding:** use fixed node dimensions, truncation, and level-of-detail copy rather than variable HTML measurement.
- **Large layout cost remains:** initial collapse reduces visible work, but all API records still arrive and are transformed. Representative benchmarking and lazy subtree loading are follow-up work if organisation size warrants them.
- **Accessibility regression:** maintain the full nested semantic list independently of visual collapse and retain exact-content tests.

## Rollback

The migration is confined to the frontend dependency and org-chart route modules. Reverting the feature restores `react-d3-tree`; the backend API and domain model remain unchanged.

## Current disposition

G6 Canvas rendering remains current. The risk statement that every default-chart record still arrived at once was later addressed by the [Progressive Org Chart Loading plan](../plans/2026-10-24-progressive-org-chart-loading.md): the default payload is shallow and deeper reports load on first expansion. Focused views and the explicit full-organisation views still load the depth required by their contracts. Representative benchmarking and further scale work remain conditional on measured organisation size and render performance.
