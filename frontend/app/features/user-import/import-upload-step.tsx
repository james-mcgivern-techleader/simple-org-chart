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

import type { ImportInheritance } from "./api";
import type { FirstRow, UserImportIssue } from "./model";

export type ImportUploadStepProps = {
  busy: boolean;
  replacement?: ImportInheritance;
  issues?: UserImportIssue[];
  onUpload: (file: File, firstRow: FirstRow) => void | Promise<unknown>;
  onCancel?: () => void;
};

export function ImportUploadStep({
  busy,
  replacement,
  issues = [],
  onUpload,
  onCancel,
}: ImportUploadStepProps): ReactElement {
  const [file, setFile] = useState<File | null>(null);
  const [firstRow, setFirstRow] = useState<FirstRow>("HEADER");
  const errorRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (issues.length > 0) errorRef.current?.focus();
  }, [issues]);

  function submit(event: FormEvent<HTMLFormElement>): void {
    event.preventDefault();
    if (!file || busy) return;
    void onUpload(file, firstRow);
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
          Upload CSV
        </Typography>
        {replacement && (
          <Alert severity="warning">
            Choose a replacement CSV. Your current import remains available until the new file is
            accepted.
          </Alert>
        )}
        {issues.length > 0 && (
          <Alert ref={errorRef} severity="error" tabIndex={-1}>
            <Typography component="p">The CSV could not be uploaded.</Typography>
            <ul>
              {issues.map((issue, index) => (
                <li key={`${issue.code}-${index}`}>{issue.message}</li>
              ))}
            </ul>
          </Alert>
        )}
        <Stack spacing={1}>
          <FormLabel htmlFor="user-import-file">CSV file</FormLabel>
          <input
            accept=".csv,text/csv"
            aria-label="CSV file"
            disabled={busy}
            id="user-import-file"
            onChange={(event) => setFile(event.target.files?.[0] ?? null)}
            type="file"
          />
        </Stack>
        <FormControl disabled={busy}>
          <FormLabel id="first-row-label">First logical record</FormLabel>
          <RadioGroup
            aria-labelledby="first-row-label"
            onChange={(event) => setFirstRow(event.target.value as FirstRow)}
            value={firstRow}
          >
            <FormControlLabel control={<Radio />} label="Header row" value="HEADER" />
            <FormControlLabel control={<Radio />} label="First row is data" value="DATA" />
          </RadioGroup>
        </FormControl>
        <Stack direction="row" spacing={2}>
          <Button disabled={busy || file === null} type="submit" variant="contained">
            {busy ? "Uploading…" : "Upload CSV"}
          </Button>
          {replacement && onCancel && (
            <Button disabled={busy} onClick={onCancel} type="button">
              Cancel replacement
            </Button>
          )}
        </Stack>
      </Stack>
    </Paper>
  );
}
