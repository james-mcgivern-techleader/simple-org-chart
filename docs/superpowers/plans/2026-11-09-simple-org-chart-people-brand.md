# Simple Org Chart People Brand Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the default two-tile mark with a friendly connected-trio people symbol shared by the toolbar logo and favicon.

**Architecture:** Keep branding as repository-native SVG assets in `frontend/public`. The application shell selects the new default toolbar asset only when no runtime icon override is configured, while the existing favicon configuration continues to point to `/favicon.svg`.

**Tech Stack:** SVG, React, TypeScript, Material UI, Vitest, Testing Library

**Spec:** `docs/superpowers/specs/2026-11-09-simple-org-chart-people-brand-design.md`

## Global Constraints

- The mark contains no text, initials, facial details, gradients, fine lines, or literal boxes.
- Use only deep navy `#17213B`, brand blue `#3157D5`, and white/white negative space.
- Preserve runtime overrides from `APP_BRANDING_ICON_URL` and `APP_BRANDING_FAVICON_URL`.
- Preserve the separate typographic product title and the toolbar mark's 28 px rendered size.
- Add no production dependency.

## Review Focus

- Empty or whitespace-only custom icon URLs render `/brand-mark.svg`, not a broken image or the retired CSS squares; pin this in the app-shell test.
- A non-empty custom icon URL still renders exactly that URL; retain the existing custom-brand test assertion.
- The default mark remains decorative while the enclosing brand link keeps the product title as its accessible name; assert the image has empty alt text and the link name is unchanged.
- The toolbar SVG stays legible on the deep-navy app bar; inspect it at 28 px against `#17213B`.
- The favicon silhouette stays recognisable at 16 px and has its own high-contrast rounded background; render and inspect it at 16 and 32 px.

---

### Task 1: Connected-trio SVG assets

**Files:**
- Create: `frontend/public/brand-mark.svg`
- Modify: `frontend/public/favicon.svg`

**Interfaces:**
- Consumes: the approved connected-trio composition and product palette from the design spec.
- Produces: public assets `/brand-mark.svg` and `/favicon.svg`, each with a square view box and the same recognisable people hierarchy.

- [ ] **Step 1: Create the toolbar brand mark**

Create `frontend/public/brand-mark.svg` with one upper and two lower rounded people joined by a bold branch. Use white and `#3157D5` so the mark remains visible on the `#17213B` toolbar; include no background rectangle.

- [ ] **Step 2: Create the favicon treatment**

Replace `frontend/public/favicon.svg` with the same connected-trio silhouette on a softly rounded `#17213B` square. Keep gaps and connector weights large enough to survive 16 px rendering.

- [ ] **Step 3: Render and inspect the assets**

Render the toolbar mark at 28 px on `#17213B` and the favicon at 16 px and 32 px. Expected: three people and their hierarchy remain distinguishable, with no clipped shapes or disappearing connectors.

- [ ] **Step 4: Commit**

```bash
git add frontend/public/brand-mark.svg frontend/public/favicon.svg
git commit -m "feat: add connected people brand assets"
```

### Task 2: Default toolbar logo integration

**Files:**
- Modify: `frontend/app/components/app-shell.test.tsx`
- Modify: `frontend/app/components/app-shell.tsx`

**Interfaces:**
- Consumes: `/brand-mark.svg` from Task 1 and `branding.iconUrl: string` from the existing application configuration.
- Produces: `Brand` renders `/brand-mark.svg` for empty or whitespace-only `iconUrl`, and renders the configured URL otherwise.

- [ ] **Step 1: Write the failing default-brand assertions**

In `frontend/app/components/app-shell.test.tsx`, assert that the default brand link named `Simple Org Chart` contains a decorative image with `src="/brand-mark.svg"`, `alt=""`, and the existing 28 px dimensions. Retain the assertion that a configured custom icon URL is rendered unchanged.

- [ ] **Step 2: Run the focused test to verify it fails**

Run: `npm test -- --run app/components/app-shell.test.tsx`

Expected: FAIL because the empty default icon URL still renders the CSS-square fallback.

- [ ] **Step 3: Implement the default asset selection**

In `Brand` within `frontend/app/components/app-shell.tsx`, compute the image source as `iconUrl.trim().length > 0 ? iconUrl : "/brand-mark.svg"`. Always render the existing decorative 28 px `Box component="img"`, and remove the retired CSS-square branch.

- [ ] **Step 4: Run the focused test**

Run: `npm test -- --run app/components/app-shell.test.tsx`

Expected: PASS.

- [ ] **Step 5: Run frontend verification**

Run: `npm test -- --run`

Expected: all frontend tests pass.

Run: `npm run build`

Expected: the production build succeeds and copies both SVG assets into the client build.

- [ ] **Step 6: Commit**

```bash
git add frontend/app/components/app-shell.tsx frontend/app/components/app-shell.test.tsx
git commit -m "feat: use people mark as default logo"
```

