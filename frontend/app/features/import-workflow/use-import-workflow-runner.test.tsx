import { act, renderHook, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import type { ImportMutationFailure, ImportWorkflow } from "./model";
import { useImportWorkflowRunner } from "./use-import-workflow-runner";

type Draft = { id: string; etag: string };
type Preview = { id: string; etag: string };
type Workflow = ImportWorkflow<Draft, Preview>;
type LoadResult = { status: "success"; workflow: Workflow } | { status: "failure" };

const draft = (id: string): Draft => ({ id, etag: `"draft:${id}"` });
const preview = (id: string): Preview => ({ id, etag: `"preview:${id}"` });
const empty: Workflow = { kind: "empty" };
const firstDraft: Workflow = { kind: "draft", draft: draft("first") };
const secondDraft: Workflow = { kind: "draft", draft: draft("second") };
const firstPreview: Workflow = { kind: "preview", preview: preview("first") };

function deferred<T>() {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((next) => {
    resolve = next;
  });
  return { promise, resolve };
}

function renderRunner(
  load: () => Promise<LoadResult>,
  hasPendingConfirmation: () => boolean = () => false,
  onAdopt?: (workflow: Workflow) => void,
) {
  return renderHook(() =>
    useImportWorkflowRunner<Draft, Preview, "saving" | "generating", "domain-error">({
      load,
      hasPendingConfirmation,
      toState: (workflow) =>
        workflow.kind === "empty"
          ? { status: "empty" }
          : workflow.kind === "draft"
            ? { status: "draft", draft: workflow.draft }
            : { status: "preview", preview: workflow.preview },
      onAdopt,
    }),
  );
}

describe("useImportWorkflowRunner", () => {
  beforeEach(() => vi.clearAllMocks());

  it("discovers the initial workflow and reloads authoritative state", async () => {
    const load = vi
      .fn<() => Promise<LoadResult>>()
      .mockResolvedValueOnce({ status: "success", workflow: firstDraft })
      .mockResolvedValueOnce({ status: "success", workflow: firstPreview });
    const runner = renderRunner(load);

    expect(runner.result.current.state).toEqual({ status: "loading" });
    await waitFor(() =>
      expect(runner.result.current.state).toEqual({ status: "draft", draft: draft("first") }),
    );
    await act(async () => {
      expect(await runner.result.current.reload()).toBe(true);
    });

    expect(runner.result.current.state).toEqual({ status: "preview", preview: preview("first") });
    expect(runner.result.current.current()).toEqual(firstPreview);
  });

  it("runs one transition at a time, blocks pending confirmation, and resets mutation", async () => {
    let pending = false;
    const action = deferred<Workflow>();
    const runner = renderRunner(
      vi.fn().mockResolvedValue({ status: "success", workflow: empty }),
      () => pending,
    );
    await waitFor(() => expect(runner.result.current.state.status).toBe("empty"));

    let running!: Promise<boolean>;
    act(() => {
      running = runner.result.current.run(
        "saving",
        () => action.promise,
        async (workflow) => {
          runner.result.current.apply(workflow);
          return true;
        },
      );
    });
    await waitFor(() => expect(runner.result.current.mutation).toBe("saving"));
    await expect(
      runner.result.current.run(
        "generating",
        async () => firstDraft,
        async () => true,
      ),
    ).resolves.toBe(false);
    action.resolve(firstDraft);
    await act(async () => {
      expect(await running).toBe(true);
    });
    expect(runner.result.current.mutation).toBe("idle");

    pending = true;
    const blocked = vi.fn().mockResolvedValue(secondDraft);
    await expect(runner.result.current.run("saving", blocked, async () => true)).resolves.toBe(
      false,
    );
    expect(blocked).not.toHaveBeenCalled();
  });

  it("adopts rediscovered state after changed without crediting the transition", async () => {
    const load = vi
      .fn<() => Promise<LoadResult>>()
      .mockResolvedValueOnce({ status: "success", workflow: firstDraft })
      .mockResolvedValueOnce({ status: "success", workflow: firstPreview });
    const runner = renderRunner(load);
    await waitFor(() => expect(runner.result.current.state.status).toBe("draft"));

    let credited!: boolean;
    await act(async () => {
      credited = await runner.result.current.run(
        "generating",
        async (): Promise<ImportMutationFailure> => ({ status: "changed" }),
        (result, operation) => runner.result.current.reconcile(result, operation, () => true),
      );
    });

    expect(credited).toBe(false);
    expect(runner.result.current.state).toEqual({ status: "preview", preview: preview("first") });
    expect(runner.result.current.error).toBe("failure");
  });

  it("credits indeterminate recovery only when the adopted workflow proves the transition", async () => {
    const load = vi
      .fn<() => Promise<LoadResult>>()
      .mockResolvedValueOnce({ status: "success", workflow: firstDraft })
      .mockResolvedValueOnce({ status: "success", workflow: secondDraft })
      .mockResolvedValueOnce({ status: "success", workflow: secondDraft });
    const runner = renderRunner(load);
    await waitFor(() => expect(runner.result.current.state.status).toBe("draft"));

    await act(async () => {
      expect(
        await runner.result.current.run(
          "saving",
          async (): Promise<ImportMutationFailure> => ({ status: "indeterminate" }),
          (result, operation) =>
            runner.result.current.reconcile(
              result,
              operation,
              (workflow) => workflow.kind === "draft" && workflow.draft.id === "second",
            ),
        ),
      ).toBe(true);
    });
    expect(runner.result.current.error).toBeNull();

    await act(async () => {
      expect(
        await runner.result.current.run(
          "saving",
          async (): Promise<ImportMutationFailure> => ({ status: "indeterminate" }),
          (result, operation) => runner.result.current.reconcile(result, operation, () => false),
        ),
      ).toBe(false);
    });
    expect(runner.result.current.error).toBe("failure");
  });

  it("enters a retryable error when rediscovery fails", async () => {
    const load = vi
      .fn<() => Promise<LoadResult>>()
      .mockResolvedValueOnce({ status: "success", workflow: firstDraft })
      .mockResolvedValueOnce({ status: "failure" });
    const runner = renderRunner(load);
    await waitFor(() => expect(runner.result.current.state.status).toBe("draft"));

    await act(async () => {
      expect(
        await runner.result.current.run(
          "saving",
          async (): Promise<ImportMutationFailure> => ({ status: "indeterminate" }),
          (result, operation) => runner.result.current.reconcile(result, operation, () => true),
        ),
      ).toBe(false);
    });

    expect(runner.result.current.state).toEqual({ status: "error", workflow: firstDraft });
    expect(runner.result.current.error).toBe("failure");
    await expect(
      runner.result.current.run(
        "saving",
        async () => secondDraft,
        async () => true,
      ),
    ).resolves.toBe(false);
  });

  it("suppresses stale reloads and adoption after unmount", async () => {
    const late = deferred<LoadResult>();
    const afterUnmount = deferred<LoadResult>();
    const onAdopt = vi.fn();
    const load = vi
      .fn<() => Promise<LoadResult>>()
      .mockResolvedValueOnce({ status: "success", workflow: empty })
      .mockReturnValueOnce(late.promise)
      .mockResolvedValueOnce({ status: "success", workflow: firstPreview })
      .mockReturnValueOnce(afterUnmount.promise);
    const runner = renderRunner(load, () => false, onAdopt);
    await waitFor(() => expect(runner.result.current.state.status).toBe("empty"));

    let stale!: Promise<boolean>;
    act(() => {
      stale = runner.result.current.reload();
    });
    await act(async () => {
      expect(await runner.result.current.reload()).toBe(true);
    });
    late.resolve({ status: "success", workflow: firstDraft });
    await act(async () => {
      expect(await stale).toBe(false);
    });
    expect(runner.result.current.state).toEqual({ status: "preview", preview: preview("first") });

    act(() => {
      void runner.result.current.reload();
    });
    runner.unmount();
    afterUnmount.resolve({ status: "success", workflow: secondDraft });
    await act(async () => {
      await Promise.resolve();
    });
    expect(onAdopt).toHaveBeenCalledTimes(2);
  });
});
