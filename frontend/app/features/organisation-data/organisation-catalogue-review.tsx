import {
  Box,
  Button,
  Chip,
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
import { useEffect, useRef, type ReactElement } from "react";

import type { CatalogueRow, OrganisationImportPreview } from "./model";

export type OrganisationCatalogueReviewProps = {
  preview: OrganisationImportPreview;
  busy: boolean;
  onNext: () => void;
  onReplaceJson: () => void;
  onChangeColourDecisions: () => void;
};

function ColourValue({
  colour,
  label,
  swatchId,
}: {
  colour: string;
  label?: string;
  swatchId: string;
}): ReactElement {
  return (
    <Stack direction="row" spacing={0.75} sx={{ alignItems: "center", whiteSpace: "nowrap" }}>
      <Typography component="span">{label ? `${label} ${colour}` : colour}</Typography>
      <Box
        aria-hidden
        data-testid={swatchId}
        sx={{
          backgroundColor: colour,
          border: "1px solid",
          borderColor: "divider",
          borderRadius: 0.5,
          flex: "0 0 auto",
          height: "1em",
          width: "1em",
        }}
      />
    </Stack>
  );
}

function teamStatus(row: CatalogueRow): string {
  if (row.action === "CREATE") return "New";
  if (row.action === "UPDATE") return "Recoloured";
  return "Reused";
}

function teamColour(row: CatalogueRow): ReactElement | string {
  if (row.action === "UPDATE" && row.currentColour !== null && row.colour !== null) {
    return (
      <Stack direction={{ xs: "column", sm: "row" }} spacing={{ xs: 0.5, sm: 1.5 }}>
        <ColourValue
          colour={row.currentColour}
          label="Before"
          swatchId={`team-colour-${row.name ?? row.sourceIndex}-before`}
        />
        <ColourValue
          colour={row.colour}
          label="After"
          swatchId={`team-colour-${row.name ?? row.sourceIndex}-after`}
        />
      </Stack>
    );
  }
  if (row.colour === null) return "—";
  return (
    <ColourValue colour={row.colour} swatchId={`team-colour-${row.name ?? row.sourceIndex}`} />
  );
}

export function OrganisationCatalogueReview({
  preview,
  busy,
  onNext,
  onReplaceJson,
  onChangeColourDecisions,
}: OrganisationCatalogueReviewProps): ReactElement {
  const heading = useRef<HTMLHeadingElement>(null);
  const teams = [
    ...preview.catalogues.newTeams,
    ...preview.catalogues.recolouredTeams,
    ...preview.catalogues.reusedTeams,
  ];
  const jobRoles = [...preview.catalogues.newJobRoles, ...preview.catalogues.reusedJobRoles];

  useEffect(() => heading.current?.focus(), []);

  return (
    <Stack spacing={3}>
      <Box>
        <Typography component="h2" ref={heading} tabIndex={-1} variant="h5">
          Review catalogues
        </Typography>
        <Typography color="text.secondary" sx={{ mt: 0.75 }}>
          Review the teams and job roles that the organisation JSON will create, reuse, or recolour.
        </Typography>
      </Box>
      {teams.length > 0 && (
        <TableContainer
          component={Paper}
          elevation={0}
          sx={{ border: "1px solid", borderColor: "divider" }}
        >
          <Table aria-label="Team catalogue review">
            <TableHead>
              <TableRow>
                <TableCell sx={{ fontWeight: 750 }}>Team</TableCell>
                <TableCell sx={{ fontWeight: 750 }}>Status</TableCell>
                <TableCell sx={{ fontWeight: 750 }}>Colour</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {teams.map((row) => (
                <TableRow key={`${row.action}:${row.sourceIndex}`}>
                  <TableCell sx={{ fontWeight: 650 }}>{row.name ?? "—"}</TableCell>
                  <TableCell>
                    <Chip label={teamStatus(row)} size="small" />
                  </TableCell>
                  <TableCell>{teamColour(row)}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </TableContainer>
      )}
      {jobRoles.length > 0 && (
        <TableContainer
          component={Paper}
          elevation={0}
          sx={{ border: "1px solid", borderColor: "divider" }}
        >
          <Table aria-label="Job role catalogue review">
            <TableHead>
              <TableRow>
                <TableCell sx={{ fontWeight: 750 }}>Job role</TableCell>
                <TableCell sx={{ fontWeight: 750 }}>Status</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {jobRoles.map((row) => (
                <TableRow key={`${row.action}:${row.sourceIndex}`}>
                  <TableCell sx={{ fontWeight: 650 }}>{row.name ?? "—"}</TableCell>
                  <TableCell>
                    <Chip label={row.action === "CREATE" ? "New" : "Reused"} size="small" />
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </TableContainer>
      )}
      <Stack direction={{ xs: "column", sm: "row" }} spacing={1.25} sx={{ flexWrap: "wrap" }}>
        <Button disabled={busy} onClick={onReplaceJson}>
          Replace JSON
        </Button>
        {(preview.catalogues.recolouredTeams.length > 0 ||
          preview.catalogues.reusedTeams.length > 0) && (
          <Button disabled={busy} onClick={onChangeColourDecisions}>
            Change colour decisions
          </Button>
        )}
        <Button disabled={busy} onClick={onNext} variant="contained">
          Next
        </Button>
      </Stack>
    </Stack>
  );
}
