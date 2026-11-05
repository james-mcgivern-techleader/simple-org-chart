# Test User Import CSV Design

## Intent

Create a deterministic, error-free CSV fixture for exercising the application's user-import workflow and rendering a realistically sized organisation chart.

## Goals

- Include exactly 100 new users. The existing `admin@simple-org-chart.test` user remains outside the CSV, producing 101 users after import.
- Build five hierarchy levels in total, counting the existing admin as level 1.
- Use the agreed balanced pyramid: 4 users at level 2, 12 at level 3, 28 at level 4, and 56 at level 5.
- Assign every imported user to exactly one of four teams whose names come from Greek mythology.
- Assign exactly 6 randomly selected leaf users to one of three suppliers: Accenture, Capgemini, or Cognizant.
- Provide unique valid `.test` email addresses, valid manager references, non-empty job roles, and a non-administrator value for every row.
- Use clear headers that can be mapped directly in the import wizard.

## Non-goals and anti-goals

- Do not include or replace the existing admin in the CSV.
- Do not create reporting cycles, duplicate emails, missing managers, empty required fields, or malformed CSV records.
- Do not assign suppliers to managers or to more than 6 leaf users.

## Constraints

- The CSV must follow the repository's header-based import contract.
- Imported managers may appear in the CSV; the existing root manager is referenced by email.
- The hierarchy must stay connected to `admin@simple-org-chart.test` and have no roots besides that existing user.

## Approaches considered

- **Balanced pyramid (selected):** 4 / 12 / 28 / 56 users across imported levels 2–5. This gives useful breadth while keeping management spans believable.
- **Management-heavy:** More managers with smaller teams. Rejected because it produces a less representative 100-person chart.
- **Four top-heavy branches:** Each team becomes a mostly isolated division. Rejected because team assignment and reporting structure do not need to be coupled.

## Generation and verification

Generate one UTF-8 comma-delimited file with the columns `Full name`, `Email`, `Job role`, `Manager email`, `Team`, `Supplier`, and `Admin`. Use deterministic fictional names and distribute users evenly across four randomly selected Greek-mythology team names. Select six leaf users using a seeded random process and assign each one of Accenture, Capgemini, or Cognizant, ensuring all three suppliers appear. Validate record count, field count, unique emails, exact level distribution, manager resolution, acyclic reporting lines, team count and distribution, supplier count and eligibility, required values, and administrator values before delivery.
