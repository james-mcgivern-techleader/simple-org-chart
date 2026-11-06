import type { User } from "./model";

export type HealthFilter = "without-team" | "incomplete-profile";

export function decodeHealthFilter(value: string | null): HealthFilter | null {
  return value === "without-team" || value === "incomplete-profile" ? value : null;
}

export function applyHealthFilter(users: User[], filter: HealthFilter | null): User[] {
  if (filter === "without-team") return users.filter((user) => user.teamId === null);
  if (filter === "incomplete-profile") return users.filter((user) => user.jobRoleId === null);
  return users;
}
