import { describe, expect, it } from "vitest";

import type { User } from "./model";
import { applyHealthFilter, decodeHealthFilter } from "./health-filter";

const complete: User = {
  id: "user-1",
  fullName: "Complete User",
  email: "complete@example.com",
  managerId: null,
  teamId: "team-1",
  jobRoleId: "role-1",
  supplierName: null,
  roles: ["USER"],
};
const withoutTeam: User = { ...complete, id: "user-2", fullName: "No Team", teamId: null };
const incomplete: User = { ...complete, id: "user-3", fullName: "No Role", jobRoleId: null };
const users = [complete, withoutTeam, incomplete];

describe("health filter", () => {
  it("allow-lists the two supported query values", () => {
    expect(decodeHealthFilter("without-team")).toBe("without-team");
    expect(decodeHealthFilter("incomplete-profile")).toBe("incomplete-profile");
  });

  it.each([null, "", "WITHOUT-TEAM", "incomplete_profile", "anything"])(
    "ignores unknown value %#",
    (value) => expect(decodeHealthFilter(value)).toBeNull(),
  );

  it("selects only users without a team", () => {
    expect(applyHealthFilter(users, "without-team")).toEqual([withoutTeam]);
  });

  it("selects only users without a job role", () => {
    expect(applyHealthFilter(users, "incomplete-profile")).toEqual([incomplete]);
  });

  it("preserves the original list when there is no supported filter", () => {
    expect(applyHealthFilter(users, null)).toBe(users);
  });
});
