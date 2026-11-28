import type {
  UserListResponse,
  UserResponse,
  UserSearchResponse,
} from "../../api/generated/types.gen";

export type User = UserResponse;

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

export type UserPage = UserListResponse;
export type UserSearchOption = UserSearchResponse;
export type ManagerOption = UserSearchOption;

const supplierWhitespace =
  "\t\n\u000b\f\r \u00a0\u1680\u2000\u2001\u2002\u2003\u2004\u2005\u2006\u2007\u2008\u2009\u200a\u2028\u2029\u202f\u205f\u3000\ufeff";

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
