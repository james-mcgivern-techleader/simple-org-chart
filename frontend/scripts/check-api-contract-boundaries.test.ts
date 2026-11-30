import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";

import { describe, expect, it } from "vitest";

import { findManualApiDecoders } from "./check-api-contract-boundaries.mjs";

const apiFile = "app/features/teams/api.ts";
const absoluteAppFile = (path: string) =>
  resolve(dirname(fileURLToPath(import.meta.url)), "../app", path);

describe("browser API contract boundary guard", () => {
  it("reports an unknown-body decoder with its source location", () => {
    expect(
      findManualApiDecoders(
        `// API boundary
export function decodeTeam(value: unknown) {
  return typeof value === "object" ? value : null;
}`,
        apiFile,
      ),
    ).toEqual([{ fileName: apiFile, line: 2, construct: "decoder decodeTeam" }]);
  });

  it("keeps directory and profile responses behind generated schemas", () => {
    expect(
      findManualApiDecoders(
        `function decodeDirectoryPerson(body: unknown) { return body; }
function decodeProfileDefinition(body: unknown) { return body; }`,
        "app/features/directory/api.ts",
      ),
    ).toEqual([
      {
        fileName: "app/features/directory/api.ts",
        line: 1,
        construct: "decoder decodeDirectoryPerson",
      },
      {
        fileName: "app/features/directory/api.ts",
        line: 2,
        construct: "decoder decodeProfileDefinition",
      },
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
    [
      "function exactKeys(value: object) { return Object.keys(value).length === 2; }",
      "exact-key helper exactKeys",
    ],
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

  it.each([
    "const decodeTeam = ((value: unknown) => value);",
    "const decodeTeam = ((value: unknown) => value) satisfies Decoder;",
    "const decodeTeam = ((value: unknown) => value) as Decoder;",
    "const decodeTeam = ((value: unknown) => value)!;",
    "const decodeTeam = ((((value: unknown) => value) as Decoder) satisfies Decoder)!;",
    "class Codec { decodeTeam = (value: unknown) => value; }",
    "class Codec { decodeTeam = (((value: unknown) => value) as Decoder)!; }",
    "const codec = { decodeTeam: (((value: unknown) => value) satisfies Decoder) };",
  ])("reports decoder bindings through transparent expression wrappers: %s", (source) => {
    expect(findManualApiDecoders(source, apiFile)).toEqual([
      { fileName: apiFile, line: 1, construct: "decoder decodeTeam" },
    ]);
  });

  it.each([
    "const hasExactKeys = ((value: object) => true);",
    "const hasExactKeys = ((value: object) => true) satisfies Predicate;",
    "const hasExactKeys = ((value: object) => true) as Predicate;",
    "const hasExactKeys = ((value: object) => true)!;",
    "class Codec { hasExactKeys = ((value: object) => true); }",
    "const codec = { hasExactKeys: (((value: object) => true) as Predicate)! };",
  ])("reports exact-key helper bindings through transparent expression wrappers: %s", (source) => {
    expect(findManualApiDecoders(source, apiFile)).toEqual([
      { fileName: apiFile, line: 1, construct: "exact-key helper hasExactKeys" },
    ]);
  });

  it.each([
    "function projectPositionForest(value: PositionResponse[]) { return Object.keys(value).length === value.length; }",
    "const projectPositionForest = ((value: PositionResponse[]) => Object.keys(value).length === value.length) satisfies Projection;",
    "class View { projectPositionForest = (value: PositionResponse[]) => Object.keys(value).length === value.length; }",
  ])("allows a typed named projection's own presentation invariant: %s", (source) => {
    expect(findManualApiDecoders(source, apiFile)).toEqual([]);
  });

  it.each([
    "function projectTeam(value: unknown) { return Object.keys(value).length === 2; }",
    "function projectTeam(value: any) { return Object.keys(value).length === 2; }",
    "function projectTeam(value) { return Object.keys(value).length === 2; }",
    "function projectTeam(value: Record<string, unknown>) { return Object.keys(value).length === 2; }",
    "const projectTeam = (((value: unknown) => Object.keys(value).length === 2) as Projection)!;",
    "function projectTeam(value: PositionResponse[], body: unknown) { return Object.keys(body).length === 2; }",
  ])("does not exempt untrusted input under a projection name: %s", (source) => {
    expect(findManualApiDecoders(source, apiFile)).toEqual([
      { fileName: apiFile, line: 1, construct: "exact-key comparison" },
    ]);
  });

  it("keeps nested decoders and neighboring transport checks inside the scan", () => {
    expect(
      findManualApiDecoders(
        `function projectPositionForest(value: PositionResponse[]) {
  function decodeTeam(body: unknown) { return body; }
  const validate = (body: unknown) => Object.keys(body).length === 2;
  return Object.keys(value).length === value.length;
}
const valid = Object.keys(body).length === 2;`,
        apiFile,
      ),
    ).toEqual([
      { fileName: apiFile, line: 2, construct: "decoder decodeTeam" },
      { fileName: apiFile, line: 3, construct: "exact-key comparison" },
      { fileName: apiFile, line: 6, construct: "exact-key comparison" },
    ]);
  });

  it.each([
    "type ApiBody = Record<string, unknown>; function projectTeam(value: ApiBody) { return Object.keys(value).length === 2; }",
    "type ApiBody = unknown; function projectTeam(value: ApiBody) { return Object.keys(value).length === 2; }",
    "type ApiBody = any; function projectTeam(value: ApiBody) { return Object.keys(value).length === 2; }",
    "type ApiBody = object; function projectTeam(value: ApiBody) { return Object.keys(value).length === 2; }",
    "type Raw = Record<string, unknown>; type ApiBody = Readonly<Raw>; function projectTeam(value: ApiBody) { return Object.keys(value).length === 2; }",
    "function projectTeam<T extends Record<string, unknown>>(value: T) { return Object.keys(value).length === 2; }",
    "type ApiBody = Record<string, unknown>; function projectTeam<T extends ApiBody>(value: T) { return Object.keys(value).length === 2; }",
    "function projectTeam<T>(value: T) { return Object.keys(value).length === 2; }",
    "type ApiBody = PositionResponse; function outer() { type ApiBody = unknown; function projectTeam(value: ApiBody) { return Object.keys(value).length === 2; } }",
    "type ApiBody = ApiBody[] | unknown; function projectTeam(value: ApiBody) { return Object.keys(value).length === 2; }",
    "interface ApiBody { [key: string]: unknown }; function projectTeam(value: ApiBody) { return Object.keys(value).length === 2; }",
    "type Raw = Record<string, unknown>; interface ApiBody extends Raw {} function projectTeam(value: ApiBody) { return Object.keys(value).length === 2; }",
    "interface ApiBody { id: string }; interface ApiBody { data: unknown }; function projectTeam(value: ApiBody) { return Object.keys(value).length === 2; }",
  ])("does not exempt opaque local type bindings under a projection name: %s", (source) => {
    expect(findManualApiDecoders(source, apiFile)).toEqual([
      { fileName: apiFile, line: 1, construct: "exact-key comparison" },
    ]);
  });

  it.each([
    "type Positions = readonly PositionResponse[]; function projectPositionForest(value: Positions) { return Object.keys(value).length === value.length; }",
    "type Position = PositionResponse; type Positions = Position[]; function projectPositionForest(value: Positions) { return Object.keys(value).length === value.length; }",
    "function projectPositionForest<T extends PositionResponse[]>(value: T) { return Object.keys(value).length === value.length; }",
    "interface Position { id: string; parentId: string | null }; function projectPositionForest(value: Position[]) { return Object.keys(value).length === value.length; }",
    "type Position = { id: string; children: Position[] }; function projectPositionForest(value: Position[]) { return Object.keys(value).length === value.length; }",
    "type Positions = unknown; function outer() { type Positions = PositionResponse[]; function projectPositionForest(value: Positions) { return Object.keys(value).length === value.length; } }",
  ])("preserves named domain aliases and constrained domain projections: %s", (source) => {
    expect(findManualApiDecoders(source, apiFile)).toEqual([]);
  });

  it.each([
    "type ById<T> = Record<string, T>; function projectPositionForest(value: ById<PositionResponse>) { return Object.keys(value).length === 0; }",
    "interface ById<T> { [key: string]: T }; function projectPositionForest(value: ById<PositionResponse>) { return Object.keys(value).length === 0; }",
    "interface ById<T> extends Record<string, T> {} function projectPositionForest(value: ById<PositionResponse>) { return Object.keys(value).length === 0; }",
    "type ById<T = PositionResponse> = Record<string, T>; function projectPositionForest(value: ById) { return Object.keys(value).length === 0; }",
    "interface ById<T = PositionResponse> { [key: string]: T }; function projectPositionForest(value: ById) { return Object.keys(value).length === 0; }",
    "type ById<T = unknown> = Record<string, T>; function projectPositionForest(value: ById<PositionResponse>) { return Object.keys(value).length === 0; }",
    "type ById<T> = Record<string, T>; type Outer<T> = ById<T>; function projectPositionForest(value: Outer<PositionResponse>) { return Object.keys(value).length === 0; }",
    "type ById<T> = Record<string, T>; function projectPositionForest<T extends PositionResponse>(value: ById<T>) { return Object.keys(value).length === 0; }",
    "type Tree<T> = { value: T; children: Tree<T>[] }; function projectPositionForest(value: Tree<PositionResponse>) { return Object.keys(value).length === 0; }",
    "interface Tree<T> { value: T; children: Tree<T>[] }; function projectPositionForest(value: Tree<PositionResponse>) { return Object.keys(value).length === 0; }",
    "type Pair<T = PositionResponse, U = T> = [T, U]; function projectPositionForest(value: Pair) { return Object.keys(value).length === 0; }",
    "type T = unknown; type ById<T> = Record<string, T>; function projectPositionForest(value: ById<PositionResponse>) { return Object.keys(value).length === 0; }",
    "interface Pair<T> { first: T }; interface Pair<T> { second: T }; function projectPositionForest(value: Pair<PositionResponse>) { return Object.keys(value).length === 0; }",
    "type ById<T extends unknown> = Record<string, T>; function projectPositionForest(value: ById<PositionResponse>) { return Object.keys(value).length === 0; }",
  ])("substitutes domain arguments and defaults in generic projections: %s", (source) => {
    expect(findManualApiDecoders(source, apiFile)).toEqual([]);
  });

  it.each([
    "type ById<T> = Record<string, T>; function projectTeam(value: ById<unknown>) { return Object.keys(value).length === 2; }",
    "interface ById<T> { [key: string]: T }; function projectTeam(value: ById<unknown>) { return Object.keys(value).length === 2; }",
    "type ById<T> = Record<string, T>; function projectTeam(value: ById<any>) { return Object.keys(value).length === 2; }",
    "type ById<T> = Record<string, T>; function projectTeam(value: ById<object>) { return Object.keys(value).length === 2; }",
    "type ById<T> = Record<string, T>; function projectTeam(value: ById) { return Object.keys(value).length === 2; }",
    "interface ById<T> { [key: string]: T }; function projectTeam(value: ById) { return Object.keys(value).length === 2; }",
    "type ById<T = unknown> = Record<string, T>; function projectTeam(value: ById) { return Object.keys(value).length === 2; }",
    "interface ById<T = unknown> { [key: string]: T }; function projectTeam(value: ById) { return Object.keys(value).length === 2; }",
    "type ById<T> = Record<string, T>; type Outer<T> = ById<T>; function projectTeam(value: Outer<Record<string, unknown>>) { return Object.keys(value).length === 2; }",
    "type Tree<T> = { value: T; children: Tree<unknown>[] }; function projectTeam(value: Tree<PositionResponse>) { return Object.keys(value).length === 2; }",
    "type ById<T> = Record<string, T>; type Mixed = [ById<PositionResponse>, ById<unknown>]; function projectTeam(value: Mixed) { return Object.keys(value).length === 2; }",
    "type ById<T> = Record<string, T>; function projectTeam<T>(value: ById<T>) { return Object.keys(value).length === 2; }",
    "type T = PositionResponse; type ById<U> = Record<string, U>; function projectTeam<T>(value: ById<T>) { return Object.keys(value).length === 2; }",
    "type Pair<T = PositionResponse, U = unknown> = [T, U]; function projectTeam(value: Pair) { return Object.keys(value).length === 2; }",
    "type ById<T> = Record<string, T>; interface Outer<T> extends ById<unknown> { value: T }; function projectTeam(value: Outer<PositionResponse>) { return Object.keys(value).length === 2; }",
  ])("keeps opaque, missing and nested generic projection inputs checked: %s", (source) => {
    expect(findManualApiDecoders(source, apiFile)).toEqual([
      { fileName: apiFile, line: 1, construct: "exact-key comparison" },
    ]);
  });

  it("does not mistake comments, strings, URL filters or named projections for transport decoders", () => {
    expect(
      findManualApiDecoders(
        `
// function decodeTeam(value: unknown) { return null; }
const example = "Object.keys(body).length === 2";
function decodeHealthFilter(value: string | null) { return value; }
function projectPositionForest(value: PositionResponse[]) { return value.map(toNode); }
const toSessionState = (value: SessionResponse) => ({ status: value.status });
function assertGraphInvariant(value: PositionResponse[]) { return new Set(value.map(p => p.id)).size === value.length; }
`,
        apiFile,
      ),
    ).toEqual([]);
  });

  it.each([
    "app/application-config.ts",
    "app/features/users/health-filter.ts",
    "app/features/user-import/import-navigation-state.ts",
    "app/features/import-workflow/pending-confirmation.ts",
    "app/features/organisation-data/confirmation-result.ts",
    "app/features/organisation-data/browser-storage.ts",
  ])("allows the browser-owned boundary at %s", (fileName) => {
    expect(
      findManualApiDecoders(
        `
function decodeStoredState(value: unknown) { return value; }
function hasExactKeys(value: object) { return Object.keys(value).length === 2; }
`,
        fileName,
      ),
    ).toEqual([]);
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
    "app/features/frontend/app/application-config.ts",
    "app/features/frontend/app/api/generated/zod.gen.ts",
    "frontend/app/features/frontend/app/application-config.ts",
    "frontend/app/features/frontend/app/api/generated/zod.gen.ts",
    absoluteAppFile("features/frontend/app/application-config.ts"),
    absoluteAppFile("features/frontend/app/api/generated/zod.gen.ts"),
    "/another-checkout/frontend/app/application-config.ts",
    "/another-checkout/frontend/app/api/generated/zod.gen.ts",
  ])("does not exempt ordinary feature code or similar filenames: %s", (fileName) => {
    expect(
      findManualApiDecoders(
        `function decodeStoredState(value: unknown) { return value; }
function hasExactKeys(value: object) { return true; }`,
        fileName,
      ),
    ).toEqual([
      { fileName, line: 1, construct: "decoder decodeStoredState" },
      { fileName, line: 2, construct: "exact-key helper hasExactKeys" },
    ]);
  });

  it.each([
    "app/api/generated/zod.gen.ts",
    "frontend/app/api/generated/types.gen.ts",
    absoluteAppFile("api/generated/zod.gen.ts"),
    absoluteAppFile("application-config.ts"),
    "app/features/teams/model.test.ts",
    "app/features/teams/api.spec.ts",
    "app/test/fixtures.ts",
  ])("excludes generated artifacts and test sources: %s", (fileName) => {
    expect(
      findManualApiDecoders("function decodeTeam(value: unknown) { return value; }", fileName),
    ).toEqual([]);
  });
});
