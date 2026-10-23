import type { ManagerOption } from "./model";

export type ManagerSearchIssue = "too-short" | "leading-whitespace" | "too-long";

export function managerSearchIssue(query: string): ManagerSearchIssue | null {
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

export function managerSearchSeed(query: string): string | null {
  if (managerSearchIssue(query) !== null) {
    return null;
  }
  return query.slice(0, 3).toLowerCase();
}

export function filterManagerOptions(
  options: ManagerOption[],
  query: string,
  editedUserId: string,
): ManagerOption[] {
  const normalizedQuery = query.toLowerCase();
  return options.filter((option) => (
    option.id !== editedUserId && option.fullName.toLowerCase().includes(normalizedQuery)
  ));
}
