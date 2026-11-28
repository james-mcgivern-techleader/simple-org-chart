import { Alert, Box, Button, Stack, Typography } from "@mui/material";
import { useEffect, useRef, type ReactElement } from "react";

import type { OrganisationImportPreview } from "./model";

export type OrganisationImportConfirmProps = {
  preview: OrganisationImportPreview;
  busy: boolean;
  onBack: () => void;
  onConfirm: () => void;
};

function CountRow({ label, value }: { label: string; value: number }): ReactElement {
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

export function OrganisationImportConfirm({
  preview,
  busy,
  onBack,
  onConfirm,
}: OrganisationImportConfirmProps): ReactElement {
  const heading = useRef<HTMLHeadingElement>(null);
  const administratorAccess = preview.people.filter(
    (person) =>
      person.values.administrator === true &&
      (person.action === "CREATE" ||
        (person.action === "REPLACE" && person.overwriteFields.includes("ADMINISTRATOR"))),
  ).length;
  const noChanges = [
    preview.summary.createdPeople,
    preview.summary.replacedPeople,
    preview.summary.newTeams,
    preview.summary.recolouredTeams,
    preview.summary.newJobRoles,
    preview.summary.createdPositions,
    preview.summary.updatedPositions,
  ].every((count) => count === 0);
  const canConfirm = preview.valid && !preview.stale && preview.confirmable && !preview.confirmed;

  useEffect(() => heading.current?.focus(), []);

  return (
    <Stack spacing={3}>
      <Typography component="h2" ref={heading} tabIndex={-1} variant="h5">
        Confirm organisation import
      </Typography>
      <Typography>
        Review every declared record and effective change below. The import is applied atomically.
      </Typography>
      {preview.valid && noChanges && (
        <Alert severity="info">
          No organisation changes are proposed. Confirmation will retain the current organisation.
        </Alert>
      )}
      <Box
        component="dl"
        sx={{ display: "grid", gridTemplateColumns: "minmax(12rem, 1fr) auto", gap: 1.25, m: 0 }}
      >
        <CountRow label="Declared positions" value={preview.summary.declaredPositions} />
        <CountRow label="Positions to create" value={preview.summary.createdPositions} />
        <CountRow label="Positions to update" value={preview.summary.updatedPositions} />
        <CountRow label="Positions with no changes" value={preview.summary.noChangePositions} />
        <CountRow label="Invalid positions" value={preview.summary.invalidPositions} />
        <CountRow label="Occupancy changes" value={preview.summary.occupancyChanges} />
        <CountRow label="Vacant positions after import" value={preview.summary.vacantPositions} />
        <CountRow label="Declared people" value={preview.summary.declaredPeople} />
        <CountRow label="Declared teams" value={preview.summary.declaredTeams} />
        <CountRow label="Declared job roles" value={preview.summary.declaredJobRoles} />
        <CountRow label="People to create" value={preview.summary.createdPeople} />
        <CountRow label="People to replace" value={preview.summary.replacedPeople} />
        <CountRow label="People with no changes" value={preview.summary.noChangePeople} />
        <CountRow label="People to skip" value={preview.summary.skippedPeople} />
        <CountRow label="Invalid people" value={preview.summary.invalidPeople} />
        <CountRow label="New teams" value={preview.summary.newTeams} />
        <CountRow label="Recoloured teams" value={preview.summary.recolouredTeams} />
        <CountRow label="Reused teams" value={preview.summary.reusedTeams} />
        <CountRow label="New job roles" value={preview.summary.newJobRoles} />
        <CountRow label="Reused job roles" value={preview.summary.reusedJobRoles} />
        <CountRow
          label="Administrators after import"
          value={preview.summary.proposedAdministratorCount}
        />
      </Box>
      {preview.summary.replacedPeople > 0 && (
        <Alert severity="warning">
          {preview.summary.replacedPeople} existing{" "}
          {preview.summary.replacedPeople === 1 ? "person" : "people"} will have person fields
          overwritten. Return to Review people for field-level details.
        </Alert>
      )}
      {administratorAccess > 0 && (
        <Alert severity="warning">
          {administratorAccess} {administratorAccess === 1 ? "person" : "people"} will receive
          administrator access. There will be {preview.summary.proposedAdministratorCount}{" "}
          administrators after import.
        </Alert>
      )}
      <Stack direction={{ xs: "column", sm: "row" }} spacing={1.25}>
        <Button disabled={busy} onClick={onBack}>
          Back
        </Button>
        <Button disabled={busy || !canConfirm} onClick={onConfirm} variant="contained">
          Import organisation data
        </Button>
      </Stack>
    </Stack>
  );
}
