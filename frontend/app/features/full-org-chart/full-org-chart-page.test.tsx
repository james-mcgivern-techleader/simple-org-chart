import { act, cleanup, fireEvent, screen, waitFor } from "@testing-library/react";
import { StrictMode } from "react";
import { MemoryRouter } from "react-router";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { AuthBoundary } from "../../auth/auth-boundary";
import { SessionProvider } from "../../auth/session-context";
import { renderWithTheme } from "../../test/render";
import { FullOrgChartPage } from "./full-org-chart-page";

// Importing either graph entry point is a regression: this page only displays an image.
vi.mock("../org-chart/graph", () => {
  throw new Error("Full chart must not import the interactive graph");
});
vi.mock("@antv/g6", () => {
  throw new Error("Full chart must not import G6");
});

const teams = [
  { id: "0199aabb-5678-7abc-8def-0123456789ab", name: "Platform", colour: "#123456", teamSize: 4 },
];
const svg =
  '<svg xmlns="http://www.w3.org/2000/svg" width="3000" height="2000"><text>Private chart</text></svg>';
const createObjectURL = vi.fn<(blob: Blob) => string>();
const revokeObjectURL = vi.fn<(url: string) => void>();

function json(value: unknown, status = 200) {
  return new Response(JSON.stringify(value), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

function svgResponse() {
  return new Response(svg, { headers: { "Content-Type": "image/svg+xml" } });
}

function deferredResponse() {
  let resolve!: (value: Response) => void;
  const promise = new Promise<Response>((resolver) => {
    resolve = resolver;
  });
  return { promise, resolve };
}

function renderPage(
  respond: (request: Request) => Response | Promise<Response> = (request) =>
    new URL(request.url).pathname === "/api/teams" ? json(teams) : svgResponse(),
  authenticated = true,
  strict = false,
) {
  const requests: Request[] = [];
  vi.stubGlobal(
    "fetch",
    vi.fn(async (input: RequestInfo | URL) => {
      const path = input instanceof Request ? new URL(input.url).pathname : input.toString();
      if (path === "/api/session")
        return json(
          authenticated
            ? {
                authenticated: true,
                profileComplete: true,
                user: {
                  id: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
                  fullName: "Ada Lovelace",
                  email: "ada@example.com",
                  roles: ["USER"],
                },
              }
            : { authenticated: false },
        );
      if (path === "/api/csrf")
        return json({ parameterName: "_csrf", headerName: "X-XSRF-TOKEN", token: "csrf-value" });
      if (!(input instanceof Request)) throw new Error("Expected an authenticated Request");
      requests.push(input);
      return respond(input);
    }),
  );
  const page = (
    <MemoryRouter initialEntries={["/full-org-chart"]}>
      <SessionProvider>
        <AuthBoundary>
          <FullOrgChartPage />
        </AuthBoundary>
      </SessionProvider>
    </MemoryRouter>
  );
  return { ...renderWithTheme(strict ? <StrictMode>{page}</StrictMode> : page), requests };
}

beforeEach(() => {
  createObjectURL
    .mockReset()
    .mockImplementation(() => `blob:chart-${createObjectURL.mock.calls.length}`);
  revokeObjectURL.mockReset();
  vi.stubGlobal(
    "URL",
    class extends URL {
      static createObjectURL = createObjectURL;
      static revokeObjectURL = revokeObjectURL;
    },
  );
});

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

describe("FullOrgChartPage", () => {
  it("shows navigation and pan-and-zoom guidance and waits for image load before enabling downloads", async () => {
    const { requests } = renderPage();
    expect(
      await screen.findByRole("heading", { name: "Full Org Chart", level: 1 }),
    ).toBeInTheDocument();
    expect(
      screen.getByText(/drag to move and use the mouse wheel or controls to zoom/i),
    ).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /back to org chart/i })).toHaveAttribute(
      "href",
      "/org-chart",
    );
    const image = await screen.findByRole("img", { name: "Full organisation chart" });
    expect(image).toHaveAttribute("src", "blob:chart-1");
    expect(screen.getByRole("progressbar", { name: "Loading full org chart" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Download SVG" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Download PNG" })).toBeDisabled();
    expect(document.querySelector("svg text")).toBeNull();
    expect(requests.map((request) => new URL(request.url).pathname).sort()).toEqual([
      "/api/org-chart/image.svg",
      "/api/teams",
    ]);
    fireEvent.load(image);
    expect(screen.queryByRole("progressbar", { name: "Loading full org chart" })).toBeNull();
    expect(screen.getByRole("button", { name: "Download SVG" })).toBeEnabled();
    expect(screen.getByRole("button", { name: "Download PNG" })).toBeEnabled();
  });

  it("provides controls for zooming and resetting the chart view", async () => {
    renderPage();
    fireEvent.load(await screen.findByRole("img", { name: "Full organisation chart" }));

    expect(screen.getByRole("button", { name: "Zoom in" })).toBeEnabled();
    expect(screen.getByRole("button", { name: "Zoom out" })).toBeEnabled();
    expect(screen.getByRole("button", { name: "Reset view" })).toBeEnabled();
  });

  it("keeps the image at intrinsic size inside a bounded pan-and-zoom region", async () => {
    renderPage();
    const image = await screen.findByRole("img", { name: "Full organisation chart" });
    const region = screen.getByRole("region", { name: "Full organisation chart" });
    expect(region).toHaveStyle({
      overflow: "hidden",
      "max-width": "100%",
      "background-color": "#FFFFFF",
    });
    const boundedHeight = Number.parseFloat(getComputedStyle(region).height);
    expect(boundedHeight).toBeGreaterThan(0);
    expect(boundedHeight).toBeLessThanOrEqual(window.innerHeight);
    expect(image).toHaveStyle({
      display: "block",
      width: "auto",
      height: "auto",
      "max-width": "none",
    });
    expect(image).not.toHaveAttribute("width");
    expect(image).not.toHaveAttribute("height");
  });

  it("starts the loaded chart horizontally centred and vertically at the top", async () => {
    renderPage();
    const image = await screen.findByRole("img", { name: "Full organisation chart" });
    const region = screen.getByRole("region", { name: "Full organisation chart" });
    Object.defineProperties(region, {
      clientWidth: { configurable: true, value: 1000 },
    });
    Object.defineProperty(image, "naturalWidth", { configurable: true, value: 3000 });

    fireEvent.load(image);

    expect(document.querySelector("#full-org-chart-transform")).toHaveStyle({
      transform: "translate(-1000px, 0px) scale(1)",
    });
  });

  it("loads the team catalogue independently while the image request is pending", async () => {
    const pending = deferredResponse();
    renderPage((request) =>
      new URL(request.url).pathname === "/api/teams" ? json(teams) : pending.promise,
    );
    expect(await screen.findByRole("region", { name: "Team colour key" })).toHaveTextContent(
      "Platform",
    );
    expect(screen.getByRole("img", { name: "Platform colour: #123456" })).toHaveStyle({
      backgroundColor: "#123456",
    });
    expect(screen.getByRole("progressbar", { name: "Loading full org chart" })).toBeInTheDocument();
  });

  it("shows a generic retryable image error without losing the team key", async () => {
    renderPage((request) =>
      new URL(request.url).pathname === "/api/teams"
        ? json(teams)
        : json({ secret: "private backend detail" }, 500),
    );
    expect(await screen.findByRole("alert")).toHaveTextContent(/couldn’t load the full org chart/i);
    expect(screen.getByRole("button", { name: "Retry" })).toBeEnabled();
    expect(screen.getByRole("region", { name: "Team colour key" })).toHaveTextContent("Platform");
    expect(screen.queryByText(/private backend detail/i)).toBeNull();
    expect(createObjectURL).not.toHaveBeenCalled();
  });

  it("keeps a valid image usable when the team key fails and retries both resources", async () => {
    let teamAttempts = 0;
    let imageAttempts = 0;
    const { requests, unmount } = renderPage((request) => {
      if (new URL(request.url).pathname === "/api/teams")
        return ++teamAttempts === 1 ? json({}, 500) : json(teams);
      imageAttempts++;
      return svgResponse();
    });
    const firstImage = await screen.findByRole("img", { name: "Full organisation chart" });
    fireEvent.load(firstImage);
    expect(await screen.findByRole("alert")).toHaveTextContent(
      /couldn’t load the team colour key/i,
    );
    expect(screen.getByRole("button", { name: "Download SVG" })).toBeEnabled();
    fireEvent.click(screen.getByRole("button", { name: "Retry" }));
    expect(requests.slice(0, 2).every((request) => request.signal.aborted)).toBe(true);
    await waitFor(() =>
      expect(screen.getByRole("img", { name: "Full organisation chart" })).toHaveAttribute(
        "src",
        "blob:chart-2",
      ),
    );
    expect(await screen.findByRole("region", { name: "Team colour key" })).toHaveTextContent(
      "Platform",
    );
    expect(screen.queryByRole("alert")).toBeNull();
    expect(teamAttempts).toBe(2);
    expect(imageAttempts).toBe(2);
    expect(revokeObjectURL.mock.calls).toEqual([["blob:chart-1"]]);
    unmount();
    expect(revokeObjectURL.mock.calls).toEqual([["blob:chart-1"], ["blob:chart-2"]]);
    expect(requests.every((request) => request.signal.aborted)).toBe(true);
  });

  it("aborts a pending image on Retry and ignores its late completion", async () => {
    const previous = deferredResponse();
    let images = 0;
    const { requests } = renderPage((request) => {
      if (new URL(request.url).pathname === "/api/teams") return json({}, 500);
      return ++images === 1 ? previous.promise : svgResponse();
    });
    await screen.findByRole("alert");
    fireEvent.click(screen.getByRole("button", { name: "Retry" }));
    expect(requests[0].signal.aborted).toBe(true);
    const image = await screen.findByRole("img", { name: "Full organisation chart" });
    fireEvent.load(image);
    await act(async () => previous.resolve(svgResponse()));
    expect(screen.getByRole("img", { name: "Full organisation chart" })).toHaveAttribute(
      "src",
      "blob:chart-1",
    );
    expect(createObjectURL).toHaveBeenCalledTimes(1);
    expect(screen.queryByRole("progressbar", { name: "Loading full org chart" })).toBeNull();
  });

  it("ignores a stale team response after Retry", async () => {
    const previousTeams = deferredResponse();
    let teamAttempts = 0;
    let imageAttempts = 0;
    renderPage((request) => {
      if (new URL(request.url).pathname === "/api/teams")
        return ++teamAttempts === 1 ? previousTeams.promise : json(teams);
      return ++imageAttempts === 1 ? json({}, 500) : svgResponse();
    });
    await screen.findByRole("alert");
    fireEvent.click(screen.getByRole("button", { name: "Retry" }));
    await screen.findByRole("region", { name: "Team colour key" });
    await act(async () =>
      previousTeams.resolve(
        json([{ id: "old-team", name: "Obsolete", colour: "#ffffff", teamSize: 0 }]),
      ),
    );
    expect(screen.getByRole("region", { name: "Team colour key" })).toHaveTextContent("Platform");
    expect(screen.queryByText("Obsolete")).toBeNull();
  });

  it("aborts both loading resources on unmount and never creates a stale object URL", async () => {
    const pending = deferredResponse();
    const { requests, unmount } = renderPage(() => pending.promise);
    await waitFor(() => expect(requests).toHaveLength(2));
    unmount();
    expect(requests.every((request) => request.signal.aborted)).toBe(true);
    await act(async () => pending.resolve(svgResponse()));
    expect(createObjectURL).not.toHaveBeenCalled();
    expect(revokeObjectURL).not.toHaveBeenCalled();
  });

  it("treats image decode failure as retryable and revokes each URL exactly once", async () => {
    const { unmount } = renderPage();
    fireEvent.error(await screen.findByRole("img", { name: "Full organisation chart" }));
    expect(await screen.findByRole("alert")).toHaveTextContent(/couldn’t load the full org chart/i);
    expect(screen.queryByRole("img", { name: "Full organisation chart" })).toBeNull();
    expect(screen.getByRole("button", { name: "Download SVG" })).toBeDisabled();
    expect(revokeObjectURL.mock.calls).toEqual([["blob:chart-1"]]);
    fireEvent.click(screen.getByRole("button", { name: "Retry" }));
    const replacement = await screen.findByRole("img", { name: "Full organisation chart" });
    fireEvent.load(replacement);
    expect(screen.queryByRole("alert")).toBeNull();
    expect(revokeObjectURL.mock.calls).toEqual([["blob:chart-1"]]);
    unmount();
    expect(revokeObjectURL.mock.calls).toEqual([["blob:chart-1"], ["blob:chart-2"]]);
  });

  it("downloads the current authenticated Blob and removes the temporary anchor", async () => {
    const { requests } = renderPage();
    const image = await screen.findByRole("img", { name: "Full organisation chart" });
    fireEvent.load(image);
    const downloads: { href: string; filename: string; attached: boolean }[] = [];
    vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(function (
      this: HTMLAnchorElement,
    ) {
      downloads.push({ href: this.href, filename: this.download, attached: this.isConnected });
    });
    fireEvent.click(screen.getByRole("button", { name: "Download SVG" }));
    expect(downloads).toEqual([
      { href: "blob:chart-1", filename: "full-org-chart.svg", attached: true },
    ]);
    expect(document.querySelector("a[download]")).toBeNull();
    expect(requests).toHaveLength(2);
    expect(createObjectURL).toHaveBeenCalledTimes(1);
    expect(await createObjectURL.mock.calls[0][0].text()).toBe(svg);
    expect(revokeObjectURL).not.toHaveBeenCalled();
  });

  it("downloads a PNG at the chart's intrinsic dimensions and revokes its temporary URL", async () => {
    renderPage();
    const image = await screen.findByRole("img", { name: "Full organisation chart" });
    Object.defineProperties(image, {
      naturalWidth: { configurable: true, value: 3000 },
      naturalHeight: { configurable: true, value: 2000 },
    });
    fireEvent.load(image);
    const drawImage = vi.fn();
    vi.spyOn(HTMLCanvasElement.prototype, "getContext").mockReturnValue({
      drawImage,
    } as unknown as CanvasRenderingContext2D);
    let exportedCanvasSize: { width: number; height: number } | null = null;
    vi.spyOn(HTMLCanvasElement.prototype, "toBlob").mockImplementation(function (
      this: HTMLCanvasElement,
      callback,
      type,
    ) {
      exportedCanvasSize = { width: this.width, height: this.height };
      expect(type).toBe("image/png");
      callback(new Blob(["png pixels"], { type: "image/png" }));
    });
    const downloads: { href: string; filename: string; attached: boolean }[] = [];
    vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(function (
      this: HTMLAnchorElement,
    ) {
      downloads.push({ href: this.href, filename: this.download, attached: this.isConnected });
    });

    fireEvent.click(screen.getByRole("button", { name: "Download PNG" }));

    await waitFor(() =>
      expect(downloads).toEqual([
        { href: "blob:chart-2", filename: "full-org-chart.png", attached: true },
      ]),
    );
    expect(exportedCanvasSize).toEqual({ width: 3000, height: 2000 });
    expect(drawImage).toHaveBeenCalledWith(image, 0, 0, 3000, 2000);
    expect(document.querySelector("a[download]")).toBeNull();
    expect(revokeObjectURL.mock.calls).toEqual([["blob:chart-2"]]);
  });

  it("cleans up the active URL under Strict Mode effect replay", async () => {
    const { requests, unmount } = renderPage(undefined, true, true);
    fireEvent.load(await screen.findByRole("img", { name: "Full organisation chart" }));
    expect(createObjectURL).toHaveBeenCalledTimes(1);
    unmount();
    expect(requests.every((request) => request.signal.aborted)).toBe(true);
    expect(revokeObjectURL.mock.calls).toEqual([["blob:chart-1"]]);
  });

  it("does not load chart resources for an anonymous session", async () => {
    const { requests } = renderPage(undefined, false);
    expect(await screen.findByRole("link", { name: "Log in" })).toBeInTheDocument();
    expect(screen.queryByRole("heading", { name: "Full Org Chart" })).toBeNull();
    expect(requests).toEqual([]);
  });
});
