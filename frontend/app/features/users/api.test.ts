import { describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { createUser, deleteUser, getUser, getUserDetails, listUsers, searchUsers, updateUser } from "./api";
import type { UserInput, UserPageQuery } from "./model";
import {
  decodeManagerOption,
  decodeUser,
  decodeUserSearchOption,
  decodeUserSearchOptions,
  decodeUserPage,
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

const pageQuery: UserPageQuery = {
  page: 0,
  size: 25,
  sortField: "fullName",
  sortDirection: "asc",
  searchField: "fullName",
  searchQuery: "",
  healthFilter: null,
};

const userPage = {
  users: [user],
  page: 0,
  size: 25,
  totalElements: 1,
  totalPages: 1,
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

  it("decodes a user page atomically and validates its metadata", () => {
    expect(decodeUserPage(userPage)).toEqual(userPage);
    for (const malformed of [
      { ...userPage, users: [user, { ...user, email: null }] },
      { ...userPage, page: -1 },
      { ...userPage, page: 0.5 },
      { ...userPage, size: 24 },
      { ...userPage, totalElements: -1 },
      { ...userPage, totalPages: 2 },
      { ...userPage, users: Array(26).fill(user) },
    ]) {
      expect(decodeUserPage(malformed)).toBeNull();
    }
    expect(decodeUserPage([user])).toBeNull();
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

  it("gets full user details without narrowing the response", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(user));

    await expect(getUserDetails(request, user.id)).resolves.toEqual({ status: "success", user });
    expect(request).toHaveBeenCalledWith(
      `/api/users/${encodeURIComponent(user.id)}`,
      { method: "GET" },
    );

    request.mockResolvedValue(jsonResult({ ...user, roles: [] }));
    await expect(getUserDetails(request, user.id)).resolves.toEqual({ status: "failure" });

    request.mockResolvedValue(jsonResult({}, 404));
    await expect(getUserDetails(request, user.id)).resolves.toEqual({ status: "not-found" });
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
  const input = {
    ...user,
    jobRoleId: "role-1",
    supplierName: "  External Partners Ltd  ",
    roles: ["USER", "ADMIN"],
  } as UserInput;

  it("lists and atomically decodes a page with exact default parameters", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(userPage));
    await expect(listUsers(request, pageQuery)).resolves.toEqual({ status: "success", page: userPage });
    const [input, init] = request.mock.calls[0];
    const url = requestedUrl(input);
    expect(url.pathname).toBe("/api/users");
    expect(Object.fromEntries(url.searchParams)).toEqual({
      page: "0",
      size: "25",
      sort: "fullName",
      direction: "asc",
    });
    expect(init).toEqual({ method: "GET" });

    request.mockResolvedValue(jsonResult({ ...userPage, users: [user, { ...user, roles: [] }] }));
    await expect(listUsers(request, pageQuery)).resolves.toEqual({ status: "failure" });
  });

  it("sends search and health parameters only when active", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult({ ...userPage, users: [] }));
    await listUsers(request, {
      ...pageQuery,
      page: 2,
      size: 50,
      sortField: "jobRole",
      sortDirection: "desc",
      searchField: "supplierName",
      searchQuery: "External Partners",
      healthFilter: "incomplete-profile",
    });

    const url = requestedUrl(request.mock.calls[0][0]);
    expect(Object.fromEntries(url.searchParams)).toEqual({
      page: "2",
      size: "50",
      sort: "jobRole",
      direction: "desc",
      searchField: "supplierName",
      query: "External Partners",
      healthFilter: "incomplete-profile",
    });
  });

  it("deletes a user with the exact encoded resource path", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue({
      kind: "success",
      response: new Response(null, { status: 204 }),
    });

    await expect(deleteUser(request, user.id)).resolves.toBe("deleted");
    expect(request.mock.calls).toEqual([[
      "/api/users/user%2Fwith%20spaces",
      { method: "DELETE" },
    ]]);
  });

  it.each([
    ["USER_IN_USE", "in-use"],
    ["ADMINISTRATOR_REQUIRED", "administrator-required"],
    ["SELF_ADMIN_CHANGE_NOT_ALLOWED", "self-delete"],
  ] as const)("decodes the exact %s delete conflict code", async (code, expected) => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult({
      code,
      message: "untrusted server copy",
    }, 409));

    await expect(deleteUser(request, user.id)).resolves.toBe(expected);
  });

  it("keeps malformed, unknown, non-conflict, access-denied, and rejected deletes generic", async () => {
    for (const response of [
      jsonResult({ code: "UNKNOWN", message: "USER_IN_USE" }, 409),
      jsonResult({ code: "USER_IN_USE", message: "untrusted" }, 400),
      { kind: "success", response: new Response("not json", { status: 409 }) } as ApiRequestResult,
      { kind: "access-denied" } as ApiRequestResult,
    ]) {
      const request = vi.fn<ApiRequest>().mockResolvedValue(response);
      await expect(deleteUser(request, user.id)).resolves.toBe("failure");
    }

    const request = vi.fn<ApiRequest>().mockRejectedValue(new Error("network detail"));
    await expect(deleteUser(request, user.id)).resolves.toBe("failure");
  });

  it.each(["create", "update"] as const)("sends normalized %s input and decodes the saved user", async (operation) => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(user));
    const result = operation === "create"
      ? await createUser(request, input)
      : await updateUser(request, user.id, input);
    expect(result).toEqual({ status: "success", user });
    expect(request.mock.calls).toEqual([[
      operation === "create" ? "/api/users" : "/api/users/user%2Fwith%20spaces",
      {
        method: operation === "create" ? "POST" : "PUT",
        headers: { Accept: "application/json", "Content-Type": "application/json" },
        body: JSON.stringify({
          fullName: "Li Wei",
          email: "li@example.com",
          managerId: null,
          teamId: "team-1",
          jobRoleId: "role-1",
          supplierName: "External Partners Ltd",
          roles: ["USER", "ADMIN"],
        }),
      },
    ]]);
  });

  it.each([
    ["REPORTING_CYCLE", "reporting-cycle"],
    ["ADMINISTRATOR_REQUIRED", "administrator-required"],
    ["SELF_ADMIN_CHANGE_NOT_ALLOWED", "self-admin-change-not-allowed"],
  ] as const)("decodes the exact %s update conflict code", async (code, status) => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult({
      code,
      message: "untrusted server copy",
    }, 409));

    await expect(updateUser(request, user.id, input)).resolves.toEqual({ status });
  });

  it.each(["create", "update"] as const)("keeps malformed, unknown, and network %s failures generic", async (operation) => {
    for (const response of [
      jsonResult({ code: "UNKNOWN", message: "reporting cycle" }, 409),
      jsonResult({ code: "ADMINISTRATOR_REQUIRED", message: "reporting cycle" }, 400),
      jsonResult({ code: "UNKNOWN", message: "SELF_ADMIN_CHANGE_NOT_ALLOWED" }, 409),
      { kind: "success", response: new Response("not json", { status: 400 }) } as ApiRequestResult,
    ]) {
      const request = vi.fn<ApiRequest>().mockResolvedValue(response);
      const result = operation === "create"
        ? await createUser(request, input)
        : await updateUser(request, user.id, input);
      expect(result).toEqual({ status: "failure" });
    }

    const request = vi.fn<ApiRequest>().mockRejectedValue(new Error("network detail"));
    const result = operation === "create"
      ? await createUser(request, input)
      : await updateUser(request, user.id, input);
    expect(result).toEqual({ status: "failure" });
  });

  it.each(["create", "update"] as const)("normalizes Unicode supplier values before %s serialization", async (operation) => {
    const whitespace = "\t\n\u000b\f\r \u00a0\u1680\u2000\u2001\u2002\u2003\u2004\u2005\u2006\u2007\u2008\u2009\u200a\u2028\u2029\u202f\u205f\u3000\ufeff";
    for (const [supplierName, expected] of [
      [whitespace.repeat(201), null],
      [whitespace + "External\u00a0Partners" + whitespace, "External\u00a0Partners"],
      [whitespace + "x".repeat(200) + whitespace, "x".repeat(200)],
    ] as const) {
      const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult({ ...user, supplierName: expected }));
      const result = operation === "create"
        ? await createUser(request, { ...input, supplierName })
        : await updateUser(request, user.id, { ...input, supplierName });
      expect(result.status).toBe("success");
      expect(request).toHaveBeenCalledTimes(1);
      expect(JSON.parse(String(request.mock.calls[0][1]?.body)).supplierName).toBe(expected);
    }
  });

  it.each(["create", "update"] as const)("fails %s safely without submitting a normalized supplier longer than 200 characters", async (operation) => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(user));
    const overlongInput = { ...input, supplierName: "\u00a0" + "x".repeat(201) + "\ufeff" };
    const result = operation === "create"
      ? await createUser(request, overlongInput)
      : await updateUser(request, user.id, overlongInput);
    expect(result).toEqual({ status: "failure" });
    expect(request).not.toHaveBeenCalled();
  });

  it("serializes blank supplier input as null", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult({ ...user, supplierName: null }));

    await createUser(request, { ...input, supplierName: "   " } as UserInput);

    const [, blankInit] = request.mock.calls[0];
    expect(JSON.parse(String(blankInit?.body))).toMatchObject({ supplierName: null });
  });

  it.each(["anonymous", "access-denied", "http", "json", "malformed", "throw"])("fails safely for %s list and mutation responses", async (failure) => {
    for (const operation of [
      (request: ApiRequest) => listUsers(request, pageQuery),
      (request: ApiRequest) => createUser(request, input),
      (request: ApiRequest) => updateUser(request, user.id, input),
    ]) {
      const request = vi.fn<ApiRequest>();
      if (failure === "throw") request.mockRejectedValue(new Error("private detail"));
      else if (failure === "anonymous" || failure === "access-denied") request.mockResolvedValue({ kind: failure });
      else if (failure === "json") request.mockResolvedValue({ kind: "success", response: new Response("invalid json") });
      else request.mockResolvedValue(jsonResult({ fullName: "private detail" }, failure === "http" ? 500 : 200));
      await expect(operation(request)).resolves.toEqual({ status: "failure" });
    }
  });
});
