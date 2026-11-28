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
import { useEffect, useMemo, useRef, useState, type ReactElement } from "react";

import type { OrganisationImportPreview, OverwriteField, PersonRow } from "./model";

export type OrganisationPeopleReviewProps = {
  preview: OrganisationImportPreview;
  busy: boolean;
  onBack?: () => void;
  onNext: () => void;
  onReplaceJson: () => void;
};

type RowFilter = "all" | "errors";

const overwriteLabels: Record<OverwriteField, string> = {
  FULL_NAME: "Full name",
  SUPPLIER: "Supplier",
  ADMINISTRATOR: "Administrator",
};

function value(current: string | null): string {
  return current ?? "—";
}

function status(row: PersonRow): {
  label: string;
  colour: "default" | "error" | "warning" | "success";
} {
  switch (row.action) {
    case "CREATE":
      return { label: "Create", colour: "success" };
    case "REPLACE":
      return { label: "Replace", colour: "warning" };
    case "NO_CHANGES":
      return { label: "No changes", colour: "default" };
    case "SKIP":
      return { label: "Skip", colour: "default" };
    case "INVALID":
      return { label: "Invalid", colour: "error" };
  }
}

function details(row: PersonRow): ReactElement | string {
  if (row.issues.length > 0) {
    return (
      <ul>
        {row.issues.map((issue, index) => (
          <li key={`${issue.code}:${issue.location ?? "global"}:${index}`}>{issue.message}</li>
        ))}
      </ul>
    );
  }
  if (row.action === "REPLACE" && row.overwriteFields.length > 0) {
    return (
      <ul>
        {row.overwriteFields.map((field) => (
          <li key={field}>{overwriteLabels[field]}</li>
        ))}
      </ul>
    );
  }
  return "—";
}

// eslint-disable-next-line max-lines-per-function -- legacy complexity debt
export function OrganisationPeopleReview({
  preview,
  busy,
  onBack,
  onNext,
  onReplaceJson,
}: OrganisationPeopleReviewProps): ReactElement {
  const [filter, setFilter] = useState<RowFilter>("all");
  const [page, setPage] = useState(0);
  const [rowsPerPage, setRowsPerPage] = useState(50);
  const heading = useRef<HTMLHeadingElement>(null);
  const persistentIssues = useMemo(
    () =>
      preview.issues.filter(
        (issue) => issue.location === null || !issue.location.startsWith("/people/"),
      ),
    [preview.issues],
  );
  const rows = useMemo(
    () =>
      filter === "all"
        ? preview.people
        : preview.people.filter((row) => row.action === "INVALID" || row.issues.length > 0),
    [filter, preview.people],
  );
  const lastPage = Math.max(0, Math.ceil(rows.length / rowsPerPage) - 1);
  const visiblePage = Math.min(page, lastPage);
  const visibleRows = rows.slice(
    visiblePage * rowsPerPage,
    visiblePage * rowsPerPage + rowsPerPage,
  );

  useEffect(() => heading.current?.focus(), []);

  return (
    <Stack spacing={2.5}>
      <Typography component="h2" ref={heading} tabIndex={-1} variant="h5">
        Review people
      </Typography>
      <Typography>
        Existing-email policies affect person fields only: full name, supplier and administrator
        access. Position structure and occupancy are reviewed separately.
      </Typography>
      {persistentIssues.length > 0 && (
        <Alert severity="error">
          <Typography component="p">
            Import issues outside individual people must be resolved before import.
          </Typography>
          <ul>
            {persistentIssues.map((issue, index) => (
              <li key={`${issue.code}:${issue.location ?? "global"}:${index}`}>{issue.message}</li>
            ))}
          </ul>
        </Alert>
      )}
      <ToggleButtonGroup
        aria-label="People row filter"
        disabled={busy}
        exclusive
        onChange={(_event, next: RowFilter | null) => {
          if (next !== null) {
            setFilter(next);
            setPage(0);
          }
        }}
        size="small"
        value={filter}
      >
        <ToggleButton value="all">All</ToggleButton>
        <ToggleButton value="errors">Errors only</ToggleButton>
      </ToggleButtonGroup>
      <Typography aria-live="polite" color="text.secondary">
        {rows.length} of {preview.summary.declaredPeople} people in this view.
      </Typography>
      {rows.length === 0 ? (
        <Paper elevation={0} sx={{ border: "1px solid", borderColor: "divider", p: 3 }}>
          <Typography color="text.secondary">No people have errors.</Typography>
        </Paper>
      ) : (
        <Stack spacing={1}>
          <TableContainer
            component={Paper}
            elevation={0}
            sx={{ border: "1px solid", borderColor: "divider" }}
          >
            <Table aria-label="People import review">
              <TableHead>
                <TableRow>
                  {[
                    "Person",
                    "Full name",
                    "Email",
                    "Supplier",
                    "Administrator",
                    "Status",
                    "Details",
                  ].map((label) => (
                    <TableCell key={label} sx={{ fontWeight: 750, whiteSpace: "nowrap" }}>
                      {label}
                    </TableCell>
                  ))}
                </TableRow>
              </TableHead>
              <TableBody>
                {visibleRows.map((row) => {
                  const rowStatus = status(row);
                  return (
                    <TableRow key={`${row.sourceIndex}:${row.location}`}>
                      <TableCell sx={{ whiteSpace: "nowrap" }}>
                        Person {row.sourceIndex + 1}
                      </TableCell>
                      <TableCell sx={{ fontWeight: 650 }}>{value(row.values.fullName)}</TableCell>
                      <TableCell>{value(row.values.email)}</TableCell>
                      <TableCell>{value(row.values.supplierName)}</TableCell>
                      <TableCell>
                        {row.values.administrator === null
                          ? "—"
                          : row.values.administrator
                            ? "Yes"
                            : "No"}
                      </TableCell>
                      <TableCell>
                        <Chip color={rowStatus.colour} label={rowStatus.label} size="small" />
                      </TableCell>
                      <TableCell>{details(row)}</TableCell>
                    </TableRow>
                  );
                })}
              </TableBody>
            </Table>
          </TableContainer>
          <TablePagination
            component="div"
            count={rows.length}
            onPageChange={(_event, nextPage) => setPage(nextPage)}
            onRowsPerPageChange={(event) => {
              setRowsPerPage(Number(event.target.value));
              setPage(0);
            }}
            page={visiblePage}
            rowsPerPage={rowsPerPage}
            rowsPerPageOptions={[25, 50, 100]}
          />
        </Stack>
      )}
      <Stack direction={{ xs: "column", sm: "row" }} spacing={1.25} sx={{ flexWrap: "wrap" }}>
        {onBack && (
          <Button disabled={busy} onClick={onBack}>
            Back
          </Button>
        )}
        <Button disabled={busy} onClick={onReplaceJson}>
          Replace JSON
        </Button>
        <Button disabled={busy} onClick={onNext} variant="contained">
          Continue to positions
        </Button>
      </Stack>
    </Stack>
  );
}
