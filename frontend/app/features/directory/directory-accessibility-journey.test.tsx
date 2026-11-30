import { screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes, useParams } from "react-router";
import { beforeEach, describe, expect, it, vi } from "vitest";

import type { DirectoryPersonDetail, DirectoryPersonSummary } from "../../api/generated/types.gen";
import { renderWithTheme } from "../../test/render";
import { DirectoryPage } from "./directory-page";

const hooks = vi.hoisted(() => ({
  useDirectoryPerson: vi.fn(),
  useDirectorySearch: vi.fn(),
}));

vi.mock("./use-directory-person", () => ({
  useDirectoryPerson: hooks.useDirectoryPerson,
}));

vi.mock("./use-directory-search", () => ({
  useDirectorySearch: hooks.useDirectorySearch,
}));

const summary: DirectoryPersonSummary = {
  friendlyName: "Ada",
  fullName: "Ada Lovelace",
  jobRole: "Principal Engineer",
  personId: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
  positionId: "118f09e0-7c21-7a12-9c4e-1f41d80e147b",
  snippet: null,
  team: "Platform",
};

const detail: DirectoryPersonDetail = {
  summary,
  fields: [],
  managerChain: { items: [], total: 0 },
  directReports: { items: [], total: 0 },
  peers: { items: [], total: 0 },
};

function RoutedDirectory() {
  const { personId } = useParams();
  return <DirectoryPage personId={personId} />;
}

describe("Directory keyboard accessibility journey", () => {
  beforeEach(() => {
    hooks.useDirectorySearch.mockReturnValue({
      state: {
        status: "loaded",
        page: { people: [summary], page: 0, size: 25, totalElements: 1, totalPages: 1 },
      },
      retry: vi.fn(),
    });
    hooks.useDirectoryPerson.mockReturnValue({
      state: { status: "loaded", detail },
      retry: vi.fn(),
    });
  });

  it("opens, announces, closes, and restores focus without a modal trap", async () => {
    const user = userEvent.setup();
    renderWithTheme(
      <MemoryRouter initialEntries={["/directory?query=Ada"]}>
        <Routes>
          <Route path="/directory" element={<RoutedDirectory />} />
          <Route path="/directory/people/:personId" element={<RoutedDirectory />} />
        </Routes>
      </MemoryRouter>,
    );

    const card = screen.getByRole("link", { name: /Ada/ });
    for (let step = 0; step < 10 && document.activeElement !== card; step += 1) await user.tab();
    expect(card).toHaveFocus();
    await user.keyboard("{Enter}");

    const profile = await screen.findByRole("region", { name: "Ada profile" });
    expect(within(profile).getByRole("heading", { level: 2, name: "Ada" })).toHaveFocus();
    expect(screen.getByRole("status")).toHaveTextContent("Viewing Ada");
    expect(profile).toBeVisible();
    expect(screen.queryByRole("dialog")).toBeNull();

    await user.keyboard("{Escape}");
    expect(screen.getByRole("link", { name: /Ada/ })).toHaveFocus();
    expect(screen.queryByRole("region", { name: "Ada profile" })).toBeNull();
  });
});
