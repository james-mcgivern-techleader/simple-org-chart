import { describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import {
  assignPositionOccupant,
  createPosition,
  getPosition,
  listPositions,
  replacePosition,
} from "./api";
import type { PositionInput } from "./model";

const position = {
  id: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
  managerPositionId: null,
  teamId: "018f09e0-7c21-7a12-9c4e-1f41d80e147c",
  jobRoleId: "018f09e0-7c21-7a12-9c4e-1f41d80e147d",
  occupant: null,
} as const;
const input: PositionInput = {
  managerPositionId: null,
  teamId: position.teamId,
  jobRoleId: position.jobRoleId,
};

function result(payload: unknown, status = 200): ApiRequestResult {
  return { kind: "success", response: new Response(JSON.stringify(payload), { status }) };
}

describe("positions API", () => {
  it("lists and gets positions from exact encoded paths", async () => {
    const request = vi.fn<ApiRequest>()
      .mockResolvedValueOnce(result([position]))
      .mockResolvedValueOnce(result(position));
    await expect(listPositions(request)).resolves.toEqual({ status: "success", positions: [position] });
    await expect(getPosition(request, position.id)).resolves.toEqual({ status: "success", position });
    expect(request.mock.calls).toEqual([
      ["/api/positions", { method: "GET" }],
      [`/api/positions/${encodeURIComponent(position.id)}`, { method: "GET" }],
    ]);
  });

  it.each(["create", "replace"] as const)("sends the exact %s position request", async (operation) => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(result(position));
    const suppliedInput = { ...input, legacyManagerId: "legacy-user-id" } as PositionInput & {
      legacyManagerId: string;
    };
    const response = operation === "create"
      ? await createPosition(request, suppliedInput)
      : await replacePosition(request, position.id, suppliedInput);
    expect(response).toEqual({ status: "success", position });
    expect(request).toHaveBeenCalledWith(
      operation === "create" ? "/api/positions" : `/api/positions/${encodeURIComponent(position.id)}`,
      {
        method: operation === "create" ? "POST" : "PUT",
        headers: { Accept: "application/json", "Content-Type": "application/json" },
        body: JSON.stringify(input),
      },
    );
  });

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
    await expect(assignPositionOccupant(request, position.id, occupied.occupant.id))
      .resolves.toEqual({ status: "success", position: occupied });
    expect(request).toHaveBeenCalledWith(`/api/positions/${encodeURIComponent(position.id)}/occupant`, {
      method: "PUT",
      headers: { Accept: "application/json", "Content-Type": "application/json" },
      body: JSON.stringify({ userId: occupied.occupant.id }),
    });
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
      await expect(operation(vi.fn<ApiRequest>().mockResolvedValue(response)))
        .resolves.toEqual({ status: "failure" });
    }
  });
});
