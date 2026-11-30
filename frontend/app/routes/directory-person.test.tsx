import { screen } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router";
import { describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../test/render";
import DirectoryPersonRoute from "./directory-person";

vi.mock("../features/directory/directory-page", () => ({
  DirectoryPage: ({ personId }: { personId?: string }) => (
    <output aria-label="Selected person ID">{personId}</output>
  ),
}));

describe("DirectoryPersonRoute", () => {
  it("loads a directly bookmarked person ID from the stable route", () => {
    const personId = "018f09e0-7c21-7a12-9c4e-1f41d80e147b";
    renderWithTheme(
      <MemoryRouter initialEntries={[`/directory/people/${personId}`]}>
        <Routes>
          <Route path="/directory/people/:personId" element={<DirectoryPersonRoute />} />
        </Routes>
      </MemoryRouter>,
    );

    expect(screen.getByRole("status", { name: "Selected person ID" })).toHaveTextContent(personId);
  });
});
