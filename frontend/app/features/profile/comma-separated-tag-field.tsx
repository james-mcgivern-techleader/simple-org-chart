import { TextField, type TextFieldProps } from "@mui/material";
import { useState, type ReactElement } from "react";

type CommaSeparatedTagFieldProps = Omit<
  TextFieldProps,
  "helperText" | "label" | "onChange" | "value"
> & {
  label: string;
  values: readonly string[];
  resetKey: string;
  onValuesChange: (values: string[]) => void;
};

function normalizedValues(value: string): string[] {
  return value
    .split(",")
    .map((entry) => entry.trim())
    .filter(Boolean);
}

export function CommaSeparatedTagField({
  resetKey,
  ...props
}: CommaSeparatedTagFieldProps): ReactElement {
  return <CommaSeparatedTagFieldInput key={resetKey} {...props} />;
}

function CommaSeparatedTagFieldInput({
  label,
  onValuesChange,
  values,
  ...textFieldProps
}: Omit<CommaSeparatedTagFieldProps, "resetKey">): ReactElement {
  const [rawText, setRawText] = useState(() => values.join(", "));

  return (
    <TextField
      {...textFieldProps}
      helperText="Separate entries with commas."
      label={label}
      onChange={(event) => {
        const nextRawText = event.target.value;
        setRawText(nextRawText);
        onValuesChange(normalizedValues(nextRawText));
      }}
      value={rawText}
    />
  );
}
