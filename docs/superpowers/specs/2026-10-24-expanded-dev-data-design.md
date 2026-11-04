# Expanded Development Data Design

> **Status: Implemented and superseded.** The expanded development fixtures were delivered and later removed in commit `069f8e4` after CSV bulk import replaced the development seeder. The design below is retained as historical context and does not describe current startup behavior.

## Intent

Make the development organisation large and varied enough to exercise the progressively loaded org chart across two substantial executive branches. The CEO should be the single root, with the existing CTO engineering hierarchy and a parallel CPO product hierarchy beneath it.

## Goals

- Add a CEO as the sole root user.
- Make the existing CTO report to the CEO.
- Add a CPO reporting to the CEO.
- Mirror the engineering branch's 2 managers, 4 leads, and 12 individual contributors beneath the CPO.
- Use `Principal Product Manager`, `Senior Product Manager`, and `Product Manager` at those three corresponding levels.
- Preserve every existing Engineering Manager, Tech Team Lead, and Engineer team assignment exactly as it is today.
- Assign only the 18 new product users across Teams A, B, and C using a fixed-seed shuffle followed by round-robin allocation. This produces deterministic, randomized-looking assignments with exactly 6 new product users per team.
- Leave every C-level role (`CEO`, `CTO`, and `CPO`) without a team.

The finished seed contains 39 users, 3 teams, and 9 job roles.

## Non-goals

- Do not create additional teams or change team colours.
- Do not alter seed activation, transactional behavior, empty-database checks, or idempotency.
- Do not create authentication identities for seeded users.
- Do not randomize names, reporting relationships, job roles, or data on each startup.

## Constraints

- All generated names and email addresses remain unique.
- Reporting relationships must be created parent-first because child commands reference persisted manager IDs.
- Product-team allocation must not depend on generated database UUIDs.
- Tests must verify the hierarchy and distribution without reproducing the production allocation algorithm.

## Approaches Considered

### Fixed-seed balanced shuffle — selected

Shuffle the 18 new product-user email addresses with a constant seed, then allocate the shuffled entries round-robin across the three teams. This gives stable results and guarantees six new product users per team without changing any existing engineering assignment. Adding or removing a seeded product person can change later product assignments, which is acceptable for disposable development data.

### Stable email hashing — rejected

Map each email hash to a team. This keeps existing assignments stable when people are added, but can produce an uneven dataset and does not guarantee Team C is meaningfully represented.

## Implementation Shape

Build the deterministic product-email-to-team allocation once after creating Teams A–C. Create the CEO, CTO, and CPO with no team, construct the engineering branch parent-first with its current explicit Team A/Team B assignments, and construct the product branch parent-first using the generated product allocation. Keep the existing helper for ordinary users and add only the small seed-specific helpers needed to derive product team assignments cleanly.

Unit tests will assert the complete command sequence, role creation, C-level teamlessness, preservation of all engineering assignments, and balanced product-team usage. The component test will verify the persisted single-root hierarchy, both mirrored branches, exact role catalogue, 39-user total, six product users per team, unchanged engineering assignments, and unchanged second-run behavior.
