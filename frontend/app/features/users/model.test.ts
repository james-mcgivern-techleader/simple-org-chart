import { zUserResponse, zUserListResponse, zUserSearchResponse } from "../../api/generated/zod.gen";
import { parseApiResponse } from "../../api/parse-response";
import { describe, expect, it } from "vitest";

import { normalizeSupplierName } from "./model";

const user = {
  id: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
  fullName: "Ada Lovelace",
  email: "ada@example.com",
  positionId: "018f09e0-7c21-7a12-9c4e-1f41d80e147c",
  supplierName: null,
  roles: ["USER"],
};

describe("user wire model", () => {
  it("decodes the position-backed user contract and strips additions", () => {
    expect(parseApiResponse(zUserResponse, user)).toEqual(user);
    expect(parseApiResponse(zUserResponse, { ...user, positionId: null })).toEqual({
      ...user,
      positionId: null,
    });
    expect(parseApiResponse(zUserResponse, { ...user, managerId: null })).toEqual(user);
    expect(parseApiResponse(zUserResponse, { ...user, teamId: null })).toEqual(user);
    expect(parseApiResponse(zUserResponse, { ...user, jobRoleId: user.positionId })).toEqual(user);
    expect(parseApiResponse(zUserResponse, { ...user, positionId: "position-1" })).toBeNull();
    expect(parseApiResponse(zUserResponse, { ...user, supplierName: undefined })).toBeNull();
  });

  it("decodes the position-backed user search projection and strips additions", () => {
    const option = {
      id: user.id,
      fullName: user.fullName,
      email: user.email,
      positionId: user.positionId,
    };
    expect(parseApiResponse(zUserSearchResponse, option)).toEqual(option);
    expect(
      parseApiResponse(zUserSearchResponse, { ...option, jobRoleId: user.positionId }),
    ).toEqual(option);
    expect(parseApiResponse(zUserSearchResponse, { ...option, positionId: null })).toEqual({
      ...option,
      positionId: null,
    });
  });
});

// Explicit ECMAScript trim set, shared in concept with SupplierNamesTests.java.
const whitespace =
  "\t\n\u000b\f\r \u00a0\u1680\u2000\u2001\u2002\u2003\u2004\u2005\u2006\u2007\u2008\u2009\u200a\u2028\u2029\u202f\u205f\u3000\ufeff";

describe("supplier name normalization", () => {
  it.each([...whitespace])(
    "trims contract whitespace %j and clears Unicode-only values",
    (character) => {
      expect(normalizeSupplierName(character.repeat(201))).toBeNull();
      expect(normalizeSupplierName(character + "External\u00a0Partners" + character)).toBe(
        "External\u00a0Partners",
      );
    },
  );

  it.each(["\u001c", "\u001d", "\u001e", "\u001f", "\u0085", "\u180e", "\u200b"])(
    "preserves non-contract character %j",
    (character) => {
      expect(normalizeSupplierName(character)).toBe(character);
    },
  );

  it("preserves null and accepts 200 UTF-16 code units after trimming", () => {
    expect(normalizeSupplierName(null)).toBeNull();
    expect(normalizeSupplierName(whitespace + "x".repeat(200) + whitespace)).toBe("x".repeat(200));
    expect(normalizeSupplierName(whitespace + "😀".repeat(100) + whitespace)).toBe(
      "😀".repeat(100),
    );
  });

  it("rejects more than 200 UTF-16 code units after trimming without truncating", () => {
    expect(() => normalizeSupplierName(whitespace + "x".repeat(201) + whitespace)).toThrow();
    expect(() => normalizeSupplierName(whitespace + "😀".repeat(100) + "x" + whitespace)).toThrow();
  });
});

it.each([{ roles: [] }, { roles: ["ADMIN"] }, { roles: ["USER", "USER"] }])(
  "preserves server role membership %j",
  ({ roles }) => {
    expect(parseApiResponse(zUserResponse, { ...user, roles })).toEqual({ ...user, roles });
  },
);

it.each([
  { users: [user], page: 9, size: 25, totalElements: 0, totalPages: 4 },
  { users: [user, user], page: 0, size: 1, totalElements: 1, totalPages: 0 },
])("accepts server pagination aggregates independently of users", (page) => {
  expect(parseApiResponse(zUserListResponse, { ...page, future: true })).toEqual(page);
});

it.each([
  { ...user, fullName: 42 },
  { ...user, roles: ["OWNER"] },
  { ...user, email: undefined },
])("rejects malformed user fields", (value) => {
  expect(parseApiResponse(zUserResponse, value)).toBeNull();
});
