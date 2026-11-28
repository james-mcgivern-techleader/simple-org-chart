import { Button, Checkbox, FormControlLabel, Stack, TextField, Typography } from "@mui/material";
import { useId, useRef, type ReactElement } from "react";

import type { UserImportColumn } from "./model";

export type MappingExpressionFieldProps = {
  destination: string;
  required: boolean;
  value: string | null;
  columns: UserImportColumn[];
  samples: string[];
  errors: string[];
  disabled?: boolean;
  onChange: (value: string | null) => void;
};

export function MappingExpressionField({
  destination,
  required,
  value,
  columns,
  samples,
  errors,
  disabled = false,
  onChange,
}: MappingExpressionFieldProps): ReactElement {
  const inputRef = useRef<HTMLInputElement>(null);
  const descriptionId = useId();
  const notMapped = !required && value === null;
  const label = `${destination}${required ? " (required)" : ""}`;

  function insert(token: string): void {
    const current = value ?? "";
    const start = inputRef.current?.selectionStart ?? current.length;
    const end = inputRef.current?.selectionEnd ?? start;
    onChange(current.slice(0, start) + token + current.slice(end));
  }

  return (
    <Stack spacing={1.25}>
      {!required && (
        <FormControlLabel
          control={
            <Checkbox
              checked={notMapped}
              disabled={disabled}
              onChange={(event) => onChange(event.target.checked ? null : "")}
            />
          }
          label={`${destination} is not mapped`}
        />
      )}
      <TextField
        disabled={disabled || notMapped}
        error={errors.length > 0}
        fullWidth
        inputRef={inputRef}
        label={label}
        onChange={(event) => onChange(event.target.value)}
        required={required}
        slotProps={{ htmlInput: { "aria-describedby": descriptionId } }}
        value={value ?? ""}
      />
      <Stack direction="row" sx={{ flexWrap: "wrap", gap: 1 }}>
        {columns.map((column) => (
          <Button
            aria-label={`Insert ${column.token} into ${destination}`}
            disabled={disabled || notMapped}
            key={`${column.position}-${column.token}`}
            onClick={() => insert(column.token)}
            size="small"
            type="button"
            variant="outlined"
          >
            {column.token}
          </Button>
        ))}
      </Stack>
      <Stack id={descriptionId} spacing={0.5}>
        {samples.length > 0 && (
          <Typography variant="body2">
            <span>Samples: </span>
            <span>{samples.join(" · ")}</span>
          </Typography>
        )}
        {errors.map((message) => (
          <Typography color="error" key={message} variant="body2">
            {message}
          </Typography>
        ))}
      </Stack>
    </Stack>
  );
}
