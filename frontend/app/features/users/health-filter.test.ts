import { describe, expect, it } from "vitest";

import { decodeHealthFilter } from "./health-filter";

describe("health filter", () => {
  it("allow-lists the two supported query values", () => {
    expect(decodeHealthFilter("without-team")).toBe("without-team");
    expect(decodeHealthFilter("incomplete-profile")).toBe("incomplete-profile");
  });

  it.each([null, "", "WITHOUT-TEAM", "incomplete_profile", "anything"])(
    "ignores unknown value %#",
    (value) => expect(decodeHealthFilter(value)).toBeNull(),
  );

});
