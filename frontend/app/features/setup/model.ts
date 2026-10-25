export type SetupStep = "JOB_ROLE" | "TEAM" | "PROFILE" | "COMPLETE";

export type SetupOwnerState = {
  access: "OWNER";
  step: SetupStep;
  jobRoleId?: string;
  teamId?: string;
};

export type SetupWaitingState = { access: "WAITING" };
export type SetupState = SetupOwnerState | SetupWaitingState;

function record(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function uuid(value: unknown): value is string {
  return typeof value === "string"
    && /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(value);
}

export function decodeSetupState(value: unknown): SetupState | null {
  if (!record(value) || typeof value.access !== "string") return null;
  const keys = Object.keys(value);
  if (value.access === "WAITING") {
    return keys.length === 1 ? { access: "WAITING" } : null;
  }
  if (value.access !== "OWNER" || typeof value.step !== "string") return null;
  if (!keys.every((key) => ["access", "step", "jobRoleId", "teamId"].includes(key))) return null;
  if (!["JOB_ROLE", "TEAM", "PROFILE", "COMPLETE"].includes(value.step)) return null;
  if (value.jobRoleId !== undefined && !uuid(value.jobRoleId)) return null;
  if (value.teamId !== undefined && !uuid(value.teamId)) return null;
  if (value.step !== "JOB_ROLE" && !uuid(value.jobRoleId)) return null;
  if (value.step === "JOB_ROLE" && (value.jobRoleId !== undefined || value.teamId !== undefined)) return null;
  if (value.step === "TEAM" && value.teamId !== undefined) return null;
  return value as SetupOwnerState;
}
