import type { JobRoleResponse, JobRoleRequest } from "../../api/generated/types.gen";

export type JobRole = JobRoleResponse;
export type JobRoleOption = JobRole;
export type JobRoleInput = JobRoleRequest;

export function toJobRoleOption(jobRole: JobRole): JobRoleOption {
  return { id: jobRole.id, name: jobRole.name };
}
