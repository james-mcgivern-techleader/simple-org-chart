import { useCallback, useEffect, useRef, useState } from "react";
import type { ApiRequest } from "../../auth/session";
import { useSession } from "../../auth/session-context";
import { createUser, listUsers, updateUser } from "./api";
import type { User, UserInput } from "./model";

export type UserLoadState =
  { status: "loading" } | { status: "loaded"; users: User[] } | { status: "error" };

type UseUsersResult = {
  state: UserLoadState;
  create: (input: UserInput) => Promise<boolean>;
  update: (id: string, input: UserInput) => Promise<boolean>;
};

export function useUsers(): UseUsersResult {
  const { request } = useSession();
  const [state, setState] = useState<UserLoadState>({ status: "loading" });
  const mounted = useRef(true);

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
    async (input: UserInput): Promise<boolean> => {
      const result = await createUser(request, input);
      if (result.status !== "success") return false;
      if (mounted.current) {
        setState((current) =>
          current.status === "loaded"
            ? { status: "loaded", users: [...current.users, result.user] }
            : current,
        );
      }
      return true;
    },
    [request],
  );

  const update = useCallback(
    async (id: string, input: UserInput): Promise<boolean> => {
      const result = await updateUser(request, id, input);
      if (result.status !== "success") return false;
      if (mounted.current) {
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
      return true;
    },
    [request],
  );

  return { state, create, update };
}
