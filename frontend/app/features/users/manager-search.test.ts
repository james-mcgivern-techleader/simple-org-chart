import { describe, expect, it } from "vitest";

import {
  filterManagerOptions,
  managerSearchIssue,
  managerSearchSeed,
} from "./manager-search";
import {
  decodeManagerOption,
  decodeManagerOptions,
  type ManagerOption,
} from "./model";

const managers: ManagerOption[] = [
  { id: "1", fullName: "Li Wei", email: "li@example.com", jobRoleId: "director" },
  { id: "2", fullName: "Liam Smith", email: "liam@example.com", jobRoleId: null },
  { id: "3", fullName: "LI WEN", email: "wen@example.com", jobRoleId: "lead" },
  { id: "4", fullName: "Ali Jones", email: "ali@example.com", jobRoleId: "manager" },
];

describe("manager search decoding", () => {
  it("decodes the narrow search response", () => {
    expect(decodeManagerOption(managers[0])).toEqual(managers[0]);
  });

  it("accepts nullable job roles and ignores unrelated user fields", () => {
    expect(decodeManagerOption({
      ...managers[1],
      managerId: "manager-id",
      teamId: null,
      roles: ["USER"],
    })).toEqual(managers[1]);
  });

  it("rejects malformed options", () => {
    expect(decodeManagerOption({ ...managers[0], id: 1 })).toBeNull();
    expect(decodeManagerOption({ ...managers[0], fullName: null })).toBeNull();
    expect(decodeManagerOption({ ...managers[0], email: undefined })).toBeNull();
    expect(decodeManagerOption({ ...managers[0], jobRoleId: 42 })).toBeNull();
    expect(decodeManagerOption({ ...managers[0], jobRoleId: undefined, jobRole: "Director" })).toBeNull();
  });

  it("decodes arrays atomically", () => {
    expect(decodeManagerOptions(managers)).toEqual(managers);
    expect(decodeManagerOptions({ managers })).toBeNull();
    expect(decodeManagerOptions([managers[0], { ...managers[1], email: null }])).toBeNull();
  });
});

describe("manager search validation", () => {
  it.each(["", "L", "Li"])("treats %j as too short", (query) => {
    expect(managerSearchIssue(query)).toBe("too-short");
  });

  it("rejects leading whitespace without trimming the query", () => {
    expect(managerSearchIssue(" li")).toBe("leading-whitespace");
  });

  it("rejects queries longer than two hundred characters", () => {
    expect(managerSearchIssue("a".repeat(201))).toBe("too-long");
  });

  it("accepts trailing whitespace and the maximum length", () => {
    expect(managerSearchIssue("Li ")).toBeNull();
    expect(managerSearchIssue("a".repeat(200))).toBeNull();
  });

  it("derives a stable, raw three-character seed", () => {
    expect(managerSearchSeed("Li Wei")).toBe("li ");
    expect(managerSearchSeed("LI ")).toBe("li ");
    expect(managerSearchSeed("Li")).toBeNull();
    expect(managerSearchSeed(" li")).toBeNull();
  });
});

describe("local manager filtering", () => {
  it("uses case-insensitive literal contains matching and preserves API order", () => {
    expect(filterManagerOptions(managers, "LI W", "not-present").map(({ id }) => id))
      .toEqual(["1", "3"]);
  });

  it("keeps trailing whitespace significant", () => {
    expect(filterManagerOptions(managers, "Li ", "not-present").map(({ id }) => id))
      .toEqual(["1", "3", "4"]);
  });

  it("excludes the edited user and does not mutate the source array", () => {
    const original = [...managers];

    expect(filterManagerOptions(managers, "li", "2").map(({ id }) => id))
      .toEqual(["1", "3", "4"]);
    expect(managers).toEqual(original);
  });
});
