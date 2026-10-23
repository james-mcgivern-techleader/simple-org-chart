import type { ManagerOption } from "./model";
import {
  filterUserSearchOptions,
  userSearchIssue,
  userSearchSeed,
  type UserSearchIssue,
} from "./user-search";

export type ManagerSearchIssue = UserSearchIssue;

export function managerSearchIssue(query: string): ManagerSearchIssue | null {
  return userSearchIssue(query);
}

export function managerSearchSeed(query: string): string | null {
  return userSearchSeed(query);
}

export function filterManagerOptions(
  options: ManagerOption[],
  query: string,
  editedUserId: string,
): ManagerOption[] {
  return filterUserSearchOptions(options, query, editedUserId);
}
