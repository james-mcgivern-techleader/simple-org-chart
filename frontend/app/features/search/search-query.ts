export type SearchIssue = "too-short" | "leading-whitespace" | "too-long";

export function searchIssue(query: string): SearchIssue | null {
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

export function searchSeed(query: string): string | null {
  if (searchIssue(query) !== null) {
    return null;
  }
  return query.slice(0, 3).toLowerCase();
}
