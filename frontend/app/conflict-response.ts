import type { ApiError } from "./api/generated/types.gen";
import { zApiError } from "./api/generated/zod.gen";
import { parseApiResponse } from "./api/parse-response";

export async function parseApiError(response: Response): Promise<ApiError | null> {
  try {
    return parseApiResponse(zApiError, await response.json());
  } catch {
    return null;
  }
}

export async function isReportingCycleResponse(response: Response): Promise<boolean> {
  if (response.status !== 409) return false;
  return (await parseApiError(response))?.code === "REPORTING_CYCLE";
}
