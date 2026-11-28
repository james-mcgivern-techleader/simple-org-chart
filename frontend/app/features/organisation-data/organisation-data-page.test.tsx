import { act, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { useState } from "react";
import { MemoryRouter } from "react-router";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import { preview as basePreview } from "./fixtures";
import type { OrganisationImportDraft, OrganisationImportPreview } from "./model";
import type {
  OrganisationImportWorkflowState,
  UseOrganisationImportWorkflowResult,
} from "./use-organisation-import-workflow";
import { OrganisationDataPage } from "./organisation-data-page";
import OrganisationDataJsonRoute from "../../routes/organisation-data-json";

const hook = vi.hoisted(() => ({ useOrganisationImportWorkflow: vi.fn() }));
const sessionContext = vi.hoisted(() => ({ useSession: vi.fn() }));
const api = vi.hoisted(() => ({ exportOrganisation: vi.fn() }));
vi.mock("./use-organisation-import-workflow", () => hook);
vi.mock("../../auth/session-context", () => sessionContext);
vi.mock("./api", () => api);

const adminSession = {
  authenticated: true as const,
  profileComplete: true,
  user: {
    id: "admin",
    fullName: "Admin User",
    email: "admin@example.com",
    roles: ["USER", "ADMIN"],
  },
};
const draft: OrganisationImportDraft = {
  id: "018f1f4e-7b2a-7c00-8000-000000000001",
  etag: '"draft:1"',
  existingEmailStrategy: "ERROR",
  capturedOrganisationRevision: 1,
  issues: [],
  resolutionsComplete: false,
  teamColourDecisions: [],
  teamColourConflicts: [
    { teamName: "Engineering", currentColour: "#2563eb", importedColour: "#4f46e5" },
  ],
};
const completeDraft: OrganisationImportDraft = {
  ...draft,
  id: "018f1f4e-7b2a-7c00-8000-000000000003",
  etag: '"draft:complete"',
  resolutionsComplete: true,
  teamColourConflicts: [],
  teamColourDecisions: [],
};
const returnedCompleteDraft: OrganisationImportDraft = {
  ...draft,
  id: "018f1f4e-7b2a-7c00-8000-000000000004",
  etag: '"draft:returned"',
  resolutionsComplete: true,
  teamColourDecisions: [{ ...draft.teamColourConflicts[0], resolution: "KEEP_CURRENT" }],
};
const preview: OrganisationImportPreview = {
  ...basePreview,
  issues: [],
  catalogues: {
    ...basePreview.catalogues,
    recolouredTeams: [
      {
        ...basePreview.catalogues.newTeams[0],
        sourceIndex: 1,
        action: "UPDATE",
        name: "Existing team",
        currentColour: "#111111",
        colour: "#222222",
      },
    ],
  },
  summary: { ...basePreview.summary, declaredTeams: 2, recolouredTeams: 1 },
};
const confirmationResult = {
  previewId: preview.id,
  createdPeople: 1,
  updatedPeople: 0,
  createdTeams: 1,
  recolouredTeams: 1,
  createdJobRoles: 0,
  createdPositions: 2,
  updatedPositions: 3,
  vacantPositions: 4,
  organisationRevision: 2,
};

function workflow(
  overrides: Partial<UseOrganisationImportWorkflowResult> = {},
): UseOrganisationImportWorkflowResult {
  return {
    state: { status: "empty" },
    mutation: "idle",
    error: null,
    uploadIssues: [],
    confirmationResult: null,
    reload: vi.fn().mockResolvedValue(true),
    upload: vi.fn().mockResolvedValue(true),
    saveResolutions: vi.fn().mockResolvedValue(true),
    generatePreview: vi.fn().mockResolvedValue(null),
    returnToDraft: vi.fn().mockResolvedValue(true),
    revalidate: vi.fn().mockResolvedValue(null),
    confirm: vi.fn().mockResolvedValue(false),
    replayPendingConfirmation: vi.fn().mockResolvedValue(false),
    ...overrides,
  };
}

describe("OrganisationDataPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    sessionStorage.clear();
    sessionContext.useSession.mockReturnValue({ session: adminSession, request: vi.fn() });
    hook.useOrganisationImportWorkflow.mockReturnValue(workflow());
  });

  it("separates export from import and starts a download using the API-safe filename", async () => {
    const click = vi
      .spyOn(HTMLAnchorElement.prototype, "click")
      .mockImplementation(() => undefined);
    vi.stubGlobal("URL", {
      createObjectURL: vi.fn(() => "blob:organisation"),
      revokeObjectURL: vi.fn(),
    });
    api.exportOrganisation.mockResolvedValue({
      status: "success",
      blob: new Blob(["{}"]),
      filename: "simple-org-chart.json",
    });
    renderWithTheme(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );

    expect(screen.getByRole("heading", { name: "Download organisation JSON" })).toBeInTheDocument();
    expect(screen.getByText(/login identities are excluded/i)).toBeInTheDocument();
    expect(screen.getByText(/may need relinking/i)).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Import organisation JSON" })).toBeInTheDocument();
    expect(
      screen.getByText(/merges organisation data without deleting omitted records/i),
    ).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Back to Data" })).toHaveAttribute(
      "href",
      "/organisation-data",
    );
    fireEvent.click(screen.getByRole("button", { name: "Export JSON" }));

    await waitFor(() => expect(click).toHaveBeenCalledOnce());
    expect((click.mock.instances[0] as HTMLAnchorElement).download).toBe("simple-org-chart.json");
  });

  it("keeps export failures on the page", async () => {
    api.exportOrganisation.mockResolvedValue({ status: "failure" });
    renderWithTheme(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );
    fireEvent.click(screen.getByRole("button", { name: "Export JSON" }));
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "We couldn’t export organisation data",
    );
    expect(screen.getByRole("heading", { name: "Organisation data" })).toBeInTheDocument();
  });

  it("resumes a draft at the colour step and saves before generating the preview", async () => {
    const current = workflow({ state: { status: "draft", draft } });
    hook.useOrganisationImportWorkflow.mockReturnValue(current);
    renderWithTheme(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );
    expect(
      await screen.findByRole("heading", { name: "Resolve team colours" }),
    ).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Keep all current" }));
    fireEvent.click(screen.getByRole("button", { name: "Review import" }));
    const saveResolutions = vi.mocked(current.saveResolutions);
    const generatePreview = vi.mocked(current.generatePreview);
    await waitFor(() => expect(saveResolutions).toHaveBeenCalledOnce());
    await waitFor(() => expect(generatePreview).toHaveBeenCalledOnce());
    expect(saveResolutions.mock.invocationCallOrder[0]).toBeLessThan(
      generatePreview.mock.invocationCallOrder[0],
    );
  });

  it("keeps stale colour-save feedback on the decision step", () => {
    const current = workflow({ state: { status: "draft", draft }, error: "failure" });
    hook.useOrganisationImportWorkflow.mockReturnValue(current);
    renderWithTheme(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );

    expect(screen.getByRole("alert")).toHaveTextContent("The colour choices could not be saved");
    fireEvent.click(screen.getByRole("button", { name: "Reload draft" }));
    expect(current.reload).toHaveBeenCalledOnce();
  });

  it("generates a refreshed complete draft once and offers an explicit retry after failure", async () => {
    const current = workflow({
      state: { status: "draft", draft: completeDraft },
      generatePreview: vi.fn().mockResolvedValue(null),
    });
    hook.useOrganisationImportWorkflow.mockReturnValue(current);
    renderWithTheme(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );

    await waitFor(() => expect(current.generatePreview).toHaveBeenCalledOnce());
    expect(screen.getByRole("alert")).toHaveTextContent("We couldn’t prepare the import review");
    expect(current.generatePreview).toHaveBeenCalledOnce();
    fireEvent.click(screen.getByRole("button", { name: "Retry review" }));
    await waitFor(() => expect(current.generatePreview).toHaveBeenCalledTimes(2));
  });

  it("shows retry feedback when generating the preview after newly saved colour decisions fails", async () => {
    const current = workflow({
      state: { status: "draft", draft },
      generatePreview: vi.fn().mockResolvedValue(null),
    });
    hook.useOrganisationImportWorkflow.mockReturnValue(current);
    renderWithTheme(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );
    fireEvent.click(screen.getByRole("button", { name: "Keep all current" }));
    fireEvent.click(screen.getByRole("button", { name: "Review import" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "We couldn’t prepare the import review",
    );
    expect(current.generatePreview).toHaveBeenCalledOnce();
    fireEvent.click(screen.getByRole("button", { name: "Retry review" }));
    await waitFor(() => expect(current.generatePreview).toHaveBeenCalledTimes(2));
  });

  it("disables replacement controls during mutation and resets the upload form for a new workflow identity", () => {
    const current = workflow({ state: { status: "draft", draft } });
    hook.useOrganisationImportWorkflow.mockReturnValue(current);
    const page = renderWithTheme(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );
    fireEvent.click(screen.getByRole("button", { name: "Choose JSON file" }));
    fireEvent.change(screen.getByLabelText("JSON file"), {
      target: { files: [new File(["{}"], "first.json")] },
    });
    fireEvent.click(screen.getByRole("radio", { name: "Replace existing person fields" }));

    hook.useOrganisationImportWorkflow.mockReturnValue({ ...current, mutation: "saving" });
    page.rerender(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );
    expect(screen.getByRole("button", { name: "Choose JSON file" })).toBeDisabled();
  });

  it("protects direct route navigation before mounting the workflow", () => {
    sessionContext.useSession.mockReturnValue({
      session: { ...adminSession, user: { ...adminSession.user, roles: ["USER"] } },
      request: vi.fn(),
    });
    renderWithTheme(
      <MemoryRouter>
        <OrganisationDataJsonRoute />
      </MemoryRouter>,
    );
    expect(screen.getByRole("heading", { name: "Access denied" })).toBeInTheDocument();
    expect(hook.useOrganisationImportWorkflow).not.toHaveBeenCalled();
  });

  it("opens a preview at its first applicable review and omits catalogues only when none are shown", async () => {
    const current = workflow({ state: { status: "preview", preview } });
    hook.useOrganisationImportWorkflow.mockReturnValue(current);
    const page = renderWithTheme(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );

    expect(screen.getByRole("heading", { name: "Review catalogues" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Next" }));
    expect(screen.getByRole("heading", { name: "Review people" })).toBeInTheDocument();
    expect(JSON.parse(sessionStorage.getItem("organisation-import.navigation")!)).toEqual({
      previewId: preview.id,
      step: "people",
    });
    await waitFor(() =>
      expect(screen.getByRole("heading", { name: "Review people" })).toHaveFocus(),
    );

    const withoutCatalogues = {
      ...preview,
      catalogues: {
        newTeams: [],
        recolouredTeams: [],
        reusedTeams: [],
        newJobRoles: [],
        reusedJobRoles: [],
      },
      summary: {
        ...preview.summary,
        declaredTeams: 0,
        declaredJobRoles: 0,
        newTeams: 0,
        recolouredTeams: 0,
        reusedTeams: 0,
        newJobRoles: 0,
        reusedJobRoles: 0,
      },
    };
    sessionStorage.setItem(
      "organisation-import.navigation",
      JSON.stringify({ previewId: preview.id, step: "catalogues" }),
    );
    hook.useOrganisationImportWorkflow.mockReturnValue(
      workflow({ state: { status: "preview", preview: withoutCatalogues } }),
    );
    page.rerender(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );
    expect(screen.getByRole("heading", { name: "Review people" })).toBeInTheDocument();
    expect(screen.queryByRole("heading", { name: "Review catalogues" })).not.toBeInTheDocument();
    expect(
      within(screen.getByRole("navigation", { name: "Organisation import progress" })).queryByText(
        "Review catalogues",
      ),
    ).not.toBeInTheDocument();
  });

  it("persists position review through back/forward navigation and remount", () => {
    sessionStorage.setItem(
      "organisation-import.navigation",
      JSON.stringify({ previewId: preview.id, step: "people" }),
    );
    hook.useOrganisationImportWorkflow.mockReturnValue(
      workflow({ state: { status: "preview", preview } }),
    );
    const page = renderWithTheme(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );
    fireEvent.click(screen.getByRole("button", { name: "Continue to positions" }));
    expect(screen.getByRole("heading", { name: "Review positions" })).toBeInTheDocument();
    expect(JSON.parse(sessionStorage.getItem("organisation-import.navigation")!)).toEqual({
      previewId: preview.id,
      step: "positions",
    });
    fireEvent.click(screen.getByRole("button", { name: "Back" }));
    expect(screen.getByRole("heading", { name: "Review people" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Continue to positions" }));
    page.unmount();
    renderWithTheme(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );
    expect(screen.getByRole("heading", { name: "Review positions" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Continue to confirm" }));
    expect(
      screen.getByRole("heading", { name: "Confirm organisation import" }),
    ).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Back" }));
    expect(screen.getByRole("heading", { name: "Review positions" })).toBeInTheDocument();
  });

  it("clamps an invalid preview away from a stored confirm step", () => {
    sessionStorage.setItem(
      "organisation-import.navigation",
      JSON.stringify({ previewId: preview.id, step: "confirm" }),
    );
    hook.useOrganisationImportWorkflow.mockReturnValue(
      workflow({
        state: { status: "preview", preview: { ...preview, valid: false, confirmable: false } },
      }),
    );
    renderWithTheme(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );

    expect(screen.getByRole("heading", { name: "Review catalogues" })).toBeInTheDocument();
    expect(
      screen.queryByRole("heading", { name: "Confirm organisation import" }),
    ).not.toBeInTheDocument();
    expect(
      within(screen.getByRole("navigation", { name: "Organisation import progress" })).queryByText(
        "Confirm",
      ),
    ).not.toBeInTheDocument();
  });

  it("uses workflow transitions for replacement JSON and colour decisions", async () => {
    const current = workflow({ state: { status: "preview", preview } });
    hook.useOrganisationImportWorkflow.mockReturnValue(current);
    const page = renderWithTheme(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );

    fireEvent.click(screen.getByRole("button", { name: "Change colour decisions" }));
    await waitFor(() => expect(current.returnToDraft).toHaveBeenCalledOnce());
    expect(sessionStorage.getItem("organisation-import.navigation")).toBeNull();
    page.unmount();

    hook.useOrganisationImportWorkflow.mockReturnValue(current);
    renderWithTheme(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );
    fireEvent.click(screen.getByRole("button", { name: "Replace JSON" }));
    expect(screen.getByRole("heading", { name: "Choose JSON file" })).toBeInTheDocument();
    expect(
      screen.getByText(/replaces the in-progress workflow, not your organisation data/i),
    ).toBeInTheDocument();
  });

  it("waits for an explicit changed colour decision before generating a returned complete draft", async () => {
    let resolveReturn!: (value: OrganisationImportDraft) => void;
    const current = workflow({
      state: { status: "preview", preview },
      returnToDraft: vi.fn(
        () =>
          new Promise<OrganisationImportDraft>((resolve) => {
            resolveReturn = resolve;
          }),
      ),
    });
    hook.useOrganisationImportWorkflow.mockReturnValue(current);
    renderWithTheme(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );

    fireEvent.click(screen.getByRole("button", { name: "Change colour decisions" }));
    await waitFor(() => expect(current.returnToDraft).toHaveBeenCalledOnce());
    current.state = { status: "draft", draft: returnedCompleteDraft };
    await act(async () => {
      resolveReturn(returnedCompleteDraft);
      await vi.mocked(current.returnToDraft).mock.results[0].value;
      await Promise.resolve();
    });

    expect(
      await screen.findByRole("heading", { name: "Resolve team colours" }),
    ).toBeInTheDocument();
    expect(screen.getByRole("radio", { name: /Keep current #2563eb/ })).toBeChecked();
    expect(current.generatePreview).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("radio", { name: /Use imported #4f46e5/ }));
    fireEvent.click(screen.getByRole("button", { name: "Review import" }));

    await waitFor(() =>
      expect(current.saveResolutions).toHaveBeenCalledWith("ERROR", [
        {
          teamName: "Engineering",
          currentColour: "#2563eb",
          importedColour: "#4f46e5",
          resolution: "USE_IMPORTED",
        },
      ]),
    );
    await waitFor(() => expect(current.generatePreview).toHaveBeenCalledOnce());
  });

  it("keeps stale invalid review visible and offers regeneration without stored confirm navigation", () => {
    const staleInvalid = { ...preview, valid: false, stale: true, confirmable: false };
    hook.useOrganisationImportWorkflow.mockReturnValue(
      workflow({ state: { status: "preview", preview: staleInvalid } }),
    );
    renderWithTheme(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );

    expect(screen.getByRole("heading", { name: "Review catalogues" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Regenerate comparison" })).toBeEnabled();
    fireEvent.click(screen.getByRole("button", { name: "Next" }));
    expect(screen.getByRole("heading", { name: "Review people" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Regenerate comparison" })).toBeEnabled();
    fireEvent.click(screen.getByRole("button", { name: "Continue to positions" }));
    expect(screen.getByRole("heading", { name: "Review positions" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Continue to confirm" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Regenerate comparison" })).toBeEnabled();
  });

  it("regenerates a stale preview through the discriminated server workflow", async () => {
    const stale = { ...preview, stale: true, confirmable: false };
    const refreshed = {
      ...preview,
      id: "018f1f4e-7b2a-7c00-8000-000000000099",
      etag: '"organisation-preview:refreshed"',
      catalogues: { ...preview.catalogues, newTeams: [] },
    };
    const revalidate = vi.fn().mockResolvedValue({ kind: "preview", preview: refreshed });
    sessionStorage.setItem(
      "organisation-import.navigation",
      JSON.stringify({ previewId: stale.id, step: "confirm" }),
    );
    const current = workflow({ state: { status: "preview", preview: stale }, revalidate });
    hook.useOrganisationImportWorkflow.mockReturnValue(current);
    const page = renderWithTheme(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );

    expect(
      screen.getByRole("heading", { name: "Confirm organisation import" }),
    ).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Import organisation data" })).toBeDisabled();
    fireEvent.click(screen.getByRole("button", { name: "Regenerate comparison" }));
    await waitFor(() => expect(revalidate).toHaveBeenCalledOnce());
    hook.useOrganisationImportWorkflow.mockReturnValue(
      workflow({ state: { status: "preview", preview: refreshed } }),
    );
    page.rerender(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );
    expect(screen.getByRole("heading", { name: "Review catalogues" })).toBeInTheDocument();
  });

  it("routes stale regeneration to colour decisions when the server returns a draft", async () => {
    const stale = { ...preview, stale: true, confirmable: false };
    const revalidate = vi.fn().mockResolvedValue({ kind: "draft", draft });
    sessionStorage.setItem(
      "organisation-import.navigation",
      JSON.stringify({ previewId: stale.id, step: "confirm" }),
    );
    hook.useOrganisationImportWorkflow.mockReturnValue(
      workflow({ state: { status: "preview", preview: stale }, revalidate }),
    );
    const page = renderWithTheme(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );
    fireEvent.click(screen.getByRole("button", { name: "Regenerate comparison" }));
    await waitFor(() => expect(revalidate).toHaveBeenCalledOnce());

    hook.useOrganisationImportWorkflow.mockReturnValue(
      workflow({ state: { status: "draft", draft } }),
    );
    page.rerender(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );
    expect(screen.getByRole("heading", { name: "Resolve team colours" })).toBeInTheDocument();
    expect(sessionStorage.getItem("organisation-import.navigation")).toBeNull();
  });

  it("retries an indeterminate confirmation through the hook without leaving confirm", async () => {
    const confirm = vi.fn().mockResolvedValue(false);
    sessionStorage.setItem(
      "organisation-import.navigation",
      JSON.stringify({ previewId: preview.id, step: "confirm" }),
    );
    const current = workflow({ state: { status: "preview", preview }, confirm });
    let reportFailure!: () => void;
    hook.useOrganisationImportWorkflow.mockImplementation(() => {
      const [error, setError] = useState<UseOrganisationImportWorkflowResult["error"]>(null);
      reportFailure = () => setError("failure");
      return { ...current, error };
    });
    renderWithTheme(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );
    fireEvent.click(screen.getByRole("button", { name: "Import organisation data" }));
    await waitFor(() => expect(confirm).toHaveBeenCalledOnce());

    sessionStorage.setItem(
      "organisation-import.pending-confirmation",
      JSON.stringify({
        previewId: preview.id,
        etag: preview.etag,
        idempotencyKey: "00000000-0000-4000-8000-000000000021",
      }),
    );
    act(() => reportFailure());
    expect(screen.getByText(/same confirmation key/i)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Import organisation data" }));
    await waitFor(() => expect(confirm).toHaveBeenCalledTimes(2));
  });

  it("keeps preview-derived counts when successful rediscovery loses the session workflow", async () => {
    const confirm = vi.fn().mockResolvedValue(true);
    sessionStorage.setItem(
      "organisation-import.navigation",
      JSON.stringify({ previewId: preview.id, step: "confirm" }),
    );
    const current = workflow({
      state: {
        status: "preview",
        preview: {
          ...preview,
          summary: { ...preview.summary, noChangePeople: 4, skippedPeople: 3 },
        },
      },
      confirm,
    });
    hook.useOrganisationImportWorkflow.mockReturnValue(current);
    const page = renderWithTheme(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );
    fireEvent.click(screen.getByRole("button", { name: "Import organisation data" }));
    await waitFor(() => expect(confirm).toHaveBeenCalledOnce());

    hook.useOrganisationImportWorkflow.mockReturnValue(
      workflow({ state: { status: "empty" }, confirmationResult }),
    );
    page.rerender(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );
    expect(
      screen.getByRole("heading", { name: "Organisation import complete" }),
    ).toBeInTheDocument();
    expect(screen.getByText("People with no changes").nextSibling).toHaveTextContent("4");
    expect(screen.getByText("People skipped").nextSibling).toHaveTextContent("3");
  });

  it("restores preview-derived counts for a generated-valid uppercase UUID after workflow loss and refresh", async () => {
    const previewId = "018F1F4E-7B2A-7C00-8000-000000000002";
    const confirm = vi.fn().mockResolvedValue(true);
    sessionStorage.setItem(
      "organisation-import.navigation",
      JSON.stringify({ previewId, step: "confirm" }),
    );
    hook.useOrganisationImportWorkflow.mockReturnValue(
      workflow({
        state: {
          status: "preview",
          preview: {
            ...preview,
            id: previewId,
            summary: { ...preview.summary, noChangePeople: 4, skippedPeople: 3 },
          },
        },
        confirm,
      }),
    );
    const page = renderWithTheme(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );
    fireEvent.click(screen.getByRole("button", { name: "Import organisation data" }));
    await waitFor(() => expect(confirm).toHaveBeenCalledOnce());

    hook.useOrganisationImportWorkflow.mockReturnValue(
      workflow({
        state: { status: "empty" },
        confirmationResult: { ...confirmationResult, previewId },
      }),
    );
    page.rerender(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );
    expect(screen.getByText("People with no changes").nextSibling).toHaveTextContent("4");
    expect(screen.getByText("People skipped").nextSibling).toHaveTextContent("3");
    page.unmount();

    hook.useOrganisationImportWorkflow.mockReturnValue(workflow({ state: { status: "empty" } }));
    renderWithTheme(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );
    expect(
      screen.getByRole("heading", { name: "Organisation import complete" }),
    ).toBeInTheDocument();
    expect(screen.getByText("People with no changes").nextSibling).toHaveTextContent("4");
    expect(screen.getByText("People skipped").nextSibling).toHaveTextContent("3");
  });

  it.each([
    ["missing count", { previewId: preview.id, noChangePeople: 4 }],
    ["wrong count type", { previewId: preview.id, noChangePeople: "4", skippedPeople: 3 }],
    ["negative count", { previewId: preview.id, noChangePeople: -1, skippedPeople: 3 }],
    ["fractional count", { previewId: preview.id, noChangePeople: 4, skippedPeople: 0.5 }],
    ["another preview", { previewId: draft.id, noChangePeople: 4, skippedPeople: 3 }],
    [
      "extra storage field",
      { previewId: preview.id, noChangePeople: 4, skippedPeople: 3, extra: true },
    ],
  ])("clears a stored confirmation summary with %s", (_label, summary) => {
    sessionStorage.setItem("organisation-import.confirmation-summary", JSON.stringify(summary));
    hook.useOrganisationImportWorkflow.mockReturnValue(
      workflow({ state: { status: "empty" }, confirmationResult }),
    );
    renderWithTheme(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );
    expect(screen.getByText("People with no changes").nextSibling).toHaveTextContent("0");
    expect(screen.getByText("People skipped").nextSibling).toHaveTextContent("0");
    expect(sessionStorage.getItem("organisation-import.confirmation-summary")).toBeNull();
  });

  it("replays a pending confirmation before exposing Upload after session workflow loss", async () => {
    sessionStorage.setItem(
      "organisation-import.pending-confirmation",
      JSON.stringify({
        previewId: preview.id,
        etag: preview.etag,
        idempotencyKey: "00000000-0000-4000-8000-000000000021",
      }),
    );
    sessionStorage.setItem(
      "organisation-import.confirmation-summary",
      JSON.stringify({ previewId: preview.id, noChangePeople: 2, skippedPeople: 1 }),
    );
    let resolve!: (value: boolean) => void;
    const replayPendingConfirmation = vi.fn(
      () =>
        new Promise<boolean>((next) => {
          resolve = next;
        }),
    );
    const recoveringWorkflow = workflow({ replayPendingConfirmation });
    hook.useOrganisationImportWorkflow.mockImplementation(() => ({ ...recoveringWorkflow }));
    renderWithTheme(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );

    expect(screen.getByText("Recovering organisation import confirmation…")).toBeInTheDocument();
    expect(screen.queryByRole("heading", { name: "Choose JSON file" })).not.toBeInTheDocument();
    await waitFor(() => expect(replayPendingConfirmation).toHaveBeenCalledOnce());
    await act(async () => resolve(false));
    expect(await screen.findByRole("button", { name: "Retry confirmation" })).toBeEnabled();
  });

  it("waits for initial discovery and exposes authoritative state after a definite replay failure", async () => {
    sessionStorage.setItem(
      "organisation-import.pending-confirmation",
      JSON.stringify({
        previewId: preview.id,
        etag: preview.etag,
        idempotencyKey: "00000000-0000-4000-8000-000000000021",
      }),
    );
    const replayPendingConfirmation = vi.fn(async () => {
      sessionStorage.removeItem("organisation-import.pending-confirmation");
      return false;
    });
    const current = workflow({ replayPendingConfirmation });
    let finishDiscovery!: () => void;
    hook.useOrganisationImportWorkflow.mockImplementation(() => {
      const [state, setState] = useState<OrganisationImportWorkflowState>({ status: "loading" });
      finishDiscovery = () => setState({ status: "empty" });
      return { ...current, state };
    });
    renderWithTheme(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );

    expect(screen.getByText("Recovering organisation import confirmation…")).toBeInTheDocument();
    await act(async () => Promise.resolve());
    expect(replayPendingConfirmation).not.toHaveBeenCalled();

    act(() => finishDiscovery());
    await waitFor(() => expect(replayPendingConfirmation).toHaveBeenCalledOnce());
    expect(sessionStorage.getItem("organisation-import.pending-confirmation")).toBeNull();
    expect(await screen.findByRole("heading", { name: "Choose JSON file" })).toBeInTheDocument();
    expect(screen.getByRole("alert")).toHaveTextContent(
      "saved confirmation could not be recovered",
    );

    fireEvent.change(screen.getByLabelText("JSON file"), {
      target: {
        files: [new File(["{}"], "replacement.json", { type: "application/json" })],
      },
    });
    fireEvent.click(screen.getByRole("button", { name: "Upload JSON" }));
    await waitFor(() => expect(current.upload).toHaveBeenCalledOnce());
  });

  it.each(["confirmed", "stale"] as const)(
    "gives a stored pending confirmation precedence over an authoritative %s preview",
    async (state) => {
      sessionStorage.setItem(
        "organisation-import.pending-confirmation",
        JSON.stringify({
          previewId: preview.id,
          etag: preview.etag,
          idempotencyKey: "00000000-0000-4000-8000-000000000021",
        }),
      );
      sessionStorage.setItem(
        "organisation-import.confirmation-summary",
        JSON.stringify({ previewId: preview.id, noChangePeople: 2, skippedPeople: 1 }),
      );
      let resolve!: (value: boolean) => void;
      const replayPendingConfirmation = vi.fn(
        () =>
          new Promise<boolean>((next) => {
            resolve = next;
          }),
      );
      const authoritative =
        state === "confirmed"
          ? { ...preview, confirmed: true, confirmable: false }
          : { ...preview, stale: true, confirmable: false };
      const current = workflow({
        state: { status: "preview", preview: authoritative },
        replayPendingConfirmation,
      });
      hook.useOrganisationImportWorkflow.mockReturnValue(current);
      const page = renderWithTheme(
        <MemoryRouter>
          <OrganisationDataPage />
        </MemoryRouter>,
      );

      expect(screen.getByText("Recovering organisation import confirmation…")).toBeInTheDocument();
      expect(
        screen.queryByRole("heading", { name: "Organisation import complete" }),
      ).not.toBeInTheDocument();
      expect(screen.queryByRole("heading", { name: "Review catalogues" })).not.toBeInTheDocument();
      await waitFor(() => expect(replayPendingConfirmation).toHaveBeenCalledOnce());

      sessionStorage.removeItem("organisation-import.pending-confirmation");
      await act(async () => resolve(true));
      hook.useOrganisationImportWorkflow.mockReturnValue({ ...current, confirmationResult });
      page.rerender(
        <MemoryRouter>
          <OrganisationDataPage />
        </MemoryRouter>,
      );
      expect(
        screen.getByRole("heading", { name: "Organisation import complete" }),
      ).toBeInTheDocument();
      fireEvent.click(screen.getByRole("button", { name: "Import another JSON" }));
      expect(screen.getByRole("heading", { name: "Choose JSON file" })).toBeInTheDocument();
      expect(replayPendingConfirmation).toHaveBeenCalledOnce();
    },
  );

  it("opens confirmed server state at Summary and resets navigation for another import", () => {
    sessionStorage.setItem(
      "organisation-import.navigation",
      JSON.stringify({ previewId: preview.id, step: "confirm" }),
    );
    sessionStorage.setItem(
      "organisation-import.confirmation-result",
      JSON.stringify(confirmationResult),
    );
    const confirmed = {
      ...preview,
      confirmed: true,
      confirmable: false,
      currentOrganisationRevision: 2,
      summary: { ...preview.summary, noChangePeople: 2, skippedPeople: 1 },
    };
    hook.useOrganisationImportWorkflow.mockReturnValue(
      workflow({ state: { status: "preview", preview: confirmed } }),
    );
    renderWithTheme(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );

    expect(
      screen.getByRole("heading", { name: "Organisation import complete" }),
    ).toBeInTheDocument();
    expect(screen.getByText("Organisation revision").nextSibling).toHaveTextContent("2");
    fireEvent.click(screen.getByRole("button", { name: "Import another JSON" }));
    expect(screen.getByRole("heading", { name: "Choose JSON file" })).toBeInTheDocument();
    expect(sessionStorage.getItem("organisation-import.navigation")).toBeNull();
  });

  it("retains the actual committed receipt when the live organisation revision advances before refresh", async () => {
    const withNoChanges = {
      ...preview,
      summary: { ...preview.summary, noChangePeople: 4, skippedPeople: 3 },
    };
    const current = workflow({
      state: { status: "preview", preview: withNoChanges },
      confirm: vi.fn().mockResolvedValue(true),
    });
    sessionStorage.setItem(
      "organisation-import.navigation",
      JSON.stringify({ previewId: preview.id, step: "confirm" }),
    );
    hook.useOrganisationImportWorkflow.mockReturnValue(current);
    const page = renderWithTheme(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );
    fireEvent.click(screen.getByRole("button", { name: "Import organisation data" }));
    await waitFor(() => expect(current.confirm).toHaveBeenCalledOnce());

    hook.useOrganisationImportWorkflow.mockReturnValue(
      workflow({ state: { status: "empty" }, confirmationResult }),
    );
    page.rerender(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );
    expect(screen.getByText("Organisation revision").nextSibling).toHaveTextContent("2");
    page.unmount();

    const advanced = {
      ...withNoChanges,
      confirmed: true,
      confirmable: false,
      currentOrganisationRevision: 99,
    };
    hook.useOrganisationImportWorkflow.mockReturnValue(
      workflow({ state: { status: "preview", preview: advanced } }),
    );
    renderWithTheme(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );

    expect(
      screen.getByRole("heading", { name: "Organisation import complete" }),
    ).toBeInTheDocument();
    expect(screen.getByText("Organisation revision").nextSibling).toHaveTextContent("2");
    expect(screen.getByText("People with no changes").nextSibling).toHaveTextContent("4");
    expect(screen.getByText("People skipped").nextSibling).toHaveTextContent("3");
  });

  it("preserves recovered summary counts when another-import upload is cancelled", () => {
    sessionStorage.setItem(
      "organisation-import.confirmation-summary",
      JSON.stringify({ previewId: preview.id, noChangePeople: 4, skippedPeople: 3 }),
    );
    hook.useOrganisationImportWorkflow.mockReturnValue(
      workflow({ state: { status: "empty" }, confirmationResult }),
    );
    renderWithTheme(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );
    expect(screen.getByText("People with no changes").nextSibling).toHaveTextContent("4");
    fireEvent.click(screen.getByRole("button", { name: "Import another JSON" }));
    fireEvent.click(screen.getByRole("button", { name: "Cancel replacement" }));
    expect(screen.getByText("People with no changes").nextSibling).toHaveTextContent("4");
    expect(screen.getByText("People skipped").nextSibling).toHaveTextContent("3");
  });

  it("clears obsolete confirmation recovery data for a superseding draft", () => {
    sessionStorage.setItem(
      "organisation-import.confirmation-summary",
      JSON.stringify({ previewId: preview.id, noChangePeople: 4, skippedPeople: 3 }),
    );
    sessionStorage.setItem(
      "organisation-import.confirmation-result",
      JSON.stringify(confirmationResult),
    );
    hook.useOrganisationImportWorkflow.mockReturnValue(
      workflow({ state: { status: "draft", draft } }),
    );

    renderWithTheme(
      <MemoryRouter>
        <OrganisationDataPage />
      </MemoryRouter>,
    );

    expect(sessionStorage.getItem("organisation-import.confirmation-summary")).toBeNull();
    expect(sessionStorage.getItem("organisation-import.confirmation-result")).toBeNull();
  });
});
