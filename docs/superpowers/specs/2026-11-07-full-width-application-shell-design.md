# Full-width application shell design

## Intent

Make the authenticated application menu feel like a modern web app: use the full window width for the app bar, keep the header controls together on one row, preserve navigation space by collapsing the wordmark when necessary, and group personal actions under the signed-in user's name. Keep the page body in its current centred, single-column layout.

## Goals

- Remove the header's `lg` maximum width while retaining responsive edge padding.
- Place the brand, primary navigation, role badges, and account trigger on one non-wrapping header row.
- Show the logo and “Simple Org Chart” when space permits, then hide only the site name when the header becomes constrained.
- Remove Profile from primary navigation.
- Make the username an accessible menu trigger containing Profile and the CSRF-protected Log out action.
- Preserve current-path styling, administrator-only navigation, and authenticated logout behavior.
- Preserve the main page body's existing centred `lg` container and vertical spacing unchanged.

## Non-goals and anti-goals

- Do not redesign page content, navigation labels, branding, authentication, or authorization.
- Do not make page content full width; the full-width treatment applies only to the app-bar menu.
- Do not replace the primary navigation with a hamburger menu in this change.
- Do not allow the header controls to wrap onto a second row; very narrow windows may horizontally scroll the navigation area as a final safeguard.

## Constraints

- Continue using the existing React, React Router, and MUI components and theme.
- The account menu must work with keyboard navigation, restore focus when closed, and expose clear accessible names.
- Logout must remain a POST containing the existing CSRF parameter and token.

## Approaches considered

1. **Breakpoint-based collapse.** Hide the site name at a fixed viewport breakpoint. This is simple but guesses when the header is out of room and becomes brittle as navigation changes.
2. **Container-aware collapse (selected).** Make the header row an inline-size container and use a container query to hide the site name only when that row is constrained. This matches the requested behavior and adapts to future navigation changes. Horizontal overflow remains a last-resort safeguard for the primary navigation.

## Proposed behavior

The app bar will contain one full-width toolbar with modest responsive horizontal padding. The brand stays at the left, primary navigation consumes the flexible middle area, and role badges plus a username button stay at the right. The wordmark participates in a container query and disappears below the shell's tested constraint threshold while its logo remains linked to Home. Below the app bar, the main page content remains inside the existing centred `lg` container with its current responsive vertical padding.

Selecting the username opens a MUI menu anchored to it. “Profile” navigates to `/profile`; “Log out” submits the current POST form with its CSRF field. Closing the menu by selection, Escape, or clicking elsewhere follows MUI's standard accessible behavior.

Tests will cover the revised navigation destinations, account-menu opening and actions, logout form contract, and the CSS contract for a full-width single-row container-aware menu with an unchanged centred page body.
