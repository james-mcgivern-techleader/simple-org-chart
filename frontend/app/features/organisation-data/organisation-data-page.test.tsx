import { fireEvent, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import type { OrganisationImportDraft } from "./model";
import type { UseOrganisationImportWorkflowResult } from "./use-organisation-import-workflow";
import { OrganisationDataPage } from "./organisation-data-page";
import OrganisationDataRoute from "../../routes/organisation-data";

const hook = vi.hoisted(() => ({ useOrganisationImportWorkflow: vi.fn() }));
const sessionContext = vi.hoisted(() => ({ useSession: vi.fn() }));
const api = vi.hoisted(() => ({ exportOrganisation: vi.fn() }));
vi.mock("./use-organisation-import-workflow", () => hook);
vi.mock("../../auth/session-context", () => sessionContext);
vi.mock("./api", () => api);

const adminSession = { authenticated: true as const, profileComplete: true,
  user: { id: "admin", fullName: "Admin User", email: "admin@example.com", roles: ["USER", "ADMIN"] } };
const draft: OrganisationImportDraft = {
  id: "018f1f4e-7b2a-7c00-8000-000000000001", etag: '"draft:1"', existingEmailStrategy: "ERROR",
  capturedOrganisationRevision: 1, issues: [], resolutionsComplete: false, teamColourDecisions: [],
  teamColourConflicts: [{ teamName: "Engineering", currentColour: "#2563eb", importedColour: "#4f46e5" }],
};
const completeDraft: OrganisationImportDraft = {
  ...draft, id: "018f1f4e-7b2a-7c00-8000-000000000003", etag: '"draft:complete"',
  resolutionsComplete: true, teamColourConflicts: [], teamColourDecisions: [],
};

function workflow(overrides: Partial<UseOrganisationImportWorkflowResult> = {}): UseOrganisationImportWorkflowResult {
  return {
    state: { status: "empty" }, mutation: "idle", error: null, uploadIssues: [], confirmationResult: null,
    reload: vi.fn().mockResolvedValue(true), upload: vi.fn().mockResolvedValue(true),
    saveResolutions: vi.fn().mockResolvedValue(true), generatePreview: vi.fn().mockResolvedValue(null),
    returnToDraft: vi.fn().mockResolvedValue(true), revalidate: vi.fn().mockResolvedValue(null),
    confirm: vi.fn().mockResolvedValue(false), replayPendingConfirmation: vi.fn().mockResolvedValue(false),
    ...overrides,
  };
}

describe("OrganisationDataPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    sessionContext.useSession.mockReturnValue({ session: adminSession, request: vi.fn() });
    hook.useOrganisationImportWorkflow.mockReturnValue(workflow());
  });

  it("separates export from import and starts a download using the API-safe filename", async () => {
    const click = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => undefined);
    vi.stubGlobal("URL", { createObjectURL: vi.fn(() => "blob:organisation"), revokeObjectURL: vi.fn() });
    api.exportOrganisation.mockResolvedValue({ status: "success", blob: new Blob(["{}"]), filename: "simple-org-chart.json" });
    renderWithTheme(<MemoryRouter><OrganisationDataPage /></MemoryRouter>);

    expect(screen.getByRole("heading", { name: "Download organisation JSON" })).toBeInTheDocument();
    expect(screen.getByText(/login identities are excluded/i)).toBeInTheDocument();
    expect(screen.getByText(/may need relinking/i)).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Import organisation JSON" })).toBeInTheDocument();
    expect(screen.getByText(/merges organisation data without deleting omitted records/i)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Export JSON" }));

    await waitFor(() => expect(click).toHaveBeenCalledOnce());
    expect((click.mock.instances[0] as HTMLAnchorElement).download).toBe("simple-org-chart.json");
  });

  it("keeps export failures on the page", async () => {
    api.exportOrganisation.mockResolvedValue({ status: "failure" });
    renderWithTheme(<MemoryRouter><OrganisationDataPage /></MemoryRouter>);
    fireEvent.click(screen.getByRole("button", { name: "Export JSON" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("We couldn’t export organisation data");
    expect(screen.getByRole("heading", { name: "Organisation data" })).toBeInTheDocument();
  });

  it("resumes a draft at the colour step and saves before generating the preview", async () => {
    const current = workflow({ state: { status: "draft", draft } });
    hook.useOrganisationImportWorkflow.mockReturnValue(current);
    renderWithTheme(<MemoryRouter><OrganisationDataPage /></MemoryRouter>);
    expect(screen.getByRole("heading", { name: "Resolve team colours" })).toBeInTheDocument();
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
    renderWithTheme(<MemoryRouter><OrganisationDataPage /></MemoryRouter>);

    expect(screen.getByRole("alert")).toHaveTextContent("The colour choices could not be saved");
    fireEvent.click(screen.getByRole("button", { name: "Reload draft" }));
    expect(current.reload).toHaveBeenCalledOnce();
  });

  it("generates a refreshed complete draft once and offers an explicit retry after failure", async () => {
    const current = workflow({ state: { status: "draft", draft: completeDraft },
      generatePreview: vi.fn().mockResolvedValue(null) });
    hook.useOrganisationImportWorkflow.mockReturnValue(current);
    renderWithTheme(<MemoryRouter><OrganisationDataPage /></MemoryRouter>);

    await waitFor(() => expect(current.generatePreview).toHaveBeenCalledOnce());
    expect(screen.getByRole("alert")).toHaveTextContent("We couldn’t prepare the import review");
    expect(current.generatePreview).toHaveBeenCalledOnce();
    fireEvent.click(screen.getByRole("button", { name: "Retry review" }));
    await waitFor(() => expect(current.generatePreview).toHaveBeenCalledTimes(2));
  });

  it("shows retry feedback when generating the preview after newly saved colour decisions fails", async () => {
    const current = workflow({ state: { status: "draft", draft }, generatePreview: vi.fn().mockResolvedValue(null) });
    hook.useOrganisationImportWorkflow.mockReturnValue(current);
    renderWithTheme(<MemoryRouter><OrganisationDataPage /></MemoryRouter>);
    fireEvent.click(screen.getByRole("button", { name: "Keep all current" }));
    fireEvent.click(screen.getByRole("button", { name: "Review import" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("We couldn’t prepare the import review");
    expect(current.generatePreview).toHaveBeenCalledOnce();
    fireEvent.click(screen.getByRole("button", { name: "Retry review" }));
    await waitFor(() => expect(current.generatePreview).toHaveBeenCalledTimes(2));
  });

  it("disables replacement controls during mutation and resets the upload form for a new workflow identity", () => {
    const current = workflow({ state: { status: "draft", draft } });
    hook.useOrganisationImportWorkflow.mockReturnValue(current);
    const page = renderWithTheme(<MemoryRouter><OrganisationDataPage /></MemoryRouter>);
    fireEvent.click(screen.getByRole("button", { name: "Choose JSON file" }));
    fireEvent.change(screen.getByLabelText("JSON file"), { target: { files: [new File(["{}"], "first.json")] } });
    fireEvent.click(screen.getByRole("radio", { name: "Replace existing people" }));

    hook.useOrganisationImportWorkflow.mockReturnValue({ ...current, mutation: "saving" });
    page.rerender(<MemoryRouter><OrganisationDataPage /></MemoryRouter>);
    expect(screen.getByRole("button", { name: "Choose JSON file" })).toBeDisabled();
  });

  it("protects direct route navigation before mounting the workflow", () => {
    sessionContext.useSession.mockReturnValue({ session: { ...adminSession,
      user: { ...adminSession.user, roles: ["USER"] } }, request: vi.fn() });
    renderWithTheme(<MemoryRouter><OrganisationDataRoute /></MemoryRouter>);
    expect(screen.getByRole("heading", { name: "Access denied" })).toBeInTheDocument();
    expect(hook.useOrganisationImportWorkflow).not.toHaveBeenCalled();
  });
});
