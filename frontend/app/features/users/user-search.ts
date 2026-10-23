import type { UserSearchOption } from "./model";

export type UserSearchIssue = "too-short" | "leading-whitespace" | "too-long";

export function userSearchIssue(query: string): UserSearchIssue | null {
  if (/^\s/u.test(query)) {
    return "leading-whitespace";
  }
  if (query.length < 3) {
    return "too-short";
  }
  if (query.length > 200) {
    return "too-long";
  }
  return null;
}

export function userSearchSeed(query: string): string | null {
  if (userSearchIssue(query) !== null) {
    return null;
  }
  return query.slice(0, 3).toLowerCase();
}

export function filterUserSearchOptions<T extends Pick<UserSearchOption, "id" | "fullName">>(
  options: T[],
  query: string,
  excludedUserId?: string,
): T[] {
  const normalizedQuery = query.toLowerCase();
  return options.filter((option) => (
    option.id !== excludedUserId && option.fullName.toLowerCase().includes(normalizedQuery)
  ));
}
