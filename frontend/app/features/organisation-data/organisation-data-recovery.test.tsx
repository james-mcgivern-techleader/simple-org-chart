import { fireEvent, screen, waitFor, within } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { beforeEach, describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { renderWithTheme } from "../../test/render";
import { decision, draft, preview, unresolvedOccupantPreview } from "./fixtures";
import { OrganisationDataPage } from "./organisation-data-page";

const { request } = vi.hoisted(() => ({ request: vi.fn<ApiRequest>() }));
vi.mock("../../auth/session-context", () => ({ useSession: () => ({ request }) }));
const key = "00000000-0000-4000-8000-000000000021";
const nextKey = "00000000-0000-4000-8000-000000000022";
const pending = { previewId: preview.id, etag: preview.etag, idempotencyKey: key };
const receipt = {
  previewId: preview.id,
  createdPeople: 1,
  updatedPeople: 0,
  createdTeams: 1,
  recolouredTeams: 0,
  createdJobRoles: 0,
  createdPositions: 2,
  updatedPositions: 3,
  vacantPositions: 4,
  organisationRevision: 2,
};
const completeDraft = { ...draft, issues: [], teamColourConflicts: [], teamColourDecisions: [] };
function response(payload: unknown, status = 200, etag?: string): ApiRequestResult {
  return {
    kind: "success",
    response: new Response(JSON.stringify(payload), {
      status,
      headers: { "Content-Type": "application/json", ...(etag ? { ETag: etag } : {}) },
    }),
  };
}
function withoutEtag<T extends { etag: string }>(value: T): Omit<T, "etag"> {
  const { etag, ...payload } = value;
  void etag;
  return payload;
}
function draftResponse(value: typeof draft, status = 200): ApiRequestResult {
  return response({ kind: "draft", draft: withoutEtag(value) }, status, value.etag);
}
function previewResponse(value: typeof preview, status = 200): ApiRequestResult {
  return response({ kind: "preview", preview: withoutEtag(value) }, status, value.etag);
}
function confirmationResponse(value: typeof receipt): ApiRequestResult {
  const { previewId, organisationRevision, ...summary } = value;
  return response({ previewId, organisationRevision, summary });
}
function renderPage() {
  return renderWithTheme(
    <MemoryRouter>
      <OrganisationDataPage />
    </MemoryRouter>,
  );
}

describe("organisation data recovery journeys", () => {
  beforeEach(() => {
    vi.resetAllMocks();
    sessionStorage.clear();
  });

  it("recovers a generated unresolved-occupant preview, preserves navigation and allows replacement", async () => {
    const replacement = {
      ...completeDraft,
      id: "018f1f4e-7b2a-7c00-8000-000000000003",
      etag: '"draft:replacement"',
    };
    request
      .mockResolvedValueOnce(draftResponse(completeDraft))
      .mockResolvedValueOnce(response({}, 503))
      .mockResolvedValueOnce(previewResponse(unresolvedOccupantPreview))
      .mockResolvedValueOnce(previewResponse(unresolvedOccupantPreview))
      .mockResolvedValueOnce(draftResponse(replacement, 201))
      .mockResolvedValueOnce(previewResponse(preview, 201));
    const page = renderPage();
    expect(await screen.findByRole("heading", { name: "Review people" })).toBeInTheDocument();
    expect(screen.getByRole("table", { name: "People import review" })).toHaveTextContent(
      "Organisation JSON contains a blank required value",
    );
    fireEvent.click(screen.getByRole("button", { name: "Continue to positions" }));
    expect(screen.getByRole("heading", { name: "Review positions" })).toBeInTheDocument();
    expect(screen.getByRole("table")).toHaveTextContent(
      "Organisation JSON references a person that does not exist",
    );
    expect(screen.getByRole("button", { name: "Continue to confirm" })).toBeDisabled();
    fireEvent.click(screen.getByRole("button", { name: "Back" }));
    expect(screen.getByRole("heading", { name: "Review people" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Continue to positions" }));
    page.unmount();
    renderPage();
    expect(await screen.findByRole("heading", { name: "Review positions" })).toBeInTheDocument();
    expect(screen.getByRole("table")).toHaveTextContent("Occupant unavailable");
    expect(
      screen.queryByText(/couldn’t load the organisation import workflow/i),
    ).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Replace JSON" }));
    expect(screen.getByRole("heading", { name: "Choose JSON file" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Cancel replacement" }));
    expect(screen.getByRole("heading", { name: "Review people" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Continue to positions" }));
    expect(screen.getByRole("heading", { name: "Review positions" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Replace JSON" }));
    fireEvent.change(screen.getByLabelText("JSON file"), {
      target: { files: [new File(["{}"], "corrected.json")] },
    });
    fireEvent.click(screen.getByRole("button", { name: "Upload JSON" }));
    expect(await screen.findByRole("heading", { name: "Review catalogues" })).toBeInTheDocument();
    expect(request.mock.calls[1][1]?.headers).toMatchObject({ "If-Match": completeDraft.etag });
    expect(request.mock.calls[5][1]?.headers).toMatchObject({ "If-Match": replacement.etag });
    expect(request.mock.calls.some(([url]) => String(url).endsWith("/confirmations"))).toBe(false);
  });

  it("retries discovery after an initial failure then replays the exact saved confirmation without a new key or loop", async () => {
    sessionStorage.setItem("organisation-import.pending-confirmation", JSON.stringify(pending));
    const uuid = vi.spyOn(crypto, "randomUUID");
    request
      .mockRejectedValueOnce(new Error("offline"))
      .mockResolvedValueOnce(previewResponse({ ...preview, confirmed: true, confirmable: false }))
      .mockResolvedValueOnce(confirmationResponse(receipt))
      .mockResolvedValueOnce(previewResponse({ ...preview, confirmed: true, confirmable: false }));
    renderPage();

    fireEvent.click(await screen.findByRole("button", { name: "Retry loading workflow" }));
    expect(
      await screen.findByRole("heading", { name: "Organisation import complete" }),
    ).toBeInTheDocument();
    expect(request.mock.calls.map(([url]) => url)).toEqual([
      "/api/imports/organisation/workflow",
      "/api/imports/organisation/workflow",
      `/api/imports/organisation/previews/${preview.id}/confirmations`,
      "/api/imports/organisation/workflow",
    ]);
    expect(request.mock.calls[2][1]?.headers).toMatchObject({
      "If-Match": preview.etag,
      "Idempotency-Key": key,
    });
    expect(uuid).not.toHaveBeenCalled();
    expect(sessionStorage.getItem("organisation-import.pending-confirmation")).toBeNull();
    expect(screen.getByText("Positions created").nextSibling).toHaveTextContent("2");
    expect(screen.getByText("Positions updated").nextSibling).toHaveTextContent("3");
    expect(screen.getByText("Vacant positions after import").nextSibling).toHaveTextContent("4");
  });

  it("replaces JSON when draft generation discovers revision drift instead of offering ineffective retries", async () => {
    const replacement = {
      ...completeDraft,
      id: "018f1f4e-7b2a-7c00-8000-000000000003",
      etag: '"draft:new"',
    };
    request
      .mockResolvedValueOnce(draftResponse(completeDraft))
      .mockResolvedValueOnce(
        response(
          { status: 412, code: "IMPORT_PRECONDITION_FAILED", message: "changed", path: "/api/x" },
          412,
        ),
      )
      .mockResolvedValueOnce(draftResponse(completeDraft))
      .mockResolvedValueOnce(draftResponse(replacement, 201))
      .mockResolvedValueOnce(previewResponse(preview, 201));
    renderPage();
    expect(await screen.findByText(/organisation changed.*replace.*JSON/i)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Retry review" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Reload draft" })).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Replace JSON" }));
    fireEvent.change(screen.getByLabelText("JSON file"), {
      target: { files: [new File(["{}"], "fresh.json")] },
    });
    fireEvent.click(screen.getByRole("button", { name: "Upload JSON" }));
    expect(await screen.findByRole("heading", { name: "Review catalogues" })).toBeInTheDocument();
    expect(request.mock.calls[3][0]).toBe("/api/imports/organisation/drafts");
    expect(request.mock.calls[4][0]).toContain(replacement.id);
  });

  it("shows confirmed server state without inventing a missing tab receipt and allows another import", async () => {
    request.mockResolvedValueOnce(
      previewResponse({ ...preview, confirmed: true, confirmable: false }),
    );
    renderPage();
    expect(
      await screen.findByRole("heading", { name: "Organisation import confirmed" }),
    ).toBeInTheDocument();
    expect(screen.getByText(/detailed receipt is unavailable in this tab/i)).toBeInTheDocument();
    expect(screen.queryByText("Organisation revision")).not.toBeInTheDocument();
    expect(screen.queryByText("People created")).not.toBeInTheDocument();
    expect(screen.getByRole("link", { name: "View org chart" })).toHaveAttribute(
      "href",
      "/org-chart",
    );
    expect(screen.getByRole("link", { name: "Manage people" })).toHaveAttribute("href", "/users");
    fireEvent.click(screen.getByRole("button", { name: "Import another JSON" }));
    expect(screen.getByRole("heading", { name: "Choose JSON file" })).toBeInTheDocument();
    expect(request).toHaveBeenCalledOnce();
  });

  it.each(["SKIP", "REPLACE"] as const)(
    "edits ERROR to %s from a review with no colour conflicts before explicitly regenerating",
    async (strategy) => {
      const invalid = { ...preview, valid: false, confirmable: false };
      const saved = { ...completeDraft, etag: '"draft:saved"', existingEmailStrategy: strategy };
      sessionStorage.setItem(
        "organisation-import.navigation",
        JSON.stringify({ previewId: preview.id, step: "people" }),
      );
      request
        .mockResolvedValueOnce(previewResponse(invalid))
        .mockResolvedValueOnce(draftResponse(completeDraft, 201))
        .mockResolvedValueOnce(draftResponse(saved, 200))
        .mockResolvedValueOnce(previewResponse(preview, 201));
      renderPage();
      fireEvent.click(await screen.findByRole("button", { name: "Change people policy" }));
      expect(await screen.findByRole("radio", { name: "Error on existing emails" })).toBeChecked();
      expect(request).toHaveBeenCalledTimes(2);
      expect(
        screen.getByText(
          /position structure and occupancy follow the position declarations under every policy/i,
        ),
      ).toBeInTheDocument();
      fireEvent.click(
        screen.getByRole("radio", {
          name:
            strategy === "SKIP" ? "Skip existing person fields" : "Replace existing person fields",
        }),
      );
      fireEvent.click(screen.getByRole("button", { name: "Review import" }));
      expect(await screen.findByRole("heading", { name: "Review catalogues" })).toBeInTheDocument();
      expect(request.mock.calls[2][1]).toMatchObject({
        method: "PUT",
        headers: { "If-Match": completeDraft.etag },
      });
      expect(JSON.parse(request.mock.calls[2][1]?.body as string)).toEqual({
        existingEmailStrategy: strategy,
        teamColourDecisions: [],
      });
      expect(request.mock.calls[3][1]?.headers).toMatchObject({ "If-Match": saved.etag });
    },
  );

  it("edits policy and colour together using the returned draft's exact decisions", async () => {
    const saved: typeof draft = { ...draft, existingEmailStrategy: "SKIP", etag: '"draft:saved"' };
    request
      .mockResolvedValueOnce(previewResponse(preview))
      .mockResolvedValueOnce(draftResponse(draft, 201))
      .mockResolvedValueOnce(draftResponse(saved, 200))
      .mockResolvedValueOnce(previewResponse(preview, 201));
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "Change people policy" }));
    expect(
      await screen.findByRole("heading", { name: "Resolve team colours" }),
    ).toBeInTheDocument();
    expect(screen.getByRole("radio", { name: "Use imported #222222" })).toBeChecked();
    fireEvent.click(screen.getByRole("radio", { name: "Skip existing person fields" }));
    fireEvent.click(screen.getByRole("button", { name: "Review import" }));
    expect(await screen.findByRole("heading", { name: "Review catalogues" })).toBeInTheDocument();
    expect(JSON.parse(request.mock.calls[2][1]?.body as string)).toEqual({
      existingEmailStrategy: "SKIP",
      teamColourDecisions: [decision],
    });
  });

  it.each([false, true])(
    "explains definite versus indeterminate confirmation rejection (indeterminate=%s)",
    async (indeterminate) => {
      vi.spyOn(crypto, "randomUUID").mockReturnValueOnce(key).mockReturnValueOnce(nextKey);
      sessionStorage.setItem(
        "organisation-import.navigation",
        JSON.stringify({ previewId: preview.id, step: "confirm" }),
      );
      request
        .mockResolvedValueOnce(previewResponse(preview))
        .mockResolvedValueOnce(
          response(
            {
              status: indeterminate ? 500 : 400,
              code: "BAD_REQUEST",
              message: "safe",
              path: "/api/x",
            },
            indeterminate ? 500 : 400,
          ),
        )
        .mockResolvedValueOnce(confirmationResponse(receipt))
        .mockResolvedValueOnce(
          previewResponse({ ...preview, confirmed: true, confirmable: false }),
        );
      renderPage();
      fireEvent.click(await screen.findByRole("button", { name: "Import organisation data" }));
      const region = screen.getByRole("region", { name: "Current organisation import step" });
      await waitFor(() =>
        expect(
          within(region).getByText(
            indeterminate ? /same confirmation key/i : /rejected.*new confirmation key/i,
          ),
        ).toBeInTheDocument(),
      );
      fireEvent.click(screen.getByRole("button", { name: "Import organisation data" }));
      expect(
        await screen.findByRole("heading", { name: "Organisation import complete" }),
      ).toBeInTheDocument();
      expect(request.mock.calls[2][1]?.headers).toMatchObject({
        "Idempotency-Key": indeterminate ? key : nextKey,
      });
    },
  );
});
