import { describe, expect, it } from "vitest";

import { isReportingCycleResponse } from "./conflict-response";
import { REPORTING_CYCLE_MESSAGE } from "./reporting-cycle";

describe("reporting-cycle response decoding", () => {
  it("recognizes only the reporting-cycle error code", async () => {
    const response = new Response(
      JSON.stringify({
        code: "REPORTING_CYCLE",
        message: "untrusted server copy",
        path: "/api/profile",
        status: 409,
      }),
      { status: 409, headers: { "Content-Type": "application/json" } },
    );

    await expect(isReportingCycleResponse(response)).resolves.toBe(true);
  });

  it.each([
    ["an array", [{ code: "REPORTING_CYCLE" }]],
    ["null", null],
    ["an unknown code", { code: "UNKNOWN" }],
    ["a missing code", { message: "REPORTING_CYCLE" }],
    [
      "matching server copy without the code",
      {
        message:
          "That manager assignment would create a reporting cycle. Choose a different manager.",
      },
    ],
  ])("rejects %s", async (_label, payload) => {
    await expect(
      isReportingCycleResponse(new Response(JSON.stringify(payload), { status: 409 })),
    ).resolves.toBe(false);
  });

  it("rejects malformed JSON", async () => {
    await expect(isReportingCycleResponse(new Response("not json", { status: 409 }))).resolves.toBe(
      false,
    );
  });

  it("rejects the reporting-cycle code on a non-conflict response", async () => {
    await expect(
      isReportingCycleResponse(
        new Response(JSON.stringify({ code: "REPORTING_CYCLE" }), { status: 400 }),
      ),
    ).resolves.toBe(false);
  });

  it("uses a local reporting-cycle message", () => {
    expect(REPORTING_CYCLE_MESSAGE).toBe(
      "That manager assignment would create a reporting cycle. Choose a different manager.",
    );
  });
});
