import { useCallback, useEffect, useRef, useState } from "react";

import type { ApiRequest } from "../../auth/session";
import { useSession } from "../../auth/session-context";
import { createTeam, deleteTeam, listTeams, updateTeam } from "./api";
import type { DeleteTeamResult } from "./api";
import type { TeamInput, TeamListItem } from "./model";

export type TeamLoadState =
  { status: "loading" } | { status: "loaded"; teams: TeamListItem[] } | { status: "error" };

type UseTeamsResult = {
  state: TeamLoadState;
  create: (input: TeamInput) => Promise<boolean>;
  update: (id: string, input: TeamInput) => Promise<boolean>;
  remove: (id: string) => Promise<DeleteTeamResult>;
};

function orderTeams(teams: TeamListItem[], order: "name" | "api"): TeamListItem[] {
  return order === "api"
    ? teams
    : [...teams].sort((left, right) => left.name.localeCompare(right.name));
}

export function useTeams(order: "name" | "api" = "name"): UseTeamsResult {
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
    const abortableRequest: ApiRequest = (input, init = {}) =>
      request(input, {
        ...init,
        signal: controller.signal,
      });

    void listTeams(abortableRequest).then((result) => {
      if (controller.signal.aborted) {
        return;
      }
      setState(
        result.status === "success"
          ? { status: "loaded", teams: orderTeams(result.teams, order) }
          : { status: "error" },
      );
    });

    return () => {
      controller.abort();
    };
  }, [order, request]);

  const create = useCallback(
    async (input: TeamInput): Promise<boolean> => {
      const result = await createTeam(request, input);
      if (result.status !== "success") {
        return false;
      }
      if (mounted.current) {
        setState((current) =>
          current.status === "loaded"
            ? {
                status: "loaded",
                teams: orderTeams([...current.teams, { ...result.team, teamSize: 0 }], order),
              }
            : current,
        );
      }
      return true;
    },
    [order, request],
  );

  const update = useCallback(
    async (id: string, input: TeamInput): Promise<boolean> => {
      const generation = (updateGenerations.current.get(id) ?? 0) + 1;
      updateGenerations.current.set(id, generation);
      const result = await updateTeam(request, id, input);
      if (result.status !== "success") {
        return false;
      }
      if (mounted.current && updateGenerations.current.get(id) === generation) {
        setState((current) =>
          current.status === "loaded"
            ? {
                status: "loaded",
                teams: orderTeams(
                  current.teams.map((team) =>
                    team.id === result.team.id ? { ...result.team, teamSize: team.teamSize } : team,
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
    async (id: string): Promise<DeleteTeamResult> => {
      const result = await deleteTeam(request, id);
      if (result === "deleted" && mounted.current) {
        setState((current) =>
          current.status === "loaded"
            ? { status: "loaded", teams: current.teams.filter((team) => team.id !== id) }
            : current,
        );
      }
      return result;
    },
    [request],
  );

  return { state, create, update, remove };
}
