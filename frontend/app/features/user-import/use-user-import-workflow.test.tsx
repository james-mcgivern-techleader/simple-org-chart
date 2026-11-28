import { act, renderHook, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import type { ApiRequest } from "../../auth/session";
import type { UserImportDraft, UserImportDraftSettings, UserImportPreview } from "./model";
import { useUserImportWorkflow } from "./use-user-import-workflow";

const api = vi.hoisted(() => ({
  loadImportWorkflow: vi.fn(),
  createImportDraft: vi.fn(),
  updateImportDraftSettings: vi.fn(),
  generateImportPreview: vi.fn(),
  returnPreviewToDraft: vi.fn(),
  revalidateImportPreview: vi.fn(),
  confirmImportPreview: vi.fn(),
}));
vi.mock("./api", () => api);

const request = vi.fn<ApiRequest>();
vi.mock("../../auth/session-context", () => ({ useSession: () => ({ request }) }));

const draftId = "018f1f4e-7b2a-7c00-8000-000000000001";
const settings: UserImportDraftSettings = {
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
};
const draft: UserImportDraft = {
  id: draftId,
  etag: `"draft:${draftId}:0"`,
  firstRow: "HEADER",
  parsedRowCount: 1,
  columns: [{ position: 1, header: "Name", token: "{Name}", samples: ["Ada"] }],
  settings,
  mappingSamples: {},
  mappingErrors: [],
  clearedMappings: [],
};
const preview: UserImportPreview = {
  id: "018f1f4e-7b2a-7c00-8000-000000000002",
  etag: '"preview-etag"',
  firstRow: "HEADER",
  existingEmailStrategy: "ERROR",
  mappings: { ...settings.mappings, fixedIsAdmin: false },
  capturedOrganisationRevision: 1,
  currentOrganisationRevision: 1,
  valid: true,
  stale: false,
  confirmed: false,
  confirmable: true,
  rows: [],
  errors: [],
  newTeams: [],
  newJobRoles: [],
  summary: {
    totalRows: 0,
    createRows: 0,
    replaceRows: 0,
    skipRows: 0,
    invalidRows: 0,
    errorCount: 0,
    overwriteRows: 0,
    newTeams: 0,
    newJobRoles: 0,
    proposedAdministratorCount: 1,
  },
};
const idempotencyKey = "00000000-0000-4000-8000-000000000021";
const confirmationResult = {
  previewId: preview.id,
  createdUsers: 1,
  updatedUsers: 0,
  createdJobRoles: 1,
  createdTeams: 1,
  organisationRevision: 2,
};

function deferred<T>() {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((next) => {
    resolve = next;
  });
  return { promise, resolve };
}

describe("useUserImportWorkflow", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    sessionStorage.clear();
    vi.spyOn(crypto, "randomUUID").mockReturnValue(idempotencyKey);
    api.loadImportWorkflow.mockResolvedValue({ status: "success", workflow: { kind: "empty" } });
  });

  it("stores one key before confirmation, blocks concurrent submits, and clears it on success", async () => {
    api.loadImportWorkflow.mockResolvedValue({
      status: "success",
      workflow: { kind: "preview", preview },
    });
    const confirmation = deferred<{ status: "success"; result: typeof confirmationResult }>();
    api.confirmImportPreview.mockImplementation(() => {
      expect(sessionStorage.getItem("user-import.pending-confirmation")).not.toBeNull();
      return confirmation.promise;
    });
    const { result } = renderHook(() => useUserImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("preview"));

    let first!: Promise<boolean>;
    act(() => {
      first = result.current.confirm();
    });
    await waitFor(() => expect(result.current.mutation).toBe("confirming"));
    await expect(result.current.confirm()).resolves.toBe(false);
    expect(api.confirmImportPreview).toHaveBeenCalledTimes(1);
    expect(api.confirmImportPreview).toHaveBeenCalledWith(
      request,
      preview.id,
      preview.etag,
      idempotencyKey,
    );
    confirmation.resolve({ status: "success", result: confirmationResult });
    await act(async () => {
      await first;
    });

    expect(result.current.confirmationResult).toEqual(confirmationResult);
    expect(sessionStorage.getItem("user-import.pending-confirmation")).toBeNull();
    expect(crypto.randomUUID).toHaveBeenCalledTimes(1);
  });

  it("retains and reuses the same key after an indeterminate failure", async () => {
    api.loadImportWorkflow.mockResolvedValue({
      status: "success",
      workflow: { kind: "preview", preview },
    });
    api.confirmImportPreview
      .mockResolvedValueOnce({ status: "failure", indeterminate: true })
      .mockResolvedValueOnce({ status: "success", result: confirmationResult });
    const { result } = renderHook(() => useUserImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("preview"));

    await act(async () => {
      expect(await result.current.confirm()).toBe(false);
    });
    expect(sessionStorage.getItem("user-import.pending-confirmation")).not.toBeNull();
    await act(async () => {
      expect(await result.current.confirm()).toBe(true);
    });

    expect(api.confirmImportPreview.mock.calls.map((call: unknown[]) => call[3])).toEqual([
      idempotencyKey,
      idempotencyKey,
    ]);
    expect(crypto.randomUUID).toHaveBeenCalledTimes(1);
  });

  it("blocks workflow replacement until an indeterminate confirmation is resolved", async () => {
    api.loadImportWorkflow.mockResolvedValue({
      status: "success",
      workflow: { kind: "preview", preview },
    });
    api.confirmImportPreview.mockResolvedValue({ status: "failure", indeterminate: true });
    const { result } = renderHook(() => useUserImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("preview"));
    await act(async () => {
      await result.current.confirm();
    });

    await act(async () => {
      expect(await result.current.returnToMap()).toBe(false);
      expect(
        await result.current.upload(new File(["new"], "new.csv"), "HEADER", {
          kind: "preview",
          id: preview.id,
        }),
      ).toBe(false);
      expect(await result.current.revalidate()).toBeNull();
    });
    expect(api.returnPreviewToDraft).not.toHaveBeenCalled();
    expect(api.createImportDraft).not.toHaveBeenCalled();
    expect(api.revalidateImportPreview).not.toHaveBeenCalled();
  });

  it("clears an earlier confirmation result only after a new draft is accepted", async () => {
    api.loadImportWorkflow.mockResolvedValue({
      status: "success",
      workflow: { kind: "preview", preview },
    });
    api.confirmImportPreview.mockResolvedValue({ status: "success", result: confirmationResult });
    const replacement = {
      ...draft,
      id: "018f1f4e-7b2a-7c00-8000-000000000009",
      etag: '"draft:018f1f4e-7b2a-7c00-8000-000000000009:0"',
    };
    api.createImportDraft.mockResolvedValue({ status: "success", draft: replacement });
    const { result } = renderHook(() => useUserImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("preview"));
    await act(async () => {
      await result.current.confirm();
    });
    expect(result.current.confirmationResult).toEqual(confirmationResult);

    await act(async () => {
      await result.current.upload(new File(["new"], "new.csv"), "HEADER", {
        kind: "preview",
        id: preview.id,
      });
    });
    expect(result.current.confirmationResult).toBeNull();
    expect(result.current.state).toEqual({ status: "draft", draft: replacement });
  });

  it.each(["stale", "not-confirmable", "key-reused"])(
    "clears pending confirmation on definitive %s rejection",
    async (status) => {
      api.loadImportWorkflow.mockResolvedValue({
        status: "success",
        workflow: { kind: "preview", preview },
      });
      api.confirmImportPreview.mockResolvedValue({ status });
      const { result } = renderHook(() => useUserImportWorkflow());
      await waitFor(() => expect(result.current.state.status).toBe("preview"));
      await act(async () => {
        await result.current.confirm();
      });
      expect(sessionStorage.getItem("user-import.pending-confirmation")).toBeNull();
    },
  );

  it("clears a pending tuple after a definitive failure", async () => {
    api.loadImportWorkflow.mockResolvedValue({
      status: "success",
      workflow: { kind: "preview", preview },
    });
    api.confirmImportPreview.mockResolvedValue({ status: "failure", indeterminate: false });
    const { result } = renderHook(() => useUserImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("preview"));
    await act(async () => {
      await result.current.confirm();
    });
    expect(sessionStorage.getItem("user-import.pending-confirmation")).toBeNull();
  });

  it("replays a stored receipt even when workflow discovery has no preview", async () => {
    sessionStorage.setItem(
      "user-import.pending-confirmation",
      JSON.stringify({
        previewId: preview.id,
        etag: preview.etag,
        idempotencyKey,
      }),
    );
    api.confirmImportPreview.mockResolvedValue({ status: "success", result: confirmationResult });
    const { result } = renderHook(() => useUserImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("empty"));

    await act(async () => {
      expect(await result.current.replayPendingConfirmation()).toBe(true);
    });

    expect(api.confirmImportPreview).toHaveBeenCalledWith(
      request,
      preview.id,
      preview.etag,
      idempotencyKey,
    );
    expect(result.current.confirmationResult).toEqual(confirmationResult);
    expect(crypto.randomUUID).not.toHaveBeenCalled();
  });

  it.each([
    [{ kind: "empty" }, { status: "empty" }],
    [
      { kind: "draft", draft },
      { status: "draft", draft },
    ],
    [
      { kind: "preview", preview },
      { status: "preview", preview },
    ],
  ])("discovers and exposes server workflow %j", async (workflow, expected) => {
    api.loadImportWorkflow.mockResolvedValue({ status: "success", workflow });
    const { result } = renderHook(() => useUserImportWorkflow());
    expect(result.current.state).toEqual({ status: "loading" });
    await waitFor(() => expect(result.current.state).toEqual(expected));
    expect(result.current.mutation).toBe("idle");
  });

  it("uploads into a new authoritative draft", async () => {
    api.createImportDraft.mockResolvedValue({ status: "success", draft });
    const { result } = renderHook(() => useUserImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("empty"));
    const file = new File(["Name\nAda"], "people.csv");
    await act(async () => {
      await result.current.upload(file, "HEADER");
    });
    expect(api.createImportDraft).toHaveBeenCalledWith(request, file, "HEADER", undefined);
    expect(result.current.state).toEqual({ status: "draft", draft });
  });

  it("retains mapping rejection as the current editable draft", async () => {
    api.loadImportWorkflow.mockResolvedValue({
      status: "success",
      workflow: { kind: "draft", draft },
    });
    const rejected = {
      ...draft,
      mappingErrors: [
        {
          code: "MISSING_MAPPING",
          phase: "MAPPING",
          recordNumber: null,
          field: "EMAIL",
          sourceHeader: null,
          sourceColumn: null,
          message: "Required import mapping is missing",
        },
      ],
    };
    api.generateImportPreview.mockResolvedValue({ status: "mapping-rejected", draft: rejected });
    const { result } = renderHook(() => useUserImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("draft"));
    await act(async () => {
      await result.current.generatePreview();
    });
    expect(result.current.state).toEqual({ status: "draft", draft: rejected });
    expect(result.current.error).toBe("mapping-rejected");
  });

  it("generates, returns to Map, and revalidates authoritative states", async () => {
    api.loadImportWorkflow.mockResolvedValue({
      status: "success",
      workflow: { kind: "draft", draft },
    });
    api.generateImportPreview.mockResolvedValue({ status: "success", preview });
    const resumed = {
      ...draft,
      id: "018f1f4e-7b2a-7c00-8000-000000000003",
      etag: '"draft:018f1f4e-7b2a-7c00-8000-000000000003:0"',
    };
    api.returnPreviewToDraft.mockResolvedValue({ status: "success", draft: resumed });
    api.revalidateImportPreview.mockResolvedValue({
      status: "success",
      preview: { ...preview, id: "018f1f4e-7b2a-7c00-8000-000000000004" },
    });
    const { result } = renderHook(() => useUserImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("draft"));
    await act(async () => {
      await result.current.generatePreview();
    });
    expect(result.current.state).toEqual({ status: "preview", preview });
    await act(async () => {
      await result.current.revalidate();
    });
    expect(result.current.state.status).toBe("preview");
    await act(async () => {
      await result.current.returnToMap();
    });
    expect(result.current.state).toEqual({ status: "draft", draft: resumed });
  });

  it("coalesces edits made during one in-flight save and uses the accepted ETag", async () => {
    api.loadImportWorkflow.mockResolvedValue({
      status: "success",
      workflow: { kind: "draft", draft },
    });
    const first = deferred<{ status: "success"; draft: UserImportDraft }>();
    const settingsOne = { ...settings, existingEmailStrategy: "SKIP" as const };
    const settingsTwo = { ...settings, existingEmailStrategy: "REPLACE" as const };
    const versionOne = { ...draft, etag: `"draft:${draftId}:1"`, settings: settingsOne };
    const versionTwo = { ...draft, etag: `"draft:${draftId}:2"`, settings: settingsTwo };
    api.updateImportDraftSettings
      .mockReturnValueOnce(first.promise)
      .mockResolvedValueOnce({ status: "success", draft: versionTwo });
    const { result } = renderHook(() => useUserImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("draft"));
    let firstSave!: Promise<boolean>;
    let secondSave!: Promise<boolean>;
    act(() => {
      firstSave = result.current.saveSettings(settingsOne);
      secondSave = result.current.saveSettings(settingsTwo);
    });
    expect(api.updateImportDraftSettings).toHaveBeenCalledTimes(1);
    first.resolve({ status: "success", draft: versionOne });
    await act(async () => {
      await Promise.all([firstSave, secondSave, result.current.flushSettings()]);
    });
    expect(api.updateImportDraftSettings).toHaveBeenNthCalledWith(
      2,
      request,
      draftId,
      versionOne.etag,
      settingsTwo,
    );
    expect(result.current.state).toEqual({ status: "draft", draft: versionTwo });
  });

  it("waits for an in-flight settings save before a replacement upload", async () => {
    api.loadImportWorkflow.mockResolvedValue({
      status: "success",
      workflow: { kind: "draft", draft },
    });
    const oldSave = deferred<{ status: "success"; draft: UserImportDraft }>();
    api.updateImportDraftSettings.mockReturnValue(oldSave.promise);
    const replacement = {
      ...draft,
      id: "018f1f4e-7b2a-7c00-8000-000000000009",
      etag: '"draft:018f1f4e-7b2a-7c00-8000-000000000009:0"',
    };
    api.createImportDraft.mockResolvedValue({ status: "success", draft: replacement });
    const { result } = renderHook(() => useUserImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("draft"));
    act(() => {
      void result.current.saveSettings({ ...settings, existingEmailStrategy: "SKIP" });
    });
    let uploadPromise!: Promise<boolean>;
    act(() => {
      uploadPromise = result.current.upload(new File(["new"], "new.csv"), "DATA");
    });
    expect(api.createImportDraft).not.toHaveBeenCalled();
    oldSave.resolve({ status: "success", draft: { ...draft, etag: `"draft:${draftId}:1"` } });
    await act(async () => {
      await uploadPromise;
    });
    expect(result.current.state).toEqual({ status: "draft", draft: replacement });
  });

  it("rejects a settings save while an upload transition is in flight", async () => {
    api.loadImportWorkflow.mockResolvedValue({
      status: "success",
      workflow: { kind: "draft", draft },
    });
    const upload = deferred<{ status: "success"; draft: UserImportDraft }>();
    api.createImportDraft.mockReturnValue(upload.promise);
    const replacement = { ...draft, id: "018f1f4e-7b2a-7c00-8000-000000000009" };
    const { result } = renderHook(() => useUserImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("draft"));
    let uploadPromise!: Promise<boolean>;
    act(() => {
      uploadPromise = result.current.upload(new File(["new"], "new.csv"), "DATA");
    });
    await expect(
      result.current.saveSettings({ ...settings, existingEmailStrategy: "SKIP" }),
    ).resolves.toBe(false);
    expect(api.updateImportDraftSettings).not.toHaveBeenCalled();
    upload.resolve({ status: "success", draft: replacement });
    await act(async () => {
      await uploadPromise;
    });
    expect(result.current.state).toEqual({ status: "draft", draft: replacement });
  });

  it("keeps the save status until it can safely start a pending upload", async () => {
    api.loadImportWorkflow.mockResolvedValue({
      status: "success",
      workflow: { kind: "draft", draft },
    });
    const oldSave = deferred<{ status: "success"; draft: UserImportDraft }>();
    const upload = deferred<{ status: "success"; draft: UserImportDraft }>();
    api.updateImportDraftSettings.mockReturnValue(oldSave.promise);
    api.createImportDraft.mockReturnValue(upload.promise);
    const { result } = renderHook(() => useUserImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("draft"));
    act(() => {
      void result.current.saveSettings({ ...settings, existingEmailStrategy: "SKIP" });
      void result.current.upload(new File(["new"], "new.csv"), "DATA");
    });
    expect(result.current.mutation).toBe("saving");
    oldSave.resolve({ status: "success", draft: { ...draft, etag: `"draft:${draftId}:1"` } });
    await waitFor(() => expect(result.current.mutation).toBe("uploading"));
    upload.resolve({ status: "success", draft });
    await waitFor(() => expect(result.current.mutation).toBe("idle"));
  });

  it("rediscoveries server truth after changed and indeterminate mutations", async () => {
    api.loadImportWorkflow
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } })
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } });
    api.generateImportPreview.mockResolvedValue({ status: "indeterminate" });
    const { result } = renderHook(() => useUserImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("draft"));
    await act(async () => {
      await result.current.generatePreview();
    });
    expect(api.loadImportWorkflow).toHaveBeenCalledTimes(2);
    expect(result.current.state).toEqual({ status: "preview", preview });
  });

  it("does not report failed regeneration as successful when rediscovery finds the same preview", async () => {
    api.loadImportWorkflow.mockResolvedValue({
      status: "success",
      workflow: { kind: "preview", preview },
    });
    api.revalidateImportPreview.mockResolvedValue({ status: "indeterminate" });
    const { result } = renderHook(() => useUserImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("preview"));
    let regenerated!: UserImportPreview | null;
    await act(async () => {
      regenerated = await result.current.revalidate();
    });
    expect(regenerated).toBeNull();
    expect(result.current.error).toBe("failure");
  });

  it("adopts a recovered draft without crediting a changed return-to-map request", async () => {
    const recovered = {
      ...draft,
      id: "018f1f4e-7b2a-7c00-8000-000000000009",
      etag: '"draft:018f1f4e-7b2a-7c00-8000-000000000009:0"',
    };
    api.loadImportWorkflow
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } })
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft: recovered } });
    api.returnPreviewToDraft.mockResolvedValue({ status: "changed" });
    const { result } = renderHook(() => useUserImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("preview"));

    await act(async () => {
      expect(await result.current.returnToMap()).toBe(false);
    });

    expect(result.current.state).toEqual({ status: "draft", draft: recovered });
    expect(result.current.error).toBe("failure");
  });

  it("adopts a recovered preview without crediting a changed revalidation request", async () => {
    const recovered = {
      ...preview,
      id: "018f1f4e-7b2a-7c00-8000-000000000009",
      etag: '"preview:018f1f4e-7b2a-7c00-8000-000000000009"',
    };
    api.loadImportWorkflow
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } })
      .mockResolvedValueOnce({
        status: "success",
        workflow: { kind: "preview", preview: recovered },
      });
    api.revalidateImportPreview.mockResolvedValue({ status: "changed" });
    const { result } = renderHook(() => useUserImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("preview"));

    await act(async () => {
      expect(await result.current.revalidate()).toBeNull();
    });

    expect(result.current.state).toEqual({ status: "preview", preview: recovered });
    expect(result.current.error).toBe("failure");
  });

  it("does not report an indeterminate replacement as successful when discovery finds its origin", async () => {
    api.loadImportWorkflow.mockResolvedValue({
      status: "success",
      workflow: { kind: "draft", draft },
    });
    api.createImportDraft.mockResolvedValue({ status: "indeterminate" });
    const { result } = renderHook(() => useUserImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("draft"));
    let uploaded!: boolean;
    await act(async () => {
      uploaded = await result.current.upload(new File(["new"], "new.csv"), "DATA", {
        kind: "draft",
        id: draft.id,
      });
    });
    expect(uploaded).toBe(false);
    expect(result.current.error).toBe("failure");
    expect(result.current.state).toEqual({ status: "draft", draft });
  });

  it("blocks mutations in a retryable error when rediscovery also fails", async () => {
    api.loadImportWorkflow
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } })
      .mockResolvedValueOnce({ status: "failure" });
    api.generateImportPreview.mockResolvedValue({ status: "indeterminate" });
    const { result } = renderHook(() => useUserImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("draft"));
    await act(async () => {
      await result.current.generatePreview();
    });
    expect(result.current.state).toEqual({ status: "error", workflow: { kind: "draft", draft } });
    expect(result.current.mutation).toBe("idle");
    await act(async () => {
      await result.current.generatePreview();
    });
    expect(api.generateImportPreview).toHaveBeenCalledTimes(1);
  });

  it("does not update state after unmount", async () => {
    const loading = deferred<{
      status: "success";
      workflow: { kind: "draft"; draft: UserImportDraft };
    }>();
    api.loadImportWorkflow.mockReturnValue(loading.promise);
    const { result, unmount } = renderHook(() => useUserImportWorkflow());
    expect(result.current.state.status).toBe("loading");
    unmount();
    loading.resolve({ status: "success", workflow: { kind: "draft", draft } });
    await Promise.resolve();
  });

  it("settles active and queued saves, flush, and queued upload exactly once on unmount", async () => {
    api.loadImportWorkflow.mockResolvedValue({
      status: "success",
      workflow: { kind: "draft", draft },
    });
    const saving = deferred<{ status: "success"; draft: UserImportDraft }>();
    api.updateImportDraftSettings.mockReturnValue(saving.promise);
    const { result, unmount } = renderHook(() => useUserImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("draft"));

    let savePromise!: Promise<boolean>;
    let queuedSavePromise!: Promise<boolean>;
    let flushPromise!: Promise<boolean>;
    let uploadPromise!: Promise<boolean>;
    act(() => {
      savePromise = result.current.saveSettings({ ...settings, existingEmailStrategy: "SKIP" });
      queuedSavePromise = result.current.saveSettings({
        ...settings,
        existingEmailStrategy: "REPLACE",
      });
      flushPromise = result.current.flushSettings();
      uploadPromise = result.current.upload(new File(["Name\nAda"], "users.csv"), "HEADER");
    });
    await waitFor(() => expect(result.current.mutation).toBe("saving"));
    unmount();

    await expect(savePromise).resolves.toBe(false);
    await expect(queuedSavePromise).resolves.toBe(false);
    await expect(flushPromise).resolves.toBe(false);
    await expect(uploadPromise).resolves.toBe(false);
    expect(api.createImportDraft).not.toHaveBeenCalled();
    saving.resolve({ status: "success", draft });
    await Promise.resolve();
  });

  it("settles an active preview command null on unmount and ignores its late result", async () => {
    api.loadImportWorkflow.mockResolvedValue({
      status: "success",
      workflow: { kind: "draft", draft },
    });
    const generation = deferred<{ status: "success"; preview: UserImportPreview }>();
    api.generateImportPreview.mockReturnValue(generation.promise);
    const { result, unmount } = renderHook(() => useUserImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("draft"));

    let generated!: Promise<UserImportPreview | null>;
    act(() => {
      generated = result.current.generatePreview();
    });
    await waitFor(() => expect(result.current.mutation).toBe("generating"));
    unmount();
    await expect(generated).resolves.toBeNull();

    generation.resolve({ status: "success", preview });
    await Promise.resolve();
  });

  it("renders and reloads when pending confirmation storage get throws", async () => {
    const getItem = vi.spyOn(Storage.prototype, "getItem").mockImplementation(() => {
      throw new Error("storage unavailable");
    });
    try {
      const { result } = renderHook(() => useUserImportWorkflow());
      await waitFor(() => expect(result.current.state.status).toBe("empty"));
      await act(async () => {
        await expect(result.current.replayPendingConfirmation()).resolves.toBe(false);
        await expect(result.current.reload()).resolves.toBe(true);
      });
    } finally {
      getItem.mockRestore();
    }
  });

  it("returns false without calling confirmation API when pending storage set throws", async () => {
    api.loadImportWorkflow.mockResolvedValue({
      status: "success",
      workflow: { kind: "preview", preview },
    });
    const setItem = vi.spyOn(Storage.prototype, "setItem").mockImplementation(() => {
      throw new Error("storage unavailable");
    });
    try {
      const { result } = renderHook(() => useUserImportWorkflow());
      await waitFor(() => expect(result.current.state.status).toBe("preview"));
      await act(async () => {
        await expect(result.current.confirm()).resolves.toBe(false);
      });
      expect(api.confirmImportPreview).not.toHaveBeenCalled();
      expect(result.current.error).toBe("failure");
    } finally {
      setItem.mockRestore();
    }
  });

  it("retains successful confirmation when pending storage remove throws", async () => {
    sessionStorage.setItem(
      "user-import.pending-confirmation",
      JSON.stringify({ previewId: preview.id, etag: preview.etag, idempotencyKey }),
    );
    api.loadImportWorkflow.mockResolvedValue({
      status: "success",
      workflow: { kind: "preview", preview },
    });
    api.confirmImportPreview.mockResolvedValue({ status: "success", result: confirmationResult });
    const removeItem = vi.spyOn(Storage.prototype, "removeItem").mockImplementation(() => {
      throw new Error("storage unavailable");
    });
    try {
      const { result } = renderHook(() => useUserImportWorkflow());
      await waitFor(() => expect(result.current.state.status).toBe("preview"));
      await act(async () => {
        await expect(result.current.confirm()).resolves.toBe(true);
      });
      expect(result.current.confirmationResult).toEqual(confirmationResult);
    } finally {
      removeItem.mockRestore();
    }
  });
});
