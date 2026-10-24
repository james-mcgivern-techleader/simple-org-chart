import type { LocalRole } from "../../auth/session";
import type { JobRoleOption } from "../job-roles/model";
import type { TeamOption } from "../teams/model";

export type Profile = {
  id: string;
  fullName: string;
  email: string;
  managerId: string | null;
  teamId: TeamOption["id"] | null;
  jobRoleId: JobRoleOption["id"] | null;
  supplierName: string | null;
  roles: LocalRole[];
};

export type ProfileInput = Pick<
  Profile,
  "fullName" | "managerId" | "teamId" | "jobRoleId" | "supplierName"
>;

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function isNullableString(value: unknown): value is string | null {
  return value === null || typeof value === "string";
}

function isLocalRole(value: unknown): value is LocalRole {
  return value === "USER" || value === "ADMIN";
}

export function decodeProfile(value: unknown): Profile | null {
  if (!isRecord(value)) {
    return null;
  }
  const { id, fullName, email, managerId, teamId, jobRoleId, supplierName, roles } = value;
  if (
    typeof id !== "string"
    || typeof fullName !== "string"
    || typeof email !== "string"
    || !isNullableString(managerId)
    || !isNullableString(teamId)
    || !isNullableString(jobRoleId)
    || !isNullableString(supplierName)
    || (supplierName !== null && supplierName.length > 200)
    || !Array.isArray(roles)
    || !roles.every(isLocalRole)
  ) {
    return null;
  }
  return { id, fullName, email, managerId, teamId, jobRoleId, supplierName, roles };
}
