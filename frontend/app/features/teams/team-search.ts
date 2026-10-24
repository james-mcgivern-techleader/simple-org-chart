import type { TeamSearchOption } from "./model";

export function filterTeamSearchOptions<T extends Pick<TeamSearchOption, "name">>(
  options: T[],
  query: string,
): T[] {
  const normalizedQuery = query.toLowerCase();
  return options.filter((option) => option.name.toLowerCase().includes(normalizedQuery));
}
