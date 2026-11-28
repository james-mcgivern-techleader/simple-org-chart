import {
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
  Typography,
} from "@mui/material";
import { useMemo, useState, type ReactElement } from "react";

import type { UserImportIssue, UserImportOverwriteField, UserImportPreviewRow } from "./model";

export type ImportUsersTableProps = {
  rows: UserImportPreviewRow[];
  issues: UserImportIssue[];
};

const overwriteLabels: Record<UserImportOverwriteField, string> = {
  FULL_NAME: "Full name",
  EMAIL: "Email",
  MANAGER: "Manager",
  TEAM: "Team",
  JOB_ROLE: "Job role",
  SUPPLIER_NAME: "Supplier",
  ADMINISTRATOR: "Administrator",
};

function value(value: string | null): string {
  return value ?? "—";
}

function status(row: UserImportPreviewRow): {
  label: string;
  colour: "default" | "error" | "warning" | "success";
} {
  switch (row.action) {
    case "CREATE":
      return { label: "Create", colour: "success" };
    case "SKIP":
      return { label: "Skipped", colour: "default" };
    case "INVALID":
      return { label: "Error", colour: "error" };
    case "REPLACE":
      return row.overwriteFields.length > 0
        ? { label: "Replace — overwrite", colour: "warning" }
        : { label: "No changes", colour: "default" };
  }
}

function details(row: UserImportPreviewRow, rowIssues: UserImportIssue[]): ReactElement | string {
  if (row.action === "INVALID") {
    return (
      <ul>
        {rowIssues.map((issue, index) => (
          <li key={`${issue.code}-${index}`}>{issue.message}</li>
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

export function ImportUsersTable({ rows, issues }: ImportUsersTableProps): ReactElement {
  const [page, setPage] = useState(0);
  const [rowsPerPage, setRowsPerPage] = useState(50);
  const issuesByRecord = useMemo(() => {
    const result = new Map<number, UserImportIssue[]>();
    for (const issue of issues) {
      if (issue.recordNumber === null) continue;
      result.set(issue.recordNumber, [...(result.get(issue.recordNumber) ?? []), issue]);
    }
    return result;
  }, [issues]);

  if (rows.length === 0) {
    return (
      <Paper elevation={0} sx={{ border: "1px solid", borderColor: "divider", p: 3 }}>
        <Typography color="text.secondary">No rows have row-specific errors.</Typography>
      </Paper>
    );
  }

  const lastPage = Math.max(0, Math.ceil(rows.length / rowsPerPage) - 1);
  const visiblePage = Math.min(page, lastPage);
  const visibleRows = rows.slice(
    visiblePage * rowsPerPage,
    visiblePage * rowsPerPage + rowsPerPage,
  );
  return (
    <Stack spacing={1}>
      <TableContainer
        component={Paper}
        elevation={0}
        sx={{ border: "1px solid", borderColor: "divider" }}
      >
        <Table aria-label="Imported users">
          <TableHead>
            <TableRow>
              {[
                "Record",
                "Full name",
                "Email",
                "Manager email",
                "Team",
                "Job role",
                "Supplier",
                "Administrator",
                "Status",
                "Details",
              ].map((heading) => (
                <TableCell key={heading} sx={{ fontWeight: 750, whiteSpace: "nowrap" }}>
                  {heading}
                </TableCell>
              ))}
            </TableRow>
          </TableHead>
          <TableBody>
            {visibleRows.map((row) => {
              const rowStatus = status(row);
              const highlighted =
                rowStatus.colour === "error"
                  ? "error.light"
                  : rowStatus.colour === "warning"
                    ? "warning.light"
                    : undefined;
              return (
                <TableRow
                  key={row.recordNumber}
                  sx={highlighted ? { backgroundColor: highlighted } : undefined}
                >
                  <TableCell>{row.recordNumber}</TableCell>
                  <TableCell sx={{ fontWeight: 650 }}>{value(row.values.fullName)}</TableCell>
                  <TableCell>{value(row.values.email)}</TableCell>
                  <TableCell>{value(row.values.managerEmail)}</TableCell>
                  <TableCell>{value(row.values.teamName)}</TableCell>
                  <TableCell>{value(row.values.jobRoleName)}</TableCell>
                  <TableCell>{value(row.values.supplierName)}</TableCell>
                  <TableCell>
                    {row.values.isAdmin === null ? "—" : row.values.isAdmin ? "Yes" : "No"}
                  </TableCell>
                  <TableCell>
                    <Chip color={rowStatus.colour} label={rowStatus.label} size="small" />
                  </TableCell>
                  <TableCell>{details(row, issuesByRecord.get(row.recordNumber) ?? [])}</TableCell>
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
  );
}
