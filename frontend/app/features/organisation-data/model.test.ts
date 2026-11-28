import { expect, it } from "vitest";

import { previewId } from "./fixtures";
import { toOrganisationImportConfirmationResult } from "./model";

it("flattens the parsed confirmation receipt for the summary view", () => {
  expect(
    toOrganisationImportConfirmationResult({
      previewId,
      organisationRevision: 2,
      summary: {
        createdPeople: 1,
        updatedPeople: 0,
        createdTeams: 1,
        recolouredTeams: 0,
        createdJobRoles: 0,
        createdPositions: 2,
        updatedPositions: 3,
        vacantPositions: 4,
      },
    }),
  ).toEqual({
    previewId,
    organisationRevision: 2,
    createdPeople: 1,
    updatedPeople: 0,
    createdTeams: 1,
    recolouredTeams: 0,
    createdJobRoles: 0,
    createdPositions: 2,
    updatedPositions: 3,
    vacantPositions: 4,
  });
});
