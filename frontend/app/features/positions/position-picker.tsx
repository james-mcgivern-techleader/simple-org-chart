import { Alert, Autocomplete, TextField } from "@mui/material";
import { useCallback, useEffect, useState, type ReactElement } from "react";

import type { ApiRequest } from "../../auth/session";
import type { JobRoleLoadState } from "../job-roles/use-job-roles";
import type { TeamLoadState } from "../teams/use-teams";
import { listPositions } from "./api";
import { toPositionOption, type Position, type PositionOption } from "./model";

export type PositionOptionsState =
  | { status: "loading" }
  | { status: "loaded"; positions: PositionOption[] }
  | { status: "error" };

export function usePositionOptions(
  request: ApiRequest,
  jobRolesState: JobRoleLoadState,
  teamsState: TeamLoadState,
): { state: PositionOptionsState; reload: () => void } {
  const [rawState, setRawState] = useState<
    | { generation: number; status: "loaded"; positions: Position[] }
    | { generation: number; status: "error" }
  >({ generation: -1, status: "error" });
  const [generation, setGeneration] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    const abortable: ApiRequest = (input, init = {}) => request(input, { ...init, signal: controller.signal });
    void listPositions(abortable).then((result) => {
      if (controller.signal.aborted) return;
      setRawState(result.status === "success"
        ? { generation, status: "loaded", positions: result.positions }
        : { generation, status: "error" });
    });
    return () => controller.abort();
  }, [generation, request]);

  let state: PositionOptionsState;
  if (rawState.generation !== generation) {
    state = { status: "loading" };
  } else {
    if (rawState.status === "error" || jobRolesState.status === "error" || teamsState.status === "error") {
      state = { status: "error" };
    } else if (jobRolesState.status !== "loaded" || teamsState.status !== "loaded") {
      state = { status: "loading" };
    } else {
      const roleNames = new Map(jobRolesState.jobRoles.map((role) => [role.id, role.name]));
      const teamNames = new Map(teamsState.teams.map((team) => [team.id, team.name]));
      const options: PositionOption[] = [];
      let malformedReference = false;
      for (const position of rawState.positions) {
        const roleName = roleNames.get(position.jobRoleId);
        const teamName = position.teamId === null ? null : teamNames.get(position.teamId);
        if (roleName === undefined || (position.teamId !== null && teamName === undefined)) {
          malformedReference = true;
          break;
        }
        options.push(toPositionOption(position, roleName, teamName ?? null));
      }
      state = malformedReference ? { status: "error" } : { status: "loaded", positions: options };
    }
  }

  const reload = useCallback(() => setGeneration((current) => current + 1), []);
  return { state, reload };
}

type PositionPickerProps = {
  currentPositionId?: string | null;
  disabled: boolean;
  label: string;
  mode: "assignment" | "manager";
  onPositionIdChange: (positionId: string | null) => void;
  positionId: string | null;
  positionsState: PositionOptionsState;
  required?: boolean;
  allowVacantManagers?: boolean;
};

function label(option: PositionOption): string {
  return option.occupant === null
    ? `Vacant — ${option.jobRoleName}`
    : `${option.occupant.fullName} — ${option.jobRoleName}`;
}

export function PositionPicker({
  allowVacantManagers = false,
  currentPositionId = null,
  disabled,
  label: inputLabel,
  mode,
  onPositionIdChange,
  positionId,
  positionsState,
  required = false,
}: PositionPickerProps): ReactElement {
  const positions = positionsState.status === "loaded" ? positionsState.positions : [];
  const options = mode === "manager"
    ? positions.filter((position) => position.id !== currentPositionId
      && (allowVacantManagers || position.occupant !== null))
    : positions;
  const selected = positions.find((position) => position.id === positionId) ?? null;
  const unresolved = positionId !== null && positionsState.status === "loaded" && selected === null;

  return (
    <>
      <Autocomplete<PositionOption, false, boolean, false>
        disabled={disabled || positionsState.status !== "loaded"}
        disableClearable={required}
        getOptionDisabled={(option) => mode === "assignment"
          && option.occupant !== null
          && option.id !== currentPositionId}
        getOptionLabel={label}
        isOptionEqualToValue={(option, value) => option.id === value.id}
        loading={positionsState.status === "loading"}
        noOptionsText={mode === "assignment" ? "No vacant positions found" : "No managers found"}
        onChange={(_event, option) => onPositionIdChange(option?.id ?? null)}
        options={options}
        renderInput={(parameters) => (
          <TextField {...parameters} label={inputLabel} required={required} />
        )}
        value={selected}
      />
      {unresolved && <Alert severity="error">We couldn’t resolve this position. Reload the page.</Alert>}
      {positionsState.status === "error" && (
        <Alert severity="error">We couldn’t load positions. Please try again.</Alert>
      )}
    </>
  );
}
