import { describe, expect, it } from "vitest";

import { normalizeSupplierName } from "./model";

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
