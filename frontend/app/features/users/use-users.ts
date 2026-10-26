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
import type { User, UserInput } from "./model";

export type UserLoadState =
  { status: "loading" } | { status: "loaded"; users: User[] } | { status: "error" };

export type UseUsersResult = {
  state: UserLoadState;
  create: (input: UserInput) => Promise<SaveUserResult["status"]>;
  update: (id: string, input: UserInput) => Promise<SaveUserResult["status"]>;
  remove: (id: string) => Promise<DeleteUserResult>;
};

export function useUsers(): UseUsersResult {
  const { request } = useSession();
  const [state, setState] = useState<UserLoadState>({ status: "loading" });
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
    void listUsers(abortableRequest).then((result) => {
      if (controller.signal.aborted) return;
      setState(
        result.status === "success"
          ? { status: "loaded", users: result.users }
          : { status: "error" },
      );
    });
    return () => controller.abort();
  }, [request]);

  const create = useCallback(
    async (input: UserInput): Promise<SaveUserResult["status"]> => {
      const result = await createUser(request, input);
      if (result.status === "success" && mounted.current) {
        setState((current) =>
          current.status === "loaded"
            ? { status: "loaded", users: [...current.users, result.user] }
            : current,
        );
      }
      return result.status;
    },
    [request],
  );

  const update = useCallback(
    async (id: string, input: UserInput): Promise<SaveUserResult["status"]> => {
      const generation = (updateGenerations.current.get(id) ?? 0) + 1;
      updateGenerations.current.set(id, generation);
      const result = await updateUser(request, id, input);
      if (
        result.status === "success" &&
        mounted.current &&
        updateGenerations.current.get(id) === generation
      ) {
        setState((current) =>
          current.status === "loaded"
            ? {
                status: "loaded",
                users: current.users.map((user) =>
                  user.id === result.user.id ? result.user : user,
                ),
              }
            : current,
        );
      }
      return result.status;
    },
    [request],
  );

  const remove = useCallback(
    async (id: string): Promise<DeleteUserResult> => {
      const result = await deleteUser(request, id);
      if (result === "deleted" && mounted.current) {
        setState((current) =>
          current.status === "loaded"
            ? { status: "loaded", users: current.users.filter((user) => user.id !== id) }
            : current,
        );
      }
      return result;
    },
    [request],
  );

  return { state, create, update, remove };
}
