import { screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import type { ApiRequestResult } from "../../auth/session";
import { renderWithTheme } from "../../test/render";
import { emptyProfileDocument } from "../profile/test-profile-document";

const request = vi.hoisted(() => vi.fn());
const roleId = "018f09e0-7c21-7a12-9c4e-1f41d80e147b";

vi.mock("../../auth/session-context", () => ({
  useSession: () => ({ request, refresh: vi.fn() }),
}));
vi.mock("../profile/use-profile", () => ({
  useProfile: () => ({
    reload: vi.fn().mockResolvedValue(true),
    state: {
      status: "loaded",
      saveStatus: "idle",
      etag: '"profile-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"',
      profile: {
        id: "018f09e0-7c21-7a12-9c4e-1f41d80e147d",
        fullName: "Setup Admin",
        email: "admin@example.com",
        positionId: null,
        managerPositionId: null,
        teamId: null,
        jobRoleId: null,
        supplierName: null,
        roles: ["USER", "ADMIN"],
        profile: emptyProfileDocument,
      },
    },
  }),
}));
vi.mock("../teams/use-teams", () => ({
  useTeams: () => ({ state: { status: "loaded", teams: [] } }),
}));
vi.mock("../job-roles/use-job-roles", () => ({
  useJobRoles: () => ({
    state: { status: "loaded", jobRoles: [{ id: roleId, name: "Engineer" }] },
  }),
}));

import { SetupWizard } from "./setup-wizard";

describe("SetupWizard manager options", () => {
  beforeEach(() => {
    request.mockReset();
    request.mockResolvedValue({
      kind: "success",
      response: new Response("[]", { status: 200 }),
    } satisfies ApiRequestResult);
  });

  it("loads final-step manager choices from the setup-owner endpoint", async () => {
    renderWithTheme(
      <SetupWizard setup={{ access: "OWNER", step: "PROFILE", jobRoleId: roleId }} />,
    );

    expect(screen.getByRole("combobox", { name: "Manager position" })).toBeInTheDocument();
    await waitFor(() =>
      expect(request).toHaveBeenCalledExactlyOnceWith(
        "/api/setup/position-options",
        expect.objectContaining({ method: "GET", signal: expect.any(AbortSignal) }),
      ),
    );
  });
});
