import { describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { createTeam, deleteTeam, getTeam, listTeams, searchTeams, updateTeam } from "./api";

const team = { id: "team-1", name: "Platform", colour: "#123abc" };
const listedTeam = { ...team, teamSize: 0 };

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
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult([listedTeam]));

    await expect(listTeams(request)).resolves.toEqual({ status: "success", teams: [listedTeam] });
    expect(request).toHaveBeenCalledWith("/api/teams");
  });

  it("searches teams with the exact raw query and decodes the complete response", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult([team]));

    await expect(searchTeams(request, "Pla ")).resolves.toEqual({ status: "success", teams: [team] });
    expect(request).toHaveBeenCalledWith("/api/teams/search?query=Pla+");
  });

  it("gets one team using an encoded path identifier", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(team));

    await expect(getTeam(request, "team/one")).resolves.toEqual({ status: "success", team });
    expect(request).toHaveBeenCalledWith("/api/teams/team%2Fone");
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

  it("deletes a team using the encoded resource path", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue({
      kind: "success",
      response: new Response(null, { status: 204 }),
    });

    await expect(deleteTeam(request, "team/one")).resolves.toBe("deleted");
    expect(request).toHaveBeenCalledWith("/api/teams/team%2Fone", { method: "DELETE" });
  });

  it("classifies only the exact in-use conflict", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult({ code: "TEAM_IN_USE" }, 409));

    await expect(deleteTeam(request, team.id)).resolves.toBe("in-use");
  });

  it.each([
    ["unknown conflict", async () => jsonResult({ code: "UNKNOWN" }, 409)],
    ["malformed conflict", async () => jsonResult({}, 409)],
    ["other status", async () => jsonResult({ code: "TEAM_IN_USE" }, 500)],
    ["anonymous request", async () => ({ kind: "anonymous" }) as ApiRequestResult],
    ["access-denied request", async () => ({ kind: "access-denied" }) as ApiRequestResult],
    ["invalid JSON", async () => ({
      kind: "success",
      response: new Response("not json", { status: 409 }),
    }) as ApiRequestResult],
    ["rejected request", async () => { throw new Error("network detail"); }],
  ])("returns failure for a %s delete response", async (_label, implementation) => {
    await expect(deleteTeam(implementation, team.id)).resolves.toBe("failure");
  });

  it.each([
    ["anonymous request", async () => ({ kind: "anonymous" }) as ApiRequestResult],
    ["access-denied request", async () => ({ kind: "access-denied" }) as ApiRequestResult],
    ["non-OK response", async () => jsonResult({}, 500)],
    ["malformed response", async () => jsonResult({ id: team.id })],
    ["invalid JSON", async () => ({ kind: "success", response: new Response("not json") }) as ApiRequestResult],
  ])("returns a safe failure for a %s", async (_label, implementation) => {
    await expect(listTeams(implementation)).resolves.toEqual({ status: "failure" });
    await expect(searchTeams(implementation, "Pla")).resolves.toEqual({ status: "failure" });
    await expect(getTeam(implementation, team.id)).resolves.toEqual({ status: "failure" });
  });
});
