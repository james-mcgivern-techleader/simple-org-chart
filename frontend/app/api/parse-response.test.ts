import { describe, expect, it } from "vitest";

import type { TeamRequest } from "./generated/types.gen";
import {
  zApiError,
  zImportIdempotencyKey,
  zListTeamsResponse,
  zTeamRequest,
} from "./generated/zod.gen";
import { parseApiResponse } from "./parse-response";

const id = "019b02b0-1234-7000-8000-123456789abc";
const teamRequest = { name: "Platform", colour: "#123abc" } satisfies TeamRequest;

describe("generated API response boundary", () => {
  it.each([
    "80000000-0000-0000-0000-000000000001",
    "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
    "AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE",
  ])("accepts backend UUID syntax without version or variant restrictions: %s", (uuid) => {
    const team = { id: uuid, name: "Imported", colour: "#123abc", teamSize: 1 };
    expect(parseApiResponse(zListTeamsResponse, [team])).toEqual([team]);
  });

  it.each([
    ["80000000-0000-0000-0000-000000000001", true],
    ["aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee", true],
    ["AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE", false],
    ["1-1-1-1-1", false],
    ["80000000000000000000000000000001", false],
    ["80000000-0000-0000-0000-00000000000g", false],
    ["80000000-0000-0000-0000-000000000001\n", false],
    [" 80000000-0000-0000-0000-000000000001", false],
    ["{80000000-0000-0000-0000-000000000001}", false],
  ])("matches backend lowercase idempotency key grammar for %s", (value, accepted) => {
    expect(zImportIdempotencyKey.safeParse(value).success).toBe(accepted);
  });

  it.each([
    "1-1-1-1-1",
    "80000000000000000000000000000001",
    "80000000-0000-0000-0000-00000000000g",
    "80000000-0000-0000-0000-000000000001\n",
    " 80000000-0000-0000-0000-000000000001",
    "{80000000-0000-0000-0000-000000000001}",
  ])("rejects malformed UUID syntax in generated response fields: %s", (uuid) => {
    expect(
      parseApiResponse(zListTeamsResponse, [
        { id: uuid, name: "Imported", colour: "#123abc", teamSize: 1 },
      ]),
    ).toBeNull();
  });

  it("returns documented team fields and strips additive server fields", () => {
    expect(
      parseApiResponse(zListTeamsResponse, [
        { id, name: "Platform", colour: "#123abc", teamSize: 1, added: true },
      ]),
    ).toEqual([{ id, name: "Platform", colour: "#123abc", teamSize: 1 }]);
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
      status: 409,
      code: "X",
      message: "x",
      path: "/api/x",
    });
  });

  it("rejects an error missing its required status", () => {
    expect(parseApiResponse(zApiError, { code: "X", message: "x", path: "/api/x" })).toBeNull();
  });

  it("accepts a request assignable to the generated request type", () => {
    expect(zTeamRequest.safeParse(teamRequest).success).toBe(true);
  });
});
