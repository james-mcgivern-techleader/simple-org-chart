import {
  act,
  fireEvent,
  screen,
  waitFor,
  within,
} from "@testing-library/react";
import { MemoryRouter, useLocation, useNavigate } from "react-router";
import { afterEach, describe, expect, it, vi } from "vitest";
import { SessionProvider } from "../../auth/session-context";
import { AuthBoundary } from "../../auth/auth-boundary";
import { renderWithTheme } from "../../test/render";
import { PositionsPage } from "./positions-page";
import {
  deferred,
  ids,
  json,
  mockFetch,
  person,
  positions,
} from "./test-support";
function Navigate() {
  const navigate = useNavigate();
  const location = useLocation();
  return (
    <>
      <output aria-label="Current location">{location.pathname}{location.search}</output>
      <button
        onClick={() => navigate(`/positions?editPositionId=${ids.occupied}`)}
      >
        Other position
      </button>
      <button
        onClick={() => navigate(`/positions?editPositionId=${ids.vacant}`)}
      >
        Original position
      </button>
    </>
  );
}
function renderPage(path = "/positions") {
  return renderWithTheme(
    <MemoryRouter initialEntries={[path]}>
      <SessionProvider>
        <AuthBoundary>
          <Navigate />
          <PositionsPage />
        </AuthBoundary>
      </SessionProvider>
    </MemoryRouter>,
  );
}
afterEach(() => {
  vi.unstubAllGlobals();
});
describe("PositionsPage", () => {
  it("denies non-admin access locally without catalogue requests", async () => {
    const fetch = mockFetch(undefined, false);
    renderPage();
    expect(
      await screen.findByRole("heading", { name: "Access denied" }),
    ).toBeInTheDocument();
    expect(fetch.mock.calls.map(([path]) => path)).toEqual([
      "/api/session",
      "/api/csrf",
    ]);
  });
  it("shows loading until the validated catalogue arrives", async () => {
    const pending = deferred<Response>();
    mockFetch((path) =>
      path === "/api/positions" ? pending.promise : undefined,
    );
    renderPage();
    expect(
      await screen.findByRole("progressbar", { name: "Loading positions" }),
    ).toBeInTheDocument();
    expect(
      screen.getByRole("button", { name: "Create position" }),
    ).toBeDisabled();
    await act(async () => pending.resolve(json(positions)));
    expect(
      await screen.findByRole("table", { name: "Positions" }),
    ).toBeInTheDocument();
  });
  it.each([
    null,
    [{ ...positions[0], jobRoleId: null }],
    [{ ...positions[0], jobRoleId: ids.user }],
  ])("fails closed for malformed catalogue %j", async (payload) => {
    mockFetch((path) =>
      path === "/api/positions" ? json(payload) : undefined,
    );
    renderPage();
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "couldn’t load positions",
    );
    expect(screen.queryByRole("table")).toBeNull();
    expect(
      screen.getByRole("button", { name: "Create position" }),
    ).toBeDisabled();
  });
  it("shows an empty state with an available create action", async () => {
    mockFetch((path) => (path === "/api/positions" ? json([]) : undefined));
    renderPage();
    expect(await screen.findByText("No positions found.")).toBeInTheDocument();
    expect(
      screen.getByRole("button", { name: "Create position" }),
    ).toBeEnabled();
  });
  it.each(["save", "cancel"])("canonicalizes uppercase deep links and preserves unrelated query parameters on %s", async (action) => {
    const fetch = mockFetch((_path, init) => init?.method === "PUT" ? json(positions[0]) : undefined);
    renderPage(`/positions?editPositionId=${ids.vacant.toUpperCase()}&view=all`);
    expect(await screen.findByRole("dialog", { name: "Edit position" })).toBeInTheDocument();
    expect(screen.getByRole("combobox", { name: "Job role" })).toHaveValue("Director");
    expect(screen.getByLabelText("Current location")).toHaveTextContent(`/positions?editPositionId=${ids.vacant}&view=all`);
    fireEvent.click(screen.getByRole("button", { name: action === "save" ? "Save changes" : "Cancel" }));
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
    expect(screen.getByLabelText("Current location")).toHaveTextContent("/positions?view=all");
    const writes = fetch.mock.calls.filter(([, init]) => init?.method === "PUT");
    if (action === "save") expect(writes.map(([path]) => path)).toEqual([`/api/positions/${ids.vacant}`]);
    else expect(writes).toHaveLength(0);
  });
  it("opens the exact deep-linked position and changes drafts on navigation", async () => {
    mockFetch();
    renderPage(`/positions?editPositionId=${ids.vacant}`);
    expect(
      await screen.findByRole("dialog", { name: "Edit position" }),
    ).toBeInTheDocument();
    expect(screen.getByRole("combobox", { name: "Job role" })).toHaveValue(
      "Director",
    );
    fireEvent.click(screen.getByText("Other position"));
    expect(
      await screen.findByRole("combobox", { name: "Job role" }),
    ).toHaveValue("Engineer");
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
  });
  it.each(["bad-id", ids.user, `${ids.vacant}&editPositionId=${ids.occupied}`])(
    "handles unavailable or ambiguous deep links: %s",
    async (id) => {
      mockFetch();
      renderPage(`/positions?editPositionId=${id}`);
      expect(await screen.findByRole("alert")).toHaveTextContent(
        "Position could not be found",
      );
      expect(screen.queryByRole("dialog")).toBeNull();
      fireEvent.click(screen.getByRole("button", { name: "Dismiss" }));
      expect(screen.queryByRole("alert")).toBeNull();
    },
  );
  it("fills by reusing the create-person dialog with this vacancy preselected and refreshes after success", async () => {
    let filled = false;
    const fetch = mockFetch((path, init) => {
      if (path === "/api/users" && init?.method === "POST") {
        filled = true;
        return json(
          {
            ...person,
            positionId: ids.vacant,
            supplierName: null,
            roles: ["USER"],
          },
          201,
        );
      }
      if (path === "/api/positions" && filled)
        return json([{ ...positions[0], occupant: person }]);
    });
    renderPage();
    fireEvent.click(
      await screen.findByRole("button", { name: "Fill Director" }),
    );
    fireEvent.click(screen.getByRole("button", { name: "Create a person" }));
    expect(screen.getByRole("combobox", { name: "Position" })).toHaveValue(
      "Vacant — Director",
    );
    fireEvent.change(screen.getByRole("textbox", { name: "Name" }), {
      target: { value: person.fullName },
    });
    fireEvent.change(screen.getByRole("textbox", { name: "Email" }), {
      target: { value: person.email },
    });
    fireEvent.click(screen.getByRole("button", { name: "Create" }));
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
    expect(
      await screen.findByRole("cell", { name: /Ada Lovelace/ }),
    ).toHaveTextContent(person.email);
    const post = fetch.mock.calls.find(
      ([path, init]) => path === "/api/users" && init?.method === "POST",
    );
    expect(JSON.parse(post![1]!.body as string).positionId).toBe(ids.vacant);
  });
  it("confirms moves, cancels without a write, and never displays duplicate occupancy", async () => {
    const pending = deferred<Response>();
    let moved = false;
    const fetch = mockFetch((path, init) => {
      if (path.startsWith("/api/users/search"))
        return json([{ ...person, positionId: ids.occupied }]);
      if (path.endsWith("/occupant") && init?.method === "PUT")
        return pending.promise;
      if (path === "/api/positions" && moved)
        return json([
          { ...positions[0], occupant: person },
          { ...positions[1], occupant: null },
        ]);
    });
    renderPage();
    fireEvent.click(
      await screen.findByRole("button", { name: "Fill Director" }),
    );
    fireEvent.change(screen.getByRole("combobox", { name: "User name" }), {
      target: { value: "Ada" },
    });
    fireEvent.click(
      await screen.findByRole("option", { name: /Ada Lovelace/ }),
    );
    fireEvent.click(screen.getByRole("button", { name: "Assign person" }));
    const confirm = screen.getByRole("dialog", {
      name: "Move person to vacant position?",
    });
    expect(confirm).toHaveTextContent("current position will become vacant");
    fireEvent.click(within(confirm).getByRole("button", { name: "Cancel" }));
    expect(fetch.mock.calls.some(([, init]) => init?.method === "PUT")).toBe(
      false,
    );
    fireEvent.click(
      await screen.findByRole("button", { name: "Assign person" }),
    );
    fireEvent.click(screen.getByRole("button", { name: "Confirm move" }));
    expect(
      await screen.findByRole("button", { name: "Assigning…" }),
    ).toBeDisabled();
    moved = true;
    await act(async () =>
      pending.resolve(json({ ...positions[0], occupant: person })),
    );
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
    const table = await screen.findByRole("table");
    expect(
      within(table).getAllByRole("cell", { name: /ada@example.com/ }),
    ).toHaveLength(1);
    expect(
      within(table).getByRole("button", { name: "Fill Engineer" }),
    ).toBeEnabled();
  });
});

it("retries the complete catalogue when a supporting role request failed", async () => {
  let failed = true;
  mockFetch((path) =>
    path === "/api/job-roles" && failed ? json({}, 500) : undefined,
  );
  renderPage();
  expect(await screen.findByRole("alert")).toHaveTextContent(
    "couldn’t load positions",
  );
  failed = false;
  fireEvent.click(screen.getByRole("button", { name: "Retry" }));
  expect(
    await screen.findByRole("table", { name: "Positions" }),
  ).toBeInTheDocument();
});
it("retains a selected existing person after a rejected assignment", async () => {
  mockFetch((path, init) => {
    if (path.startsWith("/api/users/search"))
      return json([{ ...person, positionId: null }]);
    if (init?.method === "PUT") return json({ code: "POSITION_OCCUPIED" }, 409);
  });
  renderPage();
  fireEvent.click(await screen.findByRole("button", { name: "Fill Director" }));
  fireEvent.change(screen.getByRole("combobox", { name: "User name" }), {
    target: { value: "Ada" },
  });
  fireEvent.click(await screen.findByRole("option", { name: /Ada Lovelace/ }));
  fireEvent.click(screen.getByRole("button", { name: "Assign person" }));
  expect(await screen.findByRole("alert")).toHaveTextContent("couldn’t assign");
  expect(screen.getByRole("combobox", { name: "User name" })).toHaveValue(
    "Ada Lovelace",
  );
  expect(screen.getByRole("button", { name: "Assign person" })).toBeEnabled();
});

it("keeps a newly opened edit draft when an older position save completes", async () => {
  const pending = deferred<Response>();
  mockFetch((_path, init) =>
    init?.method === "PUT" ? pending.promise : undefined,
  );
  renderPage(`/positions?editPositionId=${ids.vacant}`);
  fireEvent.click(await screen.findByRole("button", { name: "Save changes" }));
  fireEvent.click(screen.getByText("Other position"));
  expect(await screen.findByRole("combobox", { name: "Job role" })).toHaveValue(
    "Engineer",
  );
  fireEvent.click(screen.getByRole("button", { name: "Clear team" }));
  await act(async () => pending.resolve(json(positions[0])));
  expect(await screen.findByRole("combobox", { name: "Job role" })).toHaveValue(
    "Engineer",
  );
  expect(screen.getByRole("combobox", { name: "Team" })).toHaveValue("");
});

it("keeps a reopened same-position draft when its earlier editor save completes", async () => {
  const pending = deferred<Response>();
  const fetch = mockFetch((_path, init) =>
    init?.method === "PUT" ? pending.promise : undefined,
  );
  renderPage(`/positions?editPositionId=${ids.vacant}`);
  fireEvent.click(await screen.findByRole("button", { name: "Save changes" }));
  fireEvent.click(screen.getByText("Other position"));
  expect(await screen.findByRole("combobox", { name: "Job role" })).toHaveValue(
    "Engineer",
  );
  fireEvent.click(screen.getByText("Original position"));
  expect(await screen.findByRole("combobox", { name: "Job role" })).toHaveValue(
    "Director",
  );
  fireEvent.mouseDown(screen.getByRole("combobox", { name: "Team" }));
  fireEvent.click(screen.getByRole("option", { name: "Platform" }));

  await act(async () => pending.resolve(json(positions[0])));

  expect(
    screen.getByRole("dialog", { name: "Edit position" }),
  ).toBeInTheDocument();
  expect(screen.getByRole("combobox", { name: "Job role" })).toHaveValue(
    "Director",
  );
  expect(screen.getByRole("combobox", { name: "Team" })).toHaveValue(
    "Platform",
  );
  await waitFor(() =>
    expect(screen.getByRole("button", { name: "Save changes" })).toBeEnabled(),
  );
  expect(
    fetch.mock.calls.filter(
      ([path, init]) => path === "/api/positions" && init?.method === "GET",
    ),
  ).toHaveLength(2);
  expect(
    fetch.mock.calls.filter(([, init]) => init?.method === "PUT"),
  ).toHaveLength(1);
});
