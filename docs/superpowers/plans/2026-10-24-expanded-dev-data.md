# Expanded Development Data Implementation Plan

> **Status: Implemented and superseded.** The expanded fixtures were delivered and later removed with the development seeder after CSV bulk import replaced that workflow. Unchecked boxes below preserve the original execution procedure; they are not outstanding work.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Expand the development seed into a deterministic 39-person organisation with a CEO over parallel CTO and CPO hierarchies while preserving all existing engineering team assignments.

**Architecture:** Keep `DevDataSeeder` as the single seed owner. Build a fixed-seed product-email shuffle once, map its 18 entries round-robin to the existing three teams, then create both parent-first hierarchies through the existing services. Verify command-level intent with the unit test and persisted relationships with the PostgreSQL component test.

**Tech Stack:** Java 25, Spring Boot 4, Spring Data JPA, JUnit 5, Mockito, AssertJ, Testcontainers PostgreSQL.

**Spec:** `docs/superpowers/specs/2026-10-24-expanded-dev-data-design.md`

## Global Constraints

- Preserve every existing Engineering Manager, Tech Team Lead, and Engineer team assignment exactly.
- CEO, CTO, and CPO have no team.
- Product team allocation uses a constant seed and gives exactly six new product users to each of Teams A, B, and C.
- Preserve the existing profile, transaction, empty-database guard, idempotency, team definitions, and lack of seeded authentication identities.
- The final seed contains exactly 39 users, 3 teams, and 9 job roles.

## Review Focus

- A mistaken manager reference could create multiple roots or place a product level incorrectly; the component test asserts the CEO root and every branch level.
- A broad randomization refactor could silently move existing engineering users; the component test retains every current engineering branch/team assertion.
- Random assignment could become nondeterministic or imbalanced; unit and component tests assert literal product assignments and six product users per team.
- A C-level user could accidentally receive a team through a shared helper; both test layers assert null teams for CEO, CTO, and CPO.
- Seed expansion could weaken rerun safety; the existing snapshot-based second-run test remains and now covers the expanded dataset.

---

### Task 1: Expand and deterministically allocate the development organisation

**Files:**
- Modify: `src/main/java/com/jm/simpleorgchart/devdata/DevDataSeeder.java`
- Modify: `src/test/java/com/jm/simpleorgchart/devdata/DevDataSeederTests.java`
- Modify: `src/test/java/com/jm/simpleorgchart/devdata/DevDataSeederComponentTests.java`

**Interfaces:**
- Consumes: existing `TeamService.create`, `JobRoleService.create`, and `UserService.create(UserCommand)` APIs.
- Produces: development seed data only; no new application-facing API.

- [ ] **Step 1: Write failing unit expectations for the expanded command graph**

Update `seedsOnlyWhenAllDomainTablesAreEmpty` to require creation of the `CEO`, `CPO`, `Principal Product Manager`, `Senior Product Manager`, and `Product Manager` roles in addition to the four existing roles. Assert 39 user commands, a teamless CEO root, teamless CTO and CPO commands managed by the CEO, the existing engineering commands with their current teams, and the complete 2–4–12 product command hierarchy. Assert literal product team assignments derived from seed `20261024L`, with six product commands per team.

- [ ] **Step 2: Write failing component expectations for persisted behavior**

Update `seedsApprovedDevelopmentOrganisation` to assert:

- exactly 39 persisted users and the exact nine-role catalogue;
- one root with role `CEO`;
- CTO and CPO both report to the CEO and all three C-level users have null `teamId`;
- the existing engineering hierarchy and team assertions remain unchanged;
- the CPO branch contains two Principal Product Managers, four Senior Product Managers, and twelve Product Managers in the mirrored 2–4–12 shape;
- exactly six product users belong to each existing team;
- no user identities are created.

Keep `secondRunSkipsWithoutChangingData` unchanged so its expanded snapshot proves idempotency.

- [ ] **Step 3: Run the focused tests and verify RED**

Run: `./mvnw -Dtest='DevDataSeederTests,DevDataSeederComponentTests' test -ntp`

Expected: FAIL because the seeder still creates 19 users, four roles, a root CTO, and no product branch.

- [ ] **Step 4: Implement the expanded deterministic seed**

In `DevDataSeeder`:

- add `PRODUCT_TEAM_SHUFFLE_SEED = 20261024L`;
- create the five new job roles named in Step 1;
- create CEO `Jamie Rivera <jamie.rivera@example.test>`, retain Alex Morgan as CTO, and create CPO `Robin Bennett <robin.bennett@example.test>`; all three use null team IDs;
- retain all existing engineering people, reporting relationships, and explicit Team A/Team B arguments;
- add Principal Product Managers Taylor Brooks and Morgan Reed;
- add Senior Product Managers Casey Nguyen and Riley Cooper under Taylor, and Avery Singh and Cameron Price under Morgan;
- add Product Managers Maya Lewis, Leo Walker, and Nina Scott under Casey Nguyen; Owen Hall, Sofia Young, and Ethan King under Riley Cooper; Zoe Baker, Lucas Green, and Amara Nelson under Avery Singh; and Milo Adams, Layla Evans, and Theo Turner under Cameron Price. Each email is the lowercase dot-separated name at `example.test`;
- shuffle the 18 product emails with `Collections.shuffle(..., new Random(PRODUCT_TEAM_SHUFFLE_SEED))`, then assign the shuffled list round-robin across `[teamA, teamB, teamC]` and use that lookup only for product users;
- pin the resulting assignments in tests: Team A gets Riley Cooper, Cameron Price, Ethan King, Amara Nelson, Sofia Young, and Theo Turner; Team B gets Taylor Brooks, Avery Singh, Nina Scott, Owen Hall, Zoe Baker, and Milo Adams; Team C gets Morgan Reed, Casey Nguyen, Maya Lewis, Leo Walker, Lucas Green, and Layla Evans;
- update the success log to `users=39, teams=3, jobRoles=9`.

- [ ] **Step 5: Run focused tests and verify GREEN**

Run: `./mvnw -Dtest='DevDataSeederTests,DevDataSeederComponentTests' test -ntp`

Expected: both test classes PASS.

- [ ] **Step 6: Run the full repository verification**

Run: `./mvnw test -ntp`

Expected: all backend tests, frontend lint, frontend typecheck, frontend tests, and the production frontend build PASS.

- [ ] **Step 7: Inspect the final working-tree diff**

Run: `git diff --check`

Expected: no output.

Run: `git status --short`

Expected: only the approved dev-seed files, this design/plan, and the already-present org-chart work are modified. Do not commit because the checkout contains overlapping uncommitted work unless the user explicitly requests a commit.
