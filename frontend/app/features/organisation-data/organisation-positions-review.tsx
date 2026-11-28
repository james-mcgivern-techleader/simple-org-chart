import {
  Alert,
  Button,
  Chip,
  Paper,
  Stack,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TablePagination,
  TableRow,
  ToggleButton,
  ToggleButtonGroup,
  Typography,
} from "@mui/material";
import { useEffect, useRef, useState, type ReactElement } from "react";
import type {
  OrganisationImportPreview,
  OrganisationPositionAction,
  PositionValues,
} from "./model";

export type OrganisationPositionsReviewProps = {
  preview: OrganisationImportPreview;
  busy: boolean;
  onBack: () => void;
  onNext: () => void;
  onReplaceJson: () => void;
};
const labels: Record<OrganisationPositionAction, string> = {
  CREATE: "Create",
  UPDATE: "Update",
  NO_CHANGES: "No changes",
  INVALID: "Invalid",
};
function PositionDetails({
  values,
  empty,
}: {
  values: PositionValues | null;
  empty: string;
}): ReactElement {
  if (values === null) return <Typography>{empty}</Typography>;
  return (
    <Stack spacing={0.5}>
      <Typography>Job role: {values.jobRole ?? "Unavailable"}</Typography>
      <Typography>Team: {values.team ?? "None"}</Typography>
      <Typography sx={{ overflowWrap: "anywhere" }}>
        Manager position: {values.managerPositionId ?? "None"}
      </Typography>
      <Typography>
        {values.vacant
          ? "Vacant"
          : values.occupantName === null || values.occupantEmail === null
            ? "Occupant unavailable"
            : `Occupied by ${values.occupantName} (${values.occupantEmail})`}
      </Typography>
    </Stack>
  );
}
// eslint-disable-next-line max-lines-per-function -- legacy complexity debt
export function OrganisationPositionsReview({
  preview,
  busy,
  onBack,
  onNext,
  onReplaceJson,
}: OrganisationPositionsReviewProps): ReactElement {
  const heading = useRef<HTMLHeadingElement>(null);
  const [filter, setFilter] = useState<"all" | "errors">("all");
  const [page, setPage] = useState(0);
  const [rowsPerPage, setRowsPerPage] = useState(50);
  const rows =
    filter === "all"
      ? preview.positions
      : preview.positions.filter((row) => row.action === "INVALID" || row.issues.length > 0);
  const visiblePage = Math.min(page, Math.max(0, Math.ceil(rows.length / rowsPerPage) - 1));
  const persistentIssues = preview.issues.filter(
    (issue) => issue.location === null || !issue.location.startsWith("/positions/"),
  );
  const canConfirm = preview.valid && !preview.stale && preview.confirmable && !preview.confirmed;
  useEffect(() => heading.current?.focus(), []);
  return (
    <Stack spacing={2.5}>
      <Typography component="h2" variant="h5" ref={heading} tabIndex={-1}>
        Review positions
      </Typography>
      <Typography>
        Position declarations control job role, team, manager position and occupancy. Omitted
        positions are retained.
      </Typography>
      {persistentIssues.length > 0 && (
        <Alert severity="error">
          <Typography>Import issues must be resolved before confirmation.</Typography>
          <ul>
            {persistentIssues.map((issue, index) => (
              <li key={index}>{issue.message}</li>
            ))}
          </ul>
        </Alert>
      )}
      {preview.positions.every((row) => row.action === "NO_CHANGES") && (
        <Alert severity="info">No position changes are proposed.</Alert>
      )}
      <ToggleButtonGroup
        aria-label="Position row filter"
        exclusive
        disabled={busy}
        value={filter}
        size="small"
        onChange={(_event, next: "all" | "errors" | null) => {
          if (next !== null) {
            setFilter(next);
            setPage(0);
          }
        }}
      >
        <ToggleButton value="all">All</ToggleButton>
        <ToggleButton value="errors">Errors only</ToggleButton>
      </ToggleButtonGroup>
      <Typography aria-live="polite" color="text.secondary">
        {rows.length} of {preview.summary.declaredPositions} positions in this view.
      </Typography>
      {rows.length === 0 ? (
        <Typography>
          {filter === "errors" ? "No positions have errors." : "No positions were declared."}
        </Typography>
      ) : (
        <Stack spacing={1}>
          <TableContainer
            component={Paper}
            elevation={0}
            sx={{ border: "1px solid", borderColor: "divider" }}
          >
            <Table aria-label="Positions import review">
              <TableHead>
                <TableRow>
                  {["Position", "Status", "Before", "After", "Details"].map((label) => (
                    <TableCell key={label}>{label}</TableCell>
                  ))}
                </TableRow>
              </TableHead>
              <TableBody>
                {rows
                  .slice(visiblePage * rowsPerPage, (visiblePage + 1) * rowsPerPage)
                  .map((row) => (
                    <TableRow key={row.sourceIndex}>
                      <TableCell component="th" scope="row" sx={{ overflowWrap: "anywhere" }}>
                        Position {row.sourceIndex + 1}
                        <Typography>{row.after?.id ?? row.before?.id ?? "Unavailable"}</Typography>
                      </TableCell>
                      <TableCell>
                        <Chip
                          label={labels[row.action]}
                          size="small"
                          color={
                            row.action === "INVALID"
                              ? "error"
                              : row.action === "CREATE"
                                ? "success"
                                : row.action === "UPDATE"
                                  ? "warning"
                                  : "default"
                          }
                        />
                      </TableCell>
                      <TableCell>
                        <PositionDetails
                          values={row.before}
                          empty={row.action === "CREATE" ? "New position" : "Unavailable"}
                        />
                      </TableCell>
                      <TableCell>
                        <PositionDetails values={row.after} empty="Unavailable" />
                      </TableCell>
                      <TableCell>
                        {row.occupancyChanged && <Typography>Occupancy changed</Typography>}
                        {row.issues.length > 0 && (
                          <ul>
                            {row.issues.map((issue, index) => (
                              <li key={index}>{issue.message}</li>
                            ))}
                          </ul>
                        )}
                      </TableCell>
                    </TableRow>
                  ))}
              </TableBody>
            </Table>
          </TableContainer>
          <TablePagination
            component="div"
            count={rows.length}
            page={visiblePage}
            rowsPerPage={rowsPerPage}
            onPageChange={(_event, next) => setPage(next)}
            rowsPerPageOptions={[25, 50, 100]}
            onRowsPerPageChange={(event) => {
              setRowsPerPage(Number(event.target.value));
              setPage(0);
            }}
          />
        </Stack>
      )}
      <Stack direction={{ xs: "column", sm: "row" }} spacing={1.25}>
        <Button disabled={busy} onClick={onBack}>
          Back
        </Button>
        <Button disabled={busy} onClick={onReplaceJson}>
          Replace JSON
        </Button>
        <Button disabled={busy || !canConfirm} onClick={onNext} variant="contained">
          Continue to confirm
        </Button>
      </Stack>
    </Stack>
  );
}
