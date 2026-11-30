import { fireEvent, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { beforeEach, describe, expect, it, vi } from "vitest";

import type { DirectoryPersonDetail } from "../../api/generated/types.gen";
import { renderWithTheme } from "../../test/render";
import { PersonDetail } from "./person-detail";

const personHook = vi.hoisted(() => ({ useDirectoryPerson: vi.fn() }));
const session = vi.hoisted(() => ({ request: vi.fn() }));

vi.mock("./use-directory-person", () => ({
  useDirectoryPerson: personHook.useDirectoryPerson,
}));

vi.mock("../../auth/session-context", () => ({
  useSession: () => ({ request: session.request }),
}));

const personId = "018f09e0-7c21-7a12-9c4e-1f41d80e147b";
const definitionId = "118f09e0-7c21-7a12-9c4e-1f41d80e147b";

const detail: DirectoryPersonDetail = {
  summary: {
    friendlyName: "Ada",
    fullName: "Ada Lovelace",
    jobRole: "Principal Engineer",
    personId,
    positionId: "218f09e0-7c21-7a12-9c4e-1f41d80e147b",
    snippet: null,
    team: "Platform",
  },
  fields: [
    { definitionId, stableKey: "pronouns", label: "Pronouns", type: "text", value: "she/her" },
    { definitionId, stableKey: "location", label: "Location", type: "text", value: "London" },
    {
      definitionId,
      stableKey: "responsibilities",
      label: "Responsibilities",
      type: "text",
      value: "Technical strategy",
    },
    { definitionId, stableKey: "skills", label: "Skills", type: "tags", values: ["Java"] },
    {
      definitionId,
      stableKey: "links",
      label: "Links",
      type: "links",
      values: [
        {
          id: definitionId,
          label: "LinkedIn",
          type: "LINKEDIN",
          url: "https://linkedin.com/in/ada",
        },
      ],
    },
    { definitionId, stableKey: "budget", label: "Budget", type: "decimal", value: "10.50" },
  ],
  managerChain: { items: [], total: 0 },
  directReports: { items: [], total: 0 },
  peers: { items: [], total: 0 },
};

describe("PersonDetail", () => {
  beforeEach(() => {
    personHook.useDirectoryPerson.mockReset();
    session.request.mockReset();
  });

  it("focuses and announces a loaded route-backed detail without trapping focus", () => {
    personHook.useDirectoryPerson.mockReturnValue({
      state: { status: "loaded", detail },
      retry: vi.fn(),
    });
    renderWithTheme(
      <MemoryRouter>
        <PersonDetail onClose={vi.fn()} personId={personId} />
      </MemoryRouter>,
    );

    expect(screen.getByRole("heading", { level: 2, name: "Ada" })).toHaveFocus();
    expect(screen.getByRole("status")).toHaveTextContent("Viewing Ada");
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    expect(screen.getByRole("region", { name: "Ada profile" })).toBeInTheDocument();
  });

  it("groups visible profile values and leaves empty sections absent", () => {
    personHook.useDirectoryPerson.mockReturnValue({
      state: { status: "loaded", detail },
      retry: vi.fn(),
    });
    renderWithTheme(
      <MemoryRouter>
        <PersonDetail onClose={vi.fn()} personId={personId} />
      </MemoryRouter>,
    );

    for (const heading of [
      "About",
      "Availability",
      "Responsibilities",
      "Skills and expertise",
      "Custom fields",
      "Links",
    ]) {
      expect(screen.getByRole("heading", { name: heading })).toBeInTheDocument();
    }
    expect(screen.queryByRole("heading", { name: "Contact" })).not.toBeInTheDocument();
    expect(screen.queryByRole("heading", { name: "Organisation" })).not.toBeInTheDocument();
    expect(screen.getByRole("link", { name: "LinkedIn" })).toHaveAttribute(
      "rel",
      "noopener noreferrer",
    );
  });

  it("supports loading, unavailable, failure/retry, close, and Escape states", () => {
    const retry = vi.fn();
    const close = vi.fn();
    personHook.useDirectoryPerson.mockReturnValue({ state: { status: "loading" }, retry });
    const rendered = renderWithTheme(
      <MemoryRouter>
        <PersonDetail onClose={close} personId={personId} />
      </MemoryRouter>,
    );
    expect(screen.getByRole("progressbar", { name: "Loading person" })).toBeInTheDocument();

    personHook.useDirectoryPerson.mockReturnValue({ state: { status: "unavailable" }, retry });
    rendered.rerender(
      <MemoryRouter>
        <PersonDetail onClose={close} personId={personId} />
      </MemoryRouter>,
    );
    expect(screen.getByText("This person isn’t available in the directory.")).toBeInTheDocument();

    personHook.useDirectoryPerson.mockReturnValue({ state: { status: "error" }, retry });
    rendered.rerender(
      <MemoryRouter>
        <PersonDetail onClose={close} personId={personId} />
      </MemoryRouter>,
    );
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    expect(retry).toHaveBeenCalledOnce();
    fireEvent.click(screen.getByRole("button", { name: "Close profile" }));
    expect(close).toHaveBeenCalledOnce();
  });

  it.each(["loading", "unavailable", "error", "loaded"] as const)(
    "closes the active %s detail route on Escape regardless of current focus",
    (status) => {
      const close = vi.fn();
      personHook.useDirectoryPerson.mockReturnValue({
        state: status === "loaded" ? { status, detail } : { status },
        retry: vi.fn(),
      });
      const rendered = renderWithTheme(
        <MemoryRouter>
          <PersonDetail onClose={close} personId={personId} />
        </MemoryRouter>,
      );

      document.body.focus();
      fireEvent.keyDown(document, { key: "Escape" });
      expect(close).toHaveBeenCalledOnce();
      rendered.unmount();
      fireEvent.keyDown(document, { key: "Escape" });
      expect(close).toHaveBeenCalledOnce();
    },
  );
});
