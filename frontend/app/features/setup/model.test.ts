import { describe, expect, it } from "vitest";
import { toSetupState } from "./model";
import { zSetupResponse } from "../../api/generated/zod.gen";
import { parseApiResponse } from "../../api/parse-response";

const role = "0199aabb-1234-7abc-8def-0123456789ab";
const team = "0199aabb-5678-7abc-8def-0123456789ab";

describe("setup presentation state", () => {
  it.each([
    { access: "OWNER", step: "JOB_ROLE" },
    { access: "OWNER", step: "TEAM", jobRoleId: role },
    { access: "OWNER", step: "PROFILE", jobRoleId: role },
    { access: "OWNER", step: "PROFILE", jobRoleId: role, teamId: team },
    { access: "OWNER", step: "COMPLETE", jobRoleId: role, teamId: team },
    { access: "WAITING" },
  ])("projects valid parsed state %#", (value) => {
    const parsed = parseApiResponse(zSetupResponse, { ...value, added: true });
    expect(parsed).not.toBeNull();
    expect(parsed && toSetupState(parsed)).toEqual(value);
  });

  it.each([
    { access: "WAITING", step: "TEAM" },
    { access: "WAITING", jobRoleId: role },
    { access: "WAITING", teamId: team },
    { access: "OWNER" },
    { access: "OWNER", step: "UNCLAIMED" },
    { access: "OWNER", step: "TEAM" },
    { access: "OWNER", step: "PROFILE" },
    { access: "OWNER", step: "JOB_ROLE", jobRoleId: role },
    { access: "OWNER", step: "JOB_ROLE", teamId: team },
    { access: "OWNER", step: "TEAM", jobRoleId: role, teamId: team },
  ])("rejects impossible discriminants only after transport parsing %#", (value) => {
    const parsed = parseApiResponse(zSetupResponse, value);
    expect(parsed).not.toBeNull();
    expect(parsed && toSetupState(parsed)).toBeNull();
  });

  it.each([
    null,
    {},
    { access: "OTHER" },
    { access: "OWNER", step: null },
    { access: "OWNER", jobRoleId: null },
    { access: "OWNER", teamId: "bad" },
  ])("rejects malformed fields at generated parsing %#", (value) => {
    expect(parseApiResponse(zSetupResponse, value)).toBeNull();
  });
});
