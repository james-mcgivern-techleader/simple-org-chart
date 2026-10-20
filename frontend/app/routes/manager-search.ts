export interface ManagerOption {
  id: string;
  fullName: string;
  email: string;
  jobRoleId: string | null;
}

export type ManagerSearchIssue = "too-short" | "leading-whitespace" | "too-long";

export function decodeManagerOption(value: unknown): ManagerOption | null {
  if (typeof value !== "object" || value === null || Array.isArray(value)) {
    return null;
  }

  const option = value as Record<string, unknown>;
  if (
    typeof option.id !== "string"
    || typeof option.fullName !== "string"
    || typeof option.email !== "string"
    || (typeof option.jobRoleId !== "string" && option.jobRoleId !== null)
  ) {
    return null;
  }

  return {
    id: option.id,
    fullName: option.fullName,
    email: option.email,
    jobRoleId: option.jobRoleId,
  };
}

export function decodeManagerOptions(value: unknown): ManagerOption[] | null {
  if (!Array.isArray(value)) {
    return null;
  }

  const options = value.map(decodeManagerOption);
  return options.every((option): option is ManagerOption => option !== null) ? options : null;
}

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
