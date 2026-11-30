import type { DirectoryListResponse, DirectoryPersonSummary } from "../../api/generated/types.gen";

export type DirectoryQuery = {
  query: string;
  page: number;
  size: number;
};

export type DirectoryPageData = DirectoryListResponse;

export function directoryDisplayName(person: DirectoryPersonSummary): string {
  const preferredName = person.friendlyName.trim();
  return preferredName.length > 0 ? preferredName : person.fullName;
}

export function directoryInitials(person: DirectoryPersonSummary): string {
  const parts = directoryDisplayName(person).trim().split(/\s+/u).filter(Boolean);
  if (parts.length === 0) return "";
  const selected = parts.length === 1 ? parts : [parts[0], parts.at(-1) ?? ""];
  return selected
    .map((part) => Array.from(part)[0] ?? "")
    .join("")
    .toLocaleUpperCase();
}
