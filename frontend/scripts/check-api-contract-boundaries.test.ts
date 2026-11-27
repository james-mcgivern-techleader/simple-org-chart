import { describe, expect, it } from "vitest";

import { findManualApiDecoders } from "./check-api-contract-boundaries.mjs";

const apiFile = "app/features/teams/api.ts";

describe("browser API contract boundary guard", () => {
  it("reports an unknown-body decoder with its source location", () => {
    expect(findManualApiDecoders(`// API boundary
export function decodeTeam(value: unknown) {
  return typeof value === "object" ? value : null;
}`, apiFile)).toEqual([
      { fileName: apiFile, line: 2, construct: "decoder decodeTeam" },
    ]);
  });

  it.each([
    "const decodeTeam = (value: unknown) => value;",
    "const decodeTeam = function (value: unknown) { return value; };",
    "const codec = { decodeTeam(value: unknown) { return value; } };",
    "class Codec { decodeTeam(value: unknown) { return value; } }",
    "function decodeTeam(value: unknown | null) { return value; }",
    "function decode(value: unknown) { return value; }",
  ])("reports function forms used for manual decoding: %s", (source) => {
    expect(findManualApiDecoders(source, apiFile)).toEqual([
      { fileName: apiFile, line: 1, construct: expect.stringMatching(/^decoder decode/) },
    ]);
  });

  it.each([
    ["function exactKeys(value: object) { return Object.keys(value).length === 2; }", "exact-key helper exactKeys"],
    ["const hasExactKeys = (value: object) => true;", "exact-key helper hasExactKeys"],
    ["const valid = hasExactKeys(body, ['id']);", "exact-key helper hasExactKeys"],
    ["const valid = helpers.exactKeys(body, ['id']);", "exact-key helper exactKeys"],
    ["const valid = Object.keys(body).length === 2;", "exact-key comparison"],
    ["const valid = 2 !== Object.keys(body).length;", "exact-key comparison"],
    ["const valid = Object\n.keys(body)\n.length === fields.length;", "exact-key comparison"],
  ])("reports exact-key transport checks: %s", (source, construct) => {
    expect(findManualApiDecoders(source, apiFile)).toEqual([
      { fileName: apiFile, line: 1, construct },
    ]);
  });

  it("does not mistake comments, strings, URL filters or named projections for transport decoders", () => {
    expect(findManualApiDecoders(`
// function decodeTeam(value: unknown) { return null; }
const example = "Object.keys(body).length === 2";
function decodeHealthFilter(value: string | null) { return value; }
function projectPositionForest(value: PositionResponse[]) { return value.map(toNode); }
const toSessionState = (value: SessionResponse) => ({ status: value.status });
function assertGraphInvariant(value: PositionResponse[]) { return new Set(value.map(p => p.id)).size === value.length; }
`, apiFile)).toEqual([]);
  });

  it.each([
    "app/application-config.ts",
    "app/features/users/health-filter.ts",
    "app/features/user-import/import-navigation-state.ts",
    "app/features/import-workflow/pending-confirmation.ts",
    "app/features/organisation-data/confirmation-result.ts",
    "app/features/organisation-data/browser-storage.ts",
  ])("allows the browser-owned boundary at %s", (fileName) => {
    expect(findManualApiDecoders(`
function decodeStoredState(value: unknown) { return value; }
function hasExactKeys(value: object) { return Object.keys(value).length === 2; }
`, fileName)).toEqual([]);
  });

  it.each([
    "app/features/teams/model.ts",
    "app/features/organisation-data/api.ts",
    "app/features/organisation-data/organisation-data-page.tsx",
    "app/features/other/browser-storage.ts",
    "app/features/other/pending-confirmation.ts",
    "app/features/other/application-config.ts",
    "app/features/teams/generated/model.ts",
    "app/features/organisation-data/browser-storage.tsx",
  ])("does not exempt ordinary feature code or similar filenames: %s", (fileName) => {
    expect(findManualApiDecoders(`function decodeStoredState(value: unknown) { return value; }
function hasExactKeys(value: object) { return true; }`, fileName)).toEqual([
      { fileName, line: 1, construct: "decoder decodeStoredState" },
      { fileName, line: 2, construct: "exact-key helper hasExactKeys" },
    ]);
  });

  it.each([
    "app/api/generated/zod.gen.ts",
    "frontend/app/api/generated/types.gen.ts",
    "/repo/frontend/app/api/generated/zod.gen.ts",
    "app/features/teams/model.test.ts",
    "app/features/teams/api.spec.ts",
    "app/test/fixtures.ts",
  ])("excludes generated artifacts and test sources: %s", (fileName) => {
    expect(findManualApiDecoders("function decodeTeam(value: unknown) { return value; }", fileName)).toEqual([]);
  });
});
