import { describe, expect, it } from "vitest";
import { toJobRoleOption } from "./model";

describe("job-roles option projection", () => {
  it("projects the identifier and name for a picker", () => {
    const jobRole = { id: "0199aabb-1234-7abc-8def-0123456789ab", name: "Platform" };
    expect(toJobRoleOption(jobRole)).toEqual({
      id: "0199aabb-1234-7abc-8def-0123456789ab",
      name: "Platform",
    });
  });
});
