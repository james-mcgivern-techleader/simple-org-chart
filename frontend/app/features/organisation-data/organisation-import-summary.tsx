import { Alert, Box, Button, Stack, Typography } from "@mui/material";
import { useEffect, useRef, type ReactElement } from "react";
import { Link } from "react-router";

import type { OrganisationImportConfirmationResult } from "./model";

export type OrganisationImportSummaryProps = {
  result: OrganisationImportConfirmationResult | null;
  noChangePeople: number;
  skippedPeople: number;
  onImportAnother: () => void;
};

function ResultRow({ label, value }: { label: string; value: number }): ReactElement {
  return (
    <>
      <Typography color="text.secondary" component="dt">
        {label}
      </Typography>
      <Typography component="dd" sx={{ fontWeight: 700, m: 0 }}>
        {value}
      </Typography>
    </>
  );
}

export function OrganisationImportSummary({
  result,
  noChangePeople,
  skippedPeople,
  onImportAnother,
}: OrganisationImportSummaryProps): ReactElement {
  const heading = useRef<HTMLHeadingElement>(null);

  useEffect(() => heading.current?.focus(), []);

  return (
    <Stack spacing={3}>
      <Typography component="h2" ref={heading} tabIndex={-1} variant="h5">
        {result === null ? "Organisation import confirmed" : "Organisation import complete"}
      </Typography>
      <Alert severity="success">
        {result === null
          ? "The server confirms this import completed. Its detailed receipt is unavailable in this tab."
          : "The organisation import was applied atomically."}
      </Alert>
      {result !== null && (
        <Box
          component="dl"
          sx={{ display: "grid", gridTemplateColumns: "minmax(12rem, 1fr) auto", gap: 1.25, m: 0 }}
        >
          <ResultRow label="Positions created" value={result.createdPositions} />
          <ResultRow label="Positions updated" value={result.updatedPositions} />
          <ResultRow label="Vacant positions after import" value={result.vacantPositions} />
          <ResultRow label="People created" value={result.createdPeople} />
          <ResultRow label="People updated" value={result.updatedPeople} />
          <ResultRow label="Teams created" value={result.createdTeams} />
          <ResultRow label="Teams recoloured" value={result.recolouredTeams} />
          <ResultRow label="Job roles created" value={result.createdJobRoles} />
          <ResultRow label="People with no changes" value={noChangePeople} />
          <ResultRow label="People skipped" value={skippedPeople} />
          <ResultRow label="Organisation revision" value={result.organisationRevision} />
        </Box>
      )}
      <Stack direction={{ xs: "column", sm: "row" }} spacing={1.25} sx={{ flexWrap: "wrap" }}>
        <Button onClick={onImportAnother} variant="outlined">
          Import another JSON
        </Button>
        <Button component={Link} to="/org-chart" variant="contained">
          View org chart
        </Button>
        <Button component={Link} to="/users">
          Manage people
        </Button>
        <Button component={Link} to="/teams">
          Manage teams
        </Button>
        <Button component={Link} to="/job-roles">
          Manage job roles
        </Button>
      </Stack>
    </Stack>
  );
}
