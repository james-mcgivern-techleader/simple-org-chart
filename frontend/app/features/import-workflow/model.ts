export type Etagged<T> = T & { etag: string };

export type ImportWorkflow<D, P> =
  | { kind: "empty" }
  | { kind: "draft"; draft: Etagged<D> }
  | { kind: "preview"; preview: Etagged<P> };

export type ImportRequestPassthrough =
  | { status: "anonymous" }
  | { status: "access-denied" };

export type ImportMutationFailure =
  | ImportRequestPassthrough
  | { status: "changed" }
  | { status: "failure" }
  | { status: "indeterminate" };

export type ConfirmImportResult<R> =
  | { status: "success"; result: R }
  | { status: "stale" }
  | { status: "not-confirmable" }
  | { status: "key-reused" }
  | { status: "failure"; indeterminate: boolean };

export type ImportErrorEnvelope = {
  status: number;
  code: string;
  message: string;
  path: string;
  issues?: unknown;
  workflow?: unknown;
};

export function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

export function isStrongEtag(value: unknown): value is string {
  if (typeof value !== "string" || value.length < 3 || value[0] !== '"' || value.at(-1) !== '"') return false;
  return [...value.slice(1, -1)].every((character) => {
    const code = character.charCodeAt(0);
    return code > 0x20 && code < 0x7f && character !== '"';
  });
}

export function isCanonicalUuid(value: unknown): value is string {
  return typeof value === "string"
    && /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/.test(value);
}
