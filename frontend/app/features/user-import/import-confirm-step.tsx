import { Alert, Box, Button, Stack, Typography } from "@mui/material";
import { useEffect, useRef, type ReactElement } from "react";

import type { UserImportPreview } from "./model";

export type ImportConfirmStepProps = {
  preview: UserImportPreview;
  busy: boolean;
  onConfirm: () => void;
  onBack: () => void;
};

type CountRowProps = { label: string; value: number };

function CountRow({ label, value }: CountRowProps): ReactElement {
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

export function ImportConfirmStep({
  preview,
  busy,
  onConfirm,
  onBack,
}: ImportConfirmStepProps): ReactElement {
  const heading = useRef<HTMLHeadingElement>(null);
  const noChangeReplacements = Math.max(
    0,
    preview.summary.replaceRows - preview.summary.overwriteRows,
  );
  const effectiveImportCount = preview.summary.createRows + preview.summary.overwriteRows;
  const newAdministratorAccessCount = preview.rows.filter(
    (row) =>
      row.values.isAdmin === true &&
      (row.action === "CREATE" ||
        (row.action === "REPLACE" && row.overwriteFields.includes("ADMINISTRATOR"))),
  ).length;
  const canConfirm = preview.valid && !preview.stale && !preview.confirmed && preview.confirmable;

  useEffect(() => heading.current?.focus(), []);

  return (
    <Stack spacing={3}>
      <Typography component="h2" ref={heading} tabIndex={-1} variant="h5">
        Confirm import
      </Typography>
      <Typography>
        Review the complete effect below. User and catalogue details remain read-only until this
        atomic import finishes.
      </Typography>
      <Box
        component="dl"
        sx={{ display: "grid", gridTemplateColumns: "minmax(12rem, 1fr) auto", gap: 1.25, m: 0 }}
      >
        <CountRow label="Total source rows" value={preview.summary.totalRows} />
        <CountRow label="Users to create" value={preview.summary.createRows} />
        <CountRow label="Replacement users" value={preview.summary.replaceRows} />
        <CountRow label="No-change replacements" value={noChangeReplacements} />
        <CountRow label="Users with overwrites" value={preview.summary.overwriteRows} />
        <CountRow label="Skipped users" value={preview.summary.skipRows} />
        <CountRow label="Invalid rows" value={preview.summary.invalidRows} />
        <CountRow label="New teams" value={preview.summary.newTeams} />
        <CountRow label="New job roles" value={preview.summary.newJobRoles} />
        <CountRow
          label="Administrators after import"
          value={preview.summary.proposedAdministratorCount}
        />
      </Box>
      {preview.summary.overwriteRows > 0 && (
        <Alert severity="warning">
          {preview.summary.overwriteRows} {preview.summary.overwriteRows === 1 ? "user" : "users"}{" "}
          will have existing fields overwritten. Return to Users for field-level details.
        </Alert>
      )}
      {newAdministratorAccessCount > 0 && (
        <Alert severity="warning">
          {newAdministratorAccessCount} {newAdministratorAccessCount === 1 ? "user" : "users"} will
          receive administrator access. There will be {preview.summary.proposedAdministratorCount}{" "}
          administrators after import.
        </Alert>
      )}
      <Stack direction="row" spacing={1.5} sx={{ flexWrap: "wrap" }}>
        <Button disabled={busy} onClick={onBack}>
          Back
        </Button>
        <Button disabled={busy || !canConfirm} onClick={onConfirm} variant="contained">
          Import {effectiveImportCount} users
        </Button>
      </Stack>
    </Stack>
  );
}
