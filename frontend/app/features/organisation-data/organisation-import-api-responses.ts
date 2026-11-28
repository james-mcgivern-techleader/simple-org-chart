import type { z } from "zod";

import type { OrganisationImportWorkflowResponse } from "../../api/generated/types.gen";
import {
  zCreateOrganisationImportDraftResponse,
  zCreateOrganisationImportPreviewResponse,
  zGetOrganisationImportWorkflowResponse,
  zOrganisationImportApiError,
  zReturnOrganisationImportPreviewToDraftResponse,
  zRevalidateOrganisationImportPreviewResponse,
  zUpdateOrganisationImportDraftResponse,
} from "../../api/generated/zod.gen";
import type { ApiRequestResult } from "../../auth/session";
import type { ImportMutationFailure, ImportRequestPassthrough } from "../import-workflow/model";
import {
  attachWorkflowEtag,
  classifyImportMutationFailure,
  importRequestPassthrough,
  parseImportError,
  parseWorkflowResponse,
  readImportJson,
} from "../import-workflow/protocol";
import type {
  OrganisationImportDraft,
  OrganisationImportIssue,
  OrganisationImportPreview,
  OrganisationImportWorkflow,
} from "./model";

export type LoadResult =
  | { status: "success"; workflow: OrganisationImportWorkflow }
  | ImportRequestPassthrough
  | { status: "failure" };

export type CreateDraftResult =
  | { status: "success"; draft: OrganisationImportDraft }
  | { status: "upload-rejected"; issues: OrganisationImportIssue[] }
  | ImportMutationFailure;

export type UpdateResolutionsResult =
  { status: "success"; draft: OrganisationImportDraft } | ImportMutationFailure;

export type GeneratePreviewResult =
  | { status: "success"; preview: OrganisationImportPreview }
  | { status: "draft-invalid"; draft: OrganisationImportDraft }
  | ImportMutationFailure;

export type ReturnToDraftResult = UpdateResolutionsResult;

export type RevalidateResult =
  | {
      status: "success";
      workflow: Exclude<OrganisationImportWorkflow, { kind: "empty" }>;
    }
  | ImportMutationFailure;

async function workflow(
  response: Response,
  schema: z.ZodType<OrganisationImportWorkflowResponse>,
): Promise<OrganisationImportWorkflow | null> {
  return parseWorkflowResponse(response, schema);
}

async function draft(
  response: Response,
  status: number,
  schema: z.ZodType<OrganisationImportWorkflowResponse>,
): Promise<OrganisationImportDraft | null> {
  if (response.status !== status) return null;
  const decoded = await workflow(response, schema);
  return decoded?.kind === "draft" ? decoded.draft : null;
}

async function preview(
  response: Response,
  status: number,
  schema: z.ZodType<OrganisationImportWorkflowResponse>,
): Promise<OrganisationImportPreview | null> {
  if (response.status !== status) return null;
  const decoded = await workflow(response, schema);
  return decoded?.kind === "preview" ? decoded.preview : null;
}

function uploadIssues(value: unknown): OrganisationImportIssue[] | null {
  const error = parseImportError(zOrganisationImportApiError, value, 422);
  return error?.code === "IMPORT_DRAFT_INVALID" ? (error.issues ?? null) : null;
}

export async function handleLoadWorkflowResult(result: ApiRequestResult): Promise<LoadResult> {
  const direct = importRequestPassthrough(result);
  if (direct) return direct;
  if (result.kind !== "success" || result.response.status !== 200) return { status: "failure" };
  const decoded = await workflow(result.response, zGetOrganisationImportWorkflowResponse);
  return decoded ? { status: "success", workflow: decoded } : { status: "failure" };
}

export async function handleCreateDraftResult(
  result: ApiRequestResult,
): Promise<CreateDraftResult> {
  const direct = importRequestPassthrough(result);
  if (direct) return direct;
  if (result.kind !== "success") return { status: "indeterminate" };
  if (result.response.status === 201) {
    const decoded = await draft(result.response, 201, zCreateOrganisationImportDraftResponse);
    return decoded ? { status: "success", draft: decoded } : { status: "indeterminate" };
  }
  if (result.response.status === 422) {
    const issues = uploadIssues(await readImportJson(result.response));
    return issues ? { status: "upload-rejected", issues } : { status: "indeterminate" };
  }
  return classifyImportMutationFailure(result.response, zOrganisationImportApiError);
}

export async function handleUpdateResolutionsResult(
  result: ApiRequestResult,
): Promise<UpdateResolutionsResult> {
  const direct = importRequestPassthrough(result);
  if (direct) return direct;
  if (result.kind !== "success") return { status: "indeterminate" };
  if (result.response.status === 200) {
    const decoded = await draft(result.response, 200, zUpdateOrganisationImportDraftResponse);
    return decoded ? { status: "success", draft: decoded } : { status: "indeterminate" };
  }
  return classifyImportMutationFailure(result.response, zOrganisationImportApiError);
}

export async function handleGeneratePreviewResult(
  result: ApiRequestResult,
): Promise<GeneratePreviewResult> {
  const direct = importRequestPassthrough(result);
  if (direct) return direct;
  if (result.kind !== "success") return { status: "indeterminate" };
  if (result.response.status === 201) {
    const decoded = await preview(result.response, 201, zCreateOrganisationImportPreviewResponse);
    return decoded ? { status: "success", preview: decoded } : { status: "indeterminate" };
  }
  if (result.response.status !== 422) {
    return classifyImportMutationFailure(result.response, zOrganisationImportApiError);
  }
  const payload = await readImportJson(result.response);
  const error = parseImportError(zOrganisationImportApiError, payload, 422);
  const recovered =
    error?.code === "IMPORT_DRAFT_INVALID" && error.workflow !== undefined
      ? attachWorkflowEtag(error.workflow, result.response.headers.get("ETag"))
      : null;
  return recovered?.kind === "draft"
    ? { status: "draft-invalid", draft: recovered.draft }
    : { status: "indeterminate" };
}

export async function handleReturnToDraftResult(
  result: ApiRequestResult,
): Promise<ReturnToDraftResult> {
  const direct = importRequestPassthrough(result);
  if (direct) return direct;
  if (result.kind !== "success") return { status: "indeterminate" };
  if (result.response.status === 201) {
    const decoded = await draft(
      result.response,
      201,
      zReturnOrganisationImportPreviewToDraftResponse,
    );
    return decoded ? { status: "success", draft: decoded } : { status: "indeterminate" };
  }
  return classifyImportMutationFailure(result.response, zOrganisationImportApiError);
}

export async function handleRevalidateResult(result: ApiRequestResult): Promise<RevalidateResult> {
  const direct = importRequestPassthrough(result);
  if (direct) return direct;
  if (result.kind !== "success") return { status: "indeterminate" };
  if (result.response.status !== 201) {
    return classifyImportMutationFailure(result.response, zOrganisationImportApiError);
  }
  const decoded = await workflow(result.response, zRevalidateOrganisationImportPreviewResponse);
  return decoded && decoded.kind !== "empty"
    ? { status: "success", workflow: decoded }
    : { status: "indeterminate" };
}
