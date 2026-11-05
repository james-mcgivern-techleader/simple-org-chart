# Test User Import CSV Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Create an import-ready CSV containing 100 new users in the approved hierarchy, team, and supplier distribution.

**Architecture:** Generate the dataset deterministically from fixed level counts and a seeded selection for team names and supplier-assigned leaves. Export one UTF-8 CSV and validate its structure and reporting graph independently before delivery.

**Tech Stack:** JavaScript, `@oai/artifact-tool`, CSV

**Spec:** `docs/superpowers/specs/2026-11-04-test-user-import-csv-design.md`

## Global Constraints

- The existing `admin@simple-org-chart.test` user is level 1 and must not appear as an imported row.
- Create exactly 100 rows across levels 2–5 with counts 4, 12, 28, and 56.
- Use exactly four Greek-mythology team names and assign every imported user to one team.
- Assign exactly six leaf users, and no managers, across Accenture, Capgemini, and Cognizant; all three suppliers must appear.
- Every row must have a unique valid `.test` email, a resolvable manager email, a non-empty job role, and `false` administrator status.

## Review Focus

- An imported manager referenced before or after its row must still resolve by email.
- The reporting graph must contain no cycles and every path must terminate at the existing admin.
- Blank supplier values must remain empty CSV fields rather than text placeholders.
- Seeded random selection must produce six distinct leaves and include all three suppliers.
- CSV quoting and UTF-8 export must preserve exactly seven fields per record.

---

### Task 1: Generate and validate the import fixture

**Files:**
- Create: `test-data/user-import-100-balanced.csv`

**Interfaces:**
- Consumes: The approved counts, root email, supplier list, and import column contract from the spec.
- Produces: A UTF-8 CSV with columns `Full name`, `Email`, `Job role`, `Manager email`, `Team`, `Supplier`, and `Admin`.

- [ ] **Step 1: Define the deterministic dataset in the artifact builder**

Create 4 level-2 leaders reporting to the existing admin, 12 level-3 managers distributed 3 per leader, 28 level-4 leads distributed 2 or 3 per level-3 manager, and 56 level-5 contributors distributed 2 per level-4 lead. Use unique fictional names and `.test` emails. Select four team names from Greek mythology with a fixed seed and distribute 25 users to each team.

- [ ] **Step 2: Add supplier assignments**

Using the same fixed seed, choose six distinct level-5 users. Assign two each to Accenture, Capgemini, and Cognizant after shuffling the selected users; leave every other supplier field blank.

- [ ] **Step 3: Export the CSV**

Write `test-data/user-import-100-balanced.csv` as UTF-8, comma-delimited data with one header and 100 data records.

- [ ] **Step 4: Validate structure and import invariants**

Run an independent validation script and require all assertions to pass: 100 records; seven fields on every record; unique emails; level counts `4,12,28,56`; exactly four teams with 25 members each; every manager resolves to another record or `admin@simple-org-chart.test`; no reporting cycles; all paths terminate at the admin; exactly six supplier values on leaf users only; all three suppliers occur twice; required values are non-empty; and every `Admin` value is `false`.

- [ ] **Step 5: Inspect representative records**

Inspect the header plus records from each level, all six supplier-assigned records, and the final record. Confirm mapping labels, manager emails, blank supplier fields, and CSV escaping are correct.

- [ ] **Step 6: Commit the approved fixture and documentation**

```bash
git add docs/superpowers/specs/2026-11-04-test-user-import-csv-design.md docs/superpowers/plans/2026-11-05-test-user-import-csv.md test-data/user-import-100-balanced.csv
git commit -m "test: add 100-user import fixture"
```
