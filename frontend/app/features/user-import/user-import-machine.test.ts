import { createActor, waitFor } from "xstate";
import { describe, expect, it, vi } from "vitest";

import type { UserImportDraft, UserImportDraftSettings, UserImportPreview } from "./model";
import {
  provideUserImportMachine,
  selectConfirmationResult,
  selectError,
  selectMutation,
  selectReconciliationKey,
  selectUploadIssues,
  selectWorkflowState,
  type UserImportCommand,
  type UserImportMachineServices,
} from "./user-import-machine";

type LoadResult = Awaited<ReturnType<UserImportMachineServices["load"]>>;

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
  id: "018f1f4e-7b2a-7c00-8000-000000000001",
  etag: '"draft:0"',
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
  etag: '"preview:0"',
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

function deferred<T>() {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((next) => {
    resolve = next;
  });
  return { promise, resolve };
}

function command<T>(id = 1) {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((next) => {
    resolve = next;
  });
  const complete = vi.fn(resolve);
  return {
    value: { id, complete } satisfies UserImportCommand<T>,
    promise,
    complete,
  };
}

function services(load: UserImportMachineServices["load"]): UserImportMachineServices {
  return {
    load,
    upload: vi.fn().mockResolvedValue({ status: "failure" }),
    saveSettings: vi.fn().mockResolvedValue({ status: "failure" }),
    generatePreview: vi.fn().mockResolvedValue({ status: "failure" }),
    returnToMap: vi.fn().mockResolvedValue({ status: "failure" }),
    revalidate: vi.fn().mockResolvedValue({ status: "failure" }),
    confirm: vi.fn().mockResolvedValue({ status: "failure", indeterminate: false }),
    savePendingConfirmation: vi.fn(),
    clearPendingConfirmation: vi.fn(),
    createIdempotencyKey: vi.fn().mockReturnValue("00000000-0000-4000-8000-000000000021"),
  };
}

function startMachine(machineServices: UserImportMachineServices) {
  const actor = createActor(provideUserImportMachine(machineServices), {
    input: { pendingConfirmation: null },
  });
  actor.start();
  return actor;
}

describe("userImportMachine discovery", () => {
  it("discovers empty, draft, and preview workflows", async () => {
    const cases = [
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

    for (const expected of cases) {
      const actor = startMachine(
        services(vi.fn().mockResolvedValue({ status: "success", workflow: expected.workflow })),
      );
      await waitFor(actor, (snapshot) => snapshot.matches("idle"));
      expect(selectWorkflowState(actor.getSnapshot())).toEqual(expected.state);
      expect(selectReconciliationKey(actor.getSnapshot())).toBe(1);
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

    const recovered = command<boolean>(2);
    actor.send({ type: "RELOAD", command: recovered.value });
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));
    await expect(recovered.promise).resolves.toBe(true);
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({ status: "preview", preview });
    expect(selectReconciliationKey(actor.getSnapshot())).toBe(2);
    actor.stop();
  });

  it("settles a superseded reload false and ignores its late result", async () => {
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
    const current = command<boolean>(2);
    actor.send({ type: "RELOAD", command: current.value });

    await waitFor(actor, (snapshot) => snapshot.matches("idle"));
    await expect(superseded.promise).resolves.toBe(false);
    await expect(current.promise).resolves.toBe(true);
    expect(superseded.complete).toHaveBeenCalledTimes(1);
    expect(current.complete).toHaveBeenCalledTimes(1);

    late.resolve({ status: "success", workflow: { kind: "draft", draft } });
    await Promise.resolve();
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({ status: "preview", preview });
    expect(selectReconciliationKey(actor.getSnapshot())).toBe(2);
    actor.stop();
  });

  it("projects loading, mutation, error, issues, reconciliation key, and confirmation result", async () => {
    const initial = deferred<LoadResult>();
    const actor = startMachine(services(() => initial.promise));

    expect(selectWorkflowState(actor.getSnapshot())).toEqual({ status: "loading" });
    expect(selectMutation(actor.getSnapshot())).toBe("idle");
    expect(selectError(actor.getSnapshot())).toBeNull();
    expect(selectUploadIssues(actor.getSnapshot())).toEqual([]);
    expect(selectReconciliationKey(actor.getSnapshot())).toBe(0);
    expect(selectConfirmationResult(actor.getSnapshot())).toBeNull();

    initial.resolve({ status: "failure" });
    await waitFor(actor, (snapshot) => snapshot.matches("error"));
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({ status: "error", workflow: null });
    expect(selectError(actor.getSnapshot())).toBe("failure");
    actor.stop();
  });
});
