import type {
  PositionOccupant as ApiPositionOccupant,
  PositionOptionResponse,
  PositionResponse,
} from "../../api/generated/types.gen";

export type PositionOccupant = ApiPositionOccupant;
export type Position = PositionResponse;

export type PositionInput = Pick<Position, "managerPositionId" | "teamId" | "jobRoleId">;

export type PositionOption = PositionOptionResponse;

export type AdminPositionOption = Position & {
  jobRoleName: string;
  teamName: string | null;
};

// Browser-owned URL query validation; API UUIDs are validated by generated schemas.
const uuidPattern = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export function isUuid(value: unknown): value is string {
  return typeof value === "string" && uuidPattern.test(value);
}

export function toAdminPositionOption(
  position: Position,
  jobRoleName: string,
  teamName: string | null,
): AdminPositionOption {
  return { ...position, jobRoleName, teamName };
}
