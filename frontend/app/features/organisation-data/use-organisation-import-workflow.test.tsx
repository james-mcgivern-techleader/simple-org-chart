import { act, renderHook, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import type { ApiRequest } from "../../auth/session";
import { decision, draft, preview, previewId } from "./fixtures";

const { request } = vi.hoisted(() => ({ request: vi.fn<ApiRequest>() }));
vi.mock("../../auth/session-context", () => ({ useSession: () => ({ request }) }));
vi.mock("./api", () => ({
  loadOrganisationImportWorkflow: vi.fn(),
  createOrganisationImportDraft: vi.fn(),
  updateOrganisationImportResolutions: vi.fn(),
  generateOrganisationImportPreview: vi.fn(),
  returnOrganisationPreviewToDraft: vi.fn(),
  revalidateOrganisationImportPreview: vi.fn(),
  confirmOrganisationImportPreview: vi.fn(),
}));
import * as api from "./api";
import { useOrganisationImportWorkflow } from "./use-organisation-import-workflow";

const key = "00000000-0000-4000-8000-000000000021";
function deferred<T>() {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((next) => {
    resolve = next;
  });
  return { promise, resolve };
}

describe("useOrganisationImportWorkflow", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    sessionStorage.clear();
    vi.spyOn(crypto, "randomUUID").mockReturnValue(key);
    vi.mocked(api.loadOrganisationImportWorkflow).mockResolvedValue({
      status: "success",
      workflow: { kind: "empty" },
    });
  });

  it("clears rejected-upload issues when a new upload starts and succeeds", async () => {
    vi.mocked(api.createOrganisationImportDraft).mockResolvedValueOnce({
      status: "upload-rejected",
      issues: draft.issues,
    });
    const { result } = renderHook(() => useOrganisationImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("empty"));
    await act(async () => {
      await result.current.upload(new File(["bad"], "bad.json"), "ERROR");
    });
    expect(result.current.uploadIssues).toEqual(draft.issues);
    const uploading = deferred<Awaited<ReturnType<typeof api.createOrganisationImportDraft>>>();
    vi.mocked(api.createOrganisationImportDraft).mockReturnValueOnce(uploading.promise);
    let completion!: Promise<boolean>;
    act(() => {
      completion = result.current.upload(new File(["{}"], "good.json"), "ERROR");
    });
    expect(result.current.uploadIssues).toEqual([]);
    await act(async () => {
      uploading.resolve({ status: "success", draft });
      await completion;
    });
    expect(result.current.state).toEqual({ status: "draft", draft });
    expect(result.current.uploadIssues).toEqual([]);
  });

  it("ignores a late changed-generation recovery after a newer reload", async () => {
    const late = deferred<Awaited<ReturnType<typeof api.loadOrganisationImportWorkflow>>>();
    vi.mocked(api.loadOrganisationImportWorkflow)
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } })
      .mockReturnValueOnce(late.promise)
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } });
    vi.mocked(api.generateOrganisationImportPreview).mockResolvedValue({ status: "changed" });
    const { result } = renderHook(() => useOrganisationImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("draft"));
    let generating!: ReturnType<typeof result.current.generatePreview>;
    act(() => {
      generating = result.current.generatePreview();
    });
    await waitFor(() => expect(api.loadOrganisationImportWorkflow).toHaveBeenCalledTimes(2));
    expect(result.current.mutation).toBe("generating");
    await act(async () => {
      expect(await result.current.reload()).toBe(true);
    });
    await act(async () => {
      late.resolve({ status: "success", workflow: { kind: "draft", draft } });
      await generating;
    });
    expect(result.current.state).toEqual({ status: "draft", draft });
    expect(result.current.error).toBeNull();
    expect(result.current.mutation).toBe("idle");
  });

  it("discovers the empty, draft, and preview actor session state", async () => {
    for (const workflow of [
      { kind: "empty" } as const,
      { kind: "draft", draft } as const,
      { kind: "preview", preview } as const,
    ]) {
      vi.mocked(api.loadOrganisationImportWorkflow).mockResolvedValueOnce({
        status: "success",
        workflow,
      });
      const rendered = renderHook(() => useOrganisationImportWorkflow());
      await waitFor(() => expect(rendered.result.current.state.status).toBe(workflow.kind));
      rendered.unmount();
    }
  });

  it("settles an active command once when the hook unmounts", async () => {
    vi.mocked(api.loadOrganisationImportWorkflow).mockResolvedValueOnce({
      status: "success",
      workflow: { kind: "draft", draft },
    });
    const late = deferred<Awaited<ReturnType<typeof api.generateOrganisationImportPreview>>>();
    vi.mocked(api.generateOrganisationImportPreview).mockReturnValue(late.promise);
    const { result, unmount } = renderHook(() => useOrganisationImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("draft"));

    let completion!: Promise<typeof preview | null>;
    act(() => {
      completion = result.current.generatePreview();
    });
    unmount();
    await expect(completion).resolves.toBeNull();
    late.resolve({ status: "success", preview });
    await expect(completion).resolves.toBeNull();
  });

  it("keeps the existing hook result shape while a machine actor is mutating", async () => {
    vi.mocked(api.loadOrganisationImportWorkflow).mockResolvedValueOnce({
      status: "success",
      workflow: { kind: "draft", draft },
    });
    const late = deferred<Awaited<ReturnType<typeof api.generateOrganisationImportPreview>>>();
    vi.mocked(api.generateOrganisationImportPreview).mockReturnValue(late.promise);
    const { result, unmount } = renderHook(() => useOrganisationImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("draft"));

    act(() => {
      void result.current.generatePreview();
    });
    expect(result.current.state).toEqual({ status: "draft", draft });
    expect(result.current.mutation).toBe("generating");
    unmount();
    late.resolve({ status: "success", preview });
  });

  it("applies uploads and mutations from server truth", async () => {
    vi.mocked(api.createOrganisationImportDraft).mockResolvedValue({ status: "success", draft });
    vi.mocked(api.updateOrganisationImportResolutions).mockResolvedValue({
      status: "success",
      draft: { ...draft, existingEmailStrategy: "SKIP" },
    });
    vi.mocked(api.generateOrganisationImportPreview).mockResolvedValue({
      status: "success",
      preview,
    });
    const { result } = renderHook(() => useOrganisationImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("empty"));
    await act(async () => {
      await result.current.upload(new File(["{}"], "organisation.json"), "ERROR");
    });
    await act(async () => {
      await result.current.saveResolutions("SKIP", []);
    });
    await act(async () => {
      await result.current.generatePreview();
    });
    expect(result.current.state).toEqual({ status: "preview", preview });
  });

  it("does not report an indeterminate upload as successful when rediscovery is unchanged", async () => {
    vi.mocked(api.createOrganisationImportDraft).mockResolvedValue({ status: "indeterminate" });
    const { result } = renderHook(() => useOrganisationImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("empty"));

    await act(async () => {
      expect(await result.current.upload(new File(["{}"], "organisation.json"), "ERROR")).toBe(
        false,
      );
    });
    expect(result.current.state).toEqual({ status: "empty" });
    expect(result.current.error).toBe("failure");
  });

  it("recovers an indeterminate generation only when rediscovery proves a new preview", async () => {
    const recovered = { ...preview, id: "018f1f4e-7b2a-7c00-8000-000000000003" };
    vi.mocked(api.loadOrganisationImportWorkflow)
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } })
      .mockResolvedValueOnce({
        status: "success",
        workflow: { kind: "preview", preview: recovered },
      });
    vi.mocked(api.generateOrganisationImportPreview).mockResolvedValue({ status: "indeterminate" });
    const { result } = renderHook(() => useOrganisationImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("draft"));

    await act(async () => {
      expect(await result.current.generatePreview()).toEqual(recovered);
    });
    expect(result.current.state).toEqual({ status: "preview", preview: recovered });
  });

  it("only credits a recovered resolution save when its exact requested decisions are authoritative", async () => {
    const requested = [{ ...decision, resolution: "KEEP_CURRENT" as const }];
    const concurrent = {
      ...draft,
      etag: '"organisation-draft:concurrent"',
      existingEmailStrategy: "SKIP" as const,
      teamColourDecisions: [decision],
    };
    vi.mocked(api.loadOrganisationImportWorkflow)
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } })
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft: concurrent } });
    vi.mocked(api.updateOrganisationImportResolutions).mockResolvedValue({
      status: "indeterminate",
    });
    const { result } = renderHook(() => useOrganisationImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("draft"));
    await act(async () => {
      expect(await result.current.saveResolutions("SKIP", requested)).toBe(false);
    });
    expect(result.current.state).toEqual({ status: "draft", draft: concurrent });
  });

  it("credits an indeterminate resolution save when the recovered draft has the requested decisions", async () => {
    const requested = [{ ...decision, resolution: "KEEP_CURRENT" as const }];
    const saved = {
      ...draft,
      etag: '"organisation-draft:saved"',
      existingEmailStrategy: "SKIP" as const,
      teamColourDecisions: requested,
    };
    vi.mocked(api.loadOrganisationImportWorkflow)
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } })
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft: saved } });
    vi.mocked(api.updateOrganisationImportResolutions).mockResolvedValue({
      status: "indeterminate",
    });
    const { result } = renderHook(() => useOrganisationImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("draft"));
    await act(async () => {
      expect(await result.current.saveResolutions("SKIP", requested)).toBe(true);
    });
    expect(result.current.state).toEqual({ status: "draft", draft: saved });
  });

  it("compares decision tuples exactly as an order-independent set", async () => {
    const composed = { ...decision, teamName: "e\u0301", resolution: "KEEP_CURRENT" as const };
    const precomposed = { ...decision, teamName: "é", resolution: "USE_IMPORTED" as const };
    const requested = [composed, precomposed];
    const saved = {
      ...draft,
      etag: '"organisation-draft:unicode"',
      existingEmailStrategy: "SKIP" as const,
      teamColourDecisions: [precomposed, composed],
    };
    vi.mocked(api.loadOrganisationImportWorkflow)
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } })
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft: saved } });
    vi.mocked(api.updateOrganisationImportResolutions).mockResolvedValue({
      status: "indeterminate",
    });
    const { result } = renderHook(() => useOrganisationImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("draft"));
    await act(async () => {
      expect(await result.current.saveResolutions("SKIP", requested)).toBe(true);
    });
  });

  it("never credits definitive changed mutations even when rediscovery resembles their target", async () => {
    const replacementDraft = {
      ...draft,
      id: "018f1f4e-7b2a-7c00-8000-000000000011",
      etag: '"organisation-draft:changed"',
    };
    const replacementPreview = { ...preview, id: "018f1f4e-7b2a-7c00-8000-000000000012" };
    vi.mocked(api.loadOrganisationImportWorkflow)
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "empty" } })
      .mockResolvedValueOnce({
        status: "success",
        workflow: { kind: "draft", draft: replacementDraft },
      });
    vi.mocked(api.createOrganisationImportDraft).mockResolvedValue({ status: "changed" });
    const uploaded = renderHook(() => useOrganisationImportWorkflow());
    await waitFor(() => expect(uploaded.result.current.state.status).toBe("empty"));
    await act(async () => {
      expect(
        await uploaded.result.current.upload(new File(["{}"], "organisation.json"), "ERROR"),
      ).toBe(false);
    });
    expect(uploaded.result.current.state).toEqual({ status: "draft", draft: replacementDraft });
    uploaded.unmount();

    vi.mocked(api.loadOrganisationImportWorkflow)
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } })
      .mockResolvedValueOnce({
        status: "success",
        workflow: {
          kind: "draft",
          draft: {
            ...draft,
            etag: '"organisation-draft:save-race"',
            existingEmailStrategy: "SKIP",
          },
        },
      });
    vi.mocked(api.updateOrganisationImportResolutions).mockResolvedValue({ status: "changed" });
    const saved = renderHook(() => useOrganisationImportWorkflow());
    await waitFor(() => expect(saved.result.current.state.status).toBe("draft"));
    await act(async () => {
      expect(await saved.result.current.saveResolutions("SKIP", [])).toBe(false);
    });
    saved.unmount();

    vi.mocked(api.loadOrganisationImportWorkflow)
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } })
      .mockResolvedValueOnce({
        status: "success",
        workflow: { kind: "preview", preview: replacementPreview },
      });
    vi.mocked(api.generateOrganisationImportPreview).mockResolvedValue({ status: "changed" });
    const generated = renderHook(() => useOrganisationImportWorkflow());
    await waitFor(() => expect(generated.result.current.state.status).toBe("draft"));
    await act(async () => {
      expect(await generated.result.current.generatePreview()).toBeNull();
    });
    generated.unmount();

    vi.mocked(api.loadOrganisationImportWorkflow)
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } })
      .mockResolvedValueOnce({
        status: "success",
        workflow: { kind: "draft", draft: replacementDraft },
      });
    vi.mocked(api.returnOrganisationPreviewToDraft).mockResolvedValue({ status: "changed" });
    const returned = renderHook(() => useOrganisationImportWorkflow());
    await waitFor(() => expect(returned.result.current.state.status).toBe("preview"));
    await act(async () => {
      expect(await returned.result.current.returnToDraft()).toBeNull();
    });
    expect(returned.result.current.state).toEqual({ status: "draft", draft: replacementDraft });
    returned.unmount();

    vi.mocked(api.loadOrganisationImportWorkflow)
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } })
      .mockResolvedValueOnce({
        status: "success",
        workflow: { kind: "preview", preview: replacementPreview },
      });
    vi.mocked(api.revalidateOrganisationImportPreview).mockResolvedValue({ status: "changed" });
    const revalidated = renderHook(() => useOrganisationImportWorkflow());
    await waitFor(() => expect(revalidated.result.current.state.status).toBe("preview"));
    await act(async () => {
      expect(await revalidated.result.current.revalidate()).toBeNull();
    });
    expect(revalidated.result.current.state).toEqual({
      status: "preview",
      preview: replacementPreview,
    });
  });

  it("only credits indeterminate return and revalidation when server truth is a replacement", async () => {
    const replacementDraft = { ...draft, id: "018f1f4e-7b2a-7c00-8000-000000000004" };
    const replacementPreview = { ...preview, id: "018f1f4e-7b2a-7c00-8000-000000000005" };
    vi.mocked(api.loadOrganisationImportWorkflow)
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } })
      .mockResolvedValueOnce({
        status: "success",
        workflow: { kind: "draft", draft: replacementDraft },
      });
    vi.mocked(api.returnOrganisationPreviewToDraft).mockResolvedValue({ status: "indeterminate" });
    const returned = renderHook(() => useOrganisationImportWorkflow());
    await waitFor(() => expect(returned.result.current.state.status).toBe("preview"));
    await act(async () => {
      expect(await returned.result.current.returnToDraft()).toEqual(replacementDraft);
    });
    expect(returned.result.current.state).toEqual({ status: "draft", draft: replacementDraft });
    returned.unmount();

    vi.mocked(api.loadOrganisationImportWorkflow)
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } })
      .mockResolvedValueOnce({
        status: "success",
        workflow: { kind: "preview", preview: replacementPreview },
      });
    vi.mocked(api.revalidateOrganisationImportPreview).mockResolvedValue({
      status: "indeterminate",
    });
    const revalidated = renderHook(() => useOrganisationImportWorkflow());
    await waitFor(() => expect(revalidated.result.current.state.status).toBe("preview"));
    await act(async () => {
      expect(await revalidated.result.current.revalidate()).toEqual({
        kind: "preview",
        preview: replacementPreview,
      });
    });
  });

  it("adopts but does not credit unchanged preview recovery for return or revalidation", async () => {
    vi.mocked(api.loadOrganisationImportWorkflow)
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } })
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } });
    vi.mocked(api.returnOrganisationPreviewToDraft).mockResolvedValue({ status: "indeterminate" });
    const returned = renderHook(() => useOrganisationImportWorkflow());
    await waitFor(() => expect(returned.result.current.state.status).toBe("preview"));
    await act(async () => {
      expect(await returned.result.current.returnToDraft()).toBeNull();
    });
    expect(returned.result.current.state).toEqual({ status: "preview", preview });
    returned.unmount();

    vi.mocked(api.loadOrganisationImportWorkflow)
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } })
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } });
    vi.mocked(api.revalidateOrganisationImportPreview).mockResolvedValue({
      status: "indeterminate",
    });
    const revalidated = renderHook(() => useOrganisationImportWorkflow());
    await waitFor(() => expect(revalidated.result.current.state.status).toBe("preview"));
    await act(async () => {
      expect(await revalidated.result.current.revalidate()).toBeNull();
    });
    expect(revalidated.result.current.state).toEqual({ status: "preview", preview });
  });

  it("accepts stale regeneration returning a draft or preview", async () => {
    vi.mocked(api.loadOrganisationImportWorkflow).mockResolvedValue({
      status: "success",
      workflow: { kind: "preview", preview },
    });
    vi.mocked(api.revalidateOrganisationImportPreview)
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } })
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } });
    const { result } = renderHook(() => useOrganisationImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("preview"));
    await act(async () => {
      await result.current.revalidate();
    });
    expect(result.current.state).toEqual({ status: "draft", draft });
    await act(async () => {
      await result.current.reload();
    });
    await act(async () => {
      await result.current.revalidate();
    });
    expect(result.current.state).toEqual({ status: "preview", preview });
  });

  it("retains the exact tuple after indeterminate confirmation and clears it only on success", async () => {
    vi.mocked(api.loadOrganisationImportWorkflow).mockResolvedValue({
      status: "success",
      workflow: { kind: "preview", preview },
    });
    vi.mocked(api.confirmOrganisationImportPreview)
      .mockResolvedValueOnce({ status: "failure", indeterminate: true })
      .mockResolvedValueOnce({
        status: "success",
        result: {
          previewId,
          createdPeople: 1,
          updatedPeople: 0,
          createdTeams: 0,
          recolouredTeams: 0,
          createdJobRoles: 0,
          createdPositions: 2,
          updatedPositions: 3,
          vacantPositions: 4,
          organisationRevision: 2,
        },
      });
    const { result } = renderHook(() => useOrganisationImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("preview"));
    await act(async () => {
      expect(await result.current.confirm()).toBe(false);
    });
    expect(sessionStorage.getItem("organisation-import.pending-confirmation")).not.toBeNull();
    await act(async () => {
      expect(await result.current.confirm()).toBe(true);
    });
    expect(
      vi.mocked(api.confirmOrganisationImportPreview).mock.calls.map((call) => call[3]),
    ).toEqual([key, key]);
    expect(sessionStorage.getItem("organisation-import.pending-confirmation")).toBeNull();
  });

  it("rejects confirmation without calling the API when pending storage is unavailable", async () => {
    vi.mocked(api.loadOrganisationImportWorkflow).mockResolvedValue({
      status: "success",
      workflow: { kind: "preview", preview },
    });
    const originalSetItem = Storage.prototype.setItem;
    const setItem = vi.spyOn(Storage.prototype, "setItem").mockImplementation(function (
      this: Storage,
      name,
      value,
    ) {
      if (name === "organisation-import.pending-confirmation") {
        throw new DOMException("Storage quota exceeded", "QuotaExceededError");
      }
      return Reflect.apply(originalSetItem, this, [name, value]);
    });
    const { result } = renderHook(() => useOrganisationImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("preview"));

    await act(async () => {
      expect(await result.current.confirm()).toBe(false);
    });

    expect(api.confirmOrganisationImportPreview).not.toHaveBeenCalled();
    expect(result.current.error).toBe("failure");
    setItem.mockRestore();
    await act(async () => {
      expect(await result.current.reload()).toBe(true);
    });
  });

  it("returns and retains server success when receipt storage is unavailable", async () => {
    const summary = {
      previewId,
      createdPeople: 1,
      updatedPeople: 0,
      createdTeams: 0,
      recolouredTeams: 0,
      createdJobRoles: 0,
      createdPositions: 2,
      updatedPositions: 3,
      vacantPositions: 4,
      organisationRevision: 2,
    };
    vi.mocked(api.loadOrganisationImportWorkflow)
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } })
      .mockResolvedValueOnce({ status: "failure" });
    vi.mocked(api.confirmOrganisationImportPreview).mockResolvedValue({
      status: "success",
      result: summary,
    });
    const originalSetItem = Storage.prototype.setItem;
    const setItem = vi.spyOn(Storage.prototype, "setItem").mockImplementation(function (
      this: Storage,
      name,
      value,
    ) {
      if (name === "organisation-import.confirmation-result") {
        throw new DOMException("Storage quota exceeded", "QuotaExceededError");
      }
      return Reflect.apply(originalSetItem, this, [name, value]);
    });
    const { result } = renderHook(() => useOrganisationImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("preview"));

    await act(async () => {
      expect(await result.current.confirm()).toBe(true);
    });
    await waitFor(() => expect(result.current.state.status).toBe("error"));

    expect(result.current.confirmationResult).toEqual(summary);
    expect(result.current.error).toBe("failure");
    setItem.mockRestore();
  });

  it("reconciles after success and never issues a second confirmation with a new key", async () => {
    const confirmed = { ...preview, confirmed: true, confirmable: false };
    vi.mocked(api.loadOrganisationImportWorkflow)
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } })
      .mockResolvedValueOnce({
        status: "success",
        workflow: { kind: "preview", preview: confirmed },
      });
    vi.mocked(api.confirmOrganisationImportPreview).mockResolvedValue({
      status: "success",
      result: {
        previewId,
        createdPeople: 1,
        updatedPeople: 0,
        createdTeams: 0,
        recolouredTeams: 0,
        createdJobRoles: 0,
        createdPositions: 2,
        updatedPositions: 3,
        vacantPositions: 4,
        organisationRevision: 2,
      },
    });
    const { result } = renderHook(() => useOrganisationImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("preview"));

    await act(async () => {
      expect(await result.current.confirm()).toBe(true);
    });
    expect(result.current.state).toEqual({ status: "preview", preview: confirmed });
    await expect(result.current.confirm()).resolves.toBe(false);
    expect(api.confirmOrganisationImportPreview).toHaveBeenCalledTimes(1);
  });

  it("clears a previous confirmation guard only after indeterminate upload recovery proves a new draft ID", async () => {
    const confirmed = { ...preview, confirmed: true, confirmable: false };
    const replacement = { ...draft, id: "018f1f4e-7b2a-7c00-8000-000000000006" };
    vi.mocked(api.loadOrganisationImportWorkflow)
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } })
      .mockResolvedValueOnce({
        status: "success",
        workflow: { kind: "preview", preview: confirmed },
      })
      .mockResolvedValueOnce({
        status: "success",
        workflow: { kind: "draft", draft: replacement },
      });
    vi.mocked(api.confirmOrganisationImportPreview).mockResolvedValue({
      status: "success",
      result: {
        previewId,
        createdPeople: 1,
        updatedPeople: 0,
        createdTeams: 0,
        recolouredTeams: 0,
        createdJobRoles: 0,
        createdPositions: 2,
        updatedPositions: 3,
        vacantPositions: 4,
        organisationRevision: 2,
      },
    });
    vi.mocked(api.createOrganisationImportDraft).mockResolvedValue({ status: "indeterminate" });
    const { result } = renderHook(() => useOrganisationImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("preview"));
    await act(async () => {
      await result.current.confirm();
    });
    await act(async () => {
      expect(await result.current.upload(new File(["{}"], "organisation.json"), "ERROR")).toBe(
        true,
      );
    });
    expect(result.current.confirmationResult).toBeNull();
    expect(result.current.state).toEqual({ status: "draft", draft: replacement });
  });

  it("retires an obsolete confirmation when a changed upload discovers a superseding workflow", async () => {
    const summary = {
      previewId,
      createdPeople: 1,
      updatedPeople: 0,
      createdTeams: 0,
      recolouredTeams: 0,
      createdJobRoles: 0,
      createdPositions: 2,
      updatedPositions: 3,
      vacantPositions: 4,
      organisationRevision: 2,
    };
    const confirmed = {
      ...preview,
      etag: '"organisation-preview:confirmed"',
      confirmed: true,
      confirmable: false,
    };
    const replacementDraft = { ...draft, id: "018f1f4e-7b2a-7c00-8000-000000000013" };
    const replacementPreview = { ...preview, id: "018f1f4e-7b2a-7c00-8000-000000000014" };
    const replacementSummary = {
      ...summary,
      previewId: replacementPreview.id,
      organisationRevision: 3,
    };
    vi.mocked(api.loadOrganisationImportWorkflow)
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } })
      .mockResolvedValueOnce({
        status: "success",
        workflow: { kind: "preview", preview: confirmed },
      })
      .mockResolvedValueOnce({
        status: "success",
        workflow: { kind: "preview", preview: confirmed },
      })
      .mockResolvedValueOnce({
        status: "success",
        workflow: { kind: "draft", draft: replacementDraft },
      })
      .mockResolvedValue({
        status: "success",
        workflow: {
          kind: "preview",
          preview: { ...replacementPreview, confirmed: true, confirmable: false },
        },
      });
    vi.mocked(api.confirmOrganisationImportPreview)
      .mockResolvedValueOnce({ status: "success", result: summary })
      .mockResolvedValue({ status: "success", result: replacementSummary });
    vi.mocked(api.createOrganisationImportDraft).mockResolvedValue({ status: "changed" });
    vi.mocked(api.generateOrganisationImportPreview).mockResolvedValue({
      status: "success",
      preview: replacementPreview,
    });
    const { result } = renderHook(() => useOrganisationImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("preview"));

    await act(async () => {
      expect(await result.current.confirm()).toBe(true);
    });
    expect(result.current.confirmationResult).toEqual(summary);
    await act(async () => {
      expect(await result.current.upload(new File(["{}"], "organisation.json"), "ERROR")).toBe(
        false,
      );
    });
    expect(result.current.confirmationResult).toEqual(summary);
    await expect(result.current.confirm()).resolves.toBe(false);

    await act(async () => {
      expect(await result.current.upload(new File(["{}"], "organisation.json"), "ERROR")).toBe(
        false,
      );
    });
    expect(result.current.state).toEqual({ status: "draft", draft: replacementDraft });
    expect(result.current.error).toBe("failure");
    expect(result.current.confirmationResult).toBeNull();
    await act(async () => {
      expect(await result.current.generatePreview()).toEqual(replacementPreview);
    });
    await act(async () => {
      expect(await result.current.confirm()).toBe(true);
    });
    expect(result.current.confirmationResult).toEqual(replacementSummary);
    expect(api.confirmOrganisationImportPreview).toHaveBeenLastCalledWith(
      request,
      replacementPreview.id,
      replacementPreview.etag,
      key,
    );
  });

  it("replays a persisted tuple after a reload without generating another key", async () => {
    const receipt = {
      previewId,
      createdPeople: 0,
      updatedPeople: 0,
      createdTeams: 0,
      recolouredTeams: 0,
      createdJobRoles: 0,
      createdPositions: 2,
      updatedPositions: 3,
      vacantPositions: 4,
      organisationRevision: 2,
    };
    sessionStorage.setItem(
      "organisation-import.pending-confirmation",
      JSON.stringify({ previewId, etag: preview.etag, idempotencyKey: key }),
    );
    vi.mocked(api.loadOrganisationImportWorkflow).mockResolvedValue({
      status: "success",
      workflow: {
        kind: "preview",
        preview: { ...preview, confirmed: true, confirmable: false },
      },
    });
    vi.mocked(api.confirmOrganisationImportPreview).mockResolvedValue({
      status: "success",
      result: receipt,
    });
    const { result } = renderHook(() => useOrganisationImportWorkflow());
    await waitFor(() => expect(result.current.state.status).toBe("preview"));
    await act(async () => {
      expect(await result.current.replayPendingConfirmation()).toBe(true);
    });
    expect(api.confirmOrganisationImportPreview).toHaveBeenCalledWith(
      request,
      previewId,
      preview.etag,
      key,
    );
    expect(crypto.randomUUID).not.toHaveBeenCalled();
    expect(sessionStorage.getItem("organisation-import.pending-confirmation")).toBeNull();
    expect(JSON.parse(sessionStorage.getItem("organisation-import.confirmation-result")!)).toEqual(
      receipt,
    );
  });

  it("does not invalidate deferred initial discovery before replaying a pending tuple", async () => {
    const initial = deferred<{ status: "success"; workflow: { kind: "empty" } }>();
    vi.mocked(api.loadOrganisationImportWorkflow).mockReturnValueOnce(initial.promise);
    vi.mocked(api.confirmOrganisationImportPreview).mockResolvedValue({
      status: "failure",
      indeterminate: false,
    });
    sessionStorage.setItem(
      "organisation-import.pending-confirmation",
      JSON.stringify({ previewId, etag: preview.etag, idempotencyKey: key }),
    );
    const { result } = renderHook(() => useOrganisationImportWorkflow());

    expect(result.current.state.status).toBe("loading");
    await act(async () => {
      expect(await result.current.replayPendingConfirmation()).toBe(false);
    });
    expect(api.confirmOrganisationImportPreview).not.toHaveBeenCalled();
    expect(sessionStorage.getItem("organisation-import.pending-confirmation")).not.toBeNull();

    await act(async () => initial.resolve({ status: "success", workflow: { kind: "empty" } }));
    await waitFor(() => expect(result.current.state.status).toBe("empty"));
    await act(async () => {
      expect(await result.current.replayPendingConfirmation()).toBe(false);
    });
    expect(api.confirmOrganisationImportPreview).toHaveBeenCalledWith(
      request,
      previewId,
      preview.etag,
      key,
    );
    expect(sessionStorage.getItem("organisation-import.pending-confirmation")).toBeNull();
    expect(result.current.state).toEqual({ status: "empty" });
    expect(result.current.error).toBe("failure");
    expect(crypto.randomUUID).not.toHaveBeenCalled();
  });

  it("suppresses late responses after a newer reload and after unmount", async () => {
    const late = deferred<{
      status: "success";
      workflow: { kind: "draft"; draft: typeof draft };
    }>();
    vi.mocked(api.loadOrganisationImportWorkflow)
      .mockReturnValueOnce(late.promise)
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } });
    const { result, unmount } = renderHook(() => useOrganisationImportWorkflow());
    await act(async () => {
      await result.current.reload();
    });
    late.resolve({ status: "success", workflow: { kind: "draft", draft } });
    await waitFor(() => expect(result.current.state).toEqual({ status: "preview", preview }));
    const afterUnmount = deferred<{
      status: "success";
      workflow: { kind: "draft"; draft: typeof draft };
    }>();
    vi.mocked(api.loadOrganisationImportWorkflow).mockReturnValueOnce(afterUnmount.promise);
    const second = renderHook(() => useOrganisationImportWorkflow());
    second.unmount();
    afterUnmount.resolve({ status: "success", workflow: { kind: "draft", draft } });
    unmount();
  });
});
