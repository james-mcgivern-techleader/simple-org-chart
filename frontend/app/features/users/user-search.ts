import type { UserSearchOption } from "./model";
import { searchIssue, searchSeed, type SearchIssue } from "../search/search-query";

export type UserSearchIssue = SearchIssue;

export function userSearchIssue(query: string): UserSearchIssue | null {
  return searchIssue(query);
}

export function userSearchSeed(query: string): string | null {
  return searchSeed(query);
}

export function filterUserSearchOptions<T extends Pick<UserSearchOption, "id" | "fullName">>(
  options: T[],
  query: string,
  excludedUserId?: string,
): T[] {
  const normalizedQuery = query.toLowerCase();
  return options.filter(
    (option) =>
      option.id !== excludedUserId && option.fullName.toLowerCase().includes(normalizedQuery),
  );
}
