import { describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { loadFullOrgChartImage } from "./api";

const svg = '<svg xmlns="http://www.w3.org/2000/svg" width="100" height="100" />';

function response(body = svg, contentType = "image/svg+xml", status = 200): ApiRequestResult {
  return {
    kind: "success",
    response: new Response(body, { status, headers: { "Content-Type": contentType } }),
  };
}

describe("loadFullOrgChartImage", () => {
  it("requests the authenticated SVG with its media type and abort signal and returns the Blob", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(response());
    const controller = new AbortController();
    const result = await loadFullOrgChartImage(request, controller.signal);
    expect(request).toHaveBeenCalledWith("/api/org-chart/image.svg", {
      method: "GET",
      headers: { Accept: "image/svg+xml" },
      signal: controller.signal,
    });
    expect(result.status).toBe("success");
    if (result.status !== "success") throw new Error("Expected an SVG Blob");
    expect(result.image.type).toBe("image/svg+xml");
    expect(result.image.size).toBe(svg.length);
    expect(await result.image.text()).toBe(svg);
  });

  it("accepts SVG content type with charset parameters", async () => {
    const request = vi
      .fn<ApiRequest>()
      .mockResolvedValue(response(svg, "image/svg+xml; charset=utf-8"));
    expect((await loadFullOrgChartImage(request, new AbortController().signal)).status).toBe(
      "success",
    );
  });

  it.each<[string, ApiRequestResult]>([
    ["anonymous", { kind: "anonymous" }],
    ["access denied", { kind: "access-denied" }],
    ["server failure", response("private error", "image/svg+xml", 500)],
    ["missing content type", { kind: "success", response: new Response(new Uint8Array([1])) }],
    ["HTML content type", response(svg, "text/html")],
    ["similar but wrong content type", response(svg, "image/svg+xml-invalid")],
    ["empty body", response("")],
  ])("returns a generic failure for %s", async (_name, result) => {
    expect(
      await loadFullOrgChartImage(
        vi.fn<ApiRequest>().mockResolvedValue(result),
        new AbortController().signal,
      ),
    ).toEqual({ status: "failure" });
  });

  it.each([new Error("private detail"), new DOMException("Aborted", "AbortError")])(
    "contains thrown request errors: %s",
    async (error) => {
      const request = vi.fn<ApiRequest>().mockRejectedValue(error);
      expect(await loadFullOrgChartImage(request, new AbortController().signal)).toEqual({
        status: "failure",
      });
    },
  );

  it("does not request an already-aborted generation", async () => {
    const controller = new AbortController();
    controller.abort();
    const request = vi.fn<ApiRequest>();
    expect(await loadFullOrgChartImage(request, controller.signal)).toEqual({ status: "failure" });
    expect(request).not.toHaveBeenCalled();
  });

  it("rejects a successful body if aborted while the body is being read", async () => {
    const controller = new AbortController();
    let finishBody!: () => void;
    const stream = new ReadableStream({
      start(streamController) {
        streamController.enqueue(new TextEncoder().encode(svg));
        finishBody = () => streamController.close();
      },
    });
    const request = vi.fn<ApiRequest>().mockResolvedValue({
      kind: "success",
      response: new Response(stream, { headers: { "Content-Type": "image/svg+xml" } }),
    });
    const pending = loadFullOrgChartImage(request, controller.signal);
    await Promise.resolve();
    controller.abort();
    finishBody();
    expect(await pending).toEqual({ status: "failure" });
  });
});
