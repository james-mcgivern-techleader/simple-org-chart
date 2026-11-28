import {
  Paper,
  Stack,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  Typography,
} from "@mui/material";
import type { ReactElement } from "react";

import type { UserImportPreview } from "./model";

export type ImportJobRolesStepProps = {
  jobRoles: UserImportPreview["newJobRoles"];
  overallValid: boolean;
};

function referenceCopy(count: number, overallValid: boolean): string {
  const rows = count === 1 ? "row" : "rows";
  const verb = overallValid ? "will" : "would";
  return `${count} ${rows} ${verb} reference this job role.`;
}

export function ImportJobRolesStep({
  jobRoles,
  overallValid,
}: ImportJobRolesStepProps): ReactElement {
  return (
    <Stack spacing={2}>
      <Typography component="h2" tabIndex={-1} variant="h5">
        Review new job roles
      </Typography>
      <TableContainer
        component={Paper}
        elevation={0}
        sx={{ border: "1px solid", borderColor: "divider" }}
      >
        <Table aria-label="New job roles">
          <TableHead>
            <TableRow>
              <TableCell sx={{ fontWeight: 750 }}>Job role</TableCell>
              <TableCell sx={{ fontWeight: 750 }}>Referenced rows</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {jobRoles.map((jobRole) => (
              <TableRow key={jobRole.name}>
                <TableCell sx={{ fontWeight: 650 }}>{jobRole.name}</TableCell>
                <TableCell>{referenceCopy(jobRole.referencedRowCount, overallValid)}</TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </TableContainer>
    </Stack>
  );
}
