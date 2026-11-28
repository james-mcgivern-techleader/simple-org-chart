import type { ApiRequest } from "../../auth/session";

type FullOrgChartImageResult = { status: "success"; image: Blob } | { status: "failure" };

export async function loadFullOrgChartImage(
  request: ApiRequest,
  signal: AbortSignal,
): Promise<FullOrgChartImageResult> {
  try {
    if (signal.aborted) return { status: "failure" };
    const result = await request("/api/org-chart/image.svg", {
      method: "GET",
      headers: { Accept: "image/svg+xml" },
      signal,
    });
    if (result.kind !== "success" || !result.response.ok || signal.aborted) {
      return { status: "failure" };
    }
    const mediaType = result.response.headers
      .get("Content-Type")
      ?.split(";")[0]
      .trim()
      .toLowerCase();
    if (mediaType !== "image/svg+xml") return { status: "failure" };
    const image = await result.response.blob();
    return image.size > 0 && !signal.aborted ? { status: "success", image } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}
