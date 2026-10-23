# Logged-in Home Launchpad Design

## Intent

Turn the authenticated home page from a marketing-style hero into a friendly, task-oriented launchpad. A signed-in user should be able to recognise the available destinations immediately and reach them with one large, accessible target.

## Goals

- Remove the descriptive right-hand panel.
- Replace the small action buttons with generous destination cards.
- Make the org chart the visually primary destination.
- Make profile editing a first-class home-page destination.
- Preserve the existing role-based visibility of administration features.
- Keep the page clear and usable on narrow screens.

## Non-goals and anti-goals

- Do not add dashboards, activity feeds, metrics, or new backend behaviour.
- Do not change route paths, permissions, session handling, or logout behaviour.
- Do not expose admin destinations to non-admin users.
- Avoid making the page feel like either a public marketing page or a dense control panel.

## Chosen design

The page uses a single-column introduction followed by a responsive launchpad:

1. A personalised eyebrow: `Welcome back, {first name}`.
2. Heading: `What would you like to do?`.
3. A short sentence describing the available tasks.
4. Two large core cards, in this order:
   - `View org chart` — visually primary, linking to `/org-chart`.
   - `Edit my profile` — linking to `/profile`.
5. For administrators only, an `Administration` label followed by three secondary cards:
   - `Manage people` — `/users`.
   - `Manage teams` — `/teams`.
   - `Manage job roles` — `/job-roles`.

The two core cards form a two-column row on wider screens. The three admin cards form a lighter three-column row beneath it. All cards stack in the same reading order on narrow screens.

The application header no longer contains the `Profile` link. It retains the product identity, signed-in user's name, role chips, CSRF-protected logout action, and existing responsive wrapping behaviour.

## Approaches considered

### A. Friendly launchpad — selected

Large, scannable destination cards make the home page useful to both regular users and administrators. It gives the org chart clear priority while allowing the page to grow without becoming dense.

### B. Org chart spotlight

A large editorial feature panel would make the org chart dominant, with smaller management actions below. This was not selected because it gives profile editing and administration less consistent interaction targets.

### C. Role-based workspace

Separate everyday and administrative zones would make permissions explicit. This was not selected because the result feels more utilitarian and visually heavier than the desired friendly landing page.

## Implementation constraints

- Build with the existing React, React Router, and Material UI stack.
- Keep role checks driven by the authenticated session already used by `HomeRoute`.
- Use semantic links and headings, visible keyboard focus, and card contrast that meets the existing theme's accessibility expectations.
- Update focused home-route and app-shell tests to cover destinations, ordering/visibility, and removal of the header Profile link.
- Prefer existing theme tokens and lightweight MUI icons or simple geometric treatments; do not add a new UI dependency for decoration.

## Builder discretion

Exact icon choices, spacing values, hover/focus treatment, and breakpoint values may be adjusted during implementation while preserving the approved hierarchy, copy, order, and role behaviour.
