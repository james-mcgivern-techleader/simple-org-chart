import type { LocalRole } from "../../auth/session";
import { isUuid } from "../positions/model";

export type Profile = {
  id: string;
  fullName: string;
  email: string;
  positionId: string | null;
  managerPositionId: string | null;
  teamId: string | null;
  jobRoleId: string | null;
  supplierName: string | null;
  roles: LocalRole[];
};

export type ProfileInput = Pick<
  Profile,
  "fullName" | "managerPositionId" | "teamId" | "jobRoleId" | "supplierName"
>;

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function hasExactKeys(value: Record<string, unknown>, keys: readonly string[]): boolean {
  const actual = Object.keys(value);
  return actual.length === keys.length && keys.every((key) => Object.hasOwn(value, key));
}

function isNullableUuid(value: unknown): value is string | null {
  return value === null || isUuid(value);
}

function isLocalRole(value: unknown): value is LocalRole {
  return value === "USER" || value === "ADMIN";
}

function hasValidRoles(value: unknown): value is LocalRole[] {
  return Array.isArray(value)
    && value.length > 0
    && value.every(isLocalRole)
    && value.includes("USER")
    && new Set(value).size === value.length;
}

export function decodeProfile(value: unknown): Profile | null {
  if (!isRecord(value)
    || !hasExactKeys(value, [
      "id", "fullName", "email", "positionId", "managerPositionId", "teamId", "jobRoleId",
      "roles", "supplierName",
    ])
    || !isUuid(value.id)
    || typeof value.fullName !== "string"
    || typeof value.email !== "string"
    || !isNullableUuid(value.positionId)
    || !isNullableUuid(value.managerPositionId)
    || !isNullableUuid(value.teamId)
    || !isNullableUuid(value.jobRoleId)
    || (value.supplierName !== null && typeof value.supplierName !== "string")
    || (typeof value.supplierName === "string" && value.supplierName.length > 200)
    || !hasValidRoles(value.roles)) {
    return null;
  }
  return {
    id: value.id,
    fullName: value.fullName,
    email: value.email,
    positionId: value.positionId,
    managerPositionId: value.managerPositionId,
    teamId: value.teamId,
    jobRoleId: value.jobRoleId,
    supplierName: value.supplierName,
    roles: value.roles,
  };
}
