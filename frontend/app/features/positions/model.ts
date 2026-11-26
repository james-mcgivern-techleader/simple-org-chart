export type PositionOccupant = {
  id: string;
  fullName: string;
  email: string;
};

export type Position = {
  id: string;
  managerPositionId: string | null;
  teamId: string | null;
  jobRoleId: string;
  occupant: PositionOccupant | null;
};

export type PositionInput = Pick<Position, "managerPositionId" | "teamId" | "jobRoleId">;

export type PositionOption = Position & {
  jobRoleName: string;
  teamName: string | null;
};

const uuidPattern = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function hasExactKeys(value: Record<string, unknown>, keys: readonly string[]): boolean {
  const actual = Object.keys(value);
  return actual.length === keys.length && keys.every((key) => Object.hasOwn(value, key));
}

export function isUuid(value: unknown): value is string {
  return typeof value === "string" && uuidPattern.test(value);
}

function isNullableUuid(value: unknown): value is string | null {
  return value === null || isUuid(value);
}

function decodeOccupant(value: unknown): PositionOccupant | null {
  if (!isRecord(value) || !hasExactKeys(value, ["id", "fullName", "email"])) return null;
  if (!isUuid(value.id) || typeof value.fullName !== "string" || typeof value.email !== "string") {
    return null;
  }
  return { id: value.id, fullName: value.fullName, email: value.email };
}

export function decodePosition(value: unknown): Position | null {
  if (!isRecord(value)
    || !hasExactKeys(value, ["id", "managerPositionId", "teamId", "jobRoleId", "occupant"])
    || !isUuid(value.id)
    || !isNullableUuid(value.managerPositionId)
    || !isNullableUuid(value.teamId)
    || !isUuid(value.jobRoleId)) {
    return null;
  }
  const occupant = value.occupant === null ? null : decodeOccupant(value.occupant);
  if (value.occupant !== null && occupant === null) return null;
  return {
    id: value.id,
    managerPositionId: value.managerPositionId,
    teamId: value.teamId,
    jobRoleId: value.jobRoleId,
    occupant,
  };
}

export function decodePositions(value: unknown): Position[] | null {
  if (!Array.isArray(value)) return null;
  const positions: Position[] = [];
  const positionIds = new Set<string>();
  const occupantIds = new Set<string>();
  for (const candidate of value) {
    const position = decodePosition(candidate);
    if (position === null || positionIds.has(position.id)
      || (position.occupant !== null && occupantIds.has(position.occupant.id))) return null;
    positionIds.add(position.id);
    if (position.occupant !== null) occupantIds.add(position.occupant.id);
    positions.push(position);
  }
  return positions;
}

export function toPositionOption(
  position: Position,
  jobRoleName: string,
  teamName: string | null,
): PositionOption {
  return { ...position, jobRoleName, teamName };
}

export function decodePositionOption(value: unknown): PositionOption | null {
  if (!isRecord(value)
    || !hasExactKeys(value, [
      "id", "managerPositionId", "teamId", "jobRoleId", "occupant", "jobRoleName", "teamName",
    ])
    || typeof value.jobRoleName !== "string"
    || (value.teamName !== null && typeof value.teamName !== "string")) {
    return null;
  }
  const position = decodePosition({
    id: value.id,
    managerPositionId: value.managerPositionId,
    teamId: value.teamId,
    jobRoleId: value.jobRoleId,
    occupant: value.occupant,
  });
  return position === null
    ? null
    : { ...position, jobRoleName: value.jobRoleName, teamName: value.teamName };
}
