import { act, fireEvent, screen, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import type { ApiRequestResult } from "../../auth/session";
import { renderWithTheme } from "../../test/render";
import { ManagerPicker } from "./manager-picker";

const manager = {
  id: "manager-1",
  fullName: "Li Wei",
  email: "li@example.com",
  jobRoleId: "director",
};

const candidates = [
  { ...manager, jobRoleName: "Director" },
  { id: "manager-2", fullName: "Li Wen", email: "wen@example.com", jobRoleId: null, jobRoleName: null },
  { id: "manager-3", fullName: "Liam Smith", email: "liam@example.com", jobRoleId: "lead", jobRoleName: "Lead" },
  { id: "edited-user", fullName: "Li Writer", email: "self@example.com", jobRoleId: "writer", jobRoleName: "Writer" },
];

const jobRoleNames = new Map([
  ["director", "Director"],
  ["lead", "Lead"],
  ["writer", "Writer"],
]);

function jsonResponse(payload: unknown, status = 200): ApiRequestResult {
  return {
    kind: "success",
    response: new Response(JSON.stringify(payload), {
      status,
      headers: { "Content-Type": "application/json" },
    }),
  };
}

function deferred<T>(): { promise: Promise<T>; resolve: (value: T) => void } {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((resolver) => {
    resolve = resolver;
  });
  return { promise, resolve };
}

function renderPicker(
  request: (input: RequestInfo | URL, init?: RequestInit) => Promise<ApiRequestResult>,
  overrides: Partial<React.ComponentProps<typeof ManagerPicker>> = {},
) {
  const onManagerIdChange = vi.fn();
  const rendered = renderWithTheme(
    <ManagerPicker
      disabled={false}
      editedUserId="edited-user"
      initialManagerId={null}
      jobRoleNames={jobRoleNames}
      onManagerIdChange={onManagerIdChange}
      request={request}
      {...overrides}
    />,
  );
  return { ...rendered, onManagerIdChange };
}

function managerInput(): HTMLInputElement {
  return screen.getByRole("combobox", { name: "Manager name" });
}

function requestedUrl(input: RequestInfo | URL): URL {
  return new URL(input instanceof Request ? input.url : input.toString(), window.location.href);
}

describe("ManagerPicker manager resolution", () => {
  it("resolves an initial manager from its dedicated user endpoint", async () => {
    const request = vi.fn<(
      input: RequestInfo | URL,
      init?: RequestInit,
    ) => Promise<ApiRequestResult>>().mockResolvedValue(
      jsonResponse({ ...manager, managerId: null, roles: ["USER"] }),
    );
    const { onManagerIdChange } = renderPicker(request, { initialManagerId: manager.id });

    await waitFor(() => expect(managerInput()).toHaveValue("Li Wei"));
    expect(request).toHaveBeenCalledTimes(1);
    expect(requestedUrl(request.mock.calls[0][0]).pathname).toBe(`/api/users/${manager.id}`);
    expect(screen.getByText("li@example.com")).toBeInTheDocument();
    expect(screen.getByText("Director")).toBeInTheDocument();
    expect(onManagerIdChange).not.toHaveBeenCalled();
  });

  it("makes no resolution request when the initial manager is empty", () => {
    const request = vi.fn(async () => jsonResponse(manager));
    renderPicker(request);
    expect(request).not.toHaveBeenCalled();
  });

  it.each([
    ["non-OK", async () => jsonResponse({}, 500)],
    ["anonymous", async () => ({ kind: "anonymous" }) as ApiRequestResult],
    ["access denied", async () => ({ kind: "access-denied" }) as ApiRequestResult],
    ["malformed", async () => jsonResponse({ id: manager.id })],
    ["thrown", async () => { throw new Error("network detail"); }],
  ])("preserves the original ID after a %s resolution failure until explicitly cleared", async (_label, implementation) => {
    const request = vi.fn(implementation);
    const { onManagerIdChange } = renderPicker(request, { initialManagerId: manager.id });

    expect(await screen.findByRole("alert")).toHaveTextContent("We couldn’t resolve this manager");
    expect(onManagerIdChange).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Clear manager" }));
    expect(onManagerIdChange).toHaveBeenCalledTimes(1);
    expect(onManagerIdChange).toHaveBeenCalledWith(null);
  });

  it("ignores a late resolution response after unmount", async () => {
    const pending = deferred<ApiRequestResult>();
    const request = vi.fn(() => pending.promise);
    const { unmount, onManagerIdChange } = renderPicker(request, { initialManagerId: manager.id });
    unmount();

    await act(async () => pending.resolve(jsonResponse(manager)));
    expect(onManagerIdChange).not.toHaveBeenCalled();
  });
});
describe("ManagerPicker search", () => {
  it("waits for a valid raw seed, preserves trailing whitespace, and narrows locally", async () => {
    const request = vi.fn<(
      input: RequestInfo | URL,
      init?: RequestInit,
    ) => Promise<ApiRequestResult>>().mockResolvedValue(jsonResponse(candidates));
    renderPicker(request);

    fireEvent.change(managerInput(), { target: { value: "Li" } });
    fireEvent.change(managerInput(), { target: { value: " li" } });
    expect(request).not.toHaveBeenCalled();

    fireEvent.change(managerInput(), { target: { value: "Li " } });
    await waitFor(() => expect(request).toHaveBeenCalledTimes(1));
    const url = requestedUrl(request.mock.calls[0][0]);
    expect(url.pathname).toBe("/api/users/search");
    expect(url.searchParams.get("query")).toBe("Li ");

    fireEvent.change(managerInput(), { target: { value: "Li W" } });
    expect(await screen.findByRole("option", { name: /Li Wei/ })).toBeInTheDocument();
    expect(screen.getByRole("option", { name: /Li Wen/ })).toBeInTheDocument();
    expect(screen.queryByRole("option", { name: /Liam Smith/ })).toBeNull();
    expect(screen.queryByRole("option", { name: /Li Writer/ })).toBeNull();
    expect(request).toHaveBeenCalledTimes(1);

    fireEvent.change(managerInput(), { target: { value: "Li " } });
    await waitFor(() => expect(screen.getByRole("option", { name: /Li Wei/ })).toBeInTheDocument());
    expect(request).toHaveBeenCalledTimes(1);
  });

  it("uses the first three raw characters for pasted searches and caches case-insensitive seeds", async () => {
    const request = vi.fn<(
      input: RequestInfo | URL,
      init?: RequestInit,
    ) => Promise<ApiRequestResult>>().mockResolvedValue(jsonResponse(candidates));
    renderPicker(request);

    fireEvent.change(managerInput(), { target: { value: "LI Wei" } });
    await waitFor(() => expect(request).toHaveBeenCalledTimes(1));
    expect(requestedUrl(request.mock.calls[0][0]).searchParams.get("query")).toBe("LI ");
    expect(await screen.findByRole("option", { name: /Li Wei/ })).toBeInTheDocument();

    fireEvent.change(managerInput(), { target: { value: "li Wen" } });
    expect(await screen.findByRole("option", { name: /Li Wen/ })).toBeInTheDocument();
    expect(request).toHaveBeenCalledTimes(1);

    fireEvent.change(managerInput(), { target: { value: "Lia" } });
    await waitFor(() => expect(request).toHaveBeenCalledTimes(2));

    fireEvent.change(managerInput(), { target: { value: "x".repeat(201) } });
    expect(await screen.findByText("Enter no more than 200 characters.")).toBeInTheDocument();
    expect(request).toHaveBeenCalledTimes(2);
  });

  it("retries a failed seed and ignores an older response", async () => {
    const oldSearch = deferred<ApiRequestResult>();
    const newSearch = deferred<ApiRequestResult>();
    const request = vi.fn((input: RequestInfo | URL) => {
      const query = requestedUrl(input).searchParams.get("query");
      if (query === "Ali") return oldSearch.promise;
      if (query === "Bet") return newSearch.promise;
      return Promise.resolve(jsonResponse({}, 500));
    });
    renderPicker(request);

    fireEvent.change(managerInput(), { target: { value: "Err" } });
    expect(await screen.findByRole("alert")).toHaveTextContent("We couldn’t search for managers");
    fireEvent.click(screen.getByRole("button", { name: "Retry manager search" }));
    await waitFor(() => expect(request).toHaveBeenCalledTimes(2));

    fireEvent.change(managerInput(), { target: { value: "Ali" } });
    fireEvent.change(managerInput(), { target: { value: "Bet" } });
    await act(async () => newSearch.resolve(jsonResponse([
      { id: "beta", fullName: "Beta Boss", email: "beta@example.com", jobRoleId: null, jobRoleName: null },
    ])));
    expect(await screen.findByRole("option", { name: /Beta Boss/ })).toBeInTheDocument();

    await act(async () => oldSearch.resolve(jsonResponse([
      { id: "alice", fullName: "Alice Boss", email: "alice@example.com", jobRoleId: null, jobRoleName: null },
    ])));
    expect(screen.queryByRole("option", { name: /Alice Boss/ })).toBeNull();
  });
});

describe("ManagerPicker selection and states", () => {
  it("shows distinguishing details and supports keyboard selection and clearing", async () => {
    const duplicateNames = [
      { id: "a", fullName: "Sam Lee", email: "sam.one@example.com", jobRoleId: "director", jobRoleName: "Director" },
      { id: "b", fullName: "Sam Lee", email: "sam.two@example.com", jobRoleId: null, jobRoleName: null },
    ];
    const request = vi.fn(async () => jsonResponse(duplicateNames));
    const { onManagerIdChange } = renderPicker(request);

    fireEvent.change(managerInput(), { target: { value: "Sam" } });
    const first = await screen.findByRole("option", { name: /sam.one@example.com.*Director/i });
    expect(screen.getByRole("option", { name: /sam.two@example.com.*No job role/i })).toBeInTheDocument();
    fireEvent.mouseDown(first);
    fireEvent.click(first);
    expect(onManagerIdChange).toHaveBeenCalledWith("a");

    fireEvent.click(screen.getByRole("button", { name: "Clear manager" }));
    expect(onManagerIdChange).toHaveBeenLastCalledWith(null);
  });

  it("labels manager job-role IDs that are missing from the catalogue", async () => {
    const request = vi.fn(async () => jsonResponse([
      { id: "a", fullName: "Sam Lee", email: "sam@example.com", jobRoleId: "missing", jobRoleName: "Former role" },
    ]));
    renderPicker(request);

    fireEvent.change(managerInput(), { target: { value: "Sam" } });
    expect(await screen.findByRole("option", { name: /Unknown job role/i })).toBeInTheDocument();
  });

  it("exposes loading, validation, and no-results states accessibly", async () => {
    const pending = deferred<ApiRequestResult>();
    const request = vi.fn(() => pending.promise);
    renderPicker(request);

    fireEvent.change(managerInput(), { target: { value: "Li" } });
    expect(screen.getByText("Type at least 3 characters.")).toBeInTheDocument();
    fireEvent.change(managerInput(), { target: { value: "Li " } });
    expect(await screen.findByRole("progressbar", { name: "Searching managers" })).toBeInTheDocument();
    await act(async () => pending.resolve(jsonResponse([])));
    expect(await screen.findByText("No managers found")).toBeInTheDocument();
  });
});
