import type { SetupResponse } from "../../api/generated/types.gen";

export type SetupStep = Exclude<SetupResponse["step"], "UNCLAIMED" | undefined>;

export type SetupOwnerState = {
  access: "OWNER";
  step: SetupStep;
  jobRoleId?: string;
  teamId?: string;
};

export type SetupWaitingState = { access: "WAITING" };
export type SetupState = SetupOwnerState | SetupWaitingState;

// eslint-disable-next-line complexity -- legacy complexity debt
export function toSetupState(value: SetupResponse): SetupState | null {
  const { access, step, jobRoleId, teamId } = value;
  if (access === "WAITING") {
    return step === undefined && jobRoleId === undefined && teamId === undefined
      ? { access: "WAITING" }
      : null;
  }
  if (step === undefined || step === "UNCLAIMED") return null;
  if (step !== "JOB_ROLE" && jobRoleId === undefined) return null;
  if (step === "JOB_ROLE" && (jobRoleId !== undefined || teamId !== undefined)) return null;
  if (step === "TEAM" && teamId !== undefined) return null;
  return { access, step, ...(jobRoleId ? { jobRoleId } : {}), ...(teamId ? { teamId } : {}) };
}
