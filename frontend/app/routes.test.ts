import { describe, expect, it } from "vitest";

import routes from "./routes";

describe("application routes", () => {
  it("registers the administrator history route", () => {
    expect(routes).toEqual(
      expect.arrayContaining([
        expect.objectContaining({ file: "routes/history.tsx", path: "history" }),
      ]),
    );
  });
  it("registers the Data landing page and its CSV and JSON workflows", () => {
    expect(routes).toEqual(
      expect.arrayContaining([
        expect.objectContaining({
          file: "routes/organisation-data.tsx",
          path: "organisation-data",
        }),
        expect.objectContaining({
          file: "routes/organisation-data-csv.tsx",
          path: "organisation-data/csv",
        }),
        expect.objectContaining({
          file: "routes/organisation-data-json.tsx",
          path: "organisation-data/json",
        }),
      ]),
    );
    expect(routes.some((registered) => registered.path === ["users", "import"].join("/"))).toBe(
      false,
    );
  });

  it("registers the employee directory independently from administrator People", () => {
    expect(routes).toEqual(
      expect.arrayContaining([
        expect.objectContaining({ file: "routes/directory.tsx", path: "directory" }),
        expect.objectContaining({
          file: "routes/directory-person.tsx",
          path: "directory/people/:personId",
        }),
        expect.objectContaining({ file: "routes/users.tsx", path: "users" }),
      ]),
    );
  });

  it("registers administrator directory-field management as a separate route", () => {
    expect(routes).toEqual(
      expect.arrayContaining([
        expect.objectContaining({ file: "routes/profile-fields.tsx", path: "directory-fields" }),
      ]),
    );
  });
});
