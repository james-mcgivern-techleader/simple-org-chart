export async function isReportingCycleResponse(response: Response): Promise<boolean> {
  try {
    const payload: unknown = await response.json();
    return (
      response.status === 409 &&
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
