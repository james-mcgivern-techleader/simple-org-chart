import { useCallback, useEffect, useRef, useState } from "react";

import type { ImportMutationFailure, ImportWorkflow } from "./model";

export type ImportWorkflowRunnerState<D, P> =
  | { status: "loading" }
  | { status: "empty" }
  | { status: "draft"; draft: D }
  | { status: "preview"; preview: P }
  | { status: "error"; workflow: ImportWorkflow<D, P> | null };

type AdoptedState<D, P> = Exclude<ImportWorkflowRunnerState<D, P>, { status: "loading" | "error" }>;
type LoadResult<D, P> =
  | { status: "success"; workflow: ImportWorkflow<D, P> }
  | { status: "failure" | "anonymous" | "access-denied" };

export type ImportWorkflowRunnerOptions<D, P> = {
  load: () => Promise<LoadResult<D, P>>;
  hasPendingConfirmation: () => boolean;
  toState: (workflow: ImportWorkflow<D, P>) => AdoptedState<D, P>;
  onAdopt?: (workflow: ImportWorkflow<D, P>, source: "apply" | "load") => void;
};

export type ImportWorkflowRunner<D, P, M extends string, E extends string> = {
  state: ImportWorkflowRunnerState<D, P>;
  mutation: M | "idle";
  error: E | "failure" | null;
  current: () => ImportWorkflow<D, P> | null;
  apply: (workflow: ImportWorkflow<D, P>) => void;
  setError: (error: E | "failure" | null) => void;
  reload: () => Promise<boolean>;
  run: <T>(
    status: M,
    action: () => Promise<T>,
    settle: (result: T, operation: number) => Promise<boolean>,
  ) => Promise<boolean>;
  reconcile: (
    result: ImportMutationFailure,
    operation: number,
    provesTransition: (workflow: ImportWorkflow<D, P>) => boolean,
  ) => Promise<boolean>;
};

export function useImportWorkflowRunner<D, P, M extends string, E extends string>(
  options: ImportWorkflowRunnerOptions<D, P>,
): ImportWorkflowRunner<D, P, M, E> {
  const { load, hasPendingConfirmation, toState, onAdopt } = options;
  const [state, setState] = useState<ImportWorkflowRunnerState<D, P>>({ status: "loading" });
  const [mutation, setMutation] = useState<M | "idle">("idle");
  const [error, setErrorState] = useState<E | "failure" | null>(null);
  const mounted = useRef(false);
  const generation = useRef(0);
  const workflow = useRef<ImportWorkflow<D, P> | null>(null);
  const transitionOperation = useRef<number | null>(null);
  const stateStatus = useRef(state.status);
  const loadRef = useRef(load);
  const hasPendingConfirmationRef = useRef(hasPendingConfirmation);
  const toStateRef = useRef(toState);
  const onAdoptRef = useRef(onAdopt);

  useEffect(() => {
    stateStatus.current = state.status;
    loadRef.current = load;
    hasPendingConfirmationRef.current = hasPendingConfirmation;
    toStateRef.current = toState;
    onAdoptRef.current = onAdopt;
  }, [hasPendingConfirmation, load, onAdopt, state.status, toState]);

  const current = useCallback(() => workflow.current, []);

  const adopt = useCallback((next: ImportWorkflow<D, P>, source: "apply" | "load") => {
    if (!mounted.current) return;
    onAdoptRef.current?.(next, source);
    workflow.current = next;
    setState(toStateRef.current(next));
    setErrorState(null);
  }, []);

  const apply = useCallback((next: ImportWorkflow<D, P>) => adopt(next, "apply"), [adopt]);

  const setError = useCallback((next: E | "failure" | null) => {
    if (mounted.current) setErrorState(next);
  }, []);

  const rediscover = useCallback(
    async (operation: number): Promise<boolean> => {
      let result: LoadResult<D, P>;
      try {
        result = await loadRef.current();
      } catch {
        result = { status: "failure" };
      }
      if (!mounted.current || generation.current !== operation) return false;
      if (result.status === "success") {
        adopt(result.workflow, "load");
        return true;
      }
      setState({ status: "error", workflow: workflow.current });
      setErrorState("failure");
      return false;
    },
    [adopt],
  );

  const reload = useCallback(async (): Promise<boolean> => {
    if (!mounted.current) return false;
    const operation = ++generation.current;
    transitionOperation.current = null;
    setState({ status: "loading" });
    setMutation("idle");
    setErrorState(null);
    return rediscover(operation);
  }, [rediscover]);

  useEffect(() => {
    mounted.current = true;
    void rediscover(++generation.current);
    return () => {
      mounted.current = false;
    };
  }, [rediscover]);

  const reconcile = useCallback(
    async (
      result: ImportMutationFailure,
      operation: number,
      provesTransition: (next: ImportWorkflow<D, P>) => boolean,
    ): Promise<boolean> => {
      if (!mounted.current || generation.current !== operation) return false;
      if (result.status !== "changed" && result.status !== "indeterminate") {
        setErrorState("failure");
        return false;
      }
      if (!(await rediscover(operation))) return false;
      if (!mounted.current || generation.current !== operation) return false;
      if (result.status === "changed") {
        setErrorState("failure");
        return false;
      }
      const recovered = workflow.current;
      if (recovered !== null && provesTransition(recovered)) return true;
      setErrorState("failure");
      return false;
    },
    [rediscover],
  );

  const run = useCallback(
    async <T>(
      status: M,
      action: () => Promise<T>,
      settle: (result: T, operation: number) => Promise<boolean>,
    ): Promise<boolean> => {
      if (
        stateStatus.current === "error" ||
        transitionOperation.current !== null ||
        (status !== "confirming" && hasPendingConfirmationRef.current())
      )
        return false;
      const operation = ++generation.current;
      transitionOperation.current = operation;
      setMutation(status);
      setErrorState(null);
      try {
        const result = await action();
        if (!mounted.current || generation.current !== operation) return false;
        return await settle(result, operation);
      } finally {
        if (transitionOperation.current === operation) transitionOperation.current = null;
        if (mounted.current && generation.current === operation) setMutation("idle");
      }
    },
    [],
  );

  return { state, mutation, error, current, apply, setError, reload, run, reconcile };
}
