import {
  zApiError,
  zCreateJobRoleResponse,
  zListJobRolesResponse,
  zReplaceJobRoleResponse,
} from "../../api/generated/zod.gen";
import { parseApiResponse } from "../../api/parse-response";
import type { ApiRequest } from "../../auth/session";
import type { JobRole, JobRoleInput } from "./model";

export type JobRoleListResult = { status: "success"; jobRoles: JobRole[] } | { status: "failure" };

export type JobRoleMutationResult = { status: "success"; jobRole: JobRole } | { status: "failure" };

export type DeleteJobRoleResult = "deleted" | "in-use" | "failure";

const jsonHeaders = {
  Accept: "application/json",
  "Content-Type": "application/json",
};

export async function listJobRoles(request: ApiRequest): Promise<JobRoleListResult> {
  try {
    const result = await request("/api/job-roles");
    if (result.kind !== "success" || !result.response.ok) {
      return { status: "failure" };
    }
    const jobRoles = parseApiResponse(zListJobRolesResponse, await result.response.json());
    return jobRoles ? { status: "success", jobRoles } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}

async function saveJobRole(
  request: ApiRequest,
  path: string,
  method: "POST" | "PUT",
  input: JobRoleInput,
): Promise<JobRoleMutationResult> {
  try {
    const result = await request(path, {
      method,
      headers: jsonHeaders,
      body: JSON.stringify(input),
    });
    if (result.kind !== "success" || !result.response.ok) {
      return { status: "failure" };
    }
    const jobRole = parseApiResponse(
      method === "POST" ? zCreateJobRoleResponse : zReplaceJobRoleResponse,
      await result.response.json(),
    );
    return jobRole ? { status: "success", jobRole } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}

export function createJobRole(
  request: ApiRequest,
  input: JobRoleInput,
): Promise<JobRoleMutationResult> {
  return saveJobRole(request, "/api/job-roles", "POST", input);
}

export function updateJobRole(
  request: ApiRequest,
  id: string,
  input: JobRoleInput,
): Promise<JobRoleMutationResult> {
  return saveJobRole(request, `/api/job-roles/${id}`, "PUT", input);
}

export async function deleteJobRole(request: ApiRequest, id: string): Promise<DeleteJobRoleResult> {
  try {
    const result = await request(`/api/job-roles/${id}`, { method: "DELETE" });
    if (result.kind !== "success") {
      return "failure";
    }
    if (result.response.ok) {
      return "deleted";
    }
    if (result.response.status !== 409) {
      return "failure";
    }
    const error = parseApiResponse(zApiError, await result.response.json());
    return error?.code === "JOB_ROLE_IN_USE" ? "in-use" : "failure";
  } catch {
    return "failure";
  }
}
