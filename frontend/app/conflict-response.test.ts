import { describe, expect, it } from "vitest";

import { isReportingCycleResponse } from "./conflict-response";

const error = { code: "REPORTING_CYCLE", message: "detail", path: "/api/profile", status: 409 };

describe("reporting-cycle classification", () => {
  it("accepts extended generated errors", async () => {
    await expect(
      isReportingCycleResponse(Response.json({ ...error, future: true }, { status: 409 })),
    ).resolves.toBe(true);
  });

  it.each([
    { code: "REPORTING_CYCLE" },
    { ...error, message: 42 },
    { ...error, path: undefined },
    { ...error, status: "409" },
    { ...error, code: "UNKNOWN" },
    null,
    [],
  ])("keeps malformed or unknown errors generic", async (payload) => {
    await expect(isReportingCycleResponse(Response.json(payload, { status: 409 }))).resolves.toBe(
      false,
    );
  });

  it("requires HTTP conflict status and tolerates invalid JSON", async () => {
    await expect(isReportingCycleResponse(Response.json(error, { status: 400 }))).resolves.toBe(
      false,
    );
    await expect(isReportingCycleResponse(new Response("not-json", { status: 409 }))).resolves.toBe(
      false,
    );
  });
});
