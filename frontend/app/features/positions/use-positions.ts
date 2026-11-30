import { useCallback, useEffect, useRef, useState } from "react";
import type { ApiRequest } from "../../auth/session";
import { useSession } from "../../auth/session-context";
import { useJobRoles } from "../job-roles/use-job-roles";
import { useTeams } from "../teams/use-teams";
import { createUser, type SaveUserResult } from "../users/api";
import type { UserInput } from "../users/model";
import {
  assignPositionOccupant,
  createPosition,
  deletePosition,
  listPositions,
  replacePosition,
  type DeletePositionResult,
} from "./api";
import {
  toAdminPositionOption,
  type AdminPositionOption,
  type Position,
  type PositionInput,
} from "./model";
import { usePositionOptions } from "./position-picker";

export type AdminPositionOptionsState =
  | { status: "loading" }
  | { status: "loaded"; positions: AdminPositionOption[] }
  | { status: "error" };

export function useAdminPositionOptions(
  request: ApiRequest,
  jobRolesState: ReturnType<typeof useJobRoles>["state"],
  teamsState: ReturnType<typeof useTeams>["state"],
): { state: AdminPositionOptionsState; reload: () => void } {
  const [rawState, setRawState] = useState<
    | { generation: number; status: "loaded"; positions: Position[] }
    | { generation: number; status: "error" }
  >({ generation: -1, status: "error" });
  const [generation, setGeneration] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    const abortable: ApiRequest = (input, init = {}) =>
      request(input, { ...init, signal: controller.signal });
    void listPositions(abortable).then((result) => {
      if (controller.signal.aborted) return;
      setRawState(
        result.status === "success"
          ? { generation, status: "loaded", positions: result.positions }
          : { generation, status: "error" },
      );
    });
    return () => controller.abort();
  }, [generation, request]);

  let state: AdminPositionOptionsState;
  if (rawState.generation !== generation) {
    state = { status: "loading" };
  } else if (
    rawState.status === "error" ||
    jobRolesState.status === "error" ||
    teamsState.status === "error"
  ) {
    state = { status: "error" };
  } else if (jobRolesState.status !== "loaded" || teamsState.status !== "loaded") {
    state = { status: "loading" };
  } else {
    const roleNames = new Map(jobRolesState.jobRoles.map((role) => [role.id, role.name]));
    const teamNames = new Map(teamsState.teams.map((team) => [team.id, team.name]));
    const options: AdminPositionOption[] = [];
    let malformedReference = false;
    for (const position of rawState.positions) {
      const roleName = roleNames.get(position.jobRoleId);
      const teamName = position.teamId === null ? null : teamNames.get(position.teamId);
      if (roleName === undefined || (position.teamId !== null && teamName === undefined)) {
        malformedReference = true;
        break;
      }
      options.push(toAdminPositionOption(position, roleName, teamName ?? null));
    }
    state = malformedReference ? { status: "error" } : { status: "loaded", positions: options };
  }

  const reload = useCallback(() => setGeneration((current) => current + 1), []);
  return { state, reload };
}

export function usePositions() {
  const { request } = useSession();
  const { state: jobRolesState } = useJobRoles();
  const { state: teamsState } = useTeams();
  const catalogue = useAdminPositionOptions(request, jobRolesState, teamsState);
  const pickerCatalogue = usePositionOptions(request);
  const lifetime = useRef<AbortController | null>(null);
  const pending = useRef(false);
  useEffect(() => {
    const controller = new AbortController();
    lifetime.current = controller;
    return () => controller.abort();
  }, []);

  async function mutate<T>(
    operation: (request: ApiRequest) => Promise<T>,
    succeeded: (value: T) => boolean,
    failure: T,
  ): Promise<T> {
    const controller = lifetime.current;
    if (
      pending.current ||
      !controller ||
      controller.signal.aborted ||
      catalogue.state.status !== "loaded"
    )
      return failure;
    pending.current = true;
    try {
      const result = await operation((input, init = {}) =>
        request(input, { ...init, signal: controller.signal }),
      );
      if (controller.signal.aborted) return failure;
      if (succeeded(result)) {
        catalogue.reload();
        pickerCatalogue.reload();
      }
      return result;
    } catch {
      return failure;
    } finally {
      pending.current = false;
    }
  }

  function create(input: PositionInput): Promise<boolean> {
    return mutate(
      async (request) => (await createPosition(request, input)).status === "success",
      Boolean,
      false,
    );
  }
  function update(id: string, input: PositionInput): Promise<boolean> {
    return mutate(
      async (request) => {
        const result = await replacePosition(request, id, input);
        return result.status === "success" && result.position.id === id;
      },
      Boolean,
      false,
    );
  }
  function assign(id: string, userId: string): Promise<boolean> {
    return mutate(
      async (request) => {
        const result = await assignPositionOccupant(request, id, userId);
        return (
          result.status === "success" &&
          result.position.id === id &&
          result.position.occupant?.id === userId
        );
      },
      Boolean,
      false,
    );
  }
  function createPerson(input: UserInput): Promise<SaveUserResult["status"]> {
    return mutate(
      async (request) => {
        const result = await createUser(request, input);
        if (result.status === "success" && result.user.positionId !== input.positionId)
          return "failure";
        return result.status;
      },
      (status) => status === "success",
      "failure",
    );
  }
  async function remove(id: string): Promise<DeletePositionResult> {
    if (catalogue.state.status !== "loaded") return "failure";
    const position = catalogue.state.positions.find((candidate) => candidate.id === id);
    if (!position) return "failure";
    if (position.occupant !== null) return "occupied";
    if (catalogue.state.positions.some((candidate) => candidate.managerPositionId === id))
      return "has-reports";
    return mutate(
      (request) => deletePosition(request, id),
      (result) => result === "deleted",
      "failure",
    );
  }
  return {
    state: catalogue.state,
    positionOptionsState: pickerCatalogue.state,
    jobRolesState,
    teamsState,
    reload: catalogue.reload,
    create,
    update,
    assign,
    createPerson,
    remove,
  };
}
