import { describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { listDirectoryPeople } from "./api";

const person = {
  friendlyName: "Ada",
  fullName: "Ada Lovelace",
  jobRole: "Principal Engineer",
  personId: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
  photoUrl: "/api/directory/people/018f09e0-7c21-7a12-9c4e-1f41d80e147b/photo",
  positionId: "118f09e0-7c21-7a12-9c4e-1f41d80e147b",
  snippet: "Distributed systems",
  team: "Platform",
};

function jsonResult(payload: unknown, status = 200): ApiRequestResult {
  return {
    kind: "success",
    response: new Response(JSON.stringify(payload), {
      status,
      headers: { "Content-Type": "application/json" },
    }),
  };
}

describe("listDirectoryPeople", () => {
  it("encodes the complete page query and parses the generated response contract", async () => {
    const request = vi
      .fn<ApiRequest>()
      .mockResolvedValue(
        jsonResult({ people: [person], page: 2, size: 25, totalElements: 51, totalPages: 3 }),
      );

    const result = await listDirectoryPeople(request, {
      query: "Ada & Grace",
      page: 2,
      size: 25,
    });

    expect(request).toHaveBeenCalledOnce();
    expect(request.mock.calls[0]).toEqual([
      "/api/directory/people?query=Ada+%26+Grace&page=2&size=25",
      { method: "GET" },
    ]);
    expect(result).toEqual({
      status: "success",
      page: { people: [person], page: 2, size: 25, totalElements: 51, totalPages: 3 },
    });
  });

  it("fails closed when a successful response is malformed", async () => {
    const request = vi
      .fn<ApiRequest>()
      .mockResolvedValue(jsonResult({ people: [person], page: 0, size: 25 }));

    await expect(listDirectoryPeople(request, { query: "", page: 0, size: 25 })).resolves.toEqual({
      status: "failure",
    });
  });

  it("returns a safe failure for transport and HTTP errors", async () => {
    const httpFailure = vi.fn<ApiRequest>().mockResolvedValue(jsonResult({}, 503));
    const transportFailure = vi.fn<ApiRequest>().mockRejectedValue(new Error("offline"));

    await expect(
      listDirectoryPeople(httpFailure, { query: "Ada", page: 0, size: 25 }),
    ).resolves.toEqual({ status: "failure" });
    await expect(
      listDirectoryPeople(transportFailure, { query: "Ada", page: 0, size: 25 }),
    ).resolves.toEqual({ status: "failure" });
  });
});
