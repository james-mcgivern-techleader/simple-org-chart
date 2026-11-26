import {
  Button,
  Chip,
  Paper,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  Typography,
} from "@mui/material";
import type { PositionOption } from "./model";
type Props = {
  positions: PositionOption[];
  onEdit: (position: PositionOption) => void;
  onFill: (position: PositionOption) => void;
  onDelete: (position: PositionOption) => void;
};
export function PositionsTable({ positions, onEdit, onFill, onDelete }: Props) {
  const byId = new Map(positions.map((position) => [position.id, position]));
  return (
    <TableContainer
      component={Paper}
      elevation={0}
      sx={{ border: "1px solid", borderColor: "divider" }}
    >
      <Table aria-label="Positions">
        <TableHead>
          <TableRow>
            {[
              "Job role",
              "Team",
              "Manager",
              "Occupant",
              "Status",
              "Actions",
            ].map((label) => (
              <TableCell key={label}>{label}</TableCell>
            ))}
          </TableRow>
        </TableHead>
        <TableBody>
          {positions.map((position) => {
            const manager =
              position.managerPositionId === null
                ? null
                : byId.get(position.managerPositionId);
            return (
              <TableRow key={position.id}>
                <TableCell>{position.jobRoleName}</TableCell>
                <TableCell>{position.teamName ?? "No team"}</TableCell>
                <TableCell>
                  {manager
                    ? (manager.occupant?.fullName ??
                      `Vacant — ${manager.jobRoleName}`)
                    : position.managerPositionId
                      ? "Unknown manager"
                      : "No manager"}
                </TableCell>
                <TableCell>
                  {position.occupant ? (
                    <>
                      <Typography>{position.occupant.fullName}</Typography>
                      <Typography variant="body2" color="text.secondary">
                        {position.occupant.email}
                      </Typography>
                    </>
                  ) : (
                    "No occupant"
                  )}
                </TableCell>
                <TableCell>
                  <Chip
                    size="small"
                    variant="outlined"
                    label={position.occupant ? "Occupied" : "Vacant"}
                  />
                </TableCell>
                <TableCell>
                  <Button
                    aria-label={`Edit ${position.jobRoleName}`}
                    onClick={() => onEdit(position)}
                  >
                    Edit
                  </Button>
                  {!position.occupant && (
                    <Button
                      aria-label={`Fill ${position.jobRoleName}`}
                      onClick={() => onFill(position)}
                    >
                      Fill
                    </Button>
                  )}
                  <Button
                    color="error"
                    aria-label={`Delete ${position.jobRoleName}`}
                    onClick={() => onDelete(position)}
                  >
                    Delete
                  </Button>
                </TableCell>
              </TableRow>
            );
          })}
        </TableBody>
      </Table>
    </TableContainer>
  );
}
