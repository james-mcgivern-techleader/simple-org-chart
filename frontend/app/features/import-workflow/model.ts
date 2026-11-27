import type { ApiError } from "../../api/generated/types.gen";
import { zStrongEtag } from "../../api/generated/zod.gen";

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

export type ImportErrorEnvelope = ApiError;

// The wire envelope has optional bodies; the UI projection selects the active one.
export type ImportWorkflowPayload<D, P> = {
  kind: "empty" | "draft" | "preview";
  draft?: D;
  preview?: P;
};

export function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

export function isStrongEtag(value: unknown): value is string {
  return zStrongEtag.safeParse(value).success;
}
