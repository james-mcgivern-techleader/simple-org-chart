import { describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { createJobRole, deleteJobRole, listJobRoles, updateJobRole } from "./api";

const jobRole = { id: "0199aabb-1234-7abc-8def-0123456789ab", name: "Engineering Manager" };

function jsonResult(payload: unknown, status = 200): ApiRequestResult {
  return {
    kind: "success",
    response: new Response(JSON.stringify(payload), {
      status,
      headers: { "Content-Type": "application/json" },
    }),
  };
}

describe("job-roles API", () => {
  it("accepts and strips additive success properties", async () => {
    await expect(
      listJobRoles(async () => jsonResult([{ ...jobRole, added: true }])),
    ).resolves.toEqual({ status: "success", jobRoles: [jobRole] });
    await expect(
      createJobRole(async () => jsonResult({ ...jobRole, added: true }), jobRole),
    ).resolves.toEqual({ status: "success", jobRole });
    await expect(
      updateJobRole(async () => jsonResult({ ...jobRole, added: true }), jobRole.id, jobRole),
    ).resolves.toEqual({ status: "success", jobRole });
  });

  it.each([{ ...jobRole, id: "invalid" }, { ...jobRole, name: 42 }, { id: jobRole.id }])(
    "fails safely for malformed required fields %#",
    async (payload) => {
      await expect(createJobRole(async () => jsonResult(payload), jobRole)).resolves.toEqual({
        status: "failure",
      });
    },
  );

  it("rejects the whole list when a required field is absent", async () => {
    await expect(
      listJobRoles(async () => jsonResult([jobRole, { id: jobRole.id }])),
    ).resolves.toEqual({ status: "failure" });
  });

  it("does not classify an incomplete known error envelope", async () => {
    await expect(
      deleteJobRole(async () => jsonResult({ code: "JOB_ROLE_IN_USE" }, 409), jobRole.id),
    ).resolves.toBe("failure");
  });

  it("lists job roles from the catalogue path and decodes the complete response", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult([jobRole]));

    await expect(listJobRoles(request)).resolves.toEqual({
      status: "success",
      jobRoles: [jobRole],
    });
    expect(request).toHaveBeenCalledWith("/api/job-roles");
  });

  it("creates a job role with the exact JSON request and decodes the response", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(jobRole));
    const input = { name: jobRole.name };

    await expect(createJobRole(request, input)).resolves.toEqual({ status: "success", jobRole });
    expect(request).toHaveBeenCalledWith("/api/job-roles", {
      method: "POST",
      headers: { Accept: "application/json", "Content-Type": "application/json" },
      body: JSON.stringify(input),
    });
  });

  it("updates a job role with the exact resource path and JSON request", async () => {
    const updated = { ...jobRole, name: "Director" };
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(updated));
    const input = { name: updated.name };

    await expect(updateJobRole(request, jobRole.id, input)).resolves.toEqual({
      status: "success",
      jobRole: updated,
    });
    expect(request).toHaveBeenCalledWith(`/api/job-roles/${jobRole.id}`, {
      method: "PUT",
      headers: { Accept: "application/json", "Content-Type": "application/json" },
      body: JSON.stringify(input),
    });
  });

  it("deletes a job role with the exact resource path", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue({
      kind: "success",
      response: new Response(null, { status: 204 }),
    });

    await expect(deleteJobRole(request, jobRole.id)).resolves.toBe("deleted");
    expect(request).toHaveBeenCalledWith(`/api/job-roles/${jobRole.id}`, { method: "DELETE" });
  });

  it("interprets JOB_ROLE_IN_USE only from the conflict response", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(
      jsonResult(
        {
          code: "JOB_ROLE_IN_USE",
          status: 409,
          message: "In use",
          path: "/api/job-roles",
          traceId: "added",
        },
        409,
      ),
    );

    await expect(deleteJobRole(request, jobRole.id)).resolves.toBe("in-use");
  });

  it.each([
    ["anonymous request", async () => ({ kind: "anonymous" }) as ApiRequestResult],
    ["access-denied request", async () => ({ kind: "access-denied" }) as ApiRequestResult],
    ["non-OK response", async () => jsonResult({}, 500)],
    ["malformed response", async () => jsonResult({ id: jobRole.id })],
    [
      "invalid JSON",
      async () => ({ kind: "success", response: new Response("not json") }) as ApiRequestResult,
    ],
  ])("returns a safe failure for a %s", async (_label, implementation) => {
    await expect(listJobRoles(implementation)).resolves.toEqual({ status: "failure" });
  });

  it.each([
    [
      "wrong status",
      jsonResult(
        {
          code: "JOB_ROLE_IN_USE",
          status: 409,
          message: "In use",
          path: "/api/job-roles",
          traceId: "added",
        },
        500,
      ),
    ],
    [
      "wrong code",
      jsonResult(
        { code: "OTHER_CONFLICT", status: 409, message: "Other", path: "/api/job-roles" },
        409,
      ),
    ],
    [
      "malformed JSON",
      { kind: "success", response: new Response("not json", { status: 409 }) } as ApiRequestResult,
    ],
  ])("returns failure when a delete conflict has the %s", async (_label, result) => {
    await expect(deleteJobRole(async () => result, jobRole.id)).resolves.toBe("failure");
  });
});
