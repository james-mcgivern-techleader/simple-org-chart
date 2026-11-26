import type { LocalRole } from "../../auth/session";
import { isUuid } from "../positions/model";

export type User = {
  id: string;
  fullName: string;
  email: string;
  positionId: string | null;
  supplierName: string | null;
  roles: LocalRole[];
};

export type UserInput = Omit<User, "id" | "positionId"> & { positionId: string };
export type UserDraft = Omit<UserInput, "positionId"> & { positionId: string | null };

export type UserListField = "fullName" | "email" | "team" | "jobRole" | "supplierName";
export type UserSortDirection = "asc" | "desc";
export type UserHealthFilter = "without-team" | "incomplete-profile";

export type UserPageQuery = {
  page: number;
  size: 25 | 50 | 100;
  sortField: UserListField;
  sortDirection: UserSortDirection;
  searchField: UserListField;
  searchQuery: string;
  healthFilter: UserHealthFilter | null;
};

export type UserPage = {
  users: User[];
  page: number;
  size: 25 | 50 | 100;
  totalElements: number;
  totalPages: number;
};

// Optional display fields keep staged chart/search consumers compiling; wire decoders never accept them.
export type UserSearchOption = {
  id: string;
  fullName: string;
  email: string;
  positionId?: string | null;
  jobRoleId?: string | null;
  jobRoleName?: string | null;
};

export type ManagerOption = UserSearchOption;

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

const supplierWhitespace = "\t\n\u000b\f\r \u00a0\u1680\u2000\u2001\u2002\u2003\u2004\u2005\u2006\u2007\u2008\u2009\u200a\u2028\u2029\u202f\u205f\u3000\ufeff";

export function normalizeSupplierName(value: string | null): string | null {
  if (value === null) return null;
  let start = 0;
  let end = value.length;
  while (start < end && supplierWhitespace.includes(value[start])) start++;
  while (end > start && supplierWhitespace.includes(value[end - 1])) end--;
  const normalized = value.slice(start, end);
  if (normalized.length > 200) throw new Error("Supplier name must be at most 200 characters");
  return normalized === "" ? null : normalized;
}

export function decodeUser(value: unknown): User | null {
  if (!isRecord(value)
    || !hasExactKeys(value, ["id", "fullName", "email", "positionId", "roles", "supplierName"])
    || !isUuid(value.id)
    || typeof value.fullName !== "string"
    || typeof value.email !== "string"
    || !isNullableUuid(value.positionId)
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
    supplierName: value.supplierName,
    roles: value.roles,
  };
}

export function decodeUsers(value: unknown): User[] | null {
  if (!Array.isArray(value)) return null;
  const users: User[] = [];
  for (const candidate of value) {
    const user = decodeUser(candidate);
    if (user === null) return null;
    users.push(user);
  }
  return users;
}

export function decodeUserPage(value: unknown): UserPage | null {
  if (!isRecord(value)
    || !hasExactKeys(value, ["users", "page", "size", "totalElements", "totalPages"])) return null;
  const users = decodeUsers(value.users);
  const { page, size, totalElements, totalPages } = value;
  if (users === null
    || !Number.isSafeInteger(page) || (page as number) < 0
    || (size !== 25 && size !== 50 && size !== 100)
    || !Number.isSafeInteger(totalElements) || (totalElements as number) < 0
    || !Number.isSafeInteger(totalPages) || (totalPages as number) < 0
    || totalPages !== (totalElements === 0 ? 0 : Math.ceil((totalElements as number) / size))
    || users.length > size) return null;
  return {
    users, page: page as number, size,
    totalElements: totalElements as number, totalPages: totalPages as number,
  };
}

export function decodeUserSearchOption(value: unknown): UserSearchOption | null {
  if (!isRecord(value)
    || !hasExactKeys(value, ["id", "fullName", "email", "positionId"])
    || !isUuid(value.id)
    || typeof value.fullName !== "string"
    || typeof value.email !== "string"
    || !isNullableUuid(value.positionId)) return null;
  return {
    id: value.id, fullName: value.fullName, email: value.email, positionId: value.positionId,
  };
}

export function decodeUserSearchOptions(value: unknown): UserSearchOption[] | null {
  if (!Array.isArray(value)) return null;
  const options: UserSearchOption[] = [];
  for (const candidate of value) {
    const option = decodeUserSearchOption(candidate);
    if (option === null) return null;
    options.push(option);
  }
  return options;
}

export function decodeManagerOption(value: unknown): ManagerOption | null {
  return decodeUserSearchOption(value);
}
