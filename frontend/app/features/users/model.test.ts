import { describe, expect, it } from "vitest";

import { decodeUser, decodeUserSearchOption, normalizeSupplierName } from "./model";

const user = {
  id: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
  fullName: "Ada Lovelace",
  email: "ada@example.com",
  positionId: "018f09e0-7c21-7a12-9c4e-1f41d80e147c",
  supplierName: null,
  roles: ["USER"],
};

describe("user wire model", () => {
  it("decodes only the position-backed user contract", () => {
    expect(decodeUser(user)).toEqual(user);
    expect(decodeUser({ ...user, positionId: null })).toEqual({ ...user, positionId: null });
    expect(decodeUser({ ...user, managerId: null })).toBeNull();
    expect(decodeUser({ ...user, teamId: null })).toBeNull();
    expect(decodeUser({ ...user, jobRoleId: user.positionId })).toBeNull();
    expect(decodeUser({ ...user, positionId: "position-1" })).toBeNull();
    expect(decodeUser({ ...user, supplierName: undefined })).toBeNull();
  });

  it("decodes the exact position-backed user search projection", () => {
    const option = {
      id: user.id,
      fullName: user.fullName,
      email: user.email,
      positionId: user.positionId,
    };
    expect(decodeUserSearchOption(option)).toEqual(option);
    expect(decodeUserSearchOption({ ...option, jobRoleId: user.positionId })).toBeNull();
    expect(decodeUserSearchOption({ ...option, positionId: null })).toEqual({ ...option, positionId: null });
  });
});

// Explicit ECMAScript trim set, shared in concept with SupplierNamesTests.java.
const whitespace = "\t\n\u000b\f\r \u00a0\u1680\u2000\u2001\u2002\u2003\u2004\u2005\u2006\u2007\u2008\u2009\u200a\u2028\u2029\u202f\u205f\u3000\ufeff";

describe("supplier name normalization", () => {
  it.each([...whitespace])("trims contract whitespace %j and clears Unicode-only values", (character) => {
    expect(normalizeSupplierName(character.repeat(201))).toBeNull();
    expect(normalizeSupplierName(character + "External\u00a0Partners" + character)).toBe("External\u00a0Partners");
  });

  it.each(["\u001c", "\u001d", "\u001e", "\u001f", "\u0085", "\u180e", "\u200b"])("preserves non-contract character %j", (character) => {
    expect(normalizeSupplierName(character)).toBe(character);
  });

  it("preserves null and accepts 200 UTF-16 code units after trimming", () => {
    expect(normalizeSupplierName(null)).toBeNull();
    expect(normalizeSupplierName(whitespace + "x".repeat(200) + whitespace)).toBe("x".repeat(200));
    expect(normalizeSupplierName(whitespace + "😀".repeat(100) + whitespace)).toBe("😀".repeat(100));
  });

  it("rejects more than 200 UTF-16 code units after trimming without truncating", () => {
    expect(() => normalizeSupplierName(whitespace + "x".repeat(201) + whitespace)).toThrow();
    expect(() => normalizeSupplierName(whitespace + "😀".repeat(100) + "x" + whitespace)).toThrow();
  });
});
