import { describe, expect, it, vi } from "vitest";
import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { completeSetupProfile, createSetupJobRole, createSetupTeam, skipSetupTeam } from "./api";

const role = "0199aabb-1234-7abc-8def-0123456789ab";
const owner = { access: "OWNER", step: "TEAM", jobRoleId: role };
const result = (payload: unknown, status = 200): ApiRequestResult => ({
  kind: "success",
  response: new Response(JSON.stringify(payload), { status }),
});

describe("setup API", () => {
  it("accepts and strips additive setup fields for every operation", async () => {
    const request: ApiRequest = async () => result({ ...owner, added: true });
    const expected = { status: "success", setup: owner };
    await expect(createSetupJobRole(request, { name: "Engineer" })).resolves.toEqual(expected);
    await expect(
      createSetupTeam(request, { name: "Platform", colour: "#123456" }),
    ).resolves.toEqual(expected);
    await expect(skipSetupTeam(request)).resolves.toEqual(expected);
    await expect(
      completeSetupProfile(request, {
        fullName: "Ada",
        managerPositionId: null,
        teamId: null,
        jobRoleId: role,
        supplierName: null,
      }),
    ).resolves.toEqual(expected);
  });

  it.each([{ ...owner, jobRoleId: null }, { ...owner, access: 1 }, { step: "JOB_ROLE" }])(
    "rejects malformed required transport fields %#",
    async (payload) => {
      await expect(
        createSetupJobRole(async () => result(payload), { name: "Engineer" }),
      ).resolves.toEqual({ status: "failure" });
    },
  );

  it("does not classify an incomplete known error envelope", async () => {
    await expect(
      createSetupJobRole(async () => result({ code: "DUPLICATE_JOB_ROLE_NAME" }, 409), {
        name: "Engineer",
      }),
    ).resolves.toEqual({ status: "failure" });
  });

  it("uses exact job-role, team, and skip requests", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(result(owner));
    await expect(createSetupJobRole(request, { name: "Engineer" })).resolves.toEqual({
      status: "success",
      setup: owner,
    });
    expect(request).toHaveBeenCalledWith("/api/setup/job-role", {
      method: "POST",
      headers: { Accept: "application/json", "Content-Type": "application/json" },
      body: JSON.stringify({ name: "Engineer" }),
    });
    await createSetupTeam(request, { name: "Platform", colour: "#123456" });
    expect(request).toHaveBeenLastCalledWith(
      "/api/setup/team",
      expect.objectContaining({ method: "POST" }),
    );
    await skipSetupTeam(request);
    expect(request).toHaveBeenLastCalledWith("/api/setup/team/skip", {
      method: "POST",
      headers: { Accept: "application/json" },
    });
  });

  it("rejects an incomplete profile form before making the required job-role request", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(result({ ...owner, step: "COMPLETE" }));
    await expect(
      completeSetupProfile(request, {
        fullName: "Ada",
        managerPositionId: null,
        teamId: null,
        jobRoleId: null,
        supplierName: null,
      }),
    ).resolves.toEqual({ status: "failure" });
    expect(request).not.toHaveBeenCalled();
  });

  it("normalizes the profile supplier and uses PUT", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(result({ ...owner, step: "COMPLETE" }));
    await completeSetupProfile(request, {
      fullName: "Ada",
      managerPositionId: null,
      teamId: null,
      jobRoleId: role,
      supplierName: "  Partner Ltd  ",
      managerId: "legacy-user-id",
    } as Parameters<typeof completeSetupProfile>[1] & { managerId: string });
    expect(request).toHaveBeenCalledWith(
      "/api/setup/profile",
      expect.objectContaining({
        method: "PUT",
        body: JSON.stringify({
          fullName: "Ada",
          managerPositionId: null,
          teamId: null,
          jobRoleId: role,
          supplierName: "Partner Ltd",
        }),
      }),
    );
  });

  it("distinguishes a duplicate job-role conflict", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(
      result(
        {
          code: "DUPLICATE_JOB_ROLE_NAME",
          status: 409,
          message: "Conflict",
          path: "/api/setup",
          traceId: "added",
        },
        409,
      ),
    );

    await expect(createSetupJobRole(request, { name: "CTO" })).resolves.toEqual({
      status: "duplicate-job-role",
    });
  });

  it("distinguishes a reporting-cycle conflict while completing the profile", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(
      result(
        {
          code: "REPORTING_CYCLE",
          message: "untrusted server copy",
          status: 409,
          path: "/api/setup/profile",
          traceId: "added",
        },
        409,
      ),
    );

    await expect(
      completeSetupProfile(request, {
        fullName: "Ada",
        managerPositionId: "018f09e0-7c21-7a12-9c4e-1f41d80e147d",
        teamId: null,
        jobRoleId: role,
        supplierName: null,
      }),
    ).resolves.toEqual({ status: "reporting-cycle" });
  });

  it("keeps conflict recognition specific to each setup mutation", async () => {
    const reportingCycle = vi.fn<ApiRequest>().mockResolvedValue(
      result(
        {
          code: "REPORTING_CYCLE",
          status: 409,
          message: "Conflict",
          path: "/api/setup",
          traceId: "added",
        },
        409,
      ),
    );
    await expect(createSetupJobRole(reportingCycle, { name: "CTO" })).resolves.toEqual({
      status: "failure",
    });

    const duplicateJobRole = vi.fn<ApiRequest>().mockResolvedValue(
      result(
        {
          code: "DUPLICATE_JOB_ROLE_NAME",
          status: 409,
          message: "Conflict",
          path: "/api/setup",
          traceId: "added",
        },
        409,
      ),
    );
    await expect(
      completeSetupProfile(duplicateJobRole, {
        fullName: "Ada",
        managerPositionId: null,
        teamId: null,
        jobRoleId: role,
        supplierName: null,
      }),
    ).resolves.toEqual({ status: "failure" });
  });

  it.each([
    [
      "unknown code",
      result(
        {
          code: "OTHER_CONFLICT",
          status: 409,
          message: "Conflict",
          path: "/api/setup",
          traceId: "added",
        },
        409,
      ),
    ],
    [
      "malformed body",
      { kind: "success", response: new Response("not json", { status: 409 }) } as ApiRequestResult,
    ],
    ["access denial", { kind: "access-denied" } as ApiRequestResult],
  ])("keeps a profile completion %s generic", async (_name, response) => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(response);

    await expect(
      completeSetupProfile(request, {
        fullName: "Ada",
        managerPositionId: "018f09e0-7c21-7a12-9c4e-1f41d80e147d",
        teamId: null,
        jobRoleId: role,
        supplierName: null,
      }),
    ).resolves.toEqual({ status: "failure" });
  });

  it("keeps a profile completion network failure generic", async () => {
    const request = vi.fn<ApiRequest>().mockRejectedValue(new Error("network"));

    await expect(
      completeSetupProfile(request, {
        fullName: "Ada",
        managerPositionId: "018f09e0-7c21-7a12-9c4e-1f41d80e147d",
        teamId: null,
        jobRoleId: role,
        supplierName: null,
      }),
    ).resolves.toEqual({ status: "failure" });
  });

  it.each([
    [
      "wrong code",
      result(
        {
          code: "OTHER_CONFLICT",
          status: 409,
          message: "Conflict",
          path: "/api/setup",
          traceId: "added",
        },
        409,
      ),
    ],
    [
      "wrong status",
      result(
        {
          code: "DUPLICATE_JOB_ROLE_NAME",
          status: 409,
          message: "Conflict",
          path: "/api/setup",
          traceId: "added",
        },
        500,
      ),
    ],
    [
      "malformed body",
      { kind: "success", response: new Response("not json", { status: 409 }) } as ApiRequestResult,
    ],
  ])("keeps %s as a generic job-role failure", async (_name, response) => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(response);

    await expect(createSetupJobRole(request, { name: "CTO" })).resolves.toEqual({
      status: "failure",
    });
  });

  it.each([
    async () => ({ kind: "anonymous" }) as ApiRequestResult,
    async () => result({}, 500),
    async () => result({ access: "WAITING" }),
    async () => {
      throw new Error("network");
    },
  ])("fails safely", async (request) => {
    await expect(createSetupJobRole(request, { name: "Engineer" })).resolves.toEqual({
      status: "failure",
    });
  });
});
