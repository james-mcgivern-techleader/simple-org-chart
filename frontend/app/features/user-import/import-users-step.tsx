import { Alert, Stack, ToggleButton, ToggleButtonGroup, Typography } from "@mui/material";
import { useEffect, useMemo, useRef, useState, type ReactElement } from "react";

import { ImportUsersTable } from "./import-users-table";
import type { UserImportPreview } from "./model";

export type ImportUsersStepProps = {
  preview: UserImportPreview;
  issueFocusKey?: number;
};

type RowFilter = "all" | "errors";

export function ImportUsersStep({
  preview,
  issueFocusKey = 0,
}: ImportUsersStepProps): ReactElement {
  const [filter, setFilter] = useState<RowFilter>("all");
  const issueSummary = useRef<HTMLDivElement>(null);
  const globalIssues = useMemo(
    () => preview.errors.filter((issue) => issue.recordNumber === null),
    [preview.errors],
  );
  const rows = useMemo(
    () =>
      filter === "all" ? preview.rows : preview.rows.filter((row) => row.errorCodes.length > 0),
    [filter, preview.rows],
  );

  useEffect(() => {
    if (issueFocusKey > 0 && preview.errors.length > 0) issueSummary.current?.focus();
  }, [issueFocusKey, preview.errors.length]);

  return (
    <Stack spacing={2}>
      <Typography component="h2" tabIndex={-1} variant="h5">
        Review users
      </Typography>
      {preview.errors.length > 0 && (
        <Alert ref={issueSummary} severity="error" tabIndex={-1}>
          <Typography component="p">
            {preview.errors.length}{" "}
            {preview.errors.length === 1 ? "import issue needs" : "import issues need"} attention.
          </Typography>
          {globalIssues.length > 0 ? (
            <ul>
              {globalIssues.map((issue, index) => (
                <li key={`${issue.code}-${index}`}>{issue.message}</li>
              ))}
            </ul>
          ) : (
            <Typography component="p">Review the row-specific errors in the table.</Typography>
          )}
        </Alert>
      )}
      <ToggleButtonGroup
        aria-label="User row filter"
        exclusive
        onChange={(_event, next: RowFilter | null) => {
          if (next !== null) setFilter(next);
        }}
        size="small"
        value={filter}
      >
        <ToggleButton value="all">All rows</ToggleButton>
        <ToggleButton value="errors">Errors only</ToggleButton>
      </ToggleButtonGroup>
      <Typography aria-live="polite" color="text.secondary">
        {rows.length} of {preview.summary.totalRows} rows in this view.
      </Typography>
      <ImportUsersTable issues={preview.errors} key={`${preview.id}:${filter}`} rows={rows} />
    </Stack>
  );
}
