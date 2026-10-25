import { describe, expect, it } from "vitest";
import { decodeSetupState } from "./model";

const role = "0199aabb-1234-7abc-8def-0123456789ab";
const team = "0199aabb-5678-7abc-8def-0123456789ab";

describe("setup state", () => {
  it.each([
    [{ access: "OWNER", step: "JOB_ROLE" }],
    [{ access: "OWNER", step: "TEAM", jobRoleId: role }],
    [{ access: "OWNER", step: "PROFILE", jobRoleId: role }],
    [{ access: "OWNER", step: "PROFILE", jobRoleId: role, teamId: team }],
    [{ access: "OWNER", step: "COMPLETE", jobRoleId: role, teamId: team }],
    [{ access: "WAITING" }],
  ])("decodes valid state %#", (value) => expect(decodeSetupState(value)).toEqual(value));

  it.each([
    null,
    { access: "OTHER" },
    { access: "WAITING", step: "TEAM" },
    { access: "OWNER", step: "UNCLAIMED" },
    { access: "OWNER", step: "TEAM" },
    { access: "OWNER", step: "PROFILE", jobRoleId: "bad" },
    { access: "OWNER", step: "JOB_ROLE", jobRoleId: role },
  ])("rejects malformed state %#", (value) => expect(decodeSetupState(value)).toBeNull());
});
