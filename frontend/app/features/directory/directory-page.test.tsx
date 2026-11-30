import { fireEvent, screen } from "@testing-library/react";
import { MemoryRouter, useLocation } from "react-router";
import { describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import { DirectoryPage } from "./directory-page";

const search = vi.hoisted(() => ({ useDirectorySearch: vi.fn() }));

vi.mock("./use-directory-search", () => ({
  useDirectorySearch: search.useDirectorySearch,
}));

function LocationProbe() {
  const location = useLocation();
  return <output aria-label="Current URL">{`${location.pathname}${location.search}`}</output>;
}

describe("DirectoryPage", () => {
  it("reads bookmarkable search state and resets the page when the query changes", () => {
    search.useDirectorySearch.mockReturnValue({
      state: {
        status: "loaded",
        page: { people: [], page: 3, size: 25, totalElements: 0, totalPages: 0 },
      },
      retry: vi.fn(),
    });

    renderWithTheme(
      <MemoryRouter initialEntries={["/directory?query=Ada&page=3"]}>
        <DirectoryPage />
        <LocationProbe />
      </MemoryRouter>,
    );

    expect(screen.getByRole("searchbox", { name: "Search people" })).toHaveValue("Ada");
    expect(search.useDirectorySearch).toHaveBeenCalledWith({ query: "Ada", page: 3, size: 25 });

    fireEvent.change(screen.getByRole("searchbox", { name: "Search people" }), {
      target: { value: "Grace Hopper" },
    });
    expect(screen.getByRole("status", { name: "Current URL" })).toHaveTextContent(
      "/directory?query=Grace+Hopper",
    );
  });

  it("renders loading, empty, failure, and safe retry states", () => {
    const retry = vi.fn();
    search.useDirectorySearch.mockReturnValue({ state: { status: "error" }, retry });
    const rendered = renderWithTheme(
      <MemoryRouter initialEntries={["/directory"]}>
        <DirectoryPage />
      </MemoryRouter>,
    );

    expect(screen.getByText("We couldn’t load the directory.")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    expect(retry).toHaveBeenCalledOnce();

    search.useDirectorySearch.mockReturnValue({ state: { status: "loading" }, retry });
    rendered.rerender(
      <MemoryRouter initialEntries={["/directory"]}>
        <DirectoryPage />
      </MemoryRouter>,
    );
    expect(screen.getByRole("progressbar", { name: "Loading directory" })).toBeInTheDocument();

    search.useDirectorySearch.mockReturnValue({
      state: {
        status: "loaded",
        page: { people: [], page: 0, size: 25, totalElements: 0, totalPages: 0 },
      },
      retry,
    });
    rendered.rerender(
      <MemoryRouter initialEntries={["/directory"]}>
        <DirectoryPage />
      </MemoryRouter>,
    );
    expect(screen.getByText("No people found")).toBeInTheDocument();
  });
});
