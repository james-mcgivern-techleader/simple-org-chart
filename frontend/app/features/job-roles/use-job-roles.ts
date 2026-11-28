import { useCallback, useEffect, useRef, useState } from "react";

import type { ApiRequest } from "../../auth/session";
import { useSession } from "../../auth/session-context";
import { createJobRole, deleteJobRole, listJobRoles, updateJobRole } from "./api";
import type { DeleteJobRoleResult } from "./api";
import type { JobRole, JobRoleInput } from "./model";

export type JobRoleLoadState =
  { status: "loading" } | { status: "loaded"; jobRoles: JobRole[] } | { status: "error" };

type UseJobRolesResult = {
  state: JobRoleLoadState;
  create: (input: JobRoleInput) => Promise<boolean>;
  update: (id: string, input: JobRoleInput) => Promise<boolean>;
  remove: (id: string) => Promise<DeleteJobRoleResult>;
};

function orderJobRoles(jobRoles: JobRole[], order: "name" | "api"): JobRole[] {
  return order === "api"
    ? jobRoles
    : [...jobRoles].sort((left, right) => left.name.localeCompare(right.name));
}

export function useJobRoles(order: "name" | "api" = "name"): UseJobRolesResult {
  const { request } = useSession();
  const [state, setState] = useState<JobRoleLoadState>({ status: "loading" });
  const mounted = useRef(true);
  const updateGenerations = useRef(new Map<string, number>());

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);

  useEffect(() => {
    const controller = new AbortController();
    const abortableRequest: ApiRequest = (input, init = {}) =>
      request(input, {
        ...init,
        signal: controller.signal,
      });

    void listJobRoles(abortableRequest).then((result) => {
      if (controller.signal.aborted) {
        return;
      }
      setState(
        result.status === "success"
          ? { status: "loaded", jobRoles: orderJobRoles(result.jobRoles, order) }
          : { status: "error" },
      );
    });

    return () => {
      controller.abort();
    };
  }, [order, request]);

  const create = useCallback(
    async (input: JobRoleInput): Promise<boolean> => {
      const result = await createJobRole(request, input);
      if (result.status !== "success") {
        return false;
      }
      if (mounted.current) {
        setState((current) =>
          current.status === "loaded"
            ? {
                status: "loaded",
                jobRoles: orderJobRoles([...current.jobRoles, result.jobRole], order),
              }
            : current,
        );
      }
      return true;
    },
    [order, request],
  );

  const update = useCallback(
    async (id: string, input: JobRoleInput): Promise<boolean> => {
      const generation = (updateGenerations.current.get(id) ?? 0) + 1;
      updateGenerations.current.set(id, generation);
      const result = await updateJobRole(request, id, input);
      if (result.status !== "success") {
        return false;
      }
      if (mounted.current && updateGenerations.current.get(id) === generation) {
        setState((current) =>
          current.status === "loaded"
            ? {
                status: "loaded",
                jobRoles: orderJobRoles(
                  current.jobRoles.map((jobRole) =>
                    jobRole.id === result.jobRole.id ? result.jobRole : jobRole,
                  ),
                  order,
                ),
              }
            : current,
        );
      }
      return true;
    },
    [order, request],
  );

  const remove = useCallback(
    async (id: string): Promise<DeleteJobRoleResult> => {
      const result = await deleteJobRole(request, id);
      if (result === "deleted" && mounted.current) {
        setState((current) =>
          current.status === "loaded"
            ? {
                status: "loaded",
                jobRoles: current.jobRoles.filter((jobRole) => jobRole.id !== id),
              }
            : current,
        );
      }
      return result;
    },
    [request],
  );

  return { state, create, update, remove };
}
