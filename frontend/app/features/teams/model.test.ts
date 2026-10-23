import { describe, expect, it } from "vitest";

import { decodeTeam, decodeTeams, toTeamOption } from "./model";

const team = { id: "team-1", name: "Platform", colour: "#123abc" };

describe("team model", () => {
  it("decodes a valid team and derives its option projection", () => {
    const decoded = decodeTeam(team);

    expect(decoded).toEqual(team);
    expect(decoded && toTeamOption(decoded)).toEqual({ id: "team-1", name: "Platform" });
  });

  it.each([
    { ...team, colour: "#123ABC" },
    { ...team, colour: "123abc" },
    { ...team, colour: "#123ab" },
    { ...team, colour: "#123abcd" },
  ])("rejects a team whose colour is not a strict lowercase hex value", (value) => {
    expect(decodeTeam(value)).toBeNull();
  });

  it("rejects the complete team list when any item is invalid", () => {
    expect(decodeTeams([team, { id: "team-2", name: "Delivery", colour: "blue" }])).toBeNull();
  });
});
