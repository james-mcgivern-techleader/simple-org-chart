import { useCallback, useEffect, useRef, useState } from "react";
import type { ApiRequest } from "../../auth/session";
import { useSession } from "../../auth/session-context";
import {
  createUser,
  deleteUser,
  listUsers,
  updateUser,
  type DeleteUserResult,
  type SaveUserResult,
} from "./api";
import type { UserInput, UserPage, UserPageQuery } from "./model";

export type UserLoadState =
  | { status: "loading" }
  | { status: "loaded"; page: UserPage; refreshing: boolean; error: boolean }
  | { status: "error" };

export type UseUsersResult = {
  state: UserLoadState;
  create: (input: UserInput) => Promise<SaveUserResult["status"]>;
  update: (id: string, input: UserInput) => Promise<SaveUserResult["status"]>;
  remove: (id: string) => Promise<DeleteUserResult>;
};

export function useUsers(query: UserPageQuery): UseUsersResult {
  const { request } = useSession();
  const {
    page: queryPage,
    size,
    sortField,
    sortDirection,
    searchField,
    searchQuery,
    healthFilter,
  } = query;
  const [state, setState] = useState<UserLoadState>({ status: "loading" });
  const [reloadGeneration, setReloadGeneration] = useState(0);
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
    let active = true;
    queueMicrotask(() => {
      if (!active) return;
      setState((current) => current.status === "loaded"
        ? { ...current, refreshing: true, error: false }
        : current);
    });
    const abortableRequest: ApiRequest = (input, init = {}) =>
      request(input, {
        ...init,
        signal: controller.signal,
      });
    void listUsers(abortableRequest, {
      page: queryPage,
      size,
      sortField,
      sortDirection,
      searchField,
      searchQuery,
      healthFilter,
    }).then((result) => {
      if (controller.signal.aborted) return;
      setState(
        result.status === "success"
          ? { status: "loaded", page: result.page, refreshing: false, error: false }
          : (current) => current.status === "loaded"
            ? { ...current, refreshing: false, error: true }
            : { status: "error" },
      );
    });
    return () => {
      active = false;
      controller.abort();
    };
  }, [
    request,
    queryPage,
    size,
    sortField,
    sortDirection,
    searchField,
    searchQuery,
    healthFilter,
    reloadGeneration,
  ]);

  const reload = useCallback(() => {
    if (mounted.current) setReloadGeneration((current) => current + 1);
  }, []);

  const create = useCallback(
    async (input: UserInput): Promise<SaveUserResult["status"]> => {
      const result = await createUser(request, input);
      if (result.status === "success") reload();
      return result.status;
    },
    [reload, request],
  );

  const update = useCallback(
    async (id: string, input: UserInput): Promise<SaveUserResult["status"]> => {
      const generation = (updateGenerations.current.get(id) ?? 0) + 1;
      updateGenerations.current.set(id, generation);
      const result = await updateUser(request, id, input);
      if (
        result.status === "success" &&
        updateGenerations.current.get(id) === generation
      ) {
        reload();
      }
      return result.status;
    },
    [reload, request],
  );

  const remove = useCallback(
    async (id: string): Promise<DeleteUserResult> => {
      const result = await deleteUser(request, id);
      if (result === "deleted") reload();
      return result;
    },
    [reload, request],
  );

  return { state, create, update, remove };
}
