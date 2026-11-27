import { describe, expect, it } from "vitest";

import type { TeamRequest } from "./generated/types.gen";
import { zApiError, zListTeamsResponse, zTeamRequest } from "./generated/zod.gen";
import { parseApiResponse } from "./parse-response";

const id = "019b02b0-1234-7000-8000-123456789abc";
const teamRequest = { name: "Platform", colour: "#123abc" } satisfies TeamRequest;

describe("generated API response boundary", () => {
  it("returns documented team fields and strips additive server fields", () => {
    expect(parseApiResponse(zListTeamsResponse, [
      { id, name: "Platform", colour: "#123abc", teamSize: 1, added: true },
    ])).toEqual([{ id, name: "Platform", colour: "#123abc", teamSize: 1 }]);
  });

  it.each([
    { id, name: "Platform", colour: 7, teamSize: 1 },
    { id, name: "Platform", teamSize: 1 },
    { id: "invalid", name: "Platform", colour: "#123abc", teamSize: 1 },
    { id, name: "Platform", colour: "#123abc", teamSize: -1 },
    { id, name: "Platform", colour: "#123abc", teamSize: 1.5 },
    { id, name: "Platform", colour: "#123abc", teamSize: "1" },
  ])("returns null for a structurally invalid team item: %j", (value) => {
    expect(parseApiResponse(zListTeamsResponse, [value])).toBeNull();
  });

  it.each([null, {}])("returns null for a non-array team response: %j", (value) => {
    expect(parseApiResponse(zListTeamsResponse, value)).toBeNull();
  });

  it("accepts additive error fields and returns only documented fields", () => {
    const error = { status: 409, code: "X", message: "x", path: "/api/x", traceId: "new" };

    expect(zApiError.safeParse(error).success).toBe(true);
    expect(parseApiResponse(zApiError, error)).toEqual({
      status: 409, code: "X", message: "x", path: "/api/x",
    });
  });

  it("rejects an error missing its required status", () => {
    expect(parseApiResponse(zApiError, { code: "X", message: "x", path: "/api/x" })).toBeNull();
  });

  it("accepts a request assignable to the generated request type", () => {
    expect(zTeamRequest.safeParse(teamRequest).success).toBe(true);
  });
});
