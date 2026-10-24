import { describe, expect, it } from "vitest";

import type { TeamSearchOption } from "./model";
import { filterTeamSearchOptions } from "./team-search";

const options: TeamSearchOption[] = [
  { id: "1", name: "Core Platform", colour: "#111111" },
  { id: "2", name: "Developer Platform", colour: "#222222" },
  { id: "3", name: "People", colour: "#333333" },
];

describe("local team-search filtering", () => {
  it("narrows by case-insensitive literal name while preserving API order", () => {
    expect(filterTeamSearchOptions(options, "PLAT").map(({ id }) => id)).toEqual(["1", "2"]);
  });

  it("keeps trailing whitespace significant without mutating the source", () => {
    const original = [...options];
    expect(filterTeamSearchOptions(options, "Core ").map(({ id }) => id)).toEqual(["1"]);
    expect(options).toEqual(original);
  });
});
