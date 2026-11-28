import { Alert, Box, Button, Stack, Typography } from "@mui/material";
import { useEffect, useRef, type ReactElement } from "react";
import { Link } from "react-router";

import type { UserImportConfirmationResult, UserImportPreview } from "./model";

export type ImportSummaryStepProps = {
  result: UserImportConfirmationResult;
  preview?: UserImportPreview;
  onImportAnother: () => void;
};

type ResultRowProps = { label: string; value: number };

function ResultRow({ label, value }: ResultRowProps): ReactElement {
  return (
    <>
      <Typography component="dt" color="text.secondary">
        {label}
      </Typography>
      <Typography component="dd" sx={{ fontWeight: 700, m: 0 }}>
        {value}
      </Typography>
    </>
  );
}

export function ImportSummaryStep({
  result,
  preview,
  onImportAnother,
}: ImportSummaryStepProps): ReactElement {
  const heading = useRef<HTMLHeadingElement>(null);
  const confirmedPreview = preview?.id === result.previewId ? preview : undefined;

  useEffect(() => heading.current?.focus(), []);

  return (
    <Stack spacing={3}>
      <Typography component="h2" ref={heading} tabIndex={-1} variant="h5">
        Import complete
      </Typography>
      <Alert severity="success">The user import was applied atomically.</Alert>
      {!confirmedPreview && (
        <Typography color="text.secondary">
          The confirmation receipt was recovered after the session preview was no longer available.
        </Typography>
      )}
      <Box
        component="dl"
        sx={{ display: "grid", gridTemplateColumns: "minmax(12rem, 1fr) auto", gap: 1.25, m: 0 }}
      >
        <ResultRow label="Users created" value={result.createdUsers} />
        <ResultRow label="Users updated" value={result.updatedUsers} />
        <ResultRow label="Job roles created" value={result.createdJobRoles} />
        <ResultRow label="Teams created" value={result.createdTeams} />
        <ResultRow label="Organisation revision" value={result.organisationRevision} />
        {confirmedPreview && (
          <>
            <ResultRow label="Users skipped" value={confirmedPreview.summary.skipRows} />
            <ResultRow
              label="No-change replacements"
              value={Math.max(
                0,
                confirmedPreview.summary.replaceRows - confirmedPreview.summary.overwriteRows,
              )}
            />
          </>
        )}
      </Box>
      {result.createdTeams > 0 && (
        <Alert severity="info">
          New teams begin with a white colour. Use Manage teams to change their colours later.
        </Alert>
      )}
      <Stack direction="row" spacing={1.5} sx={{ flexWrap: "wrap" }}>
        <Button onClick={onImportAnother} variant="outlined">
          Import another CSV
        </Button>
        <Button component={Link} to="/users" variant="contained">
          Manage users
        </Button>
        <Button component={Link} to="/teams">
          Manage teams
        </Button>
      </Stack>
    </Stack>
  );
}
