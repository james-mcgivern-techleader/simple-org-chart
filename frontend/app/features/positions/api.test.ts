import { describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import {
  assignPositionOccupant,
  createPosition,
  deletePosition,
  getPosition,
  listPositionOptions,
  listSetupPositionOptions,
  listPositions,
  replacePosition,
} from "./api";
import type { PositionRequest, PositionOccupantRequest } from "../../api/generated/types.gen";
import type { PositionInput } from "./model";

const position = {
  id: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
  managerPositionId: null,
  teamId: "018f09e0-7c21-7a12-9c4e-1f41d80e147c",
  jobRoleId: "018f09e0-7c21-7a12-9c4e-1f41d80e147d",
  occupant: null,
} as const;
const input = {
  managerPositionId: null,
  teamId: position.teamId,
  jobRoleId: position.jobRoleId,
} satisfies PositionRequest;

function result(payload: unknown, status = 200): ApiRequestResult {
  return { kind: "success", response: new Response(JSON.stringify(payload), { status }) };
}

describe("positions API", () => {
  it("loads privacy-safe structural position options from the employee endpoint", async () => {
    const options = [
      {
        id: position.id,
        fullName: "Ada Lovelace",
        jobRole: "Engineering Director",
        team: null,
      },
      {
        id: "018f09e0-7c21-7a12-9c4e-1f41d80e1480",
        fullName: null,
        jobRole: "Principal Engineer",
        team: "Platform",
      },
    ];
    const request = vi.fn<ApiRequest>().mockResolvedValue(result(options));

    await expect(listPositionOptions(request)).resolves.toEqual({
      status: "success",
      positions: options,
    });
    expect(request).toHaveBeenCalledExactlyOnceWith("/api/position-options", { method: "GET" });
  });

  it("accepts canonical position option UUIDs without RFC version or variant restrictions", async () => {
    const options = [
      {
        id: "80000000-0000-0000-0000-000000000001",
        fullName: null,
        jobRole: "Imported Director",
        team: null,
      },
      {
        id: "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
        fullName: "Ada Lovelace",
        jobRole: "Engineering Director",
        team: "Platform",
      },
      {
        id: "AAAAAAAA-BBBB-CCCC-DDDD-EEEEEEEEEEEE",
        fullName: "Grace Hopper",
        jobRole: "Principal Engineer",
        team: null,
      },
    ];
    const request = vi.fn<ApiRequest>().mockResolvedValue(result(options));

    await expect(listPositionOptions(request)).resolves.toEqual({
      status: "success",
      positions: options,
    });
  });

  it.each([
    "1-1-1-1-1",
    "80000000000000000000000000000001",
    "80000000-0000-0000-0000-00000000000g",
    "80000000-0000-0000-0000-000000000001\n",
    " 80000000-0000-0000-0000-000000000001",
    "{80000000-0000-0000-0000-000000000001}",
  ])("rejects a malformed or noncanonical position option UUID: %s", async (id) => {
    const request = vi
      .fn<ApiRequest>()
      .mockResolvedValue(
        result([{ id, fullName: null, jobRole: "Imported Director", team: null }]),
      );

    await expect(listPositionOptions(request)).resolves.toEqual({ status: "failure" });
  });

  it.each([
    ["administrator identity", { email: "ada@example.com" }],
    ["administrator structure", { managerPositionId: position.id }],
  ])("fails the entire option list when one item includes %s", async (_label, unexpected) => {
    const valid = {
      id: position.id,
      fullName: null,
      jobRole: "Engineering Director",
      team: null,
    };
    const request = vi
      .fn<ApiRequest>()
      .mockResolvedValue(result([valid, { ...valid, ...unexpected }]));

    await expect(listPositionOptions(request)).resolves.toEqual({ status: "failure" });
  });

  it("applies the same strict decoder to setup-owner options", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(
      result([
        {
          id: position.id,
          fullName: "Ada Lovelace",
          jobRole: "Engineering Director",
          team: null,
          email: "ada@example.com",
        },
      ]),
    );

    await expect(listSetupPositionOptions(request)).resolves.toEqual({ status: "failure" });
    expect(request).toHaveBeenCalledExactlyOnceWith("/api/setup/position-options", {
      method: "GET",
    });
  });

  it("loads positions whose imported identity and manager use unrestricted UUID bits", async () => {
    const imported = {
      ...position,
      id: "80000000-0000-0000-0000-000000000001",
      managerPositionId: "80000000-0000-0000-0000-000000000002",
    };
    const request = vi.fn<ApiRequest>().mockResolvedValue(result(imported));
    await expect(getPosition(request, imported.id)).resolves.toEqual({
      status: "success",
      position: imported,
    });
  });

  it("lists and gets positions from exact encoded paths", async () => {
    const request = vi
      .fn<ApiRequest>()
      .mockResolvedValueOnce(result([position]))
      .mockResolvedValueOnce(result(position));
    await expect(listPositions(request)).resolves.toEqual({
      status: "success",
      positions: [position],
    });
    await expect(getPosition(request, position.id)).resolves.toEqual({
      status: "success",
      position,
    });
    expect(request.mock.calls).toEqual([
      ["/api/positions", { method: "GET" }],
      [`/api/positions/${encodeURIComponent(position.id)}`, { method: "GET" }],
    ]);
  });

  it.each(["create", "replace"] as const)(
    "sends the exact %s position request",
    async (operation) => {
      const request = vi.fn<ApiRequest>().mockResolvedValue(result(position));
      const suppliedInput = { ...input, legacyManagerId: "legacy-user-id" } as PositionInput & {
        legacyManagerId: string;
      };
      const response =
        operation === "create"
          ? await createPosition(request, suppliedInput)
          : await replacePosition(request, position.id, suppliedInput);
      expect(response).toEqual({ status: "success", position });
      expect(request).toHaveBeenCalledWith(
        operation === "create"
          ? "/api/positions"
          : `/api/positions/${encodeURIComponent(position.id)}`,
        {
          method: operation === "create" ? "POST" : "PUT",
          headers: { Accept: "application/json", "Content-Type": "application/json" },
          body: JSON.stringify(input),
        },
      );
    },
  );

  it("assigns an occupant using the position UUID as resource identity", async () => {
    const occupied = {
      ...position,
      occupant: {
        id: "018f09e0-7c21-7a12-9c4e-1f41d80e147e",
        fullName: "Ada Lovelace",
        email: "ada@example.com",
      },
    };
    const request = vi.fn<ApiRequest>().mockResolvedValue(result(occupied));
    await expect(
      assignPositionOccupant(request, position.id, occupied.occupant.id),
    ).resolves.toEqual({ status: "success", position: occupied });
    expect(request).toHaveBeenCalledWith(
      `/api/positions/${encodeURIComponent(position.id)}/occupant`,
      {
        method: "PUT",
        headers: { Accept: "application/json", "Content-Type": "application/json" },
        body: JSON.stringify({ userId: occupied.occupant.id } satisfies PositionOccupantRequest),
      },
    );
  });

  it.each([
    ["access denial", { kind: "access-denied" } as ApiRequestResult],
    ["non-OK response", result({}, 500)],
    ["malformed JSON", { kind: "success", response: new Response("not-json") } as ApiRequestResult],
    ["malformed position", result({ ...position, id: "not-a-uuid" })],
  ])("keeps %s generic for every operation", async (_label, response) => {
    for (const operation of [
      (request: ApiRequest) => listPositions(request),
      (request: ApiRequest) => getPosition(request, position.id),
      (request: ApiRequest) => createPosition(request, input),
      (request: ApiRequest) => replacePosition(request, position.id, input),
      (request: ApiRequest) => assignPositionOccupant(request, position.id, position.id),
    ]) {
      await expect(operation(vi.fn<ApiRequest>().mockResolvedValue(response))).resolves.toEqual({
        status: "failure",
      });
    }
  });
});

it.each(["POSITION_OCCUPIED", "POSITION_IN_USE"])("classifies extended %s errors", async (code) => {
  const request = vi.fn<ApiRequest>().mockResolvedValue(
    result(
      {
        code,
        message: "detail",
        path: "/api/positions/id",
        status: 409,
        future: true,
      },
      409,
    ),
  );
  await expect(deletePosition(request, position.id)).resolves.toBe(
    code === "POSITION_OCCUPIED" ? "occupied" : "has-reports",
  );
});

it.each([
  { code: "POSITION_OCCUPIED" },
  { code: "POSITION_IN_USE", message: 42, path: "/api/positions/id", status: 409 },
  { code: "UNKNOWN", message: "detail", path: "/api/positions/id", status: 409 },
])("keeps malformed and unknown position errors generic", async (error) => {
  await expect(
    deletePosition(vi.fn<ApiRequest>().mockResolvedValue(result(error, 409)), position.id),
  ).resolves.toBe("failure");
});

it("accepts and strips additive fields for all position operations", async () => {
  for (const operation of [
    (request: ApiRequest) => getPosition(request, position.id),
    (request: ApiRequest) => createPosition(request, input),
    (request: ApiRequest) => replacePosition(request, position.id, input),
    (request: ApiRequest) => assignPositionOccupant(request, position.id, position.id),
  ]) {
    await expect(
      operation(vi.fn<ApiRequest>().mockResolvedValue(result({ ...position, future: true }))),
    ).resolves.toEqual({ status: "success", position });
  }
  await expect(
    listPositions(vi.fn<ApiRequest>().mockResolvedValue(result([{ ...position, future: true }]))),
  ).resolves.toEqual({ status: "success", positions: [position] });
});
