import { describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { createJobRole, deleteJobRole, listJobRoles, updateJobRole } from "./api";

const jobRole = { id: "role-1", name: "Engineering Manager" };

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
  it("lists job roles from the catalogue path and decodes the complete response", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult([jobRole]));

    await expect(listJobRoles(request)).resolves.toEqual({ status: "success", jobRoles: [jobRole] });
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
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult({ code: "JOB_ROLE_IN_USE" }, 409));

    await expect(deleteJobRole(request, jobRole.id)).resolves.toBe("in-use");
  });

  it.each([
    ["anonymous request", async () => ({ kind: "anonymous" }) as ApiRequestResult],
    ["access-denied request", async () => ({ kind: "access-denied" }) as ApiRequestResult],
    ["non-OK response", async () => jsonResult({}, 500)],
    ["malformed response", async () => jsonResult({ id: jobRole.id })],
    ["invalid JSON", async () => ({ kind: "success", response: new Response("not json") }) as ApiRequestResult],
  ])("returns a safe failure for a %s", async (_label, implementation) => {
    await expect(listJobRoles(implementation)).resolves.toEqual({ status: "failure" });
  });

  it.each([
    ["wrong status", jsonResult({ code: "JOB_ROLE_IN_USE" }, 500)],
    ["wrong code", jsonResult({ code: "OTHER_CONFLICT" }, 409)],
    ["malformed JSON", { kind: "success", response: new Response("not json", { status: 409 }) } as ApiRequestResult],
  ])("returns failure when a delete conflict has the %s", async (_label, result) => {
    await expect(deleteJobRole(async () => result, jobRole.id)).resolves.toBe("failure");
  });
});
