# Data Section Landing Page Design

## Intent

Make **Data** a clear administrator-only entry point for organisation imports and exports. Opening the Data navigation tab should show two large choices rather than immediately opening the JSON workflow: CSV for people imports, and JSON for whole-organisation import/export.

## Goals

- Serve a new Data landing page at `/organisation-data` with two prominent, responsive link cards.
- Route CSV import through `/organisation-data/csv` and the existing JSON import/export workflow through `/organisation-data/json`.
- Keep the Data navigation item selected throughout the landing, CSV, and JSON pages.
- Remove the CSV import action from Manage Users.
- Make import-page back links return to the Data landing page.
- Update other in-app links and documentation that still point at the old import URLs.

## Non-goals and anti-goals

- Do not change either import workflow, its persistence, validation, recovery, or authorization rules.
- Do not remove JSON export; the JSON choice continues to open the existing combined export/import page.
- Do not add a new dependency or introduce a general-purpose card abstraction for two uses.
- Do not leave working links to the superseded `/users/import` route.

## Constraints

- All three Data routes remain administrator-only.
- The cards must be keyboard-accessible links with clear headings and descriptions, and must stack cleanly on narrow screens.
- Existing uncommitted work in the application shell and homepage must be preserved and integrated rather than overwritten.

## Approaches considered

1. **Cohesive Data route hierarchy — selected.** Use `/organisation-data`, `/organisation-data/csv`, and `/organisation-data/json`. This makes navigation state and browser URLs match the new information architecture, at the cost of updating existing links and tests.
2. **Preserve the CSV route.** Keep `/users/import` and teach Data navigation to treat it as active. This changes fewer files but leaves the CSV workflow structurally under People despite removing its People-page entry point.

The cohesive hierarchy was selected because Data is now the intended home for both workflows.

## Implementation shape

- Add a small `OrganisationDataHomePage` feature containing two large Material UI link cards.
- Change the existing `/organisation-data` route module to render that landing page behind `AdminOnly`.
- Add dedicated administrator-only CSV and JSON route modules that render the existing workflow components.
- Update the route table, page headers, homepage CSV link, README route references, and focused route/component tests.
- Add landing-page tests covering both destinations, semantic links, administrator protection, responsive presentation intent, and removal of the Manage Users entry point.

## Verification

Run focused Vitest coverage for routes, the Data landing page, both workflows, Manage Users, the app shell, and homepage. Then run the frontend lint, typecheck, and full test suite.
