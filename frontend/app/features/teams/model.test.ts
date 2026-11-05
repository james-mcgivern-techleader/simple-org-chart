import { describe, expect, it } from "vitest";

import { decodeTeam, decodeTeamListItem, decodeTeams, toTeamOption } from "./model";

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
    expect(decodeTeams([
      { ...team, teamSize: 0 },
      { id: "team-2", name: "Delivery", colour: "blue", teamSize: 1 },
    ])).toBeNull();
  });

  it("decodes a team list item with a non-negative integer direct team size", () => {
    expect(decodeTeamListItem({ ...team, teamSize: 0 })).toEqual({ ...team, teamSize: 0 });
    expect(decodeTeamListItem({ ...team, teamSize: 12 })).toEqual({ ...team, teamSize: 12 });
  });

  it.each([
    team,
    { ...team, teamSize: -1 },
    { ...team, teamSize: 1.5 },
    { ...team, teamSize: "1" },
  ])("rejects an invalid direct team size", (value) => {
    expect(decodeTeamListItem(value)).toBeNull();
  });
});
