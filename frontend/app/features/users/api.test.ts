import { describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { createUser, deleteUser, getUserDetails, listUsers, searchUsers, updateUser } from "./api";
import type { User, UserInput, UserPageQuery } from "./model";

const user: User = {
  id: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
  fullName: "Li Wei",
  email: "li@example.com",
  positionId: "018f09e0-7c21-7a12-9c4e-1f41d80e147c",
  supplierName: "External Partners Ltd",
  roles: ["USER", "ADMIN"],
};
const input: UserInput = {
  fullName: user.fullName,
  email: user.email,
  positionId: "018f09e0-7c21-7a12-9c4e-1f41d80e147c",
  supplierName: "  External Partners Ltd  ",
  roles: user.roles,
};
const query: UserPageQuery = {
  page: 0, size: 25, sortField: "fullName", sortDirection: "asc",
  searchField: "fullName", searchQuery: "", healthFilter: null,
};
const page = { users: [user], page: 0, size: 25, totalElements: 1, totalPages: 1 };

function result(payload: unknown, status = 200): ApiRequestResult {
  return { kind: "success", response: new Response(JSON.stringify(payload), { status }) };
}

describe("users API position contract", () => {
  it("decodes position-backed pages, details, and searches", async () => {
    const request = vi.fn<ApiRequest>()
      .mockResolvedValueOnce(result(page))
      .mockResolvedValueOnce(result(user))
      .mockResolvedValueOnce(result([{
        id: user.id, fullName: user.fullName, email: user.email, positionId: user.positionId,
      }]));
    await expect(listUsers(request, query)).resolves.toEqual({ status: "success", page });
    await expect(getUserDetails(request, user.id)).resolves.toEqual({ status: "success", user });
    await expect(searchUsers(request, "Li ")).resolves.toEqual({ status: "success", users: [{
      id: user.id, fullName: user.fullName, email: user.email, positionId: user.positionId,
    }] });
  });

  it.each(["create", "update"] as const)("submits only person fields and positionId for %s", async (operation) => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(result(user));
    const response = operation === "create"
      ? await createUser(request, input)
      : await updateUser(request, user.id, input);
    expect(response).toEqual({ status: "success", user });
    expect(request).toHaveBeenCalledWith(
      operation === "create" ? "/api/users" : `/api/users/${encodeURIComponent(user.id)}`,
      {
        method: operation === "create" ? "POST" : "PUT",
        headers: { Accept: "application/json", "Content-Type": "application/json" },
        body: JSON.stringify({
          fullName: user.fullName,
          email: user.email,
          positionId: user.positionId,
          supplierName: user.supplierName,
          roles: user.roles,
        }),
      },
    );
  });

  it("recognizes occupied position conflicts without exposing untrusted details", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(result({
      code: "POSITION_OCCUPIED", message: "untrusted server detail",
    }, 409));
    await expect(updateUser(request, user.id, input)).resolves.toEqual({ status: "position-occupied" });
  });

  it("deletes management occupants without retaining the legacy USER_IN_USE branch", async () => {
    const success = vi.fn<ApiRequest>().mockResolvedValue({
      kind: "success", response: new Response(null, { status: 204 }),
    });
    await expect(deleteUser(success, user.id)).resolves.toBe("deleted");
    const legacy = vi.fn<ApiRequest>().mockResolvedValue(result({ code: "USER_IN_USE" }, 409));
    await expect(deleteUser(legacy, user.id)).resolves.toBe("failure");
  });

  it.each([
    ["legacy structural response", result({ ...user, managerId: null })],
    ["malformed UUID", result({ ...user, positionId: "position-1" })],
    ["access denial", { kind: "access-denied" } as ApiRequestResult],
    ["invalid JSON", { kind: "success", response: new Response("not-json") } as ApiRequestResult],
  ])("keeps %s generic", async (_label, response) => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(response);
    await expect(getUserDetails(request, user.id)).resolves.toEqual({ status: "failure" });
  });

  it("does not submit an overlong normalized supplier", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(result(user));
    await expect(createUser(request, { ...input, supplierName: ` ${"x".repeat(201)} ` }))
      .resolves.toEqual({ status: "failure" });
    expect(request).not.toHaveBeenCalled();
  });
});
