import { Alert, Autocomplete, TextField } from "@mui/material";
import { useCallback, useEffect, useState, type ReactElement } from "react";

import type { ApiRequest } from "../../auth/session";
import { listPositionOptions, type PositionOptionListResult } from "./api";
import type { PositionOption } from "./model";

export type PositionOptionsState =
  { status: "loading" } | { status: "loaded"; positions: PositionOption[] } | { status: "error" };

export function usePositionOptions(
  request: ApiRequest,
  loadOptions: (request: ApiRequest) => Promise<PositionOptionListResult> = listPositionOptions,
): {
  state: PositionOptionsState;
  reload: () => void;
} {
  const [rawState, setRawState] = useState<
    | { generation: number; status: "loaded"; positions: PositionOption[] }
    | { generation: number; status: "error" }
  >({ generation: -1, status: "error" });
  const [generation, setGeneration] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    const abortable: ApiRequest = (input, init = {}) =>
      request(input, { ...init, signal: controller.signal });
    void loadOptions(abortable).then((result) => {
      if (controller.signal.aborted) return;
      setRawState(
        result.status === "success"
          ? { generation, status: "loaded", positions: result.positions }
          : { generation, status: "error" },
      );
    });
    return () => controller.abort();
  }, [generation, loadOptions, request]);

  let state: PositionOptionsState;
  if (rawState.generation !== generation) {
    state = { status: "loading" };
  } else {
    if (rawState.status === "error") {
      state = { status: "error" };
    } else {
      state = { status: "loaded", positions: rawState.positions };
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

function positionLabels(positions: PositionOption[]): Map<string, string> {
  const compactIds = positions.map((position) => position.id.replaceAll("-", ""));
  return new Map(
    positions.map((position, index) => {
      const name = position.fullName ?? "Vacant";
      const team = position.team === null ? "" : ` — Team: ${position.team}`;
      const compactId = compactIds[index];
      let suffixLength = 6;
      while (
        suffixLength < compactId.length &&
        compactIds.some(
          (candidate, candidateIndex) =>
            candidateIndex !== index &&
            candidate.slice(-suffixLength) === compactId.slice(-suffixLength),
        )
      ) {
        suffixLength += 1;
      }
      const shortId = compactId.slice(-suffixLength);
      return [position.id, `${name} — ${position.jobRole}${team} — Position ${shortId}`];
    }),
  );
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
  const labels = positionLabels(positions);
  const options =
    mode === "manager"
      ? positions.filter(
          (position) =>
            position.id !== currentPositionId &&
            (allowVacantManagers || position.fullName !== null),
        )
      : positions;
  const selected = positions.find((position) => position.id === positionId) ?? null;
  const unresolved = positionId !== null && positionsState.status === "loaded" && selected === null;

  return (
    <>
      <Autocomplete<PositionOption, false, boolean, false>
        disabled={disabled || positionsState.status !== "loaded"}
        disableClearable={required}
        getOptionDisabled={(option) =>
          mode === "assignment" && option.fullName !== null && option.id !== currentPositionId
        }
        getOptionKey={(option) => option.id}
        getOptionLabel={(option) => labels.get(option.id) ?? ""}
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
      {unresolved && (
        <Alert severity="error">We couldn’t resolve this position. Reload the page.</Alert>
      )}
      {positionsState.status === "error" && (
        <Alert severity="error">We couldn’t load positions. Please try again.</Alert>
      )}
    </>
  );
}
