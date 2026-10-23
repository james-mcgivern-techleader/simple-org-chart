import { describe, expect, it } from "vitest";

import type { UserSearchOption } from "./model";
import {
  filterUserSearchOptions,
  userSearchIssue,
  userSearchSeed,
} from "./user-search";

const options: UserSearchOption[] = [
  { id: "1", fullName: "Li Wei", email: "li@example.com", jobRoleId: "director", jobRoleName: "Director" },
  { id: "2", fullName: "Liam Smith", email: "liam@example.com", jobRoleId: null, jobRoleName: null },
  { id: "3", fullName: "LI WEN", email: "wen@example.com", jobRoleId: "lead", jobRoleName: "Lead" },
  { id: "4", fullName: "Ali Jones", email: "ali@example.com", jobRoleId: "manager", jobRoleName: "Manager" },
];

describe("user-search query rules", () => {
  it.each(["", "L", "Li"])("treats %j as too short", (query) => {
    expect(userSearchIssue(query)).toBe("too-short");
  });

  it("rejects leading whitespace and overlength queries without trimming", () => {
    expect(userSearchIssue(" li")).toBe("leading-whitespace");
    expect(userSearchIssue("a".repeat(201))).toBe("too-long");
  });

  it("accepts trailing whitespace and the maximum length", () => {
    expect(userSearchIssue("Li ")).toBeNull();
    expect(userSearchIssue("a".repeat(200))).toBeNull();
  });

  it("derives a case-normalized seed from the first three raw characters", () => {
    expect(userSearchSeed("Li Wei")).toBe("li ");
    expect(userSearchSeed("LI ")).toBe("li ");
    expect(userSearchSeed("Li")).toBeNull();
    expect(userSearchSeed(" li")).toBeNull();
  });
});

describe("local user-search filtering", () => {
  it("narrows by a case-insensitive literal name match while preserving API order", () => {
    expect(filterUserSearchOptions(options, "LI W").map(({ id }) => id)).toEqual(["1", "3"]);
  });

  it("keeps trailing whitespace significant", () => {
    expect(filterUserSearchOptions(options, "Li ").map(({ id }) => id)).toEqual(["1", "3", "4"]);
  });

  it("optionally excludes a user without mutating the source array", () => {
    const original = [...options];

    expect(filterUserSearchOptions(options, "li", "2").map(({ id }) => id)).toEqual(["1", "3", "4"]);
    expect(options).toEqual(original);
  });
});
