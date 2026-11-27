import type { ApiRequest } from "../../auth/session";
import type {
  ConfirmImportResult,
  ImportMutationFailure,
  ImportRequestPassthrough,
} from "../import-workflow/model";
import {
  classifyImportMutationFailure,
  decodeImportError,
  decodeWorkflowEnvelope,
  decodeWorkflowResponse,
  importRequestPassthrough,
  readImportJson,
  requestImportConfirmation,
} from "../import-workflow/protocol";
import {
  decodeOrganisationImportConfirmationResult,
  decodeOrganisationImportDraft,
  decodeOrganisationImportIssue,
  decodeOrganisationImportPreview,
  type OrganisationExistingEmailStrategy,
  type OrganisationImportConfirmationResult,
  type OrganisationImportDraft,
  type OrganisationImportIssue,
  type OrganisationImportPreview,
  type OrganisationImportWorkflow,
  type TeamColourDecision,
} from "./model";

type Auth = ImportRequestPassthrough;
export type OrganisationMutationFailure = ImportMutationFailure;
export type ConfirmOrganisationImportPreviewResult = ConfirmImportResult<OrganisationImportConfirmationResult>;
const defaultFilename = "organisation-data.json";

async function workflow(response: Response): Promise<OrganisationImportWorkflow | null> {
  return decodeWorkflowResponse(response, decodeOrganisationImportDraft, decodeOrganisationImportPreview);
}

async function draft(response: Response, status: number): Promise<OrganisationImportDraft | null> {
  if (response.status !== status) return null;
  const decoded = await workflow(response);
  return decoded?.kind === "draft" ? decoded.draft : null;
}

async function preview(response: Response, status: number): Promise<OrganisationImportPreview | null> {
  if (response.status !== status) return null;
  const decoded = await workflow(response);
  return decoded?.kind === "preview" ? decoded.preview : null;
}

function filename(header: string | null): string {
  const match = /^attachment;\s*filename="([^"]+)"$/i.exec(header ?? "");
  const value = match?.[1];
  const safeCharacters = value !== undefined && [...value].every((character) => {
    const code = character.charCodeAt(0);
    return character !== "/" && character !== "\\" && code >= 0x20 && code !== 0x7f;
  });
  return value && safeCharacters && /^[A-Za-z0-9][A-Za-z0-9._ -]*\.json$/.test(value)
    && value !== "." && value !== ".." ? value : defaultFilename;
}

export async function exportOrganisation(
  request: ApiRequest,
): Promise<{ status: "success"; blob: Blob; filename: string } | Auth | { status: "failure" }> {
  try {
    const result = await request("/api/organisation-export", {
      method: "GET", headers: { Accept: "application/json" },
    });
    const direct = importRequestPassthrough(result);
    if (direct) return direct;
    if (result.kind !== "success" || result.response.status !== 200) return { status: "failure" };
    return {
      status: "success",
      blob: await result.response.blob(),
      filename: filename(result.response.headers.get("Content-Disposition")),
    };
  } catch {
    return { status: "failure" };
  }
}

export async function loadOrganisationImportWorkflow(
  request: ApiRequest,
): Promise<{ status: "success"; workflow: OrganisationImportWorkflow } | Auth | { status: "failure" }> {
  try {
    const result = await request("/api/imports/organisation/workflow", {
      method: "GET", headers: { Accept: "application/json" },
    });
    const direct = importRequestPassthrough(result);
    if (direct) return direct;
    if (result.kind !== "success" || result.response.status !== 200) return { status: "failure" };
    const decoded = await workflow(result.response);
    return decoded ? { status: "success", workflow: decoded } : { status: "failure" };
  } catch {
    return { status: "failure" };
  }
}

function uploadIssues(value: unknown): OrganisationImportIssue[] | null {
  const error = decodeImportError(value, 422);
  if (error?.code !== "IMPORT_DRAFT_INVALID" || !Array.isArray(error.issues)) return null;
  const issues = error.issues.map(decodeOrganisationImportIssue);
  return issues.every((issue): issue is OrganisationImportIssue => issue !== null) ? issues : null;
}

export async function createOrganisationImportDraft(
  request: ApiRequest,
  file: File,
  existingEmailStrategy: OrganisationExistingEmailStrategy,
): Promise<{ status: "success"; draft: OrganisationImportDraft }
  | { status: "upload-rejected"; issues: OrganisationImportIssue[] } | OrganisationMutationFailure> {
  const form = new FormData();
  form.append("file", file);
  form.append("settings", new Blob([JSON.stringify({ existingEmailStrategy })], { type: "application/json" }));
  try {
    const result = await request("/api/imports/organisation/drafts", {
      method: "POST", headers: { Accept: "application/json" }, body: form,
    });
    const direct = importRequestPassthrough(result);
    if (direct) return direct;
    if (result.kind !== "success") return { status: "indeterminate" };
    if (result.response.status === 201) {
      const decoded = await draft(result.response, 201);
      return decoded ? { status: "success", draft: decoded } : { status: "indeterminate" };
    }
    if (result.response.status === 422) {
      const issues = uploadIssues(await readImportJson(result.response));
      return issues ? { status: "upload-rejected", issues } : { status: "indeterminate" };
    }
    return classifyImportMutationFailure(result.response);
  } catch {
    return { status: "indeterminate" };
  }
}

export async function updateOrganisationImportResolutions(
  request: ApiRequest,
  id: string,
  etag: string,
  existingEmailStrategy: OrganisationExistingEmailStrategy,
  teamColourDecisions: TeamColourDecision[],
): Promise<{ status: "success"; draft: OrganisationImportDraft } | OrganisationMutationFailure> {
  try {
    const result = await request(`/api/imports/organisation/drafts/${encodeURIComponent(id)}`, {
      method: "PUT",
      headers: { Accept: "application/json", "Content-Type": "application/json", "If-Match": etag },
      body: JSON.stringify({ existingEmailStrategy, teamColourDecisions }),
    });
    const direct = importRequestPassthrough(result);
    if (direct) return direct;
    if (result.kind !== "success") return { status: "indeterminate" };
    if (result.response.status === 200) {
      const decoded = await draft(result.response, 200);
      return decoded ? { status: "success", draft: decoded } : { status: "indeterminate" };
    }
    return classifyImportMutationFailure(result.response);
  } catch {
    return { status: "indeterminate" };
  }
}

export async function generateOrganisationImportPreview(
  request: ApiRequest,
  id: string,
  etag: string,
): Promise<{ status: "success"; preview: OrganisationImportPreview }
  | { status: "draft-invalid"; draft: OrganisationImportDraft } | OrganisationMutationFailure> {
  try {
    const result = await request(`/api/imports/organisation/drafts/${encodeURIComponent(id)}/previews`, {
      method: "POST", headers: { Accept: "application/json", "If-Match": etag },
    });
    const direct = importRequestPassthrough(result);
    if (direct) return direct;
    if (result.kind !== "success") return { status: "indeterminate" };
    if (result.response.status === 201) {
      const decoded = await preview(result.response, 201);
      return decoded ? { status: "success", preview: decoded } : { status: "indeterminate" };
    }
    if (result.response.status === 422) {
      const payload = await readImportJson(result.response);
      const error = decodeImportError(payload, 422);
      const recovered = error?.code === "IMPORT_DRAFT_INVALID"
        ? decodeWorkflowEnvelope(error.workflow, result.response.headers.get("ETag"),
          decodeOrganisationImportDraft, decodeOrganisationImportPreview)
        : null;
      return recovered?.kind === "draft"
        ? { status: "draft-invalid", draft: recovered.draft }
        : { status: "indeterminate" };
    }
    return classifyImportMutationFailure(result.response);
  } catch {
    return { status: "indeterminate" };
  }
}

export async function returnOrganisationPreviewToDraft(
  request: ApiRequest,
  id: string,
  etag: string,
): Promise<{ status: "success"; draft: OrganisationImportDraft } | OrganisationMutationFailure> {
  try {
    const result = await request(`/api/imports/organisation/previews/${encodeURIComponent(id)}/drafts`, {
      method: "POST", headers: { Accept: "application/json", "If-Match": etag },
    });
    const direct = importRequestPassthrough(result);
    if (direct) return direct;
    if (result.kind !== "success") return { status: "indeterminate" };
    if (result.response.status === 201) {
      const decoded = await draft(result.response, 201);
      return decoded ? { status: "success", draft: decoded } : { status: "indeterminate" };
    }
    return classifyImportMutationFailure(result.response);
  } catch {
    return { status: "indeterminate" };
  }
}

export async function revalidateOrganisationImportPreview(
  request: ApiRequest,
  id: string,
  etag: string,
): Promise<{ status: "success"; workflow: Exclude<OrganisationImportWorkflow, { kind: "empty" }> }
  | OrganisationMutationFailure> {
  try {
    const result = await request(`/api/imports/organisation/previews/${encodeURIComponent(id)}/revalidations`, {
      method: "POST", headers: { Accept: "application/json", "If-Match": etag },
    });
    const direct = importRequestPassthrough(result);
    if (direct) return direct;
    if (result.kind !== "success") return { status: "indeterminate" };
    if (result.response.status !== 201) return classifyImportMutationFailure(result.response);
    const decoded = await workflow(result.response);
    return decoded && decoded.kind !== "empty"
      ? { status: "success", workflow: decoded }
      : { status: "indeterminate" };
  } catch {
    return { status: "indeterminate" };
  }
}

export function confirmOrganisationImportPreview(
  request: ApiRequest,
  id: string,
  etag: string,
  idempotencyKey: string,
): Promise<ConfirmOrganisationImportPreviewResult> {
  return requestImportConfirmation(
    request,
    `/api/imports/organisation/previews/${encodeURIComponent(id)}/confirmations`,
    id,
    etag,
    idempotencyKey,
    decodeOrganisationImportConfirmationResult,
  );
}
