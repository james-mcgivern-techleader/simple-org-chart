import { describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { createUser, getUser, listUsers, searchUsers, updateUser } from "./api";
import type { UserInput } from "./model";
import {
  decodeManagerOption,
  decodeUser,
  decodeUserSearchOption,
  decodeUserSearchOptions,
  decodeUsers,
} from "./model";

const user = {
  id: "user/with spaces",
  fullName: "Li Wei",
  email: "li@example.com",
  managerId: null,
  teamId: "team-1",
  jobRoleId: null,
  supplierName: "External Partners Ltd",
  roles: ["USER", "ADMIN"],
} as const;

const manager = {
  id: user.id,
  fullName: user.fullName,
  email: user.email,
  jobRoleId: user.jobRoleId,
};

const searchOption = {
  ...manager,
  jobRoleName: null,
};

function jsonResult(payload: unknown, status = 200): ApiRequestResult {
  return {
    kind: "success",
    response: new Response(JSON.stringify(payload), {
      status,
      headers: { "Content-Type": "application/json" },
    }),
  };
}

function requestedUrl(input: RequestInfo | URL): URL {
  return new URL(input instanceof Request ? input.url : input.toString(), window.location.href);
}

describe("users model", () => {
  it("decodes a user with nullable resource references", () => {
    expect(decodeUser(user)).toEqual(user);
    expect(decodeUser({ ...user, supplierName: null })).toEqual({ ...user, supplierName: null });
    expect(decodeUser({ ...user, supplierName: undefined })).toBeNull();
    expect(decodeUser({ ...user, supplierName: 42 })).toBeNull();
    expect(decodeUser({ ...user, supplierName: "x".repeat(201) })).toBeNull();
  });

  it("rejects a complete user list when any item is malformed", () => {
    expect(decodeUsers([user, { ...user, managerId: 42 }])).toBeNull();
    expect(decodeUsers({ users: [user] })).toBeNull();
  });

  it("keeps the manager lookup decoder compatible with full user responses", () => {
    expect(decodeManagerOption({ ...user, unrelated: true })).toEqual(manager);
  });

  it("decodes the exact user-search projection atomically", () => {
    expect(decodeUserSearchOption(searchOption)).toEqual(searchOption);
    expect(decodeUserSearchOptions([
      searchOption,
      { ...searchOption, id: "director", jobRoleId: "role-1", jobRoleName: "Director" },
    ])).toEqual([
      searchOption,
      { ...searchOption, id: "director", jobRoleId: "role-1", jobRoleName: "Director" },
    ]);
    expect(decodeUserSearchOption({ ...searchOption, jobRoleName: undefined })).toBeNull();
    expect(decodeUserSearchOptions([searchOption, { ...searchOption, email: null }])).toBeNull();
    expect(decodeUserSearchOptions({ users: [searchOption] })).toBeNull();
  });
});

describe("users manager API", () => {
  it("gets and decodes a user from the exact encoded lookup path", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(user));

    await expect(getUser(request, user.id)).resolves.toEqual({ status: "success", user: manager });
    expect(request).toHaveBeenCalledTimes(1);
    expect(request.mock.calls[0]).toEqual([
      `/api/users/${encodeURIComponent(user.id)}`,
      { method: "GET" },
    ]);
  });

  it("searches with the exact raw query and decodes user-search options", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult([searchOption]));

    await expect(searchUsers(request, "Li ")).resolves.toEqual({
      status: "success",
      users: [searchOption],
    });
    expect(request).toHaveBeenCalledTimes(1);
    const [input, init] = request.mock.calls[0];
    const url = requestedUrl(input);
    expect(url.pathname).toBe("/api/users/search");
    expect(url.searchParams.get("query")).toBe("Li ");
    expect(init).toEqual({ method: "GET" });
  });

  it.each([
    ["non-success", { kind: "access-denied" } as ApiRequestResult],
    ["non-OK", jsonResult({}, 500)],
    ["malformed user", jsonResult({ ...user, email: null })],
  ])("fails safely when user lookup receives a %s result", async (_label, response) => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(response);

    await expect(getUser(request, user.id)).resolves.toEqual({ status: "failure" });
  });

  it("fails a user search atomically when one result is malformed", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult([
      searchOption,
      { ...searchOption, id: 42 },
    ]));

    await expect(searchUsers(request, "Li ")).resolves.toEqual({ status: "failure" });
  });
});

describe("users collection API", () => {
  const input = { ...user, roles: ["USER", "ADMIN"] } as UserInput;

  it("lists and atomically decodes users using GET", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult([user]));
    await expect(listUsers(request)).resolves.toEqual({ status: "success", users: [user] });
    expect(request).toHaveBeenCalledWith("/api/users", { method: "GET" });
    request.mockResolvedValue(jsonResult([user, { ...user, roles: [] }]));
    await expect(listUsers(request)).resolves.toEqual({ status: "failure" });
  });

  it.each(["create", "update"] as const)("sends normalized %s input and decodes the saved user", async (operation) => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(user));
    const result = operation === "create"
      ? await createUser(request, input)
      : await updateUser(request, user.id, input);
    expect(result).toEqual({ status: "success", user });
    const [, init] = request.mock.calls[0];
    expect(JSON.parse(String(init?.body))).toMatchObject({
      fullName: "Li Wei", supplierName: "External Partners Ltd",
    });
  });

  it("serializes blank supplier input as null", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult({ ...user, supplierName: null }));

    await createUser(request, { ...input, supplierName: "   " } as UserInput);

    const [, blankInit] = request.mock.calls[0];
    expect(JSON.parse(String(blankInit?.body))).toMatchObject({ supplierName: null });
  });

  it.each(["anonymous", "access-denied", "http", "json", "malformed", "throw"])("fails safely for %s list and mutation responses", async (failure) => {
    for (const operation of [listUsers, (request: ApiRequest) => createUser(request, input), (request: ApiRequest) => updateUser(request, user.id, input)]) {
      const request = vi.fn<ApiRequest>();
      if (failure === "throw") request.mockRejectedValue(new Error("private detail"));
      else if (failure === "anonymous" || failure === "access-denied") request.mockResolvedValue({ kind: failure });
      else if (failure === "json") request.mockResolvedValue({ kind: "success", response: new Response("invalid json") });
      else request.mockResolvedValue(jsonResult({ fullName: "private detail" }, failure === "http" ? 500 : 200));
      await expect(operation(request)).resolves.toEqual({ status: "failure" });
    }
  });
});
