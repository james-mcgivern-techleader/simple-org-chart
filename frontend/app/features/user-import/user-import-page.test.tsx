import { act, fireEvent, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import type { UserImportDraft, UserImportPreview } from "./model";
import type { UseUserImportWorkflowResult } from "./use-user-import-workflow";
import { UserImportPage } from "./user-import-page";
import OrganisationDataCsvRoute from "../../routes/organisation-data-csv";

const hook = vi.hoisted(() => ({ useUserImportWorkflow: vi.fn() }));
vi.mock("./use-user-import-workflow", () => hook);
const sessionContext = vi.hoisted(() => ({ useSession: vi.fn() }));
vi.mock("../../auth/session-context", () => sessionContext);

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

const previewId = "018f1f4e-7b2a-7c00-8000-000000000002";
const draft: UserImportDraft = {
  id: "018f1f4e-7b2a-7c00-8000-000000000001",
  etag: '"draft:018f1f4e-7b2a-7c00-8000-000000000001:0"',
  firstRow: "HEADER",
  parsedRowCount: 1,
  columns: [{ position: 1, header: "Name", token: "{Name}", samples: ["Ada"] }],
  settings: {
    mappings: {
      fullNameTemplate: null,
      emailTemplate: null,
      jobRoleNameTemplate: null,
      managerEmailTemplate: null,
      teamNameTemplate: null,
      supplierNameTemplate: null,
      isAdminColumn: null,
      fixedIsAdmin: null,
    },
    existingEmailStrategy: "ERROR",
  },
  mappingSamples: {},
  mappingErrors: [],
  clearedMappings: [],
};
const preview: UserImportPreview = {
  id: previewId,
  etag: '"preview-etag"',
  firstRow: "HEADER",
  existingEmailStrategy: "ERROR",
  mappings: {
    ...draft.settings.mappings,
    fullNameTemplate: "{Name}",
    emailTemplate: "{Email}",
    jobRoleNameTemplate: "Engineer",
    fixedIsAdmin: false,
  },
  capturedOrganisationRevision: 1,
  currentOrganisationRevision: 1,
  valid: true,
  stale: false,
  confirmed: false,
  confirmable: true,
  rows: [
    {
      recordNumber: 2,
      action: "CREATE",
      existingUserId: null,
      values: {
        fullName: "Ada",
        email: "ada@example.com",
        managerEmail: null,
        teamName: "Platform",
        jobRoleName: "Engineer",
        supplierName: null,
        isAdmin: false,
      },
      overwriteFields: [],
      errorCodes: [],
    },
  ],
  errors: [],
  newTeams: [{ name: "Platform", colour: "#ffffff", referencedRowCount: 1 }],
  newJobRoles: [{ name: "Engineer", referencedRowCount: 1 }],
  summary: {
    totalRows: 1,
    createRows: 1,
    replaceRows: 0,
    skipRows: 0,
    invalidRows: 0,
    errorCount: 0,
    overwriteRows: 0,
    newTeams: 1,
    newJobRoles: 1,
    proposedAdministratorCount: 1,
  },
};
const confirmationResult = {
  previewId,
  createdUsers: 1,
  updatedUsers: 0,
  createdJobRoles: 1,
  createdTeams: 1,
  organisationRevision: 2,
};

function workflow(
  overrides: Partial<UseUserImportWorkflowResult> = {},
): UseUserImportWorkflowResult {
  return {
    state: { status: "empty" },
    mutation: "idle",
    error: null,
    uploadIssues: [],
    reconciliationKey: 0,
    confirmationResult: null,
    upload: vi.fn().mockResolvedValue(true),
    saveSettings: vi.fn().mockResolvedValue(true),
    flushSettings: vi.fn().mockResolvedValue(true),
    generatePreview: vi.fn().mockResolvedValue(preview),
    returnToMap: vi.fn().mockResolvedValue(true),
    revalidate: vi.fn().mockResolvedValue(preview),
    confirm: vi.fn().mockResolvedValue(true),
    replayPendingConfirmation: vi.fn().mockResolvedValue(false),
    reload: vi.fn().mockResolvedValue(true),
    ...overrides,
  };
}

function renderPage(current: UseUserImportWorkflowResult) {
  hook.useUserImportWorkflow.mockReturnValue(current);
  return renderWithTheme(
    <MemoryRouter>
      <UserImportPage />
    </MemoryRouter>,
  );
}

describe("UserImportPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    sessionStorage.clear();
    sessionContext.useSession.mockReturnValue({
      status: "ready",
      session: adminSession,
      request: vi.fn(),
      csrf: { headerName: "X-XSRF-TOKEN", token: "csrf-value" },
    });
    hook.useUserImportWorkflow.mockReturnValue(workflow());
  });

  it("renders the administrator route with authenticated session transport and a Data return link", () => {
    renderWithTheme(
      <MemoryRouter>
        <OrganisationDataCsvRoute />
      </MemoryRouter>,
    );
    expect(screen.getByRole("heading", { name: "Import users from CSV" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Back to Data" })).toHaveAttribute(
      "href",
      "/organisation-data",
    );
    expect(sessionContext.useSession).toHaveBeenCalled();
    expect(hook.useUserImportWorkflow).toHaveBeenCalled();
  });

  it.each([
    [
      "non-administrator",
      {
        status: "ready",
        session: { ...adminSession, user: { ...adminSession.user, roles: ["USER"] } },
      },
    ],
    ["unresolved authorization", { status: "loading", session: { authenticated: false } }],
  ])("denies %s direct navigation without mounting import workflow requests", (_label, session) => {
    sessionContext.useSession.mockReturnValue({ ...session, request: vi.fn(), csrf: null });
    renderWithTheme(
      <MemoryRouter>
        <OrganisationDataCsvRoute />
      </MemoryRouter>,
    );
    expect(screen.getByRole("heading", { name: "Access denied" })).toBeInTheDocument();
    expect(hook.useUserImportWorkflow).not.toHaveBeenCalled();
  });

  it.each([
    [{ status: "loading" } as const, "Loading import workflow…"],
    [{ status: "error", workflow: null } as const, "We couldn’t load the import workflow"],
    [{ status: "empty" } as const, "Upload CSV"],
    [{ status: "draft", draft } as const, "Map CSV columns"],
  ])("renders the server-driven %s state", async (state, expected) => {
    renderPage(workflow({ state }));
    if (state.status === "empty" || state.status === "draft") {
      expect(screen.getByRole("heading", { name: expected })).toBeInTheDocument();
    } else {
      expect(screen.getByText(expected, { exact: false })).toBeInTheDocument();
    }
    if (state.status === "empty" || state.status === "draft") {
      await waitFor(() => expect(screen.getByRole("heading", { name: expected })).toHaveFocus());
    }
  });

  it("renders an empty workflow when pending confirmation storage get throws", () => {
    const getItem = vi.spyOn(Storage.prototype, "getItem").mockImplementation(() => {
      throw new Error("storage unavailable");
    });
    try {
      renderPage(workflow());
      expect(screen.getByRole("heading", { name: "Upload CSV" })).toBeInTheDocument();
    } finally {
      getItem.mockRestore();
    }
  });

  it("renders a preview when navigation storage get throws", () => {
    const getItem = vi.spyOn(Storage.prototype, "getItem").mockImplementation(() => {
      throw new Error("storage unavailable");
    });
    try {
      renderPage(workflow({ state: { status: "preview", preview } }));
      expect(screen.getByRole("heading", { name: "Review new teams" })).toBeInTheDocument();
    } finally {
      getItem.mockRestore();
    }
  });

  it("continues review when navigation storage set throws", () => {
    const setItem = vi.spyOn(Storage.prototype, "setItem").mockImplementation(() => {
      throw new Error("storage unavailable");
    });
    try {
      renderPage(workflow({ state: { status: "preview", preview } }));
      fireEvent.click(screen.getByRole("button", { name: "Next" }));
      expect(screen.getByRole("heading", { name: "Review new job roles" })).toBeInTheDocument();
    } finally {
      setItem.mockRestore();
    }
  });

  it("retains a successful confirmation view when navigation cleanup throws", () => {
    const removeItem = vi.spyOn(Storage.prototype, "removeItem").mockImplementation(() => {
      throw new Error("storage unavailable");
    });
    try {
      renderPage(
        workflow({
          state: { status: "preview", preview },
          confirmationResult,
        }),
      );
      expect(screen.getByRole("heading", { name: "Import complete" })).toBeInTheDocument();
    } finally {
      removeItem.mockRestore();
    }
  });

  it("resumes a stored valid review step and clamps unavailable or invalid steps", () => {
    sessionStorage.setItem("user-import.navigation", JSON.stringify({ previewId, step: "users" }));
    const page = renderPage(workflow({ state: { status: "preview", preview } }));
    expect(screen.getByRole("heading", { name: "Review users" })).toBeInTheDocument();

    const catalogueFree = { ...preview, newTeams: [], newJobRoles: [] };
    sessionStorage.setItem("user-import.navigation", JSON.stringify({ previewId, step: "teams" }));
    page.rerender(
      <MemoryRouter>
        <UserImportPage />
      </MemoryRouter>,
    );
    hook.useUserImportWorkflow.mockReturnValue(
      workflow({ state: { status: "preview", preview: catalogueFree } }),
    );
    page.rerender(
      <MemoryRouter>
        <UserImportPage />
      </MemoryRouter>,
    );
    expect(screen.getByRole("heading", { name: "Review users" })).toBeInTheDocument();

    const invalid = { ...catalogueFree, valid: false, confirmable: false };
    sessionStorage.setItem(
      "user-import.navigation",
      JSON.stringify({ previewId, step: "confirm" }),
    );
    hook.useUserImportWorkflow.mockReturnValue(
      workflow({ state: { status: "preview", preview: invalid } }),
    );
    page.rerender(
      <MemoryRouter>
        <UserImportPage />
      </MemoryRouter>,
    );
    expect(screen.getByRole("heading", { name: "Review users" })).toBeInTheDocument();
  });

  it("resumes a stale preview at Confirm without offering confirmation", () => {
    sessionStorage.setItem(
      "user-import.navigation",
      JSON.stringify({ previewId, step: "confirm" }),
    );
    renderPage(
      workflow({
        state: { status: "preview", preview: { ...preview, stale: true, confirmable: false } },
      }),
    );
    expect(screen.getByRole("heading", { name: "The organisation changed" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Import .* users/ })).not.toBeInTheDocument();
  });

  it("opens confirmed server state at Summary after refresh", () => {
    renderPage(
      workflow({
        state: {
          status: "preview",
          preview: {
            ...preview,
            confirmed: true,
            confirmable: false,
            currentOrganisationRevision: 2,
          },
        },
      }),
    );
    expect(screen.getByRole("heading", { name: "Import complete" })).toBeInTheDocument();
    expect(screen.getByText("Users created").nextSibling).toHaveTextContent("1");
  });

  it("starts and can cancel a safe replacement import from Summary", () => {
    renderPage(
      workflow({
        state: {
          status: "preview",
          preview: {
            ...preview,
            confirmed: true,
            confirmable: false,
            currentOrganisationRevision: 2,
          },
        },
      }),
    );
    fireEvent.click(screen.getByRole("button", { name: "Import another CSV" }));
    expect(screen.getByRole("heading", { name: "Upload CSV" })).toBeInTheDocument();
    expect(screen.getByText(/current import remains available/i)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Cancel replacement" }));
    expect(screen.getByRole("heading", { name: "Import complete" })).toBeInTheDocument();
  });

  it("replays a pending receipt before treating empty workflow as Upload", async () => {
    sessionStorage.setItem(
      "user-import.pending-confirmation",
      JSON.stringify({
        previewId,
        etag: preview.etag,
        idempotencyKey: "00000000-0000-4000-8000-000000000021",
      }),
    );
    let resolve!: (value: boolean) => void;
    const replayPendingConfirmation = vi.fn(
      () =>
        new Promise<boolean>((next) => {
          resolve = next;
        }),
    );
    renderPage(workflow({ replayPendingConfirmation }));
    expect(screen.getByText("Recovering import confirmation…")).toBeInTheDocument();
    expect(screen.queryByRole("heading", { name: "Upload CSV" })).not.toBeInTheDocument();
    await waitFor(() => expect(replayPendingConfirmation).toHaveBeenCalledOnce());
    await act(async () => resolve(false));
    expect(await screen.findByRole("button", { name: "Retry confirmation" })).toBeEnabled();
  });

  it("clears review navigation for Back to Map and replacement upload", async () => {
    sessionStorage.setItem("user-import.navigation", JSON.stringify({ previewId, step: "users" }));
    const returnToMap = vi.fn().mockResolvedValue(true);
    const current = workflow({ state: { status: "preview", preview }, returnToMap });
    const page = renderPage(current);
    fireEvent.click(screen.getByRole("button", { name: "Back to Map" }));
    await waitFor(() => expect(returnToMap).toHaveBeenCalledOnce());
    expect(sessionStorage.getItem("user-import.navigation")).toBeNull();
    await waitFor(() => expect(screen.getByRole("button", { name: "Replace CSV" })).toBeEnabled());
    page.unmount();

    sessionStorage.setItem("user-import.navigation", JSON.stringify({ previewId, step: "users" }));
    const replacementPage = renderPage(workflow({ state: { status: "preview", preview } }));
    fireEvent.click(screen.getByRole("button", { name: "Replace CSV" }));
    expect(screen.getByRole("heading", { name: "Upload CSV" })).toBeInTheDocument();
    expect(screen.getByText(/current import remains available/i)).toBeInTheDocument();
    expect(sessionStorage.getItem("user-import.navigation")).toBeNull();
    replacementPage.unmount();
  });

  it("resets a regenerated preview to its first applicable review", async () => {
    const regenerated = {
      ...preview,
      id: "018f1f4e-7b2a-7c00-8000-000000000003",
      etag: '"regenerated"',
      newTeams: [],
      newJobRoles: [],
    };
    const revalidate = vi.fn().mockResolvedValue(regenerated);
    sessionStorage.setItem(
      "user-import.navigation",
      JSON.stringify({ previewId, step: "confirm" }),
    );
    const page = renderPage(
      workflow({
        state: { status: "preview", preview: { ...preview, stale: true, confirmable: false } },
        revalidate,
      }),
    );
    fireEvent.click(screen.getByRole("button", { name: "Regenerate preview" }));
    await waitFor(() => expect(revalidate).toHaveBeenCalledOnce());
    hook.useUserImportWorkflow.mockReturnValue(
      workflow({ state: { status: "preview", preview: regenerated } }),
    );
    page.rerender(
      <MemoryRouter>
        <UserImportPage />
      </MemoryRouter>,
    );
    expect(screen.getByRole("heading", { name: "Review users" })).toBeInTheDocument();
    expect(JSON.parse(sessionStorage.getItem("user-import.navigation")!)).toEqual({
      previewId: regenerated.id,
      step: "users",
    });
  });

  it("keeps a stale preview visible when regeneration returns the same preview", async () => {
    const stale = { ...preview, stale: true, confirmable: false };
    const revalidate = vi.fn().mockResolvedValue(stale);
    sessionStorage.setItem(
      "user-import.navigation",
      JSON.stringify({ previewId, step: "confirm" }),
    );
    renderPage(workflow({ state: { status: "preview", preview: stale }, revalidate }));
    fireEvent.click(screen.getByRole("button", { name: "Regenerate preview" }));
    expect(await screen.findByText(/couldn’t regenerate/i)).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "The organisation changed" })).toBeInTheDocument();
  });

  it("shows Summary after confirmation and retries an indeterminate confirmation with the same page state", async () => {
    const confirm = vi.fn().mockResolvedValueOnce(false).mockResolvedValueOnce(true);
    sessionStorage.setItem(
      "user-import.navigation",
      JSON.stringify({ previewId, step: "confirm" }),
    );
    const current = workflow({ state: { status: "preview", preview }, confirm });
    const page = renderPage(current);
    fireEvent.click(screen.getByRole("button", { name: "Import 1 users" }));
    await waitFor(() => expect(confirm).toHaveBeenCalledOnce());
    hook.useUserImportWorkflow.mockReturnValue(
      workflow({ state: { status: "preview", preview }, confirm, error: "failure" }),
    );
    page.rerender(
      <MemoryRouter>
        <UserImportPage />
      </MemoryRouter>,
    );
    expect(screen.getByText(/same confirmation key/i)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Import 1 users" }));
    await waitFor(() => expect(confirm).toHaveBeenCalledTimes(2));

    hook.useUserImportWorkflow.mockReturnValue(
      workflow({ state: { status: "preview", preview }, confirmationResult }),
    );
    page.rerender(
      <MemoryRouter>
        <UserImportPage />
      </MemoryRouter>,
    );
    expect(screen.getByRole("heading", { name: "Import complete" })).toBeInTheDocument();
    expect(sessionStorage.getItem("user-import.navigation")).toBeNull();
  });

  it("restores the last permitted step across a page refresh and announces focused transitions", async () => {
    const current = workflow({ state: { status: "preview", preview } });
    const first = renderPage(current);
    fireEvent.click(screen.getByRole("button", { name: "Next" }));
    await waitFor(() =>
      expect(screen.getByRole("heading", { name: "Review new job roles" })).toHaveFocus(),
    );
    first.unmount();
    renderPage(current);
    expect(screen.getByRole("heading", { name: "Review new job roles" })).toBeInTheDocument();
    expect(screen.getByRole("region", { name: "Current import step" })).toHaveAttribute(
      "aria-live",
      "polite",
    );
  });
});
