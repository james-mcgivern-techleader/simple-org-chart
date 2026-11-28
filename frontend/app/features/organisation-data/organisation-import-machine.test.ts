import { createActor, waitFor } from "xstate";
import { describe, expect, it, vi } from "vitest";

import { draft, preview } from "./fixtures";
import {
  provideOrganisationImportMachine,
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
  };
}

function startMachine(machineServices: OrganisationImportMachineServices) {
  const actor = createActor(provideOrganisationImportMachine(machineServices), {
    input: { pendingConfirmation: machineServices.loadPendingConfirmation() },
  });
  actor.start();
  return actor;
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
