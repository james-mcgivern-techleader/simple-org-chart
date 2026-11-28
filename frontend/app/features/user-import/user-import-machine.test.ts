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

const uploadIssue = {
  code: "MALFORMED_CSV" as const,
  field: null,
  message: "The CSV is malformed.",
  phase: "FILE" as const,
  recordNumber: null,
  sourceColumn: null,
  sourceHeader: null,
};

const idempotencyKey = "00000000-0000-4000-8000-000000000021";
const pendingConfirmation = {
  previewId: preview.id,
  etag: preview.etag,
  idempotencyKey,
};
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

function services(
  load: UserImportMachineServices["load"],
  overrides: Partial<UserImportMachineServices> = {},
): UserImportMachineServices {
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
    ...overrides,
  };
}

function startMachine(
  machineServices: UserImportMachineServices,
  pending: typeof pendingConfirmation | null = null,
) {
  const actor = createActor(provideUserImportMachine(machineServices), {
    input: { pendingConfirmation: pending },
  });
  actor.start();
  return actor;
}

function settingsWith(existingEmailStrategy: "ERROR" | "SKIP" | "REPLACE") {
  return { ...settings, existingEmailStrategy };
}

function saveSettings(
  actor: ReturnType<typeof startMachine>,
  value: UserImportDraftSettings,
  id = 1,
) {
  const next = command<boolean>(id);
  actor.send({ type: "SAVE_SETTINGS", settings: value, command: next.value });
  return next;
}

function flushSettings(actor: ReturnType<typeof startMachine>, id = 1) {
  const next = command<boolean>(id);
  actor.send({ type: "FLUSH_SETTINGS", command: next.value });
  return next;
}

function upload(actor: ReturnType<typeof startMachine>, id = 1) {
  const next = command<boolean>(id);
  actor.send({
    type: "UPLOAD",
    file: new File(["Name\nAda"], "users.csv"),
    firstRow: "HEADER",
    command: next.value,
  });
  return next;
}

function generatePreview(actor: ReturnType<typeof startMachine>, id = 1) {
  const next = command<UserImportPreview | null>(id);
  actor.send({ type: "GENERATE_PREVIEW", command: next.value });
  return next;
}

function returnToMap(actor: ReturnType<typeof startMachine>, id = 1) {
  const next = command<boolean>(id);
  actor.send({ type: "RETURN_TO_MAP", command: next.value });
  return next;
}

function revalidate(actor: ReturnType<typeof startMachine>, id = 1) {
  const next = command<UserImportPreview | null>(id);
  actor.send({ type: "REVALIDATE", command: next.value });
  return next;
}

function confirm(actor: ReturnType<typeof startMachine>, id = 1) {
  const next = command<boolean>(id);
  actor.send({ type: "CONFIRM", command: next.value });
  return next;
}

function replayConfirmation(actor: ReturnType<typeof startMachine>, id = 1) {
  const next = command<boolean>(id);
  actor.send({ type: "REPLAY_PENDING_CONFIRMATION", command: next.value });
  return next;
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

describe("userImportMachine settings", () => {
  it("saves settings against the current draft and adopts the returned ETag", async () => {
    const nextSettings = settingsWith("SKIP");
    const saved = { ...draft, etag: '"draft:1"', settings: nextSettings };
    const save = vi.fn().mockResolvedValue({ status: "success", draft: saved });
    const actor = startMachine(
      services(
        vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "draft", draft } }),
        { saveSettings: save },
      ),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    const request = saveSettings(actor, nextSettings);
    await expect(request.promise).resolves.toBe(true);
    expect(save).toHaveBeenCalledWith(draft, nextSettings);
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({ status: "draft", draft: saved });
    expect(request.complete).toHaveBeenCalledTimes(1);
    actor.stop();
  });

  it("coalesces in-flight edits to the latest settings and settles every batch waiter true", async () => {
    const firstResult = deferred<Awaited<ReturnType<UserImportMachineServices["saveSettings"]>>>();
    const firstSettings = settingsWith("SKIP");
    const latestSettings = settingsWith("REPLACE");
    const firstSaved = { ...draft, etag: '"draft:1"', settings: firstSettings };
    const latestSaved = { ...draft, etag: '"draft:2"', settings: latestSettings };
    const save = vi
      .fn<UserImportMachineServices["saveSettings"]>()
      .mockReturnValueOnce(firstResult.promise)
      .mockResolvedValueOnce({ status: "success", draft: latestSaved });
    const actor = startMachine(
      services(
        vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "draft", draft } }),
        { saveSettings: save },
      ),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    const first = saveSettings(actor, firstSettings, 1);
    await waitFor(actor, (snapshot) => snapshot.matches("savingSettings"));
    const intermediate = saveSettings(actor, settingsWith("ERROR"), 2);
    const latest = saveSettings(actor, latestSettings, 3);
    const flush = flushSettings(actor, 4);

    firstResult.resolve({ status: "success", draft: firstSaved });
    await expect(first.promise).resolves.toBe(true);
    await expect(intermediate.promise).resolves.toBe(true);
    await expect(latest.promise).resolves.toBe(true);
    await expect(flush.promise).resolves.toBe(true);

    expect(save).toHaveBeenCalledTimes(2);
    expect(save).toHaveBeenNthCalledWith(1, draft, firstSettings);
    expect(save).toHaveBeenNthCalledWith(2, firstSaved, latestSettings);
    for (const request of [first, intermediate, latest, flush]) {
      expect(request.complete).toHaveBeenCalledTimes(1);
    }
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({
      status: "draft",
      draft: latestSaved,
    });
    actor.stop();
  });

  it("flush joins an active batch and resolves immediately when no batch exists", async () => {
    const pending = deferred<Awaited<ReturnType<UserImportMachineServices["saveSettings"]>>>();
    const save = vi.fn(() => pending.promise);
    const actor = startMachine(
      services(
        vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "draft", draft } }),
        { saveSettings: save },
      ),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    const immediate = flushSettings(actor);
    await expect(immediate.promise).resolves.toBe(true);
    const saved = saveSettings(actor, settingsWith("SKIP"), 2);
    await waitFor(actor, (snapshot) => snapshot.matches("savingSettings"));
    const joined = flushSettings(actor, 3);
    expect(joined.complete).not.toHaveBeenCalled();

    pending.resolve({
      status: "success",
      draft: { ...draft, etag: '"draft:1"', settings: settingsWith("SKIP") },
    });
    await expect(saved.promise).resolves.toBe(true);
    await expect(joined.promise).resolves.toBe(true);
    expect(immediate.complete).toHaveBeenCalledTimes(1);
    expect(joined.complete).toHaveBeenCalledTimes(1);
    actor.stop();
  });

  it("rejects settings outside an idle or saving draft without calling the API", async () => {
    const save = vi.fn().mockResolvedValue({ status: "success", draft });
    const empty = startMachine(
      services(vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "empty" } }), {
        saveSettings: save,
      }),
    );
    await waitFor(empty, (snapshot) => snapshot.matches("idle"));
    await expect(saveSettings(empty, settings).promise).resolves.toBe(false);
    empty.stop();

    const previewActor = startMachine(
      services(
        vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "preview", preview } }),
        { saveSettings: save },
      ),
    );
    await waitFor(previewActor, (snapshot) => snapshot.matches("idle"));
    await expect(saveSettings(previewActor, settings).promise).resolves.toBe(false);
    expect(save).not.toHaveBeenCalled();
    previewActor.stop();
  });

  it("credits indeterminate save only for the same draft with a different ETag", async () => {
    const recovered = { ...draft, etag: '"draft:1"', settings: settingsWith("SKIP") };
    const recoveredLoad = vi
      .fn<UserImportMachineServices["load"]>()
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } })
      .mockResolvedValueOnce({
        status: "success",
        workflow: { kind: "draft", draft: recovered },
      });
    const recoveredActor = startMachine(
      services(recoveredLoad, {
        saveSettings: vi.fn().mockResolvedValue({ status: "indeterminate" }),
      }),
    );
    await waitFor(recoveredActor, (snapshot) => snapshot.matches("idle"));
    await expect(saveSettings(recoveredActor, settingsWith("SKIP")).promise).resolves.toBe(true);
    expect(selectWorkflowState(recoveredActor.getSnapshot())).toEqual({
      status: "draft",
      draft: recovered,
    });
    expect(selectReconciliationKey(recoveredActor.getSnapshot())).toBe(2);
    recoveredActor.stop();

    const different = { ...draft, id: "018f1f4e-7b2a-7c00-8000-000000000099", etag: '"draft:1"' };
    const differentLoad = vi
      .fn<UserImportMachineServices["load"]>()
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } })
      .mockResolvedValueOnce({
        status: "success",
        workflow: { kind: "draft", draft: different },
      });
    const differentActor = startMachine(
      services(differentLoad, {
        saveSettings: vi.fn().mockResolvedValue({ status: "indeterminate" }),
      }),
    );
    await waitFor(differentActor, (snapshot) => snapshot.matches("idle"));
    await expect(saveSettings(differentActor, settingsWith("SKIP")).promise).resolves.toBe(false);
    differentActor.stop();
  });

  it("keeps settings barriers open while a save reconciliation is proven", async () => {
    const discovery = deferred<LoadResult>();
    const recovered = { ...draft, etag: '"draft:1"', settings: settingsWith("SKIP") };
    const latestSaved = {
      ...recovered,
      etag: '"draft:2"',
      settings: settingsWith("REPLACE"),
    };
    const load = vi
      .fn<UserImportMachineServices["load"]>()
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } })
      .mockReturnValueOnce(discovery.promise);
    const save = vi
      .fn<UserImportMachineServices["saveSettings"]>()
      .mockResolvedValueOnce({ status: "indeterminate" })
      .mockResolvedValueOnce({ status: "success", draft: latestSaved });
    const generate = vi
      .fn<UserImportMachineServices["generatePreview"]>()
      .mockResolvedValue({ status: "success", preview });
    const uploadService = vi.fn<UserImportMachineServices["upload"]>();
    const actor = startMachine(
      services(load, { saveSettings: save, generatePreview: generate, upload: uploadService }),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    const active = saveSettings(actor, settingsWith("SKIP"), 1);
    await waitFor(actor, (snapshot) => snapshot.matches("reconcilingSettings"));
    const queued = saveSettings(actor, settingsWith("REPLACE"), 2);
    const flush = flushSettings(actor, 3);
    const generation = generatePreview(actor, 4);
    const rejectedUpload = upload(actor, 5);

    expect(queued.complete).not.toHaveBeenCalled();
    expect(flush.complete).not.toHaveBeenCalled();
    expect(generation.complete).not.toHaveBeenCalled();
    await expect(rejectedUpload.promise).resolves.toBe(false);
    discovery.resolve({ status: "success", workflow: { kind: "draft", draft: recovered } });

    await expect(active.promise).resolves.toBe(true);
    await expect(queued.promise).resolves.toBe(true);
    await expect(flush.promise).resolves.toBe(true);
    await expect(generation.promise).resolves.toEqual(preview);
    expect(save).toHaveBeenCalledTimes(2);
    expect(save).toHaveBeenNthCalledWith(2, recovered, settingsWith("REPLACE"));
    expect(generate).toHaveBeenCalledWith(latestSaved);
    expect(uploadService).not.toHaveBeenCalled();
    for (const request of [active, queued, flush, generation, rejectedUpload]) {
      expect(request.complete).toHaveBeenCalledTimes(1);
    }
    actor.stop();
  });

  it("fails commands joined during an unproven settings reconciliation", async () => {
    const discovery = deferred<LoadResult>();
    const load = vi
      .fn<UserImportMachineServices["load"]>()
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } })
      .mockReturnValueOnce(discovery.promise);
    const save = vi
      .fn<UserImportMachineServices["saveSettings"]>()
      .mockResolvedValue({ status: "indeterminate" });
    const uploadService = vi.fn<UserImportMachineServices["upload"]>();
    const actor = startMachine(services(load, { saveSettings: save, upload: uploadService }));
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    const active = saveSettings(actor, settingsWith("SKIP"), 1);
    await waitFor(actor, (snapshot) => snapshot.matches("reconcilingSettings"));
    const queued = saveSettings(actor, settingsWith("REPLACE"), 2);
    const flush = flushSettings(actor, 3);
    const queuedUpload = upload(actor, 4);
    expect(queued.complete).not.toHaveBeenCalled();
    expect(flush.complete).not.toHaveBeenCalled();
    expect(queuedUpload.complete).not.toHaveBeenCalled();

    discovery.resolve({ status: "success", workflow: { kind: "draft", draft } });
    await expect(active.promise).resolves.toBe(false);
    await expect(queued.promise).resolves.toBe(false);
    await expect(flush.promise).resolves.toBe(false);
    await expect(queuedUpload.promise).resolves.toBe(false);
    expect(save).toHaveBeenCalledTimes(1);
    expect(uploadService).not.toHaveBeenCalled();
    for (const request of [active, queued, flush, queuedUpload]) {
      expect(request.complete).toHaveBeenCalledTimes(1);
    }
    actor.stop();
  });

  it("fails commands joined during a changed settings reconciliation", async () => {
    const discovery = deferred<LoadResult>();
    const replacement = { ...draft, etag: '"draft:server"', settings: settingsWith("ERROR") };
    const load = vi
      .fn<UserImportMachineServices["load"]>()
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } })
      .mockReturnValueOnce(discovery.promise);
    const save = vi
      .fn<UserImportMachineServices["saveSettings"]>()
      .mockResolvedValue({ status: "changed" });
    const generate = vi.fn<UserImportMachineServices["generatePreview"]>();
    const actor = startMachine(services(load, { saveSettings: save, generatePreview: generate }));
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    const active = saveSettings(actor, settingsWith("SKIP"), 1);
    await waitFor(actor, (snapshot) => snapshot.matches("reconcilingSettings"));
    const queued = saveSettings(actor, settingsWith("REPLACE"), 2);
    const flush = flushSettings(actor, 3);
    const generation = generatePreview(actor, 4);
    expect(queued.complete).not.toHaveBeenCalled();
    expect(flush.complete).not.toHaveBeenCalled();
    expect(generation.complete).not.toHaveBeenCalled();

    discovery.resolve({ status: "success", workflow: { kind: "draft", draft: replacement } });
    await expect(active.promise).resolves.toBe(false);
    await expect(queued.promise).resolves.toBe(false);
    await expect(flush.promise).resolves.toBe(false);
    await expect(generation.promise).resolves.toBeNull();
    expect(save).toHaveBeenCalledTimes(1);
    expect(generate).not.toHaveBeenCalled();
    for (const request of [active, queued, flush, generation]) {
      expect(request.complete).toHaveBeenCalledTimes(1);
    }
    actor.stop();
  });

  it("reload settles commands joined during settings reconciliation and ignores late discovery", async () => {
    const discovery = deferred<LoadResult>();
    const load = vi
      .fn<UserImportMachineServices["load"]>()
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } })
      .mockReturnValueOnce(discovery.promise)
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } });
    const actor = startMachine(
      services(load, {
        saveSettings: vi.fn().mockResolvedValue({ status: "indeterminate" }),
      }),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    const active = saveSettings(actor, settingsWith("SKIP"), 1);
    await waitFor(actor, (snapshot) => snapshot.matches("reconcilingSettings"));
    const queued = saveSettings(actor, settingsWith("REPLACE"), 2);
    const flush = flushSettings(actor, 3);
    const queuedUpload = upload(actor, 4);
    expect(queued.complete).not.toHaveBeenCalled();
    expect(flush.complete).not.toHaveBeenCalled();
    expect(queuedUpload.complete).not.toHaveBeenCalled();
    const reload = command<boolean>(5);
    actor.send({ type: "RELOAD", command: reload.value });

    await expect(active.promise).resolves.toBe(false);
    await expect(queued.promise).resolves.toBe(false);
    await expect(flush.promise).resolves.toBe(false);
    await expect(queuedUpload.promise).resolves.toBe(false);
    await expect(reload.promise).resolves.toBe(true);
    discovery.resolve({
      status: "success",
      workflow: {
        kind: "draft",
        draft: { ...draft, etag: '"draft:late"', settings: settingsWith("SKIP") },
      },
    });
    await Promise.resolve();

    for (const request of [active, queued, flush, queuedUpload, reload]) {
      expect(request.complete).toHaveBeenCalledTimes(1);
    }
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({ status: "preview", preview });
    actor.stop();
  });

  it("adopts definitive changed save truth but fails the batch and discards queued settings", async () => {
    const mutation = deferred<Awaited<ReturnType<UserImportMachineServices["saveSettings"]>>>();
    const replacement = { ...draft, etag: '"draft:server"', settings: settingsWith("ERROR") };
    const load = vi
      .fn<UserImportMachineServices["load"]>()
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } })
      .mockResolvedValueOnce({
        status: "success",
        workflow: { kind: "draft", draft: replacement },
      });
    const save = vi.fn(() => mutation.promise);
    const actor = startMachine(services(load, { saveSettings: save }));
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    const active = saveSettings(actor, settingsWith("SKIP"), 1);
    await waitFor(actor, (snapshot) => snapshot.matches("savingSettings"));
    const queued = saveSettings(actor, settingsWith("REPLACE"), 2);
    const flush = flushSettings(actor, 3);
    mutation.resolve({ status: "changed" });

    await expect(active.promise).resolves.toBe(false);
    await expect(queued.promise).resolves.toBe(false);
    await expect(flush.promise).resolves.toBe(false);
    expect(save).toHaveBeenCalledTimes(1);
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({
      status: "draft",
      draft: replacement,
    });
    expect(selectError(actor.getSnapshot())).toBe("failure");
    actor.stop();
  });

  it("fails the batch when rediscovery cannot prove the attempted save", async () => {
    const load = vi
      .fn<UserImportMachineServices["load"]>()
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } })
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } });
    const actor = startMachine(
      services(load, {
        saveSettings: vi.fn().mockResolvedValue({ status: "indeterminate" }),
      }),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(saveSettings(actor, settingsWith("SKIP")).promise).resolves.toBe(false);
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({ status: "draft", draft });
    expect(selectError(actor.getSnapshot())).toBe("failure");
    actor.stop();
  });

  it("reload settles active, queued, and flush ports once and suppresses late save results", async () => {
    const mutation = deferred<Awaited<ReturnType<UserImportMachineServices["saveSettings"]>>>();
    const load = vi
      .fn<UserImportMachineServices["load"]>()
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } })
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } });
    const actor = startMachine(services(load, { saveSettings: vi.fn(() => mutation.promise) }));
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    const active = saveSettings(actor, settingsWith("SKIP"), 1);
    await waitFor(actor, (snapshot) => snapshot.matches("savingSettings"));
    const queued = saveSettings(actor, settingsWith("REPLACE"), 2);
    const flush = flushSettings(actor, 3);
    const reload = command<boolean>(4);
    actor.send({ type: "RELOAD", command: reload.value });

    await expect(active.promise).resolves.toBe(false);
    await expect(queued.promise).resolves.toBe(false);
    await expect(flush.promise).resolves.toBe(false);
    await expect(reload.promise).resolves.toBe(true);
    mutation.resolve({
      status: "success",
      draft: { ...draft, etag: '"draft:late"', settings: settingsWith("SKIP") },
    });
    await Promise.resolve();

    for (const request of [active, queued, flush, reload]) {
      expect(request.complete).toHaveBeenCalledTimes(1);
    }
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({ status: "preview", preview });
    actor.stop();
  });
});

describe("userImportMachine upload", () => {
  it("uploads into an authoritative draft and clears upload issues and obsolete confirmation result", async () => {
    const uploadService = vi
      .fn<UserImportMachineServices["upload"]>()
      .mockResolvedValueOnce({ status: "upload-rejected", issues: [uploadIssue] })
      .mockResolvedValueOnce({ status: "success", draft });
    const actor = startMachine(
      services(vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "empty" } }), {
        upload: uploadService,
      }),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(upload(actor).promise).resolves.toBe(false);
    expect(selectUploadIssues(actor.getSnapshot())).toEqual([uploadIssue]);
    await expect(upload(actor, 2).promise).resolves.toBe(true);

    expect(selectWorkflowState(actor.getSnapshot())).toEqual({ status: "draft", draft });
    expect(selectUploadIssues(actor.getSnapshot())).toEqual([]);
    expect(selectConfirmationResult(actor.getSnapshot())).toBeNull();
    expect(selectError(actor.getSnapshot())).toBeNull();
    actor.stop();
  });

  it("retains upload rejection issues and exposes upload-rejected", async () => {
    const actor = startMachine(
      services(vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "empty" } }), {
        upload: vi.fn().mockResolvedValue({ status: "upload-rejected", issues: [uploadIssue] }),
      }),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(upload(actor).promise).resolves.toBe(false);
    expect(selectUploadIssues(actor.getSnapshot())).toEqual([uploadIssue]);
    expect(selectError(actor.getSnapshot())).toBe("upload-rejected");
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({ status: "empty" });
    actor.stop();
  });

  it("credits indeterminate upload only when workflow identity differs from the origin", async () => {
    const recoveredLoad = vi
      .fn<UserImportMachineServices["load"]>()
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "empty" } })
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } });
    const recovered = startMachine(
      services(recoveredLoad, {
        upload: vi.fn().mockResolvedValue({ status: "indeterminate" }),
      }),
    );
    await waitFor(recovered, (snapshot) => snapshot.matches("idle"));
    await expect(upload(recovered).promise).resolves.toBe(true);
    expect(selectWorkflowState(recovered.getSnapshot())).toEqual({ status: "draft", draft });
    recovered.stop();

    const unchangedLoad = vi
      .fn<UserImportMachineServices["load"]>()
      .mockResolvedValue({ status: "success", workflow: { kind: "draft", draft } });
    const unchanged = startMachine(
      services(unchangedLoad, {
        upload: vi.fn().mockResolvedValue({ status: "indeterminate" }),
      }),
    );
    await waitFor(unchanged, (snapshot) => snapshot.matches("idle"));
    await expect(upload(unchanged).promise).resolves.toBe(false);
    expect(selectError(unchanged.getSnapshot())).toBe("failure");
    unchanged.stop();
  });

  it("adopts definitive changed upload truth without crediting the command", async () => {
    const replacement = { ...draft, id: "018f1f4e-7b2a-7c00-8000-000000000099" };
    const load = vi
      .fn<UserImportMachineServices["load"]>()
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "empty" } })
      .mockResolvedValueOnce({
        status: "success",
        workflow: { kind: "draft", draft: replacement },
      });
    const actor = startMachine(
      services(load, { upload: vi.fn().mockResolvedValue({ status: "changed" }) }),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(upload(actor).promise).resolves.toBe(false);
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({
      status: "draft",
      draft: replacement,
    });
    expect(selectError(actor.getSnapshot())).toBe("failure");
    actor.stop();
  });

  it("coalesces a burst of edits and starts only the first flush-gated follow-up", async () => {
    const firstSave = deferred<Awaited<ReturnType<UserImportMachineServices["saveSettings"]>>>();
    const latestSave = deferred<Awaited<ReturnType<UserImportMachineServices["saveSettings"]>>>();
    const uploadResult = deferred<Awaited<ReturnType<UserImportMachineServices["upload"]>>>();
    const firstSettings = settingsWith("SKIP");
    const latestSettings = settingsWith("REPLACE");
    const firstSaved = { ...draft, etag: '"draft:1"', settings: firstSettings };
    const latestSaved = { ...draft, etag: '"draft:2"', settings: latestSettings };
    const uploaded = { ...draft, id: "018f1f4e-7b2a-7c00-8000-000000000099" };
    const save = vi
      .fn<UserImportMachineServices["saveSettings"]>()
      .mockReturnValueOnce(firstSave.promise)
      .mockReturnValueOnce(latestSave.promise);
    const uploadService = vi.fn(() => uploadResult.promise);
    const generationService = vi.fn().mockResolvedValue({ status: "success", preview });
    const actor = startMachine(
      services(
        vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "draft", draft } }),
        {
          saveSettings: save,
          upload: uploadService,
          generatePreview: generationService,
        },
      ),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    const first = saveSettings(actor, firstSettings, 1);
    await waitFor(actor, (snapshot) => snapshot.matches("savingSettings"));
    const intermediate = saveSettings(actor, settingsWith("ERROR"), 2);
    const latest = saveSettings(actor, latestSettings, 3);
    const queuedUpload = upload(actor, 4);
    const rejectedGeneration = generatePreview(actor, 5);

    await expect(rejectedGeneration.promise).resolves.toBeNull();
    expect(generationService).not.toHaveBeenCalled();
    expect(uploadService).not.toHaveBeenCalled();
    firstSave.resolve({ status: "success", draft: firstSaved });
    await waitFor(actor, () => save.mock.calls.length === 2);
    expect(save).toHaveBeenNthCalledWith(2, firstSaved, latestSettings);
    expect(uploadService).not.toHaveBeenCalled();
    latestSave.resolve({ status: "success", draft: latestSaved });
    await waitFor(actor, (snapshot) => snapshot.matches("uploading"));
    expect(uploadService).toHaveBeenCalledTimes(1);
    uploadResult.resolve({ status: "success", draft: uploaded });

    for (const request of [first, intermediate, latest]) {
      await expect(request.promise).resolves.toBe(true);
    }
    await expect(queuedUpload.promise).resolves.toBe(true);
    for (const request of [first, intermediate, latest, queuedUpload, rejectedGeneration]) {
      expect(request.complete).toHaveBeenCalledTimes(1);
    }
    expect(save).toHaveBeenCalledTimes(2);
    actor.stop();
  });

  it("queues one upload behind a settings batch and keeps mutation saving until upload starts", async () => {
    const saveResult = deferred<Awaited<ReturnType<UserImportMachineServices["saveSettings"]>>>();
    const uploadResult = deferred<Awaited<ReturnType<UserImportMachineServices["upload"]>>>();
    const uploadService = vi.fn(() => uploadResult.promise);
    const actor = startMachine(
      services(
        vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "draft", draft } }),
        {
          saveSettings: vi.fn(() => saveResult.promise),
          upload: uploadService,
        },
      ),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    const saved = saveSettings(actor, settingsWith("SKIP"));
    await waitFor(actor, (snapshot) => snapshot.matches("savingSettings"));
    const queuedUpload = upload(actor, 2);
    expect(selectMutation(actor.getSnapshot())).toBe("saving");
    expect(uploadService).not.toHaveBeenCalled();

    saveResult.resolve({
      status: "success",
      draft: { ...draft, etag: '"draft:1"', settings: settingsWith("SKIP") },
    });
    await waitFor(actor, (snapshot) => snapshot.matches("uploading"));
    expect(selectMutation(actor.getSnapshot())).toBe("uploading");
    await expect(saved.promise).resolves.toBe(true);
    uploadResult.resolve({ status: "success", draft });
    await expect(queuedUpload.promise).resolves.toBe(true);
    actor.stop();
  });

  it("does not invoke queued upload when its settings batch fails", async () => {
    const saveResult = deferred<Awaited<ReturnType<UserImportMachineServices["saveSettings"]>>>();
    const uploadService = vi.fn().mockResolvedValue({ status: "success", draft });
    const actor = startMachine(
      services(
        vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "draft", draft } }),
        {
          saveSettings: vi.fn(() => saveResult.promise),
          upload: uploadService,
        },
      ),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    const saved = saveSettings(actor, settingsWith("SKIP"));
    await waitFor(actor, (snapshot) => snapshot.matches("savingSettings"));
    const queuedUpload = upload(actor, 2);
    saveResult.resolve({ status: "failure" });

    await expect(saved.promise).resolves.toBe(false);
    await expect(queuedUpload.promise).resolves.toBe(false);
    expect(uploadService).not.toHaveBeenCalled();
    actor.stop();
  });

  it("rejects a second flush-gated command while upload already waits", async () => {
    const saveResult = deferred<Awaited<ReturnType<UserImportMachineServices["saveSettings"]>>>();
    const actor = startMachine(
      services(
        vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "draft", draft } }),
        { saveSettings: vi.fn(() => saveResult.promise) },
      ),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    saveSettings(actor, settingsWith("SKIP"));
    await waitFor(actor, (snapshot) => snapshot.matches("savingSettings"));
    const first = upload(actor, 2);
    const second = upload(actor, 3);

    expect(first.complete).not.toHaveBeenCalled();
    await expect(second.promise).resolves.toBe(false);
    expect(second.complete).toHaveBeenCalledTimes(1);
    saveResult.resolve({ status: "failure" });
    await expect(first.promise).resolves.toBe(false);
    actor.stop();
  });

  it("settles a queued upload once when reload supersedes the save batch", async () => {
    const saveResult = deferred<Awaited<ReturnType<UserImportMachineServices["saveSettings"]>>>();
    const load = vi
      .fn<UserImportMachineServices["load"]>()
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } })
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } });
    const uploadService = vi.fn().mockResolvedValue({ status: "success", draft });
    const actor = startMachine(
      services(load, {
        saveSettings: vi.fn(() => saveResult.promise),
        upload: uploadService,
      }),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    const saved = saveSettings(actor, settingsWith("SKIP"));
    await waitFor(actor, (snapshot) => snapshot.matches("savingSettings"));
    const queuedUpload = upload(actor, 2);
    const reload = command<boolean>(3);
    actor.send({ type: "RELOAD", command: reload.value });

    await expect(saved.promise).resolves.toBe(false);
    await expect(queuedUpload.promise).resolves.toBe(false);
    await expect(reload.promise).resolves.toBe(true);
    saveResult.resolve({ status: "success", draft });
    await Promise.resolve();
    expect(uploadService).not.toHaveBeenCalled();
    expect(queuedUpload.complete).toHaveBeenCalledTimes(1);
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({ status: "preview", preview });
    actor.stop();
  });
});

describe("userImportMachine preview transitions", () => {
  it("generates and returns an authoritative preview after draining settings", async () => {
    const saveResult = deferred<Awaited<ReturnType<UserImportMachineServices["saveSettings"]>>>();
    const finalDraft = { ...draft, etag: '"draft:1"', settings: settingsWith("SKIP") };
    const generate = vi.fn().mockResolvedValue({ status: "success", preview });
    const actor = startMachine(
      services(
        vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "draft", draft } }),
        {
          saveSettings: vi.fn(() => saveResult.promise),
          generatePreview: generate,
        },
      ),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    const saved = saveSettings(actor, settingsWith("SKIP"));
    await waitFor(actor, (snapshot) => snapshot.matches("savingSettings"));
    const generated = generatePreview(actor, 2);
    expect(generate).not.toHaveBeenCalled();
    saveResult.resolve({ status: "success", draft: finalDraft });

    await expect(saved.promise).resolves.toBe(true);
    await expect(generated.promise).resolves.toEqual(preview);
    expect(generate).toHaveBeenCalledWith(finalDraft);
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({ status: "preview", preview });
    actor.stop();
  });

  it("adopts a mapping-rejected draft and exposes mapping-rejected", async () => {
    const mapped = { ...draft, settings: settingsWith("REPLACE") };
    const actor = startMachine(
      services(
        vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "draft", draft } }),
        {
          generatePreview: vi.fn().mockResolvedValue({ status: "mapping-rejected", draft: mapped }),
        },
      ),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(generatePreview(actor).promise).resolves.toBeNull();
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({ status: "draft", draft: mapped });
    expect(selectError(actor.getSnapshot())).toBe("mapping-rejected");
    actor.stop();
  });

  it("returns a preview to an authoritative draft", async () => {
    const returned = { ...draft, etag: '"draft:returned"' };
    const service = vi.fn().mockResolvedValue({ status: "success", draft: returned });
    const actor = startMachine(
      services(
        vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "preview", preview } }),
        { returnToMap: service },
      ),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(returnToMap(actor).promise).resolves.toBe(true);
    expect(service).toHaveBeenCalledWith(preview);
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({ status: "draft", draft: returned });
    actor.stop();
  });

  it("revalidates to an authoritative preview", async () => {
    const refreshed = { ...preview, id: "018f1f4e-7b2a-7c00-8000-000000000099" };
    const service = vi.fn().mockResolvedValue({ status: "success", preview: refreshed });
    const actor = startMachine(
      services(
        vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "preview", preview } }),
        { revalidate: service },
      ),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(revalidate(actor).promise).resolves.toEqual(refreshed);
    expect(service).toHaveBeenCalledWith(preview);
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({
      status: "preview",
      preview: refreshed,
    });
    actor.stop();
  });

  it("credits indeterminate generation only when a preview exists", async () => {
    const recoveredLoad = vi
      .fn<UserImportMachineServices["load"]>()
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } })
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } });
    const recovered = startMachine(
      services(recoveredLoad, {
        generatePreview: vi.fn().mockResolvedValue({ status: "indeterminate" }),
      }),
    );
    await waitFor(recovered, (snapshot) => snapshot.matches("idle"));
    await expect(generatePreview(recovered).promise).resolves.toEqual(preview);
    recovered.stop();

    const unchangedLoad = vi
      .fn<UserImportMachineServices["load"]>()
      .mockResolvedValue({ status: "success", workflow: { kind: "draft", draft } });
    const unchanged = startMachine(
      services(unchangedLoad, {
        generatePreview: vi.fn().mockResolvedValue({ status: "indeterminate" }),
      }),
    );
    await waitFor(unchanged, (snapshot) => snapshot.matches("idle"));
    await expect(generatePreview(unchanged).promise).resolves.toBeNull();
    unchanged.stop();
  });

  it("credits indeterminate return only when a draft exists", async () => {
    const recoveredLoad = vi
      .fn<UserImportMachineServices["load"]>()
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } })
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } });
    const recovered = startMachine(
      services(recoveredLoad, {
        returnToMap: vi.fn().mockResolvedValue({ status: "indeterminate" }),
      }),
    );
    await waitFor(recovered, (snapshot) => snapshot.matches("idle"));
    await expect(returnToMap(recovered).promise).resolves.toBe(true);
    recovered.stop();

    const unchangedLoad = vi
      .fn<UserImportMachineServices["load"]>()
      .mockResolvedValue({ status: "success", workflow: { kind: "preview", preview } });
    const unchanged = startMachine(
      services(unchangedLoad, {
        returnToMap: vi.fn().mockResolvedValue({ status: "indeterminate" }),
      }),
    );
    await waitFor(unchanged, (snapshot) => snapshot.matches("idle"));
    await expect(returnToMap(unchanged).promise).resolves.toBe(false);
    unchanged.stop();
  });

  it("credits indeterminate revalidation only for a different preview ID", async () => {
    const refreshed = { ...preview, id: "018f1f4e-7b2a-7c00-8000-000000000099" };
    const recoveredLoad = vi
      .fn<UserImportMachineServices["load"]>()
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } })
      .mockResolvedValueOnce({
        status: "success",
        workflow: { kind: "preview", preview: refreshed },
      });
    const recovered = startMachine(
      services(recoveredLoad, {
        revalidate: vi.fn().mockResolvedValue({ status: "indeterminate" }),
      }),
    );
    await waitFor(recovered, (snapshot) => snapshot.matches("idle"));
    await expect(revalidate(recovered).promise).resolves.toEqual(refreshed);
    recovered.stop();

    const unchangedLoad = vi
      .fn<UserImportMachineServices["load"]>()
      .mockResolvedValue({ status: "success", workflow: { kind: "preview", preview } });
    const unchanged = startMachine(
      services(unchangedLoad, {
        revalidate: vi.fn().mockResolvedValue({ status: "indeterminate" }),
      }),
    );
    await waitFor(unchanged, (snapshot) => snapshot.matches("idle"));
    await expect(revalidate(unchanged).promise).resolves.toBeNull();
    unchanged.stop();
  });

  it("adopts changed generation, return, and revalidation truth without credit", async () => {
    const generationLoad = vi
      .fn<UserImportMachineServices["load"]>()
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } })
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } });
    const generation = startMachine(
      services(generationLoad, {
        generatePreview: vi.fn().mockResolvedValue({ status: "changed" }),
      }),
    );
    await waitFor(generation, (snapshot) => snapshot.matches("idle"));
    await expect(generatePreview(generation).promise).resolves.toBeNull();
    expect(selectWorkflowState(generation.getSnapshot())).toEqual({ status: "preview", preview });
    generation.stop();

    const returnLoad = vi
      .fn<UserImportMachineServices["load"]>()
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } })
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } });
    const returned = startMachine(
      services(returnLoad, { returnToMap: vi.fn().mockResolvedValue({ status: "changed" }) }),
    );
    await waitFor(returned, (snapshot) => snapshot.matches("idle"));
    await expect(returnToMap(returned).promise).resolves.toBe(false);
    expect(selectWorkflowState(returned.getSnapshot())).toEqual({ status: "draft", draft });
    returned.stop();

    const refreshed = { ...preview, id: "018f1f4e-7b2a-7c00-8000-000000000099" };
    const revalidationLoad = vi
      .fn<UserImportMachineServices["load"]>()
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } })
      .mockResolvedValueOnce({
        status: "success",
        workflow: { kind: "preview", preview: refreshed },
      });
    const revalidated = startMachine(
      services(revalidationLoad, { revalidate: vi.fn().mockResolvedValue({ status: "changed" }) }),
    );
    await waitFor(revalidated, (snapshot) => snapshot.matches("idle"));
    await expect(revalidate(revalidated).promise).resolves.toBeNull();
    expect(selectWorkflowState(revalidated.getSnapshot())).toEqual({
      status: "preview",
      preview: refreshed,
    });
    revalidated.stop();
  });

  it("increments reconciliation key for rediscovery but not direct operation success", async () => {
    const direct = startMachine(
      services(
        vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "draft", draft } }),
        { generatePreview: vi.fn().mockResolvedValue({ status: "success", preview }) },
      ),
    );
    await waitFor(direct, (snapshot) => snapshot.matches("idle"));
    expect(selectReconciliationKey(direct.getSnapshot())).toBe(1);
    await generatePreview(direct).promise;
    expect(selectReconciliationKey(direct.getSnapshot())).toBe(1);
    direct.stop();

    const load = vi
      .fn<UserImportMachineServices["load"]>()
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } })
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } });
    const reconciled = startMachine(
      services(load, {
        generatePreview: vi.fn().mockResolvedValue({ status: "indeterminate" }),
      }),
    );
    await waitFor(reconciled, (snapshot) => snapshot.matches("idle"));
    await generatePreview(reconciled).promise;
    expect(selectReconciliationKey(reconciled.getSnapshot())).toBe(2);
    reconciled.stop();
  });
});

describe("userImportMachine confirmation", () => {
  it("stores one exact tuple before confirming a valid preview", async () => {
    const savePending = vi.fn();
    const confirmService = vi.fn((pending: typeof pendingConfirmation) => {
      expect(savePending).toHaveBeenCalledWith(pending);
      return Promise.resolve({ status: "success" as const, result: confirmationResult });
    });
    const actor = startMachine(
      services(
        vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "preview", preview } }),
        {
          confirm: confirmService,
          savePendingConfirmation: savePending,
          createIdempotencyKey: vi.fn().mockReturnValue(idempotencyKey),
        },
      ),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(confirm(actor).promise).resolves.toBe(true);
    expect(savePending).toHaveBeenCalledTimes(1);
    expect(savePending).toHaveBeenCalledWith(pendingConfirmation);
    expect(confirmService).toHaveBeenCalledWith(pendingConfirmation);
    actor.stop();
  });

  it("retains and replays the exact tuple after an indeterminate result", async () => {
    const confirmService = vi
      .fn<UserImportMachineServices["confirm"]>()
      .mockResolvedValueOnce({ status: "failure", indeterminate: true })
      .mockResolvedValueOnce({ status: "success", result: confirmationResult });
    const createKey = vi.fn().mockReturnValue(idempotencyKey);
    const savePending = vi.fn();
    const actor = startMachine(
      services(
        vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "preview", preview } }),
        {
          confirm: confirmService,
          createIdempotencyKey: createKey,
          savePendingConfirmation: savePending,
        },
      ),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(confirm(actor).promise).resolves.toBe(false);
    await expect(confirm(actor, 2).promise).resolves.toBe(true);
    expect(confirmService).toHaveBeenNthCalledWith(1, pendingConfirmation);
    expect(confirmService).toHaveBeenNthCalledWith(2, pendingConfirmation);
    expect(createKey).toHaveBeenCalledTimes(1);
    expect(savePending).toHaveBeenCalledTimes(1);
    actor.stop();
  });

  it("replays a stored tuple from empty without generating a replacement key", async () => {
    const createKey = vi.fn().mockReturnValue("replacement");
    const confirmService = vi.fn().mockResolvedValue({
      status: "success",
      result: confirmationResult,
    });
    const actor = startMachine(
      services(vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "empty" } }), {
        confirm: confirmService,
        createIdempotencyKey: createKey,
      }),
      pendingConfirmation,
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(replayConfirmation(actor).promise).resolves.toBe(true);
    expect(confirmService).toHaveBeenCalledWith(pendingConfirmation);
    expect(createKey).not.toHaveBeenCalled();
    actor.stop();
  });

  it("blocks non-confirmation mutations while a pending tuple exists", async () => {
    const uploadService = vi.fn().mockResolvedValue({ status: "success", draft });
    const generationService = vi.fn().mockResolvedValue({ status: "success", preview });
    const actor = startMachine(
      services(
        vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "preview", preview } }),
        { upload: uploadService, generatePreview: generationService },
      ),
      pendingConfirmation,
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(upload(actor).promise).resolves.toBe(false);
    await expect(generatePreview(actor, 2).promise).resolves.toBeNull();
    expect(uploadService).not.toHaveBeenCalled();
    expect(generationService).not.toHaveBeenCalled();
    actor.stop();
  });

  it("rejects concurrent confirmation and settles both commands exactly once", async () => {
    const result = deferred<Awaited<ReturnType<UserImportMachineServices["confirm"]>>>();
    const confirmService = vi.fn(() => result.promise);
    const actor = startMachine(
      services(
        vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "preview", preview } }),
        { confirm: confirmService },
      ),
      pendingConfirmation,
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    const first = confirm(actor);
    await waitFor(actor, (snapshot) => snapshot.matches("confirming"));
    const second = confirm(actor, 2);
    await expect(second.promise).resolves.toBe(false);
    result.resolve({ status: "success", result: confirmationResult });
    await expect(first.promise).resolves.toBe(true);
    expect(confirmService).toHaveBeenCalledTimes(1);
    expect(first.complete).toHaveBeenCalledTimes(1);
    expect(second.complete).toHaveBeenCalledTimes(1);
    actor.stop();
  });

  it("retains the tuple only for indeterminate confirmation", async () => {
    const clearPending = vi.fn();
    const confirmService = vi
      .fn<UserImportMachineServices["confirm"]>()
      .mockResolvedValueOnce({ status: "failure", indeterminate: true })
      .mockResolvedValueOnce({ status: "success", result: confirmationResult });
    const actor = startMachine(
      services(
        vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "preview", preview } }),
        { confirm: confirmService, clearPendingConfirmation: clearPending },
      ),
      pendingConfirmation,
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(confirm(actor).promise).resolves.toBe(false);
    expect(clearPending).not.toHaveBeenCalled();
    await expect(confirm(actor, 2).promise).resolves.toBe(true);
    expect(clearPending).toHaveBeenCalledTimes(1);
    actor.stop();
  });

  it("clears the tuple for stale, not-confirmable, key-reused, and definitive failure", async () => {
    const outcomes = [
      { status: "stale" as const },
      { status: "not-confirmable" as const },
      { status: "key-reused" as const },
      { status: "failure" as const, indeterminate: false },
    ];

    for (const outcome of outcomes) {
      const clearPending = vi.fn();
      const actor = startMachine(
        services(
          vi
            .fn()
            .mockResolvedValueOnce({
              status: "success",
              workflow: { kind: "preview", preview },
            })
            .mockResolvedValue({ status: "success", workflow: { kind: "empty" } }),
          {
            confirm: vi.fn().mockResolvedValue(outcome),
            clearPendingConfirmation: clearPending,
          },
        ),
        pendingConfirmation,
      );
      await waitFor(actor, (snapshot) => snapshot.matches("idle"));
      await expect(confirm(actor).promise).resolves.toBe(false);
      expect(clearPending).toHaveBeenCalledTimes(1);
      actor.stop();
    }
  });

  it("rediscovers stale and not-confirmable truth without crediting confirmation", async () => {
    for (const outcome of [{ status: "stale" as const }, { status: "not-confirmable" as const }]) {
      const load = vi
        .fn<UserImportMachineServices["load"]>()
        .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } })
        .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } });
      const actor = startMachine(
        services(load, { confirm: vi.fn().mockResolvedValue(outcome) }),
        pendingConfirmation,
      );
      await waitFor(actor, (snapshot) => snapshot.matches("idle"));

      await expect(confirm(actor).promise).resolves.toBe(false);
      expect(selectWorkflowState(actor.getSnapshot())).toEqual({ status: "draft", draft });
      expect(selectReconciliationKey(actor.getSnapshot())).toBe(2);
      actor.stop();
    }
  });

  it("keeps successful confirmation in memory without an automatic rediscovery", async () => {
    const load = vi
      .fn<UserImportMachineServices["load"]>()
      .mockResolvedValue({ status: "success", workflow: { kind: "preview", preview } });
    const actor = startMachine(
      services(load, {
        confirm: vi.fn().mockResolvedValue({ status: "success", result: confirmationResult }),
      }),
      pendingConfirmation,
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(confirm(actor).promise).resolves.toBe(true);
    expect(selectConfirmationResult(actor.getSnapshot())).toEqual(confirmationResult);
    expect(load).toHaveBeenCalledTimes(1);
    actor.stop();
  });

  it("clears confirmation result only after an accepted replacement upload", async () => {
    const uploadResult = deferred<Awaited<ReturnType<UserImportMachineServices["upload"]>>>();
    const actor = startMachine(
      services(
        vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "preview", preview } }),
        {
          confirm: vi.fn().mockResolvedValue({ status: "success", result: confirmationResult }),
          upload: vi.fn(() => uploadResult.promise),
        },
      ),
      pendingConfirmation,
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));
    await confirm(actor).promise;
    expect(selectConfirmationResult(actor.getSnapshot())).toEqual(confirmationResult);

    const replacement = upload(actor, 2);
    await waitFor(actor, (snapshot) => snapshot.matches("uploading"));
    expect(selectConfirmationResult(actor.getSnapshot())).toEqual(confirmationResult);
    uploadResult.resolve({ status: "success", draft });
    await expect(replacement.promise).resolves.toBe(true);
    expect(selectConfirmationResult(actor.getSnapshot())).toBeNull();
    actor.stop();
  });

  it("rejects confirmation recoverably when pending tuple storage throws", async () => {
    const confirmService = vi.fn().mockResolvedValue({
      status: "success",
      result: confirmationResult,
    });
    const actor = startMachine(
      services(
        vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "preview", preview } }),
        {
          confirm: confirmService,
          savePendingConfirmation: vi.fn(() => {
            throw new Error("storage unavailable");
          }),
        },
      ),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(confirm(actor).promise).resolves.toBe(false);
    expect(confirmService).not.toHaveBeenCalled();
    expect(selectError(actor.getSnapshot())).toBe("failure");
    expect(actor.getSnapshot().status).toBe("active");
    actor.stop();
  });

  it("retains and completes server success when pending cleanup throws", async () => {
    const actor = startMachine(
      services(
        vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "preview", preview } }),
        {
          confirm: vi.fn().mockResolvedValue({ status: "success", result: confirmationResult }),
          clearPendingConfirmation: vi.fn(() => {
            throw new Error("storage unavailable");
          }),
        },
      ),
      pendingConfirmation,
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(confirm(actor).promise).resolves.toBe(true);
    expect(selectConfirmationResult(actor.getSnapshot())).toEqual(confirmationResult);
    expect(actor.getSnapshot().status).toBe("active");
    actor.stop();
  });

  it("does not terminate after storage cleanup failure and accepts reload", async () => {
    const load = vi
      .fn<UserImportMachineServices["load"]>()
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } })
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "empty" } });
    const actor = startMachine(
      services(load, {
        confirm: vi.fn().mockResolvedValue({ status: "success", result: confirmationResult }),
        clearPendingConfirmation: vi.fn(() => {
          throw new Error("storage unavailable");
        }),
      }),
      pendingConfirmation,
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));
    await confirm(actor).promise;

    const reload = command<boolean>(2);
    actor.send({ type: "RELOAD", command: reload.value });
    await expect(reload.promise).resolves.toBe(true);
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({ status: "empty" });
    expect(actor.getSnapshot().status).toBe("active");
    actor.stop();
  });
});
