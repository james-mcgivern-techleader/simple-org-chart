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

// Pinned ECMAScript trim whitespace; keep identical to SupplierNames.java.
// Only leading/trailing characters are removed. Length counts UTF-16 code units.
const supplierWhitespace = "\t\n\u000b\f\r \u00a0\u1680\u2000\u2001\u2002\u2003\u2004\u2005\u2006\u2007\u2008\u2009\u200a\u2028\u2029\u202f\u205f\u3000\ufeff";

export function normalizeSupplierName(value: string | null): string | null {
  if (value === null) return null;
  let start = 0;
  let end = value.length;
  while (start < end && supplierWhitespace.includes(value[start])) start++;
  while (end > start && supplierWhitespace.includes(value[end - 1])) end--;
  const normalized = value.slice(start, end);
  if (normalized.length > 200) {
    throw new Error("Supplier name must be at most 200 characters");
  }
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

export function decodeUserPage(value: unknown): UserPage | null {
  if (!isRecord(value)) return null;
  const { users: rawUsers, page, size, totalElements, totalPages } = value;
  const users = decodeUsers(rawUsers);
  if (
    users === null
    || !Number.isSafeInteger(page)
    || (page as number) < 0
    || (size !== 25 && size !== 50 && size !== 100)
    || !Number.isSafeInteger(totalElements)
    || (totalElements as number) < 0
    || !Number.isSafeInteger(totalPages)
    || (totalPages as number) < 0
    || totalPages !== (totalElements === 0 ? 0 : Math.ceil((totalElements as number) / size))
    || users.length > size
  ) {
    return null;
  }
  return {
    users,
    page: page as number,
    size,
    totalElements: totalElements as number,
    totalPages: totalPages as number,
  };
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
