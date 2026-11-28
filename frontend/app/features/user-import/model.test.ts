import { describe, expect, it } from "vitest";

import { toUserImportConfirmationResult } from "./model";

describe("user import confirmation presentation", () => {
  it("flattens server receipt counts for the completion summary", () => {
    expect(
      toUserImportConfirmationResult({
        previewId: "018f1f4e-7b2a-7c00-8000-000000000002",
        organisationRevision: 43,
        summary: { createdUsers: 12, updatedUsers: 4, createdJobRoles: 2, createdTeams: 1 },
      }),
    ).toEqual({
      previewId: "018f1f4e-7b2a-7c00-8000-000000000002",
      organisationRevision: 43,
      createdUsers: 12,
      updatedUsers: 4,
      createdJobRoles: 2,
      createdTeams: 1,
    });
  });
});
