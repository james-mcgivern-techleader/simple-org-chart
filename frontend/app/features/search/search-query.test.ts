import { describe, expect, it } from "vitest";

import { searchIssue, searchSeed } from "./search-query";

describe("shared search query rules", () => {
  it.each(["", "L", "Li"])("treats %j as too short", (query) => {
    expect(searchIssue(query)).toBe("too-short");
  });

  it("rejects leading whitespace and overlength values without trimming", () => {
    expect(searchIssue(" li")).toBe("leading-whitespace");
    expect(searchIssue("a".repeat(201))).toBe("too-long");
  });

  it("accepts trailing whitespace and derives a normalized raw seed", () => {
    expect(searchIssue("Li ")).toBeNull();
    expect(searchIssue("a".repeat(200))).toBeNull();
    expect(searchSeed("Li Wei")).toBe("li ");
    expect(searchSeed("LI ")).toBe("li ");
  });
});
