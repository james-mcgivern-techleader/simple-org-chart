import {
  Alert,
  Button,
  FormControl,
  FormControlLabel,
  FormLabel,
  Paper,
  Radio,
  RadioGroup,
  Stack,
  Typography,
} from "@mui/material";
import { useEffect, useRef, useState, type FormEvent, type ReactElement } from "react";

import type { OrganisationExistingEmailStrategy, OrganisationImportIssue } from "./model";

export type OrganisationImportUploadProps = {
  busy: boolean;
  replacement?: boolean;
  issues?: OrganisationImportIssue[];
  onUpload: (file: File, strategy: OrganisationExistingEmailStrategy) => void | Promise<unknown>;
  onCancelReplacement?: () => void;
};

export function OrganisationImportUpload({
  busy,
  replacement = false,
  issues = [],
  onUpload,
  onCancelReplacement,
}: OrganisationImportUploadProps): ReactElement {
  const [file, setFile] = useState<File | null>(null);
  const [strategy, setStrategy] = useState<OrganisationExistingEmailStrategy>("ERROR");
  const errorRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (issues.length > 0) errorRef.current?.focus();
  }, [issues]);

  function submit(event: FormEvent<HTMLFormElement>): void {
    event.preventDefault();
    if (file === null || busy) return;
    void onUpload(file, strategy);
  }

  return (
    <Paper
      component="form"
      elevation={0}
      onSubmit={submit}
      sx={{ border: "1px solid", borderColor: "divider", p: { xs: 2.5, sm: 4 } }}
    >
      <Stack spacing={3}>
        <Typography component="h2" variant="h5">
          Choose JSON file
        </Typography>
        {replacement && (
          <Alert aria-label="Replace import workflow" severity="warning">
            Selecting and uploading another file replaces the in-progress workflow, not your
            organisation data.
          </Alert>
        )}
        {issues.length > 0 && (
          <Alert aria-label="Upload errors" ref={errorRef} severity="error" tabIndex={-1}>
            <Typography component="p">The JSON file could not be uploaded.</Typography>
            <ul>
              {issues.map((issue, index) => (
                <li key={`${issue.code}-${issue.location ?? "document"}-${index}`}>
                  {issue.location === null ? issue.message : `${issue.location}: ${issue.message}`}
                </li>
              ))}
            </ul>
          </Alert>
        )}
        <Stack spacing={1}>
          <FormLabel htmlFor="organisation-data-file">JSON file</FormLabel>
          <input
            accept=".json,application/json"
            aria-label="JSON file"
            disabled={busy}
            id="organisation-data-file"
            onChange={(event) => setFile(event.target.files?.[0] ?? null)}
            type="file"
          />
        </Stack>
        <FormControl disabled={busy}>
          <FormLabel id="existing-email-strategy-label">
            When an imported email already exists
          </FormLabel>
          <RadioGroup
            aria-labelledby="existing-email-strategy-label"
            onChange={(event) =>
              setStrategy(event.target.value as OrganisationExistingEmailStrategy)
            }
            value={strategy}
          >
            <FormControlLabel control={<Radio />} label="Error on existing emails" value="ERROR" />
            <FormControlLabel
              control={<Radio />}
              label="Skip existing person fields"
              value="SKIP"
            />
            <FormControlLabel
              control={<Radio />}
              label="Replace existing person fields"
              value="REPLACE"
            />
          </RadioGroup>
        </FormControl>
        <Typography color="text.secondary">
          Error blocks matching person emails. Skip and Replace affect person fields only: full
          name, supplier and administrator access. Position structure and occupancy follow the
          position declarations under every policy.
        </Typography>
        <Stack direction={{ xs: "column", sm: "row" }} spacing={1.25}>
          <Button disabled={busy || file === null} type="submit" variant="contained">
            {busy ? "Uploading…" : "Upload JSON"}
          </Button>
          {replacement && onCancelReplacement && (
            <Button disabled={busy} onClick={onCancelReplacement} type="button">
              Cancel replacement
            </Button>
          )}
        </Stack>
      </Stack>
    </Paper>
  );
}
