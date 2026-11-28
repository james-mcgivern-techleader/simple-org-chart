import type {
  OrganisationImportDraftCreateRequest,
  OrganisationImportDraftResolutionsRequest,
} from "../../api/generated/types.gen";
import {
  zConfirmOrganisationImportPreviewResponse,
  zOrganisationImportApiError,
} from "../../api/generated/zod.gen";
import type { ApiRequest } from "../../auth/session";
import type {
  ConfirmImportResult,
  ImportMutationFailure,
  ImportRequestPassthrough,
} from "../import-workflow/model";
import { importRequestPassthrough, requestImportConfirmation } from "../import-workflow/protocol";
import {
  handleCreateDraftResult,
  handleGeneratePreviewResult,
  handleLoadWorkflowResult,
  handleRevalidateResult,
  handleReturnToDraftResult,
  handleUpdateResolutionsResult,
  type CreateDraftResult,
  type GeneratePreviewResult,
  type LoadResult,
  type RevalidateResult,
  type ReturnToDraftResult,
  type UpdateResolutionsResult,
} from "./organisation-import-api-responses";
import {
  toOrganisationImportConfirmationResult,
  type OrganisationExistingEmailStrategy,
  type OrganisationImportConfirmationResult,
  type TeamColourDecision,
} from "./model";

type Auth = ImportRequestPassthrough;
export type OrganisationMutationFailure = ImportMutationFailure;
export type ConfirmOrganisationImportPreviewResult =
  ConfirmImportResult<OrganisationImportConfirmationResult>;
const defaultFilename = "organisation-data.json";

function filename(header: string | null): string {
  const match = /^attachment;\s*filename="([^"]+)"$/i.exec(header ?? "");
  const value = match?.[1];
  const safeCharacters =
    value !== undefined &&
    [...value].every((character) => {
      const code = character.charCodeAt(0);
      return character !== "/" && character !== "\\" && code >= 0x20 && code !== 0x7f;
    });
  return value &&
    safeCharacters &&
    /^[A-Za-z0-9][A-Za-z0-9._ -]*\.json$/.test(value) &&
    value !== "." &&
    value !== ".."
    ? value
    : defaultFilename;
}

export async function exportOrganisation(
  request: ApiRequest,
): Promise<{ status: "success"; blob: Blob; filename: string } | Auth | { status: "failure" }> {
  try {
    const result = await request("/api/organisation-export", {
      method: "GET",
      headers: { Accept: "application/json" },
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

export async function loadOrganisationImportWorkflow(request: ApiRequest): Promise<LoadResult> {
  try {
    const result = await request("/api/imports/organisation/workflow", {
      method: "GET",
      headers: { Accept: "application/json" },
    });
    return await handleLoadWorkflowResult(result);
  } catch {
    return { status: "failure" };
  }
}

export async function createOrganisationImportDraft(
  request: ApiRequest,
  file: File,
  existingEmailStrategy: OrganisationExistingEmailStrategy,
): Promise<CreateDraftResult> {
  const settings: OrganisationImportDraftCreateRequest = { existingEmailStrategy };
  const form = new FormData();
  form.append("file", file);
  form.append("settings", new Blob([JSON.stringify(settings)], { type: "application/json" }));
  try {
    const result = await request("/api/imports/organisation/drafts", {
      method: "POST",
      headers: { Accept: "application/json" },
      body: form,
    });
    return await handleCreateDraftResult(result);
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
): Promise<UpdateResolutionsResult> {
  const resolutions: OrganisationImportDraftResolutionsRequest = {
    existingEmailStrategy,
    teamColourDecisions,
  };
  try {
    const result = await request(`/api/imports/organisation/drafts/${encodeURIComponent(id)}`, {
      method: "PUT",
      headers: { Accept: "application/json", "Content-Type": "application/json", "If-Match": etag },
      body: JSON.stringify(resolutions),
    });
    return await handleUpdateResolutionsResult(result);
  } catch {
    return { status: "indeterminate" };
  }
}

export async function generateOrganisationImportPreview(
  request: ApiRequest,
  id: string,
  etag: string,
): Promise<GeneratePreviewResult> {
  try {
    const result = await request(
      `/api/imports/organisation/drafts/${encodeURIComponent(id)}/previews`,
      {
        method: "POST",
        headers: { Accept: "application/json", "If-Match": etag },
      },
    );
    return await handleGeneratePreviewResult(result);
  } catch {
    return { status: "indeterminate" };
  }
}

export async function returnOrganisationPreviewToDraft(
  request: ApiRequest,
  id: string,
  etag: string,
): Promise<ReturnToDraftResult> {
  try {
    const result = await request(
      `/api/imports/organisation/previews/${encodeURIComponent(id)}/drafts`,
      {
        method: "POST",
        headers: { Accept: "application/json", "If-Match": etag },
      },
    );
    return await handleReturnToDraftResult(result);
  } catch {
    return { status: "indeterminate" };
  }
}

export async function revalidateOrganisationImportPreview(
  request: ApiRequest,
  id: string,
  etag: string,
): Promise<RevalidateResult> {
  try {
    const result = await request(
      `/api/imports/organisation/previews/${encodeURIComponent(id)}/revalidations`,
      {
        method: "POST",
        headers: { Accept: "application/json", "If-Match": etag },
      },
    );
    return await handleRevalidateResult(result);
  } catch {
    return { status: "indeterminate" };
  }
}

export async function confirmOrganisationImportPreview(
  request: ApiRequest,
  id: string,
  etag: string,
  idempotencyKey: string,
): Promise<ConfirmOrganisationImportPreviewResult> {
  const outcome = await requestImportConfirmation(
    request,
    `/api/imports/organisation/previews/${encodeURIComponent(id)}/confirmations`,
    id,
    etag,
    idempotencyKey,
    zConfirmOrganisationImportPreviewResponse,
    zOrganisationImportApiError,
  );
  if (outcome.status !== "success") return outcome;
  return { status: "success", result: toOrganisationImportConfirmationResult(outcome.result) };
}
