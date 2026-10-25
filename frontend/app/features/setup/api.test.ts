import { describe, expect, it, vi } from "vitest";
import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { completeSetupProfile, createSetupJobRole, createSetupTeam, skipSetupTeam } from "./api";

const role = "0199aabb-1234-7abc-8def-0123456789ab";
const owner = { access: "OWNER", step: "TEAM", jobRoleId: role };
const result = (payload: unknown, status = 200): ApiRequestResult => ({
  kind: "success", response: new Response(JSON.stringify(payload), { status }),
});

describe("setup API", () => {
  it("uses exact job-role, team, and skip requests", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(result(owner));
    await expect(createSetupJobRole(request, { name: "Engineer" })).resolves.toEqual({ status: "success", setup: owner });
    expect(request).toHaveBeenCalledWith("/api/setup/job-role", {
      method: "POST", headers: { Accept: "application/json", "Content-Type": "application/json" },
      body: JSON.stringify({ name: "Engineer" }),
    });
    await createSetupTeam(request, { name: "Platform", colour: "#123456" });
    expect(request).toHaveBeenLastCalledWith("/api/setup/team", expect.objectContaining({ method: "POST" }));
    await skipSetupTeam(request);
    expect(request).toHaveBeenLastCalledWith("/api/setup/team/skip", {
      method: "POST", headers: { Accept: "application/json" },
    });
  });

  it("normalizes the profile supplier and uses PUT", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(result({ ...owner, step: "COMPLETE" }));
    await completeSetupProfile(request, {
      fullName: "Ada", managerId: null, teamId: null, jobRoleId: role, supplierName: "  Partner Ltd  ",
    });
    expect(request).toHaveBeenCalledWith("/api/setup/profile", expect.objectContaining({
      method: "PUT",
      body: JSON.stringify({ fullName: "Ada", managerId: null, teamId: null, jobRoleId: role, supplierName: "Partner Ltd" }),
    }));
  });

  it.each([
    async () => ({ kind: "anonymous" }) as ApiRequestResult,
    async () => result({}, 500),
    async () => result({ access: "WAITING" }),
    async () => { throw new Error("network"); },
  ])("fails safely", async (request) => {
    await expect(createSetupJobRole(request, { name: "Engineer" })).resolves.toEqual({ status: "failure" });
  });
});
