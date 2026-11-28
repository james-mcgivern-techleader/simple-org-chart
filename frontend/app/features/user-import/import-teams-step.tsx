import {
  Box,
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

export type ImportTeamsStepProps = {
  teams: UserImportPreview["newTeams"];
  overallValid: boolean;
};

function referenceCopy(count: number, overallValid: boolean): string {
  const rows = count === 1 ? "row" : "rows";
  const verb = overallValid ? "will" : "would";
  return `${count} ${rows} ${verb} reference this team.`;
}

export function ImportTeamsStep({ teams, overallValid }: ImportTeamsStepProps): ReactElement {
  return (
    <Stack spacing={2}>
      <Typography component="h2" tabIndex={-1} variant="h5">
        Review new teams
      </Typography>
      <Typography color="text.secondary">
        New teams start white. You can change their colours later in Manage teams.
      </Typography>
      <TableContainer
        component={Paper}
        elevation={0}
        sx={{ border: "1px solid", borderColor: "divider" }}
      >
        <Table aria-label="New teams">
          <TableHead>
            <TableRow>
              <TableCell sx={{ fontWeight: 750 }}>Team</TableCell>
              <TableCell sx={{ fontWeight: 750 }}>Default colour</TableCell>
              <TableCell sx={{ fontWeight: 750 }}>Referenced rows</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {teams.map((team) => (
              <TableRow key={team.name}>
                <TableCell sx={{ fontWeight: 650 }}>{team.name}</TableCell>
                <TableCell>
                  <Stack direction="row" spacing={1} sx={{ alignItems: "center" }}>
                    <Box
                      aria-label="White default colour"
                      role="img"
                      sx={{
                        backgroundColor: team.colour,
                        border: "1px solid",
                        borderColor: "divider",
                        borderRadius: 1,
                        height: 20,
                        width: 20,
                      }}
                    />
                    <span>White ({team.colour})</span>
                  </Stack>
                </TableCell>
                <TableCell>{referenceCopy(team.referencedRowCount, overallValid)}</TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </TableContainer>
    </Stack>
  );
}
