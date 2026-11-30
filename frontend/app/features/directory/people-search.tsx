import { InputAdornment, TextField } from "@mui/material";
import type { ChangeEvent, ReactElement } from "react";

export function PeopleSearch({
  value,
  onChange,
}: {
  value: string;
  onChange: (value: string) => void;
}): ReactElement {
  function change(event: ChangeEvent<HTMLInputElement>): void {
    onChange(event.target.value);
  }

  return (
    <TextField
      fullWidth
      label="Search people"
      onChange={change}
      placeholder="Search names, skills, locations and more"
      slotProps={{
        htmlInput: { type: "search" },
        input: {
          startAdornment: (
            <InputAdornment aria-hidden="true" position="start">
              ⌕
            </InputAdornment>
          ),
        },
      }}
      value={value}
    />
  );
}
