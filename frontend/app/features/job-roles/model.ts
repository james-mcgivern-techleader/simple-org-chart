export type JobRole = {
  id: string;
  name: string;
};

export type JobRoleOption = JobRole;

export type JobRoleInput = Pick<JobRole, "name">;

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}

export function decodeJobRole(value: unknown): JobRole | null {
  if (!isRecord(value) || typeof value.id !== "string" || typeof value.name !== "string") {
    return null;
  }
  return { id: value.id, name: value.name };
}

export function decodeJobRoles(value: unknown): JobRole[] | null {
  if (!Array.isArray(value)) {
    return null;
  }
  const jobRoles: JobRole[] = [];
  for (const item of value) {
    const jobRole = decodeJobRole(item);
    if (!jobRole) {
      return null;
    }
    jobRoles.push(jobRole);
  }
  return jobRoles;
}

export function toJobRoleOption(jobRole: JobRole): JobRoleOption {
  return { id: jobRole.id, name: jobRole.name };
}
