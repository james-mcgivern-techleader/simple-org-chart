# Show Full Org Design

## Intent

Let someone replace any currently displayed org-chart view with the complete, fully expanded organisation using the existing `GET /api/org-chart` endpoint.

## Goals

- Place a small “Show full org” link immediately below the org-chart viewport, right-aligned on the same row as the team colour key when that key is visible.
- Show the link for default, focused-user, and focused-team charts.
- On selection, clear user/team focus while preserving unrelated URL parameters, fetch the complete org chart, and render every node expanded.
- Hide the link once the full organisation is displayed.
- Retain the existing loading, stale-response protection, request cancellation, and error presentation.

## Non-goals and anti-goals

- Do not change backend endpoints or payloads.
- Do not address full-org payload or rendering performance in this change.
- Do not duplicate request-state or race-handling logic in the page component.
- Do not alter unrelated working-tree changes.

## Constraints

- Reuse the existing authenticated request layer and `GET /api/org-chart` endpoint.
- Preserve unrelated query parameters and the current search mode when clearing focus.
- Keep the link aligned to the right even when there is no team key.

## Approaches

1. **Selected — extend the existing org-chart loading flow.** Represent the complete organisation as an explicit load mode handled by the existing hook, then render the graph with `initialExpansion="all"`. This keeps cancellation, stale-response handling, loading, and errors in one place.
2. **Rejected — fetch directly from the page click handler.** This would introduce a second loading state and duplicate concurrency and error handling.

## Design

The frontend API layer will expose a loader for `GET /api/org-chart` using the existing full-forest decoder. The org-chart hook will accept an explicit full-org mode alongside the current focus and reload inputs and will select that loader when requested. The page will derive full-org mode from a dedicated query parameter, allowing browser history and reloads to preserve the view. Selecting “Show full org” will remove `userId` and `teamId`, retain unrelated parameters, set the full-org parameter, and preserve the current user/team search mode in navigation state.

The graph will receive `initialExpansion="all"` for the full-org view. Beneath the viewport, a flex row will place the team key on the left when teams exist and the link on the right. The link will not be rendered while already showing the complete organisation.

## Verification

- API tests prove the complete loader uses `GET /api/org-chart` and safely handles invalid responses.
- Hook tests prove full-org mode selects the complete endpoint and ignores stale requests.
- Page tests prove link placement semantics, navigation/query preservation, full endpoint usage, all-node expansion, focused-view clearing, and link hiding after activation.
- Run focused frontend tests, then the complete frontend verification command.
