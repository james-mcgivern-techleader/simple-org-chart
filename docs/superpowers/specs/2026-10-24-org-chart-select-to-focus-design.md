# Org Chart Select-to-Focus Design

## Intent

Make org-chart search feel immediate: selecting a user or team from autocomplete should focus the chart without requiring a second click.

## Goals

- Commit the selected user or team as soon as a real autocomplete option is chosen.
- Remove the separate Search button and form-submit behavior.
- Preserve URL-addressable focus, focused-chart reloads, browser history, and loading/error behavior.
- Do not commit free-text edits, clearing, mode changes, or disabled controls.

## Non-goals

- Change autocomplete query, validation, filtering, or result display behavior.
- Change focused-chart API endpoints or URL parameter names.
- Add dependencies or redesign the search controls.

## Approach

`OrgChartSearch` will continue to report controlled value changes, and will also invoke its existing `onSearch` callback when an autocomplete emits a non-null option. Null changes only clear the controlled value. The Search button, form wrapper, submit handler, and explicit Enter-to-submit handler will be removed; keyboard option selection will follow the same autocomplete change path as pointer selection.

An effect in `OrgChartPage` was rejected because hydration of an existing focused URL also changes controlled selection state and could accidentally navigate or reload. Keeping the commit at the user-interaction boundary avoids that ambiguity.

## Constraints

- Preserve the existing `OrgChartSearchSelection` discriminated union and `onSearch` navigation callback.
- Selecting one option must issue one navigation/focused-chart request.
- Existing unrelated working-tree changes in org-chart graph and team-key files must remain intact.
