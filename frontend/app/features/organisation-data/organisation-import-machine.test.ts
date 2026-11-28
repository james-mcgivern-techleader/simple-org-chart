import { createActor, waitFor } from "xstate";
import { describe, expect, it, vi } from "vitest";

import { decision, draft, preview } from "./fixtures";
import {
  provideOrganisationImportMachine,
  selectConfirmationResult,
  selectError,
  selectMutation,
  selectUploadIssues,
  selectWorkflowState,
  type OrganisationImportCommand,
  type OrganisationImportMachineServices,
} from "./organisation-import-machine";
import type { OrganisationImportDraft } from "./model";

type LoadResult = Awaited<ReturnType<OrganisationImportMachineServices["load"]>>;

const confirmationKey = "00000000-0000-4000-8000-000000000021";
const pendingConfirmation = {
  previewId: preview.id,
  etag: preview.etag,
  idempotencyKey: confirmationKey,
};
const confirmationResult = {
  previewId: preview.id,
  organisationRevision: 2,
  createdPeople: 1,
  updatedPeople: 0,
  createdTeams: 1,
  recolouredTeams: 0,
  createdJobRoles: 0,
  createdPositions: 2,
  updatedPositions: 3,
  vacantPositions: 4,
};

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

function saveResolutions(
  actor: ReturnType<typeof startMachine>,
  strategy: "ERROR" | "SKIP" | "REPLACE",
  decisions = [decision],
) {
  const next = command<boolean>();
  actor.send({ type: "SAVE_RESOLUTIONS", strategy, decisions, command: next.value });
  return next.promise;
}

function generatePreview(actor: ReturnType<typeof startMachine>) {
  const next = command<typeof preview | null>();
  actor.send({ type: "GENERATE_PREVIEW", command: next.value });
  return next.promise;
}

function reload(actor: ReturnType<typeof startMachine>) {
  const next = command<boolean>();
  actor.send({ type: "RELOAD", command: next.value });
  return next.promise;
}

function returnToDraft(actor: ReturnType<typeof startMachine>) {
  const next = command<OrganisationImportDraft | null>();
  actor.send({ type: "RETURN_TO_DRAFT", command: next.value });
  return next.promise;
}

function revalidate(actor: ReturnType<typeof startMachine>) {
  const next = command<
    | { kind: "draft"; draft: OrganisationImportDraft }
    | { kind: "preview"; preview: typeof preview }
    | null
  >();
  actor.send({ type: "REVALIDATE", command: next.value });
  return next.promise;
}

function confirm(actor: ReturnType<typeof startMachine>) {
  const next = command<boolean>();
  actor.send({ type: "CONFIRM", command: next.value });
  return next.promise;
}

function replayConfirmation(actor: ReturnType<typeof startMachine>) {
  const next = command<boolean>();
  actor.send({ type: "REPLAY_PENDING_CONFIRMATION", command: next.value });
  return next.promise;
}

function previewRecovery(
  workflow:
    | { kind: "empty" }
    | { kind: "draft"; draft: OrganisationImportDraft }
    | { kind: "preview"; preview: typeof preview },
  overrides: Partial<OrganisationImportMachineServices>,
) {
  const load = vi
    .fn<OrganisationImportMachineServices["load"]>()
    .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } })
    .mockResolvedValueOnce({ status: "success", workflow });
  return startMachine(services(load, overrides));
}

function saveRecovery(
  recoveredDraft: OrganisationImportDraft,
  status: "changed" | "indeterminate" = "indeterminate",
) {
  const load = vi
    .fn<OrganisationImportMachineServices["load"]>()
    .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } })
    .mockResolvedValueOnce({
      status: "success",
      workflow: { kind: "draft", draft: recoveredDraft },
    });
  return startMachine(
    services(load, {
      saveResolutions: vi.fn().mockResolvedValue({ status }),
    }),
  );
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

describe("organisationImportMachine resolution saves", () => {
  it("adopts a directly saved draft", async () => {
    const saved = {
      ...draft,
      etag: '"organisation-draft:saved"',
      existingEmailStrategy: "SKIP" as const,
      teamColourDecisions: [decision],
    };
    const saveService = vi.fn().mockResolvedValue({ status: "success", draft: saved });
    const actor = startMachine(
      services(
        vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "draft", draft } }),
        { saveResolutions: saveService },
      ),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(saveResolutions(actor, "SKIP")).resolves.toBe(true);
    expect(saveService).toHaveBeenCalledWith(draft, "SKIP", [decision]);
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({ status: "draft", draft: saved });
    expect(selectError(actor.getSnapshot())).toBeNull();
    actor.stop();
  });

  it("credits an indeterminate save only for the same draft, a new etag, and exact settings", async () => {
    const exact = saveRecovery({
      ...draft,
      etag: '"organisation-draft:next"',
      existingEmailStrategy: "SKIP",
      teamColourDecisions: [decision],
    });
    await waitFor(exact, (snapshot) => snapshot.matches("idle"));
    await expect(saveResolutions(exact, "SKIP")).resolves.toBe(true);
    exact.stop();

    const wrongStrategy = saveRecovery({
      ...draft,
      etag: '"organisation-draft:next"',
      existingEmailStrategy: "REPLACE",
      teamColourDecisions: [decision],
    });
    await waitFor(wrongStrategy, (snapshot) => snapshot.matches("idle"));
    await expect(saveResolutions(wrongStrategy, "SKIP")).resolves.toBe(false);
    wrongStrategy.stop();

    const unchangedEtag = saveRecovery({
      ...draft,
      existingEmailStrategy: "SKIP",
      teamColourDecisions: [decision],
    });
    await waitFor(unchangedEtag, (snapshot) => snapshot.matches("idle"));
    await expect(saveResolutions(unchangedEtag, "SKIP")).resolves.toBe(false);
    unchangedEtag.stop();
  });

  it("compares duplicate decision tuples exactly and independent of order", async () => {
    const unicodeDecision = { ...decision, teamName: "Équipe" };
    const requested = [decision, unicodeDecision, decision];
    const cases = [
      { decisions: [decision, decision, unicodeDecision], expected: true },
      { decisions: [decision, unicodeDecision], expected: false },
      {
        decisions: [decision, decision, { ...unicodeDecision, teamName: "E\u0301quipe" }],
        expected: false,
      },
      {
        decisions: [
          decision,
          unicodeDecision,
          { ...decision, resolution: "KEEP_CURRENT" as const },
        ],
        expected: false,
      },
    ];

    for (const testCase of cases) {
      const actor = saveRecovery({
        ...draft,
        etag: '"organisation-draft:next"',
        teamColourDecisions: testCase.decisions,
      });
      await waitFor(actor, (snapshot) => snapshot.matches("idle"));
      await expect(saveResolutions(actor, "ERROR", requested)).resolves.toBe(testCase.expected);
      actor.stop();
    }
  });

  it("adopts but never credits a changed save", async () => {
    const replacement = {
      ...draft,
      etag: '"organisation-draft:replacement"',
      existingEmailStrategy: "SKIP" as const,
    };
    const actor = saveRecovery(replacement, "changed");
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(saveResolutions(actor, "SKIP")).resolves.toBe(false);
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({
      status: "draft",
      draft: replacement,
    });
    expect(selectError(actor.getSnapshot())).toBe("failure");
    actor.stop();
  });
});

describe("organisationImportMachine preview generation", () => {
  it("returns and adopts a generated preview", async () => {
    const generateService = vi.fn().mockResolvedValue({ status: "success", preview });
    const actor = startMachine(
      services(
        vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "draft", draft } }),
        { generatePreview: generateService },
      ),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(generatePreview(actor)).resolves.toEqual(preview);
    expect(generateService).toHaveBeenCalledWith(draft);
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({ status: "preview", preview });
    actor.stop();
  });

  it("adopts the authoritative draft and reports draft-invalid", async () => {
    const invalid = { ...draft, etag: '"organisation-draft:invalid"', resolutionsComplete: false };
    const actor = startMachine(
      services(
        vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "draft", draft } }),
        { generatePreview: vi.fn().mockResolvedValue({ status: "draft-invalid", draft: invalid }) },
      ),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(generatePreview(actor)).resolves.toBeNull();
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({ status: "draft", draft: invalid });
    expect(selectError(actor.getSnapshot())).toBe("draft-invalid");
    actor.stop();
  });

  it("credits indeterminate generation only when rediscovery finds a preview", async () => {
    const recoveredPreview = { ...preview, id: "018f1f4e-7b2a-7c00-8000-000000000098" };
    const load = vi
      .fn<OrganisationImportMachineServices["load"]>()
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } })
      .mockResolvedValueOnce({
        status: "success",
        workflow: { kind: "preview", preview: recoveredPreview },
      });
    const actor = startMachine(
      services(load, { generatePreview: vi.fn().mockResolvedValue({ status: "indeterminate" }) }),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(generatePreview(actor)).resolves.toEqual(recoveredPreview);
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({
      status: "preview",
      preview: recoveredPreview,
    });
    actor.stop();
  });

  it("reports draft-changed when changed generation recovers the same draft origin", async () => {
    const load = vi
      .fn<OrganisationImportMachineServices["load"]>()
      .mockResolvedValue({ status: "success", workflow: { kind: "draft", draft } });
    const actor = startMachine(
      services(load, { generatePreview: vi.fn().mockResolvedValue({ status: "changed" }) }),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(generatePreview(actor)).resolves.toBeNull();
    expect(selectError(actor.getSnapshot())).toBe("draft-changed");
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({ status: "draft", draft });
    actor.stop();
  });

  it("suppresses a late generation result after reload", async () => {
    const pending =
      deferred<Awaited<ReturnType<OrganisationImportMachineServices["generatePreview"]>>>();
    const reloaded = { ...draft, etag: '"organisation-draft:reloaded"' };
    const load = vi
      .fn<OrganisationImportMachineServices["load"]>()
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft } })
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "draft", draft: reloaded } });
    const actor = startMachine(
      services(load, { generatePreview: vi.fn().mockReturnValue(pending.promise) }),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    const generationResult = generatePreview(actor);
    await waitFor(actor, (snapshot) => snapshot.matches("generatingPreview"));
    const reloadResult = reload(actor);
    await expect(generationResult).resolves.toBeNull();
    await expect(reloadResult).resolves.toBe(true);

    pending.resolve({ status: "success", preview });
    await Promise.resolve();
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({ status: "draft", draft: reloaded });
    actor.stop();
  });
});

describe("organisationImportMachine preview revisions", () => {
  it("returns and adopts a draft", async () => {
    const returnService = vi.fn().mockResolvedValue({ status: "success", draft });
    const actor = startMachine(
      services(
        vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "preview", preview } }),
        { returnToDraft: returnService },
      ),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(returnToDraft(actor)).resolves.toEqual(draft);
    expect(returnService).toHaveBeenCalledWith(preview);
    expect(selectMutation(actor.getSnapshot())).toBe("idle");
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({ status: "draft", draft });
    actor.stop();
  });

  it("credits indeterminate return only when rediscovery finds a draft", async () => {
    const replacement = { ...draft, id: "018f1f4e-7b2a-7c00-8000-000000000097" };
    const returned = previewRecovery(
      { kind: "draft", draft: replacement },
      { returnToDraft: vi.fn().mockResolvedValue({ status: "indeterminate" }) },
    );
    await waitFor(returned, (snapshot) => snapshot.matches("idle"));
    await expect(returnToDraft(returned)).resolves.toEqual(replacement);
    returned.stop();

    const unchanged = previewRecovery(
      { kind: "preview", preview },
      { returnToDraft: vi.fn().mockResolvedValue({ status: "indeterminate" }) },
    );
    await waitFor(unchanged, (snapshot) => snapshot.matches("idle"));
    await expect(returnToDraft(unchanged)).resolves.toBeNull();
    expect(selectError(unchanged.getSnapshot())).toBe("failure");
    unchanged.stop();
  });

  it("adopts but never credits a changed return", async () => {
    const actor = previewRecovery(
      { kind: "draft", draft },
      { returnToDraft: vi.fn().mockResolvedValue({ status: "changed" }) },
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(returnToDraft(actor)).resolves.toBeNull();
    expect(selectWorkflowState(actor.getSnapshot())).toEqual({ status: "draft", draft });
    expect(selectError(actor.getSnapshot())).toBe("failure");
    actor.stop();
  });

  it("accepts direct revalidation to either draft or preview", async () => {
    const replacementPreview = { ...preview, etag: '"organisation-preview:revalidated"' };
    const workflows = [
      { kind: "draft", draft } as const,
      { kind: "preview", preview: replacementPreview } as const,
    ];

    for (const workflow of workflows) {
      const revalidateService = vi.fn().mockResolvedValue({ status: "success", workflow });
      const actor = startMachine(
        services(
          vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "preview", preview } }),
          { revalidate: revalidateService },
        ),
      );
      await waitFor(actor, (snapshot) => snapshot.matches("idle"));
      await expect(revalidate(actor)).resolves.toEqual(workflow);
      expect(revalidateService).toHaveBeenCalledWith(preview);
      actor.stop();
    }
  });

  it("credits indeterminate revalidation only for a draft or different preview", async () => {
    const replacement = { ...preview, id: "018f1f4e-7b2a-7c00-8000-000000000096" };
    const cases = [
      { workflow: { kind: "preview", preview } as const, expected: null },
      {
        workflow: { kind: "preview", preview: replacement } as const,
        expected: { kind: "preview", preview: replacement },
      },
      { workflow: { kind: "draft", draft } as const, expected: { kind: "draft", draft } },
    ];

    for (const testCase of cases) {
      const actor = previewRecovery(testCase.workflow, {
        revalidate: vi.fn().mockResolvedValue({ status: "indeterminate" }),
      });
      await waitFor(actor, (snapshot) => snapshot.matches("idle"));
      await expect(revalidate(actor)).resolves.toEqual(testCase.expected);
      actor.stop();
    }

    const changed = previewRecovery(
      { kind: "preview", preview: replacement },
      { revalidate: vi.fn().mockResolvedValue({ status: "changed" }) },
    );
    await waitFor(changed, (snapshot) => snapshot.matches("idle"));
    await expect(revalidate(changed)).resolves.toBeNull();
    expect(selectWorkflowState(changed.getSnapshot())).toEqual({
      status: "preview",
      preview: replacement,
    });
    changed.stop();
  });
});

describe("organisationImportMachine confirmation", () => {
  it("rejects confirmation recoverably when its pending tuple cannot be persisted", async () => {
    const load = vi
      .fn<OrganisationImportMachineServices["load"]>()
      .mockResolvedValue({ status: "success", workflow: { kind: "preview", preview } });
    const confirmService = vi.fn();
    const actor = startMachine(
      services(load, {
        confirm: confirmService,
        savePendingConfirmation: vi.fn(() => {
          throw new DOMException("Storage quota exceeded", "QuotaExceededError");
        }),
      }),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    const next = command<boolean>();
    actor.send({ type: "CONFIRM", command: next.value });
    await waitFor(actor, (snapshot) => snapshot.matches("idle") || snapshot.status === "error");

    expect(next.complete).toHaveBeenCalledOnce();
    expect(next.complete).toHaveBeenCalledWith(false);
    expect(confirmService).not.toHaveBeenCalled();
    expect(actor.getSnapshot().status).toBe("active");
    expect(selectError(actor.getSnapshot())).toBe("failure");
    await expect(reload(actor)).resolves.toBe(true);
    actor.stop();
  });

  it("creates and saves one tuple before confirming a valid preview", async () => {
    const savePendingConfirmation = vi.fn();
    const confirmService = vi.fn().mockResolvedValue({
      status: "success",
      result: confirmationResult,
    });
    const actor = startMachine(
      services(
        vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "preview", preview } }),
        { confirm: confirmService, savePendingConfirmation },
      ),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(confirm(actor)).resolves.toBe(true);
    expect(savePendingConfirmation).toHaveBeenCalledOnce();
    expect(savePendingConfirmation).toHaveBeenCalledWith(pendingConfirmation);
    expect(confirmService).toHaveBeenCalledWith(pendingConfirmation);
    actor.stop();
  });

  it("retains and replays the exact tuple after an indeterminate failure", async () => {
    const clearPendingConfirmation = vi.fn();
    const confirmService = vi
      .fn<OrganisationImportMachineServices["confirm"]>()
      .mockResolvedValueOnce({ status: "failure", indeterminate: true })
      .mockResolvedValueOnce({ status: "success", result: confirmationResult });
    const actor = startMachine(
      services(
        vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "preview", preview } }),
        { confirm: confirmService, clearPendingConfirmation },
      ),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(confirm(actor)).resolves.toBe(false);
    expect(clearPendingConfirmation).not.toHaveBeenCalled();
    await expect(replayConfirmation(actor)).resolves.toBe(true);
    expect(confirmService.mock.calls.map(([pending]) => pending)).toEqual([
      pendingConfirmation,
      pendingConfirmation,
    ]);
    actor.stop();
  });

  it("clears pending state on success and definitive outcomes", async () => {
    const outcomes = [
      { status: "success", result: confirmationResult } as const,
      { status: "stale" } as const,
      { status: "not-confirmable" } as const,
      { status: "key-reused" } as const,
    ];

    for (const outcome of outcomes) {
      const clearPendingConfirmation = vi.fn();
      const actor = startMachine(
        services(
          vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "preview", preview } }),
          {
            confirm: vi.fn().mockResolvedValue(outcome),
            loadPendingConfirmation: vi.fn().mockReturnValue(pendingConfirmation),
            clearPendingConfirmation,
          },
        ),
      );
      await waitFor(actor, (snapshot) => snapshot.matches("idle"));
      await replayConfirmation(actor);
      expect(clearPendingConfirmation).toHaveBeenCalledOnce();
      actor.stop();
    }

    const retainedClear = vi.fn();
    const retained = startMachine(
      services(
        vi.fn().mockResolvedValue({ status: "success", workflow: { kind: "preview", preview } }),
        {
          confirm: vi.fn().mockResolvedValue({ status: "failure", indeterminate: true }),
          loadPendingConfirmation: vi.fn().mockReturnValue(pendingConfirmation),
          clearPendingConfirmation: retainedClear,
        },
      ),
    );
    await waitFor(retained, (snapshot) => snapshot.matches("idle"));
    await replayConfirmation(retained);
    expect(retainedClear).not.toHaveBeenCalled();
    retained.stop();
  });

  it("stores a success receipt and reconciles without retracting success", async () => {
    const load = vi
      .fn<OrganisationImportMachineServices["load"]>()
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } })
      .mockResolvedValueOnce({ status: "failure" });
    const saveConfirmationResult = vi.fn();
    const actor = startMachine(
      services(load, {
        confirm: vi.fn().mockResolvedValue({ status: "success", result: confirmationResult }),
        saveConfirmationResult,
      }),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(confirm(actor)).resolves.toBe(true);
    await waitFor(actor, (snapshot) => snapshot.matches("error"));
    expect(saveConfirmationResult).toHaveBeenCalledWith(confirmationResult);
    expect(selectConfirmationResult(actor.getSnapshot())).toEqual(confirmationResult);
    actor.stop();
  });

  it("retains and completes server success when receipt persistence fails", async () => {
    const load = vi
      .fn<OrganisationImportMachineServices["load"]>()
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } })
      .mockResolvedValueOnce({ status: "failure" });
    const actor = startMachine(
      services(load, {
        confirm: vi.fn().mockResolvedValue({ status: "success", result: confirmationResult }),
        saveConfirmationResult: vi.fn(() => {
          throw new DOMException("Storage quota exceeded", "QuotaExceededError");
        }),
      }),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));

    await expect(confirm(actor)).resolves.toBe(true);
    await waitFor(actor, (snapshot) => snapshot.matches("error"));
    expect(actor.getSnapshot().status).toBe("active");
    expect(selectConfirmationResult(actor.getSnapshot())).toEqual(confirmationResult);
    actor.stop();
  });

  it("does not replay during loading and never generates a replacement key", async () => {
    const pendingLoad = deferred<LoadResult>();
    const createIdempotencyKey = vi.fn().mockReturnValue(confirmationKey);
    const actor = startMachine(
      services(() => pendingLoad.promise, {
        loadPendingConfirmation: vi.fn().mockReturnValue(pendingConfirmation),
        createIdempotencyKey,
      }),
    );

    await expect(replayConfirmation(actor)).resolves.toBe(false);
    expect(createIdempotencyKey).not.toHaveBeenCalled();
    pendingLoad.resolve({ status: "success", workflow: { kind: "preview", preview } });
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));
    actor.stop();
  });

  it("clears an obsolete confirmation result only when adopted workflow supersedes its preview", async () => {
    const replacement = { ...preview, id: "018f1f4e-7b2a-7c00-8000-000000000095" };
    const load = vi
      .fn<OrganisationImportMachineServices["load"]>()
      .mockResolvedValueOnce({ status: "success", workflow: { kind: "preview", preview } })
      .mockResolvedValueOnce({
        status: "success",
        workflow: { kind: "preview", preview: replacement },
      });
    const clearConfirmationResult = vi.fn();
    const actor = startMachine(
      services(load, {
        loadConfirmationResult: vi.fn().mockReturnValue(confirmationResult),
        clearConfirmationResult,
      }),
    );
    await waitFor(actor, (snapshot) => snapshot.matches("idle"));
    expect(clearConfirmationResult).not.toHaveBeenCalled();
    await expect(reload(actor)).resolves.toBe(true);
    expect(clearConfirmationResult).toHaveBeenCalledOnce();
    actor.stop();
  });
});
