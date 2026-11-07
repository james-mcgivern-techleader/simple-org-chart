import { describe, expect, it } from "vitest";

import routes from "./routes";

describe("application routes", () => {
  it("registers the administrator organisation-data entry route", () => {
    expect(routes).toContainEqual(expect.objectContaining({
      file: "routes/organisation-data.tsx",
      path: "organisation-data",
    }));
  });
});
