export type HealthFilter = "without-team" | "incomplete-profile";

export function decodeHealthFilter(value: string | null): HealthFilter | null {
  return value === "without-team" || value === "incomplete-profile" ? value : null;
}
