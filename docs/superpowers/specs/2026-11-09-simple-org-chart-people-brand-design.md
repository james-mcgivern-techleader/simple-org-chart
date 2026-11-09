# Simple Org Chart People Brand Design

## Intent

Replace the default abstract two-tile branding with a friendly, human symbol that communicates both people and organisational structure. The product title remains a separate typographic element; the mark itself contains no text.

## Goals

- Use one recognisable connected-trio concept for the default toolbar logo and favicon.
- Show three rounded, faceless people: one above and two below, connected by a simple branching structure.
- Feel approachable and human while remaining orderly enough for a workplace product.
- Remain clear at the toolbar's 28 px display size and at 16–32 px favicon sizes.
- Use the existing deep navy `#17213B`, brand blue `#3157D5`, and white negative space.

## Non-goals and anti-goals

- Do not include the product name, initials, or other lettering inside the mark.
- Do not replace the separate typographic title beside the toolbar logo.
- Do not change tenant branding overrides supplied through `APP_BRANDING_ICON_URL` or `APP_BRANDING_FAVICON_URL`.
- Avoid facial details, gradients, fine lines, corporate clip-art figures, and overly literal boxes.

## Constraints

- The logo must be a deterministic, repository-native SVG rather than a generated raster image.
- The toolbar version must work on the existing deep-navy app bar and use a compact square view box.
- The favicon must provide its own softly rounded deep-navy background for reliable browser-tab contrast.
- The two assets should share the same connected-trio silhouette, with favicon-only simplification allowed for small-size clarity.
- No new production dependency is required.

## Approaches

1. **Connected trio (selected):** one person above two people, joined by a branching connector. This most clearly combines people with an org chart and scales cleanly.
2. **People cluster:** three overlapping figures. This is warmer, but reads as community or contacts rather than organisational structure.
3. **Human tree:** a central figure branching toward two smaller people. This is expressive, but its gesture and connector detail are less robust at favicon size.

## Implementation shape

- Add a standalone public SVG for the default toolbar mark.
- Replace the current public favicon SVG with a favicon treatment of the same mark.
- When no custom icon URL is configured, render the new public toolbar SVG instead of the current CSS-square fallback.
- Preserve the existing title, accessible link name, sizing, layout, and custom icon behaviour.

