import { beforeEach, describe, expect, it } from "vitest";

import {
  clearPendingOrganisationImportConfirmation,
  loadPendingOrganisationImportConfirmation,
  savePendingOrganisationImportConfirmation,
} from "./pending-confirmation";

const pending = {
  previewId: "018f1f4e-7b2a-7c00-8000-000000000002",
  etag: '"organisation-preview:0123456789abcdef"',
  idempotencyKey: "00000000-0000-4000-8000-000000000021",
};

describe("pending organisation import confirmation", () => {
  beforeEach(() => sessionStorage.clear());

  it("uses an organisation-specific durable exact tuple", () => {
    savePendingOrganisationImportConfirmation(pending);
    expect(sessionStorage.getItem("organisation-import.pending-confirmation")).toBe(
      JSON.stringify(pending),
    );
    expect(loadPendingOrganisationImportConfirmation()).toEqual(pending);
    clearPendingOrganisationImportConfirmation();
    expect(loadPendingOrganisationImportConfirmation()).toBeNull();
  });

  it("rejects and removes malformed persisted confirmation data", () => {
    sessionStorage.setItem(
      "organisation-import.pending-confirmation",
      JSON.stringify({ ...pending, more: true }),
    );
    expect(loadPendingOrganisationImportConfirmation()).toBeNull();
    expect(sessionStorage.getItem("organisation-import.pending-confirmation")).toBeNull();
    expect(() =>
      savePendingOrganisationImportConfirmation({ ...pending, idempotencyKey: "not-a-uuid" }),
    ).toThrow("Invalid pending import confirmation");
  });
});
