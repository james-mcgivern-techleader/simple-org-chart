import { describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { createUser, deleteUser, getUserDetails, listUsers, searchUsers, updateUser } from "./api";
import type { UserRequest } from "../../api/generated/types.gen";
import type { User, UserPageQuery } from "./model";

const user: User = {
  id: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
  fullName: "Li Wei",
  email: "li@example.com",
  positionId: "018f09e0-7c21-7a12-9c4e-1f41d80e147c",
  supplierName: "External Partners Ltd",
  roles: ["USER", "ADMIN"],
};
const input = {
  fullName: user.fullName,
  email: user.email,
  positionId: "018f09e0-7c21-7a12-9c4e-1f41d80e147c",
  supplierName: "  External Partners Ltd  ",
  roles: user.roles,
} satisfies UserRequest;
const query: UserPageQuery = {
  page: 0,
  size: 25,
  sortField: "fullName",
  sortDirection: "asc",
  searchField: "fullName",
  searchQuery: "",
  healthFilter: null,
};
const page = { users: [user], page: 0, size: 25, totalElements: 1, totalPages: 1 };

function result(payload: unknown, status = 200): ApiRequestResult {
  return { kind: "success", response: new Response(JSON.stringify(payload), { status }) };
}

describe("users API position contract", () => {
  it("decodes position-backed pages, details, and searches", async () => {
    const request = vi
      .fn<ApiRequest>()
      .mockResolvedValueOnce(result(page))
      .mockResolvedValueOnce(result(user))
      .mockResolvedValueOnce(
        result([
          {
            id: user.id,
            fullName: user.fullName,
            email: user.email,
            positionId: user.positionId,
          },
        ]),
      );
    await expect(listUsers(request, query)).resolves.toEqual({ status: "success", page });
    await expect(getUserDetails(request, user.id)).resolves.toEqual({ status: "success", user });
    await expect(searchUsers(request, "Li ")).resolves.toEqual({
      status: "success",
      users: [
        {
          id: user.id,
          fullName: user.fullName,
          email: user.email,
          positionId: user.positionId,
        },
      ],
    });
  });

  it.each(["create", "update"] as const)(
    "submits only person fields and positionId for %s",
    async (operation) => {
      const request = vi.fn<ApiRequest>().mockResolvedValue(result(user));
      const response =
        operation === "create"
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
            positionId: input.positionId,
            supplierName: user.supplierName,
            roles: user.roles,
          } satisfies UserRequest),
        },
      );
    },
  );

  it("recognizes occupied position conflicts without exposing untrusted details", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(
      result(
        {
          code: "POSITION_OCCUPIED",
          message: "untrusted server detail",
          path: "/api/users/id",
          status: 409,
        },
        409,
      ),
    );
    await expect(updateUser(request, user.id, input)).resolves.toEqual({
      status: "position-occupied",
    });
  });

  it("deletes management occupants without retaining the legacy USER_IN_USE branch", async () => {
    const success = vi.fn<ApiRequest>().mockResolvedValue({
      kind: "success",
      response: new Response(null, { status: 204 }),
    });
    await expect(deleteUser(success, user.id)).resolves.toBe("deleted");
    const legacy = vi.fn<ApiRequest>().mockResolvedValue(result({ code: "USER_IN_USE" }, 409));
    await expect(deleteUser(legacy, user.id)).resolves.toBe("failure");
  });

  it.each([
    ["malformed primitive", result({ ...user, fullName: 42 })],
    ["malformed UUID", result({ ...user, positionId: "position-1" })],
    ["access denial", { kind: "access-denied" } as ApiRequestResult],
    ["invalid JSON", { kind: "success", response: new Response("not-json") } as ApiRequestResult],
  ])("keeps %s generic", async (_label, response) => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(response);
    await expect(getUserDetails(request, user.id)).resolves.toEqual({ status: "failure" });
  });

  it("does not submit an overlong normalized supplier", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(result(user));
    await expect(
      createUser(request, { ...input, supplierName: ` ${"x".repeat(201)} ` }),
    ).resolves.toEqual({ status: "failure" });
    expect(request).not.toHaveBeenCalled();
  });
});

it("accepts additions for user reads, searches, and saves", async () => {
  for (const operation of [
    (request: ApiRequest) => getUserDetails(request, user.id),
    (request: ApiRequest) => createUser(request, input),
    (request: ApiRequest) => updateUser(request, user.id, input),
  ]) {
    await expect(
      operation(vi.fn<ApiRequest>().mockResolvedValue(result({ ...user, future: true }))),
    ).resolves.toEqual({ status: "success", user });
  }
  const option = {
    id: user.id,
    fullName: user.fullName,
    email: user.email,
    positionId: user.positionId,
  };
  await expect(
    searchUsers(vi.fn<ApiRequest>().mockResolvedValue(result([{ ...option, future: true }])), "Li"),
  ).resolves.toEqual({ status: "success", users: [option] });
});

it.each([
  { ...page, totalElements: 0, totalPages: 4 },
  { ...page, size: 0, totalElements: 0, totalPages: 0 },
])("loads structurally valid pages despite inconsistent aggregates", async (payload) => {
  await expect(
    listUsers(
      vi.fn<ApiRequest>().mockResolvedValue(
        result({
          ...payload,
          future: true,
          users: [{ ...user, future: true }],
        }),
      ),
      query,
    ),
  ).resolves.toEqual({ status: "success", page: payload });
});

it.each(["ADMINISTRATOR_REQUIRED", "SELF_ADMIN_CHANGE_NOT_ALLOWED"])(
  "classifies extended %s errors",
  async (code) => {
    const error = { code, message: "detail", path: "/api/users/id", status: 409, future: true };
    for (const operation of [
      createUser,
      (request: ApiRequest, value: typeof input) => updateUser(request, user.id, value),
    ]) {
      await expect(
        operation(vi.fn<ApiRequest>().mockResolvedValue(result(error, 409)), input),
      ).resolves.toEqual({
        status:
          code === "ADMINISTRATOR_REQUIRED"
            ? "administrator-required"
            : "self-admin-change-not-allowed",
      });
    }
    await expect(
      deleteUser(vi.fn<ApiRequest>().mockResolvedValue(result(error, 409)), user.id),
    ).resolves.toBe(code === "ADMINISTRATOR_REQUIRED" ? "administrator-required" : "self-delete");
  },
);

it.each([
  { code: "ADMINISTRATOR_REQUIRED" },
  { code: "SELF_ADMIN_CHANGE_NOT_ALLOWED", message: "detail", path: false, status: 409 },
  { code: "UNKNOWN", message: "detail", path: "/api/users/id", status: 409 },
])("keeps malformed and unknown user errors generic", async (error) => {
  await expect(
    createUser(vi.fn<ApiRequest>().mockResolvedValue(result(error, 409)), input),
  ).resolves.toEqual({ status: "failure" });
  await expect(
    deleteUser(vi.fn<ApiRequest>().mockResolvedValue(result(error, 409)), user.id),
  ).resolves.toBe("failure");
});
