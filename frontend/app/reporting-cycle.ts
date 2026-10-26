export const REPORTING_CYCLE_MESSAGE =
  "That manager assignment would create a reporting cycle. Choose a different manager.";

export async function isReportingCycleResponse(response: Response): Promise<boolean> {
  try {
    const payload: unknown = await response.json();
    return (
      typeof payload === "object" &&
      payload !== null &&
      !Array.isArray(payload) &&
      "code" in payload &&
      payload.code === "REPORTING_CYCLE"
    );
  } catch {
    return false;
  }
}
