import { describe, expect, it } from "vitest";

import type { UserImportPreview } from "./model";
import { clampReviewStep, firstReviewStep, reviewSteps } from "./import-review-steps";

const basePreview: UserImportPreview = {
  id: "018f1f4e-7b2a-7c00-8000-000000000001",
  etag: '"preview-etag"',
  firstRow: "HEADER",
  existingEmailStrategy: "ERROR",
  mappings: {
    fullNameTemplate: "{Name}",
    emailTemplate: "{Email}",
    jobRoleNameTemplate: "{Role}",
    managerEmailTemplate: null,
    teamNameTemplate: null,
    supplierNameTemplate: null,
    isAdminColumn: null,
    fixedIsAdmin: false,
  },
  capturedOrganisationRevision: 1,
  currentOrganisationRevision: 1,
  valid: true,
  stale: false,
  confirmed: false,
  confirmable: true,
  rows: [],
  errors: [],
  newTeams: [{ name: "Platform", colour: "#ffffff", referencedRowCount: 2 }],
  newJobRoles: [{ name: "Engineer", referencedRowCount: 2 }],
  summary: {
    totalRows: 2,
    createRows: 2,
    replaceRows: 0,
    skipRows: 0,
    invalidRows: 0,
    errorCount: 0,
    overwriteRows: 0,
    newTeams: 1,
    newJobRoles: 1,
    proposedAdministratorCount: 1,
  },
};

function preview(overrides: Partial<UserImportPreview> = {}): UserImportPreview {
  return { ...basePreview, ...overrides };
}

describe("user import review steps", () => {
  it("orders both catalogue reviews before Users and Confirm", () => {
    expect(reviewSteps(basePreview)).toEqual(["teams", "jobRoles", "users", "confirm"]);
  });

  it("omits each empty catalogue review independently", () => {
    expect(reviewSteps(preview({ newTeams: [] }))).toEqual(["jobRoles", "users", "confirm"]);
    expect(reviewSteps(preview({ newJobRoles: [] }))).toEqual(["teams", "users", "confirm"]);
    expect(reviewSteps(preview({ newTeams: [], newJobRoles: [] }))).toEqual(["users", "confirm"]);
  });

  it("stops invalid previews at Users", () => {
    expect(reviewSteps(preview({ valid: false, confirmable: false }))).toEqual([
      "teams",
      "jobRoles",
      "users",
    ]);
  });

  it("retains Confirm for an unconfirmed stale valid preview", () => {
    expect(reviewSteps(preview({ stale: true, confirmable: false }))).toEqual([
      "teams",
      "jobRoles",
      "users",
      "confirm",
    ]);
  });

  it("excludes Confirm from confirmed and stale invalid previews", () => {
    expect(reviewSteps(preview({ confirmed: true, confirmable: false }))).toEqual([
      "teams",
      "jobRoles",
      "users",
    ]);
    expect(reviewSteps(preview({ valid: false, stale: true, confirmable: false }))).toEqual([
      "teams",
      "jobRoles",
      "users",
    ]);
  });

  it("returns the first applicable review step", () => {
    expect(firstReviewStep(basePreview)).toBe("teams");
    expect(firstReviewStep(preview({ newTeams: [] }))).toBe("jobRoles");
    expect(firstReviewStep(preview({ newTeams: [], newJobRoles: [] }))).toBe("users");
  });

  it("preserves an available request and clamps an unavailable one", () => {
    expect(clampReviewStep(basePreview, "jobRoles")).toBe("jobRoles");
    expect(clampReviewStep(basePreview, "confirm")).toBe("confirm");
    expect(clampReviewStep(preview({ newTeams: [] }), "teams")).toBe("jobRoles");
    expect(clampReviewStep(preview({ newTeams: [], newJobRoles: [] }), "jobRoles")).toBe("users");
    expect(clampReviewStep(basePreview, null)).toBe("teams");
  });
});
