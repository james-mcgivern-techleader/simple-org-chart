import { describe, expect, it } from "vitest";

import { decodeJobRole, decodeJobRoles, toJobRoleOption } from "./model";

const jobRole = { id: "role-1", name: "Engineering Manager" };

describe("job-role model", () => {
  it("decodes a valid job role and derives its option projection", () => {
    const decoded = decodeJobRole(jobRole);

    expect(decoded).toEqual(jobRole);
    expect(decoded && toJobRoleOption(decoded)).toEqual({ id: "role-1", name: "Engineering Manager" });
  });

  it("rejects malformed job roles", () => {
    expect(decodeJobRole({ id: jobRole.id })).toBeNull();
  });

  it("rejects the complete job-role list when any item is invalid", () => {
    expect(decodeJobRoles([jobRole, { id: "role-2" }])).toBeNull();
  });
});
