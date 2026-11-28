import { beforeEach, describe, expect, it } from "vitest";

import {
  clearOrganisationImportConfirmationResult,
  loadOrganisationImportConfirmationResult,
  saveOrganisationImportConfirmationResult,
} from "./confirmation-result";
import { previewId } from "./fixtures";

const key = "organisation-import.confirmation-result";
const result = {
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
};

beforeEach(() => sessionStorage.clear());

describe("stored organisation confirmation result", () => {
  it("round-trips the flat presentation receipt and clears it", () => {
    saveOrganisationImportConfirmationResult(result);
    expect(JSON.parse(sessionStorage.getItem(key)!)).toEqual(result);
    expect(loadOrganisationImportConfirmationResult()).toEqual(result);
    clearOrganisationImportConfirmationResult();
    expect(loadOrganisationImportConfirmationResult()).toBeNull();
  });

  it.each(["018F1F4E-7B2A-7C00-8000-000000000002", "80000000-0000-0000-0000-000000000001"])(
    "accepts identifier %s permitted by the generated confirmation schema",
    (identifier) => {
      const receipt = { ...result, previewId: identifier };
      sessionStorage.setItem(key, JSON.stringify(receipt));
      expect(loadOrganisationImportConfirmationResult()).toEqual(receipt);
      expect(() => saveOrganisationImportConfirmationResult(receipt)).not.toThrow();
    },
  );

  it.each([
    ["malformed UUID syntax", { ...result, previewId: "018f1f4e-7b2a-7c00-0000-00000000000g" }],
    ["wrong count type", { ...result, createdPeople: "1" }],
    ["missing count", { ...result, createdPositions: undefined }],
    ["fractional count", { ...result, vacantPositions: 1.5 }],
    ["negative revision", { ...result, organisationRevision: -1 }],
    ["unrelated storage data", { other: true }],
    ["extra storage field", { ...result, other: true }],
    ["array", []],
    ["null", null],
  ])("removes %s", (_label, value) => {
    sessionStorage.setItem(key, JSON.stringify(value));
    expect(loadOrganisationImportConfirmationResult()).toBeNull();
    expect(sessionStorage.getItem(key)).toBeNull();
  });

  it("removes corrupt JSON", () => {
    sessionStorage.setItem(key, "{");
    expect(loadOrganisationImportConfirmationResult()).toBeNull();
    expect(sessionStorage.getItem(key)).toBeNull();
  });

  it("refuses to overwrite a receipt with invalid storage data", () => {
    saveOrganisationImportConfirmationResult(result);
    expect(() =>
      saveOrganisationImportConfirmationResult({ ...result, createdPeople: -1 }),
    ).toThrow();
    expect(loadOrganisationImportConfirmationResult()).toEqual(result);
  });
});
