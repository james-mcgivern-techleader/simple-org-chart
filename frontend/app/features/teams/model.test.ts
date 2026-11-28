import { describe, expect, it } from "vitest";
import { toTeamOption } from "./model";

describe("teams option projection", () => {
  it("projects the identifier and name for a picker", () => {
    const team = {
      id: "0199aabb-5678-7abc-8def-0123456789ab",
      name: "Platform",
      colour: "#123abc",
    };
    expect(toTeamOption(team)).toEqual({
      id: "0199aabb-5678-7abc-8def-0123456789ab",
      name: "Platform",
    });
  });
});
