import { describe, expect, it } from "vitest";

import type { DirectoryPersonSummary } from "../../api/generated/types.gen";
import { directoryDisplayName, directoryInitials } from "./model";

function person(overrides: Partial<DirectoryPersonSummary> = {}): DirectoryPersonSummary {
  return {
    friendlyName: "Ada",
    fullName: "Ada Lovelace",
    jobRole: "Principal Engineer",
    personId: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
    positionId: "118f09e0-7c21-7a12-9c4e-1f41d80e147b",
    snippet: null,
    team: null,
    ...overrides,
  };
}

describe("directory person presentation", () => {
  it("uses the preferred name and falls back to the mandatory full name", () => {
    expect(directoryDisplayName(person())).toBe("Ada");
    expect(directoryDisplayName(person({ friendlyName: "  " }))).toBe("Ada Lovelace");
  });

  it("derives bounded initials from the displayed name", () => {
    expect(directoryInitials(person({ friendlyName: "Ada King Lovelace" }))).toBe("AL");
    expect(directoryInitials(person({ friendlyName: "李" }))).toBe("李");
  });
});
