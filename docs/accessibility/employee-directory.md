# Employee-directory accessibility acceptance

This checklist covers the employee Directory, route-backed person detail, self-profile editing,
administrator field management, and profile navigation from the organisation chart. It uses only
synthetic fixtures.

## Automated acceptance

Run with the repository-pinned Node runtime:

```shell
cd frontend
PATH=../target/node:$PATH npm run verify
PATH=../target/node:$PATH npm run build
```

The component journeys cover:

- keyboard traversal from Directory search to a person card, Enter activation, focus on the detail
  heading, the polite route announcement, Escape close, and focus restoration to the originating
  card;
- deep links, unavailable/loading/error states, browser Back, responsive full-width detail, bounded
  relationship links, and a non-modal detail region without a focus trap;
- labelled typed profile controls, exact privacy states, photo preview/progress/errors, stale-write
  recovery, and preserved drafts;
- administrator-only field management, labelled dialogs, locked controls, confirmation before
  consequential changes, and preserved stale drafts;
- a visible native selected-node profile action in the visual chart plus an equivalent accessible
  hierarchy link, including Tab and Enter/Space activation; and
- reduced-motion CSS and minimum 44×44 pixel text/icon action targets.

These tests exercise DOM semantics and focus in JSDOM. They do not prove screen-reader output,
browser zoom reflow, colour contrast, or pointer ergonomics on physical hardware.

## Manual screen-reader and reflow pass

**Status: pending.** No manual screen-reader session has been performed or claimed by the automated
implementation run. Before a production release, record the date, browser/version, operating system,
screen reader/version, viewport/zoom, results, and defect links here. Do not record employee data.

Use a disposable synthetic installation and complete each journey with VoiceOver + Safari on macOS
or NVDA + Firefox on Windows:

| Journey | Expected result | Status |
| --- | --- | --- |
| Directory search, result count, empty/error/retry | Search has one label; state changes are understandable; retry is reachable | Pending |
| Open card, read profile, follow manager/report/peer, close and Back | Person heading is announced; relationships include counts; close/Back restores a sensible focus target | Pending |
| Narrow viewport at 320 CSS px and 200%/400% zoom | Detail becomes full width; no information or action is clipped; reading and focus order remain logical | Pending |
| Edit every standard/custom type and visibility control | Labels, help, selected options, locked “Always visible” state, validation, and save result are announced | Pending |
| Choose, preview, upload, replace, and remove a photo | File control, preview alternative text, progress, failures, and completion are announced without losing the text draft | Pending |
| Create/edit/deactivate a global field as administrator | Dialog title, locks, options, limit errors, consequence confirmation, and stale response are announced | Pending |
| Select an occupied visual chart node and activate View profile | A visible keyboard target appears and opens the correct person | Pending |
| Navigate the accessible organisation hierarchy | The hierarchy becomes visible on keyboard focus; occupied links and vacant nodes are distinguishable | Pending |
| Reduced motion, high contrast, and touch/pointer pass | Focus is visible; animation is minimized; 44px targets are usable; no colour-only meaning | Pending |

Any failure blocks manual accessibility acceptance until fixed and rerun. Automated green status must
remain green after a manual-pass repair.
