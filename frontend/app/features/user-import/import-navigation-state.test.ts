import { beforeEach, describe, expect, it } from "vitest";

import {
  clearImportNavigationState,
  loadImportNavigationStep,
  saveImportNavigationStep,
} from "./import-navigation-state";

const firstPreview = "018f1f4e-7b2a-7c00-8000-000000000001";
const secondPreview = "018f1f4e-7b2a-7c00-8000-000000000002";

describe("user import navigation storage", () => {
  beforeEach(() => sessionStorage.clear());

  it.each(["teams", "jobRoles", "users", "confirm"] as const)(
    "round-trips the strict %s step",
    (step) => {
      saveImportNavigationStep(firstPreview, step);
      expect(loadImportNavigationStep(firstPreview)).toBe(step);
      expect(JSON.parse(sessionStorage.getItem("user-import.navigation")!)).toEqual({
        previewId: firstPreview,
        step,
      });
    },
  );

  it("accepts the generated API identifier format before applying the stored step", () => {
    const previewId = firstPreview.toUpperCase();
    saveImportNavigationStep(previewId, "users");
    expect(loadImportNavigationStep(previewId)).toBe("users");
  });

  it("scopes navigation to one preview and clears the old preview on mismatch", () => {
    saveImportNavigationStep(firstPreview, "users");
    expect(loadImportNavigationStep(secondPreview)).toBeNull();
    expect(sessionStorage.getItem("user-import.navigation")).toBeNull();
  });

  it.each([
    "not-json",
    JSON.stringify({ previewId: firstPreview, step: "summary" }),
    JSON.stringify({ previewId: firstPreview.toUpperCase(), step: "users" }),
    JSON.stringify({ previewId: firstPreview, step: "users", email: "ada@example.com" }),
  ])("removes corrupted or over-broad state %#", (serialized) => {
    sessionStorage.setItem("user-import.navigation", serialized);
    expect(loadImportNavigationStep(firstPreview)).toBeNull();
    expect(sessionStorage.getItem("user-import.navigation")).toBeNull();
  });

  it("clears navigation on new drafts, previews, and confirmation", () => {
    for (const step of ["teams", "users", "confirm"] as const) {
      saveImportNavigationStep(firstPreview, step);
      clearImportNavigationState();
      expect(loadImportNavigationStep(firstPreview)).toBeNull();
    }
  });
});
