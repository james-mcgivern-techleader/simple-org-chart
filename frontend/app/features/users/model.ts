import type { LocalRole } from "../../auth/session";

export type User = {
  id: string;
  fullName: string;
  email: string;
  managerId: string | null;
  teamId: string | null;
  jobRoleId: string | null;
  supplierName: string | null;
  roles: LocalRole[];
};

export type UserInput = Omit<User, "id">;

export type UserDraft = UserInput;

export type ManagerOption = Pick<User, "id" | "fullName" | "email" | "jobRoleId">;

export type UserSearchOption = ManagerOption & {
  jobRoleName: string | null;
};

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function isNullableString(value: unknown): value is string | null {
  return value === null || typeof value === "string";
}

function isLocalRole(value: unknown): value is LocalRole {
  return value === "USER" || value === "ADMIN";
}

export function normalizeSupplierName(value: string | null): string | null {
  if (value === null) return null;
  const normalized = value.trim();
  return normalized === "" ? null : normalized;
}

export function decodeUser(value: unknown): User | null {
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
    || roles.length === 0
    || !roles.every(isLocalRole)
  ) {
    return null;
  }
  return { id, fullName, email, managerId, teamId, jobRoleId, supplierName, roles };
}

export function decodeUsers(value: unknown): User[] | null {
  if (!Array.isArray(value)) {
    return null;
  }
  const users: User[] = [];
  for (const item of value) {
    const user = decodeUser(item);
    if (!user) {
      return null;
    }
    users.push(user);
  }
  return users;
}

export function decodeManagerOption(value: unknown): ManagerOption | null {
  if (!isRecord(value)) {
    return null;
  }
  const { id, fullName, email, jobRoleId } = value;
  if (
    typeof id !== "string"
    || typeof fullName !== "string"
    || typeof email !== "string"
    || !isNullableString(jobRoleId)
  ) {
    return null;
  }
  return { id, fullName, email, jobRoleId };
}

export function decodeUserSearchOption(value: unknown): UserSearchOption | null {
  if (!isRecord(value)) {
    return null;
  }
  const { id, fullName, email, jobRoleId, jobRoleName } = value;
  if (
    typeof id !== "string"
    || typeof fullName !== "string"
    || typeof email !== "string"
    || !isNullableString(jobRoleId)
    || !isNullableString(jobRoleName)
  ) {
    return null;
  }
  return { id, fullName, email, jobRoleId, jobRoleName };
}

export function decodeUserSearchOptions(value: unknown): UserSearchOption[] | null {
  if (!Array.isArray(value)) {
    return null;
  }
  const options: UserSearchOption[] = [];
  for (const item of value) {
    const option = decodeUserSearchOption(item);
    if (!option) {
      return null;
    }
    options.push(option);
  }
  return options;
}
