import { describe, expect, it, vi } from "vitest";

import type {
  ProfileFieldDefinitionRequest,
  ProfileFieldDefinitionResponse,
} from "../../api/generated/types.gen";
import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import {
  createProfileFieldDefinition,
  deleteProfileFieldDefinition,
  listProfileFieldDefinitions,
  replaceProfileFieldDefinition,
} from "./api";

const definition: ProfileFieldDefinitionResponse = {
  id: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
  stableKey: "languages",
  origin: "CUSTOM",
  systemFieldShape: null,
  customFieldType: "SHORT_TEXT",
  label: "Languages",
  helpText: null,
  displaySection: "Expertise",
  displayOrder: 3,
  active: true,
  userHideable: true,
  keyLocked: true,
  typeLocked: true,
  hideabilityLocked: false,
  deletionLocked: false,
  version: 2,
  etag: '"field-018f09e0-7c21-7a12-9c4e-1f41d80e147b-2"',
  options: [],
};
const input: ProfileFieldDefinitionRequest = {
  stableKey: definition.stableKey,
  type: "SHORT_TEXT",
  label: definition.label,
  displaySection: definition.displaySection,
  displayOrder: definition.displayOrder,
  active: true,
  userHideable: true,
  options: [],
};

function json(payload: unknown, status = 200): ApiRequestResult {
  return { kind: "success", response: new Response(JSON.stringify(payload), { status }) };
}

describe("profile field definition API", () => {
  it("loads the complete ordered administrator catalogue", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(json([definition]));
    await expect(listProfileFieldDefinitions(request)).resolves.toEqual({
      status: "success",
      definitions: [definition],
    });
    expect(request).toHaveBeenCalledWith("/api/profile-field-definitions", { method: "GET" });
  });

  it("creates a global definition without a precondition", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(json(definition, 201));
    await expect(createProfileFieldDefinition(request, input)).resolves.toEqual({
      status: "success",
      definition,
    });
    expect(request).toHaveBeenCalledWith("/api/profile-field-definitions", {
      method: "POST",
      headers: { Accept: "application/json", "Content-Type": "application/json" },
      body: JSON.stringify(input),
    });
  });

  it("sends the strong validator and explicit consequence confirmation on replacement", async () => {
    const confirmed = { ...input, userHideable: false, confirmVisibilityChange: true };
    const request = vi.fn<ApiRequest>().mockResolvedValue(json({ ...definition, ...confirmed }));
    await replaceProfileFieldDefinition(request, definition, confirmed);
    expect(request).toHaveBeenCalledWith(
      `/api/profile-field-definitions/${encodeURIComponent(definition.id)}`,
      {
        method: "PUT",
        headers: {
          Accept: "application/json",
          "Content-Type": "application/json",
          "If-Match": definition.etag,
        },
        body: JSON.stringify(confirmed),
      },
    );
  });

  it.each([
    [412, "stale"],
    [428, "precondition-required"],
    [409, "confirmation-required"],
  ] as const)("classifies %s without replacing the local draft", async (status, expected) => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(
      json(
        {
          code: status === 409 ? "VISIBILITY_CONFIRMATION_REQUIRED" : "safe",
          message: "safe",
          path: "/api/profile-field-definitions/id",
          status,
        },
        status,
      ),
    );
    await expect(replaceProfileFieldDefinition(request, definition, input)).resolves.toEqual({
      status: expected,
    });
  });

  it("deletes a custom definition with its strong validator", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue({
      kind: "success",
      response: new Response(null, { status: 204 }),
    });
    await expect(deleteProfileFieldDefinition(request, definition)).resolves.toBe("deleted");
    expect(request).toHaveBeenCalledWith(
      `/api/profile-field-definitions/${encodeURIComponent(definition.id)}`,
      { method: "DELETE", headers: { "If-Match": definition.etag } },
    );
  });
});
