import { describe, expect, it, vi } from "vitest";

import {
  zGetDefaultOrgChartResponse,
  zGetFocusedPositionOrgChartResponse,
  zGetFocusedTeamOrgChartResponse,
  zGetFocusedUserOrgChartResponse,
  zGetFullOrgChartResponse,
  zListOrgChartReportsResponse,
} from "../../api/generated/zod.gen";
import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import {
  loadFocusedPositionOrgChart,
  loadFocusedTeamOrgChart,
  loadFocusedUserOrgChart,
  loadFullOrgChart,
  loadOrgChart,
  loadReportsByPositionId,
} from "./api";

const orgChart = [
  {
    id: "00000000-0000-7000-8000-000000000011",
    occupancy: "OCCUPIED",
    occupant: {
      id: "00000000-0000-7000-8000-000000000011",
      fullName: "Grace Hopper",
      email: "grace@example.com",
      supplierName: "External Partners Ltd",
    },
    managerPositionId: null,
    team: { id: "00000000-0000-7000-8000-000000000015", name: "Platform", colour: "#123456" },
    jobRole: { id: "00000000-0000-7000-8000-000000000009", name: "Director" },
    reportCount: 1,
    reports: [
      {
        id: "00000000-0000-7000-8000-000000000001",
        occupancy: "OCCUPIED",
        occupant: {
          id: "00000000-0000-7000-8000-000000000001",
          fullName: "Margaret Hamilton",
          email: "margaret@example.com",
        },
        managerPositionId: "00000000-0000-7000-8000-000000000011",
        team: null,
        jobRole: { id: "00000000-0000-7000-8000-000000000010", name: "Engineering Lead" },
        reportCount: 0,
        reports: [],
      },
    ],
  },
] as const;

const projectedOrgChart = [
  {
    ...orgChart[0],
    reports: [
      {
        ...orgChart[0].reports[0],
        occupant: { ...orgChart[0].reports[0].occupant, supplierName: null },
      },
    ],
  },
];

function jsonResult(payload: unknown, status = 200): ApiRequestResult {
  return {
    kind: "success",
    response: new Response(JSON.stringify(payload), {
      status,
      headers: { "Content-Type": "application/json" },
    }),
  };
}

describe("org chart transport schemas", () => {
  it("parses a complete reporting forest and an empty forest", () => {
    expect(zGetDefaultOrgChartResponse.parse(orgChart)).toEqual(orgChart);
    expect(zGetDefaultOrgChartResponse.parse([])).toEqual([]);
  });

  it.each([
    ["non-array forest", { roots: orgChart }],
    ["non-object node", [null]],
    [
      "null supplier name",
      [{ ...orgChart[0], occupant: { ...orgChart[0].occupant, supplierName: null } }],
    ],
    [
      "malformed supplier name",
      [{ ...orgChart[0], occupant: { ...orgChart[0].occupant, supplierName: 42 } }],
    ],
    [
      "missing nested identity",
      [{ ...orgChart[0], reports: [{ ...orgChart[0].reports[0], id: 42 }] }],
    ],
    [
      "malformed nested team",
      [
        {
          ...orgChart[0],
          reports: [
            {
              ...orgChart[0].reports[0],
              team: { id: "00000000-0000-7000-8000-000000000014", name: "Team" },
            },
          ],
        },
      ],
    ],
    [
      "malformed nested job role",
      [
        {
          ...orgChart[0],
          reports: [
            { ...orgChart[0].reports[0], jobRole: { id: "00000000-0000-7000-8000-000000000008" } },
          ],
        },
      ],
    ],
    ["non-array reports", [{ ...orgChart[0], reports: {} }]],
    ["missing report count", [{ ...orgChart[0], reportCount: undefined }]],
    ["negative report count", [{ ...orgChart[0], reportCount: -1 }]],
    ["fractional report count", [{ ...orgChart[0], reportCount: 1.5 }]],
  ])("rejects the complete forest for a %s", (_label, value) => {
    expect(zGetDefaultOrgChartResponse.safeParse(value).success).toBe(false);
  });

  it.each(["blue", "#12345", "#1234567"])(
    "rejects the complete forest for invalid team colour %s",
    (colour) => {
      expect(
        zGetDefaultOrgChartResponse.safeParse([
          {
            ...orgChart[0],
            reports: [
              {
                ...orgChart[0].reports[0],
                team: { id: "00000000-0000-7000-8000-000000000014", name: "Team", colour },
              },
            ],
          },
        ]).success,
      ).toBe(false);
    },
  );

  it("accepts an omitted supplier name and uppercase team colours", () => {
    const value = [
      {
        ...orgChart[0],
        team: { ...orgChart[0].team, colour: "#ABCDEF" },
      },
    ];
    expect(zGetDefaultOrgChartResponse.parse(value)).toEqual(value);
  });
});

describe("org chart API", () => {
  it("does not require optional personal fields in the employee chart projection", async () => {
    const narrow = [
      {
        ...orgChart[0],
        occupant: { id: orgChart[0].occupant.id, fullName: orgChart[0].occupant.fullName },
        reports: [],
        reportCount: 0,
      },
    ];
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(narrow));

    await expect(loadOrgChart(request)).resolves.toEqual({
      status: "success",
      roots: [
        {
          ...narrow[0],
          occupant: { ...narrow[0].occupant, email: "", supplierName: null },
        },
      ],
    });
  });

  const extendedRoot = {
    ...orgChart[0],
    serverAnnotation: "additional root field",
    occupant: { ...orgChart[0].occupant, preferredName: "Grace" },
    team: { ...orgChart[0].team, description: "additional team field" },
    jobRole: { ...orgChart[0].jobRole, description: "additional role field" },
    reports: [{ ...orgChart[0].reports[0], serverAnnotation: "additional descendant field" }],
  };
  const operations = [
    {
      name: "default",
      schema: zGetDefaultOrgChartResponse,
      load: loadOrgChart,
      payload: [extendedRoot],
      roots: projectedOrgChart,
    },
    {
      name: "full",
      schema: zGetFullOrgChartResponse,
      load: loadFullOrgChart,
      payload: [extendedRoot],
      roots: projectedOrgChart,
    },
    {
      name: "focused user",
      schema: zGetFocusedUserOrgChartResponse,
      load: (request: ApiRequest) => loadFocusedUserOrgChart(request, orgChart[0].occupant.id),
      payload: extendedRoot,
      roots: projectedOrgChart,
    },
    {
      name: "focused position",
      schema: zGetFocusedPositionOrgChartResponse,
      load: (request: ApiRequest) => loadFocusedPositionOrgChart(request, orgChart[0].id),
      payload: extendedRoot,
      roots: projectedOrgChart,
    },
    {
      name: "focused team",
      schema: zGetFocusedTeamOrgChartResponse,
      load: (request: ApiRequest) => loadFocusedTeamOrgChart(request, orgChart[0].team.id),
      payload: [extendedRoot],
      roots: projectedOrgChart,
    },
    {
      name: "direct reports",
      schema: zListOrgChartReportsResponse,
      load: (request: ApiRequest) => loadReportsByPositionId(request, orgChart[0].id),
      payload: extendedRoot.reports,
      roots: projectedOrgChart[0].reports,
    },
  ];

  it.each(operations)(
    "loads $name after parsing additive fields with its transport schema",
    async ({ schema, load, payload, roots }) => {
      expect(schema.safeParse(payload).success).toBe(true);
      const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(payload));
      await expect(load(request)).resolves.toEqual({ status: "success", roots });
    },
  );

  it.each(operations)(
    "fails $name for a projection hazard after successful parsing",
    async ({ schema, load, payload }) => {
      const inconsistent = Array.isArray(payload)
        ? payload.map((node) => ({ ...node, occupant: null }))
        : { ...payload, occupant: null };
      expect(schema.safeParse(inconsistent).success).toBe(true);
      const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(inconsistent));
      await expect(load(request)).resolves.toEqual({ status: "failure" });
    },
  );

  it.each(operations)(
    "fails $name for a structural field error",
    async ({ schema, load, payload }) => {
      const malformed = Array.isArray(payload)
        ? payload.map((node) => ({ ...node, reportCount: "one" }))
        : { ...payload, reportCount: "one" };
      expect(schema.safeParse(malformed).success).toBe(false);
      const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(malformed));
      await expect(load(request)).resolves.toEqual({ status: "failure" });
    },
  );

  it("loads the complete reporting forest using GET", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(orgChart));

    await expect(loadFullOrgChart(request)).resolves.toEqual({
      status: "success",
      roots: projectedOrgChart,
    });
    expect(request).toHaveBeenCalledTimes(1);
    expect(request).toHaveBeenCalledWith("/api/org-chart", { method: "GET" });
  });

  it.each([
    ["anonymous result", { kind: "anonymous" } as ApiRequestResult],
    ["access-denied result", { kind: "access-denied" } as ApiRequestResult],
    ["non-OK response", jsonResult({}, 500)],
    [
      "invalid JSON",
      { kind: "success", response: new Response("invalid json") } as ApiRequestResult,
    ],
    [
      "malformed forest",
      jsonResult([{ ...orgChart[0], managerPositionId: "00000000-0000-7000-8000-000000000003" }]),
    ],
  ])("fails the complete forest safely for a %s", async (_label, response) => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(response);

    await expect(loadFullOrgChart(request)).resolves.toEqual({ status: "failure" });
  });

  it("fails the complete forest safely when the request rejects", async () => {
    const request = vi.fn<ApiRequest>().mockRejectedValue(new Error("private detail"));

    await expect(loadFullOrgChart(request)).resolves.toEqual({ status: "failure" });
  });

  it("loads and projects the reporting forest using GET", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(orgChart));

    await expect(loadOrgChart(request)).resolves.toEqual({
      status: "success",
      roots: projectedOrgChart,
    });
    expect(request).toHaveBeenCalledTimes(1);
    expect(request).toHaveBeenCalledWith("/api/org-chart/default", { method: "GET" });
  });

  it.each([
    ["anonymous result", { kind: "anonymous" } as ApiRequestResult],
    ["access-denied result", { kind: "access-denied" } as ApiRequestResult],
    ["non-OK response", jsonResult({}, 500)],
    [
      "invalid JSON",
      { kind: "success", response: new Response("invalid json") } as ApiRequestResult,
    ],
    [
      "malformed forest",
      jsonResult([{ ...orgChart[0], managerPositionId: "00000000-0000-7000-8000-000000000003" }]),
    ],
  ])("fails safely for a %s", async (_label, response) => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(response);

    await expect(loadOrgChart(request)).resolves.toEqual({ status: "failure" });
  });

  it("fails safely when the request rejects", async () => {
    const request = vi.fn<ApiRequest>().mockRejectedValue(new Error("private detail"));

    await expect(loadOrgChart(request)).resolves.toEqual({ status: "failure" });
  });

  it("loads direct reports for an encoded manager ID with an abort signal", async () => {
    const reports = [
      {
        ...orgChart[0].reports[0],
        managerPositionId: "00000000-0000-7000-8000-000000000006",
        reportCount: 2,
      },
    ];
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(reports));
    const controller = new AbortController();

    await expect(
      loadReportsByPositionId(request, "00000000-0000-7000-8000-000000000006", controller.signal),
    ).resolves.toEqual({
      status: "success",
      roots: [{ ...reports[0], occupant: { ...reports[0].occupant, supplierName: null } }],
    });
    expect(request).toHaveBeenCalledWith(
      "/api/org-chart/positions/00000000-0000-7000-8000-000000000006/reports",
      { method: "GET", signal: controller.signal },
    );
  });

  it("accepts an empty direct-report response for a known leaf manager", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult([]));

    await expect(loadReportsByPositionId(request, "leaf")).resolves.toEqual({
      status: "success",
      roots: [],
    });
  });

  it.each([
    ["request result", { kind: "access-denied" } as ApiRequestResult],
    ["HTTP response", jsonResult({}, 404)],
    ["JSON response", { kind: "success", response: new Response("invalid") } as ApiRequestResult],
    [
      "shape",
      jsonResult([
        { ...orgChart[0].reports[0], managerPositionId: "00000000-0000-7000-8000-000000000002" },
      ]),
    ],
  ])("fails safely for an invalid direct-report %s", async (_label, response) => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(response);

    await expect(
      loadReportsByPositionId(request, "00000000-0000-7000-8000-000000000005"),
    ).resolves.toEqual({ status: "failure" });
  });

  it("fails safely when the direct-report request rejects", async () => {
    const request = vi.fn<ApiRequest>().mockRejectedValue(new Error("private detail"));

    await expect(
      loadReportsByPositionId(request, "00000000-0000-7000-8000-000000000005"),
    ).resolves.toEqual({ status: "failure" });
  });

  it("loads a focused tree as a one-root forest and encodes the user ID", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(orgChart[0]));

    await expect(loadFocusedUserOrgChart(request, "user/id ?")).resolves.toEqual({
      status: "success",
      roots: [projectedOrgChart[0]],
    });
    expect(request).toHaveBeenCalledTimes(1);
    expect(request).toHaveBeenCalledWith("/api/org-chart/focused-user/user%2Fid%20%3F", {
      method: "GET",
    });
  });

  it("loads a focused team forest and encodes the team ID", async () => {
    const forest = [{ ...orgChart[0], managerPositionId: "00000000-0000-7000-8000-000000000003" }];
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(forest));

    await expect(loadFocusedTeamOrgChart(request, "team/id ?")).resolves.toEqual({
      status: "success",
      roots: [
        {
          ...forest[0],
          reports: [
            {
              ...forest[0].reports[0],
              occupant: { ...forest[0].reports[0].occupant, supplierName: null },
            },
          ],
        },
      ],
    });
    expect(request).toHaveBeenCalledWith("/api/org-chart/focused-team/team%2Fid%20%3F", {
      method: "GET",
    });
  });

  it.each([
    ["400 response", jsonResult({}, 400)],
    ["404 response", jsonResult({}, 404)],
    ["409 response", jsonResult({}, 409)],
    [
      "invalid JSON",
      { kind: "success", response: new Response("invalid json") } as ApiRequestResult,
    ],
    [
      "malformed focused tree",
      jsonResult({ ...orgChart[0], managerPositionId: "00000000-0000-7000-8000-000000000003" }),
    ],
  ])("fails safely for a focused %s", async (_label, response) => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(response);

    await expect(
      loadFocusedUserOrgChart(request, "00000000-0000-7000-8000-000000000011"),
    ).resolves.toEqual({ status: "failure" });
    await expect(loadFocusedTeamOrgChart(request, "team-1")).resolves.toEqual({
      status: "failure",
    });
  });

  it("fails safely when focused requests reject", async () => {
    const request = vi.fn<ApiRequest>().mockRejectedValue(new Error("private detail"));

    await expect(
      loadFocusedUserOrgChart(request, "00000000-0000-7000-8000-000000000011"),
    ).resolves.toEqual({ status: "failure" });
    await expect(loadFocusedTeamOrgChart(request, "team-1")).resolves.toEqual({
      status: "failure",
    });
  });
});
