import { useCallback, useEffect, useRef, useState } from "react";

import type { ApiRequest } from "../../auth/session";
import { useSession } from "../../auth/session-context";
import { createTeam, listTeams, updateTeam } from "./api";
import type { Team, TeamInput } from "./model";

export type TeamLoadState =
  | { status: "loading" }
  | { status: "loaded"; teams: Team[] }
  | { status: "error" };

type UseTeamsResult = {
  state: TeamLoadState;
  create: (input: TeamInput) => Promise<boolean>;
  update: (id: string, input: TeamInput) => Promise<boolean>;
};

function sortTeams(teams: Team[]): Team[] {
  return [...teams].sort((left, right) => left.name.localeCompare(right.name));
}

export function useTeams(): UseTeamsResult {
  const { request } = useSession();
  const [state, setState] = useState<TeamLoadState>({ status: "loading" });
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
    const abortableRequest: ApiRequest = (input, init = {}) => request(input, {
      ...init,
      signal: controller.signal,
    });

    void listTeams(abortableRequest).then((result) => {
      if (controller.signal.aborted) {
        return;
      }
      setState(result.status === "success"
        ? { status: "loaded", teams: sortTeams(result.teams) }
        : { status: "error" });
    });

    return () => {
      controller.abort();
    };
  }, [request]);

  const create = useCallback(async (input: TeamInput): Promise<boolean> => {
    const result = await createTeam(request, input);
    if (result.status !== "success") {
      return false;
    }
    if (mounted.current) {
      setState((current) => current.status === "loaded"
        ? { status: "loaded", teams: sortTeams([...current.teams, result.team]) }
        : current);
    }
    return true;
  }, [request]);

  const update = useCallback(async (id: string, input: TeamInput): Promise<boolean> => {
    const generation = (updateGenerations.current.get(id) ?? 0) + 1;
    updateGenerations.current.set(id, generation);
    const result = await updateTeam(request, id, input);
    if (result.status !== "success") {
      return false;
    }
    if (mounted.current && updateGenerations.current.get(id) === generation) {
      setState((current) => current.status === "loaded"
        ? {
            status: "loaded",
            teams: sortTeams(current.teams.map((team) => team.id === result.team.id ? result.team : team)),
          }
        : current);
    }
    return true;
  }, [request]);

  return { state, create, update };
}
