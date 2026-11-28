import { createActor, waitFor } from "xstate";
import { describe, expect, it, vi } from "vitest";

import { draft, preview } from "./fixtures";
import {
  provideOrganisationImportMachine,
  selectError,
  selectMutation,
  selectUploadIssues,
  selectWorkflowState,
  type OrganisationImportCommand,
  type OrganisationImportMachineServices,
} from "./organisation-import-machine";

type LoadResult = Awaited<ReturnType<OrganisationImportMachineServices["load"]>>;

function deferred<T>() {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((next) => {
    resolve = next;
  });
  return { promise, resolve };
}

function command<T>() {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((next) => {
    resolve = next;
  });
  const complete = vi.fn(resolve);
  return {
    value: { id: 1, complete } satisfies OrganisationImportCommand<T>,
    promise,
    complete,
  };
}

function services(
  load: OrganisationImportMachineServices["load"],
  overrides: Partial<OrganisationImportMachineServices> = {},
): OrganisationImportMachineServices {
  return {
    load,
    upload: vi.fn().mockResolvedValue({ status: "failure" }),
    saveResolutions: vi.fn().mockResolvedValue({ status: "failure" }),
    generatePreview: vi.fn().mockResolvedValue({ status: "failure" }),
    returnToDraft: vi.fn().mockResolvedValue({ status: "failure" }),
    revalidate: vi.fn().mockResolvedValue({ status: "failure" }),
    confirm: vi.fn().mockResolvedValue({ status: "failure", indeterminate: false }),
    loadPendingConfirmation: vi.fn().mockReturnValue(null),
    savePendingConfirmation: vi.fn(),
    clearPendingConfirmation: vi.fn(),
    loadConfirmationResult: vi.fn().mockReturnValue(null),
    saveConfirmationResult: vi.fn(),
    clearConfirmationResult: vi.fn(),
    createIdempotencyKey: vi.fn().mockReturnValue("00000000-0000-4000-8000-000000000021"),
    ...overrides,
  };
}

function startMachine(machineServices: OrganisationImportMachineServices) {
  const actor = createActor(provideOrganisationImportMachine(machineServices), {
    input: { pendingConfirmation: machineServices.loadPendingConfirmation() },
  });
  actor.start();
  return actor;
}

function upload(
  actor: ReturnType<typeof startMachine>,
  file = new File(["{}"], "organisation.json"),
  strategy = "ERROR" as const,
) {
  const next = command<boolean>();
  actor.send({ type: "UPLOAD", file, strategy, command: next.value });
  return next.promise;
}

describe("organisationImportMachine discovery", () => {
  it("discovers empty, draft, and preview server workflows", async () => {
    const workflows = [
      { workflow: { kind: "empty" } as const, state: { status: "empty" } as const },
      {
        workflow: { kind: "draft", draft } as const,
        state: { status: "draft", draft } as const,
      },
      {
        workflow: { kind: "preview", preview } as const,
        state: { status: "preview", preview } as const,
      },
    ];

    for (const expected of workflows) {
      const actor = startMachine(
        services(vi.fn().mockResolvedValue({ status: "success", workflow: expected.workflow })),
      );
      await waitFor(actor, (snapshot) => snapshot.matches("idle"));
      expect(selectWorkflowState(actor.getSnapshot())).toEqual(expected.state);
      actor.stop();
    }
  });

  it("retains the last workflow in a retryable error and reloads", async () => {
    const load = vi
      .fn<() => Promise<LoadResult>>()
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } })
      .mockResolvedValueOnce({ status: "failure" })
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } });
    const actor = startMachine(services(load));
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    const failed = command<boolean>();
    actor.send({ type: "RELOAD", command: failed.value });
    await waitFor(actor, (snapshot) => snapshot.matches("error"));
    await expect(failed.promise).resolves.toBe(false);
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({
      status: "error",
      workflow: { kind: "draft", draft },
    });

    const recovered = command<boolean>();
    actor.send({ type: "RELOAD", command: recovered.value });
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));
    await expect(recovered.promise).resolves.toBe(true);
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({ status: "preview", preview });
    actor.stop();
  });

  it("discards a superseded load result", async () => {
    const late = deferred<LoadResult>();
    const load = vi
      .fn<() => Promise<LoadResult>>()
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "empty" } })
      .mockReturnValueOnce(late.promise)
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } });
    const actor = startMachine(services(load));
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    const superseded = command<boolean>();
    actor.send({ type: "RELOAD", command: superseded.value });
    const current = command<boolean>();
    actor.send({ type: "RELOAD", command: current.value });
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));
    await expect(superseded.promise).resolves.toBe(false);
    await expect(current.promise).resolves.toBe(true);

    late.resolve({ status: "success", workflow: { kind: "draft", draft } });
    await Promise.resolve();
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({ status: "preview", preview });
    actor.stop();
  });

  it("rejects mutation commands while loading and completes them once", async () => {
    const initial = deferred<LoadResult>();
    const actor = startMachine(services(() => initial.promise));
    const upload = command<boolean>();

    actor.send({
      type: "UPLOAD",
      file: new File(["{}"], "organisation.json"),
      strategy: "ERROR",
      command: upload.value,
    });

    await expect(upload.promise).resolves.toBe(false);
    expect(upload.complete).toHaveBeenCalledTimes(1);
    initial.resolve({ status: "success", workflow: { kind: "empty" } });
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));
    expect(upload.complete).toHaveBeenCalledTimes(1);
    actor.stop();
  });
});

describe("organisationImportMachine upload", () => {
  it("adopts a successful upload and clears earlier issues", async () => {
    const uploadService = vi
      .fn<OrganisationImportMachineServices["upload"]>()
      .mockResolvedValueOnce({ status: "upload-rejected", issues: draft.issues })
      .mockResolvedValueOnce({ status: "success", draft });
    const actor = startMachine(
      services(vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "empty" } }), {
        upload: uploadService,
      }),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(upload(actor)).resolves.toBe(false);
    expect(selectUploadIssues(actor.getSnapshot())).toEqual(draft.issues);
    await expect(upload(actor)).resolves.toBe(true);

    expect(selectWorkflowState(actor.getSnapshot())).toEqual({ status: "draft", draft });
    expect(selectUploadIssues(actor.getSnapshot())).toEqual([]);
    expect(selectError(actor.getSnapshot())).toBeNull();
    actor.stop();
  });

  it("retains upload issues when the server rejects the file", async () => {
    const actor = startMachine(
      services(vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "empty" } }), {
        upload: vi.fn().mockResolvedValue({ status: "upload-rejected", issues: draft.issues }),
      }),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(upload(actor)).resolves.toBe(false);
    expect(selectError(actor.getSnapshot())).toBe("upload-rejected");
    expect(selectUploadIssues(actor.getSnapshot())).toEqual(draft.issues);
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({ status: "empty" });
    actor.stop();
  });

  it("credits only an indeterminate upload that rediscovery proves", async () => {
    const recoveredLoad = vi
      .fn<OrganisationImportMachineServices["load"]>()
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "empty" } })
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } });
    const recovered = startMachine(
      services(recoveredLoad, {
        upload: vi.fn().mockResolvedValue({ status: "indeterminate" }),
      }),
    );
    await waitFor(recovered, (snapshot) => snapshot.matches("idle"));
    await expect(upload(recovered)).resolves.toBe(true);
    expect(selectWorkflowState(recovered.getSnapshot())).toEqual({ status: "draft", draft });
    recovered.stop();

    const unchangedLoad = vi
      .fn<OrganisationImportMachineServices["load"]>()
      .mockResolvedValue({ status: "success", workflow: { kind: "draft", draft } });
    const unchanged = startMachine(
      services(unchangedLoad, {
        upload: vi.fn().mockResolvedValue({ status: "indeterminate" }),
      }),
    );
    await waitFor(unchanged, (snapshot) => snapshot.matches("idle"));
    await expect(upload(unchanged)).resolves.toBe(false);
    expect(selectError(unchanged.getSnapshot())).toBe("failure");
    unchanged.stop();
  });

  it("never credits a changed upload even when rediscovery finds a new draft", async () => {
    const replacement = { ...draft, id: "018f1f4e-7b2a-7c00-8000-000000000099" };
    const load = vi
      .fn<OrganisationImportMachineServices["load"]>()
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "empty" } })
      .mockResolvedValueOnce({
        status: "success",
        workflow: { kind: "draft", draft: replacement },
      });
    const actor = startMachine(
      services(load, { upload: vi.fn().mockResolvedValue({ status: "changed" }) }),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(upload(actor)).resolves.toBe(false);
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({
      status: "draft",
      draft: replacement,
    });
    expect(selectError(actor.getSnapshot())).toBe("failure");
    actor.stop();
  });

  it("blocks a second mutation and non-confirmation work with a pending tuple", async () => {
    const pendingUpload =
      deferred<Awaited<ReturnType<OrganisationImportMachineServices["upload"]>>>();
    const uploadService = vi.fn(() => pendingUpload.promise);
    const active = startMachine(
      services(vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "empty" } }), {
        upload: uploadService,
      }),
    );
    await waitFor(active, (snapshot) => snapshot.matches("idle"));

    const first = upload(active);
    await waitFor(active, (snapshot) => snapshot.matches("uploading"));
    await expect(upload(active)).resolves.toBe(false);
    expect(uploadService).toHaveBeenCalledTimes(1);
    expect(selectMutation(active.getSnapshot())).toBe("uploading");
    pendingUpload.resolve({ status: "success", draft });
    await expect(first).resolves.toBe(true);
    active.stop();

    const blockedService = vi.fn().mockResolvedValue({ status: "success", draft });
    const blocked = startMachine(
      services(
        vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "preview", preview } }),
        {
          upload: blockedService,
          loadPendingConfirmation: vi.fn().mockReturnValue({
            previewId: preview.id,
            etag: preview.etag,
            idempotencyKey: "00000000-0000-4000-8000-000000000021",
          }),
        },
      ),
    );
    await waitFor(blocked, (snapshot) => snapshot.matches("idle"));
    await expect(upload(blocked)).resolves.toBe(false);
    expect(blockedService).not.toHaveBeenCalled();
    blocked.stop();
  });
});
