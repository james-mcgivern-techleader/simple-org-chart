import { fireEvent, screen } from "@testing-library/react";
import { MemoryRouter, Route, Routes, useLocation, useNavigate, useParams } from "react-router";
import { describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import { DirectoryPage } from "./directory-page";

const search = vi.hoisted(() => ({ useDirectorySearch: vi.fn() }));

vi.mock("./use-directory-search", () => ({
  useDirectorySearch: search.useDirectorySearch,
}));

vi.mock("./person-detail", () => ({
  PersonDetail: ({ onClose, personId }: { onClose: () => void; personId: string }) => (
    <section aria-label="Selected person">
      <output>{personId}</output>
      <button onClick={onClose} type="button">
        Close profile
      </button>
    </section>
  ),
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

  it("opens a card by route, preserves search state, and restores card focus on close", () => {
    const selected = {
      friendlyName: "Ada",
      fullName: "Ada Lovelace",
      jobRole: "Principal Engineer",
      personId: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
      positionId: "118f09e0-7c21-7a12-9c4e-1f41d80e147b",
      snippet: null,
      team: "Platform",
    };
    search.useDirectorySearch.mockReturnValue({
      state: {
        status: "loaded",
        page: { people: [selected], page: 2, size: 25, totalElements: 1, totalPages: 3 },
      },
      retry: vi.fn(),
    });

    function RoutedDirectory() {
      const { personId } = useParams();
      return <DirectoryPage personId={personId} />;
    }

    renderWithTheme(
      <MemoryRouter initialEntries={["/directory?query=Ada&page=2"]}>
        <Routes>
          <Route path="/directory" element={<RoutedDirectory />} />
          <Route path="/directory/people/:personId" element={<RoutedDirectory />} />
        </Routes>
        <LocationProbe />
      </MemoryRouter>,
    );

    fireEvent.click(screen.getByRole("link", { name: /Ada/ }));
    expect(screen.getByRole("status", { name: "Current URL" })).toHaveTextContent(
      `/directory/people/${selected.personId}?query=Ada&page=2`,
    );
    fireEvent.click(screen.getByRole("button", { name: "Close profile" }));
    expect(screen.getByRole("status", { name: "Current URL" })).toHaveTextContent(
      "/directory?query=Ada&page=2",
    );
    expect(screen.getByRole("link", { name: /Ada/ })).toHaveFocus();
  });

  it("restores the originating card focus after browser back", () => {
    const selected = {
      friendlyName: "Ada",
      fullName: "Ada Lovelace",
      jobRole: "Principal Engineer",
      personId: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
      positionId: "118f09e0-7c21-7a12-9c4e-1f41d80e147b",
      snippet: null,
      team: null,
    };
    search.useDirectorySearch.mockReturnValue({
      state: {
        status: "loaded",
        page: { people: [selected], page: 0, size: 25, totalElements: 1, totalPages: 1 },
      },
      retry: vi.fn(),
    });

    function RoutedDirectory() {
      const { personId } = useParams();
      return <DirectoryPage personId={personId} />;
    }
    function BackButton() {
      const navigate = useNavigate();
      return (
        <button onClick={() => navigate(-1)} type="button">
          Browser back
        </button>
      );
    }

    renderWithTheme(
      <MemoryRouter initialEntries={["/directory"]}>
        <BackButton />
        <Routes>
          <Route path="/directory" element={<RoutedDirectory />} />
          <Route path="/directory/people/:personId" element={<RoutedDirectory />} />
        </Routes>
      </MemoryRouter>,
    );

    fireEvent.click(screen.getByRole("link", { name: /Ada/ }));
    fireEvent.click(screen.getByRole("button", { name: "Browser back" }));
    expect(screen.getByRole("link", { name: /Ada/ })).toHaveFocus();
  });
});
