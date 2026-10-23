import { describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { createTeam, listTeams, updateTeam } from "./api";

const team = { id: "team-1", name: "Platform", colour: "#123abc" };

function jsonResult(payload: unknown, status = 200): ApiRequestResult {
  return {
    kind: "success",
    response: new Response(JSON.stringify(payload), {
      status,
      headers: { "Content-Type": "application/json" },
    }),
  };
}

describe("teams API", () => {
  it("lists teams from the catalogue path and decodes the complete response", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult([team]));

    await expect(listTeams(request)).resolves.toEqual({ status: "success", teams: [team] });
    expect(request).toHaveBeenCalledWith("/api/teams");
  });

  it("creates a team with the exact JSON request and decodes the response", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(team));
    const input = { name: "Platform", colour: "#123abc" };

    await expect(createTeam(request, input)).resolves.toEqual({ status: "success", team });
    expect(request).toHaveBeenCalledWith("/api/teams", {
      method: "POST",
      headers: { Accept: "application/json", "Content-Type": "application/json" },
      body: JSON.stringify(input),
    });
  });

  it("updates a team with the exact resource path and JSON request", async () => {
    const updated = { ...team, name: "Core Platform" };
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(updated));
    const input = { name: updated.name, colour: updated.colour };

    await expect(updateTeam(request, team.id, input)).resolves.toEqual({ status: "success", team: updated });
    expect(request).toHaveBeenCalledWith(`/api/teams/${team.id}`, {
      method: "PUT",
      headers: { Accept: "application/json", "Content-Type": "application/json" },
      body: JSON.stringify(input),
    });
  });

  it.each([
    ["anonymous request", async () => ({ kind: "anonymous" }) as ApiRequestResult],
    ["access-denied request", async () => ({ kind: "access-denied" }) as ApiRequestResult],
    ["non-OK response", async () => jsonResult({}, 500)],
    ["malformed response", async () => jsonResult({ id: team.id })],
    ["invalid JSON", async () => ({ kind: "success", response: new Response("not json") }) as ApiRequestResult],
  ])("returns a safe failure for a %s", async (_label, implementation) => {
    await expect(listTeams(implementation)).resolves.toEqual({ status: "failure" });
  });
});
