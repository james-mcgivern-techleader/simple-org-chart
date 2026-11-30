import { FormControl, InputLabel, MenuItem, NativeSelect, TextField } from "@mui/material";
import type { ChangeEvent, ReactElement } from "react";

import type { CustomProfileValue, CustomValueRequest } from "../../api/generated/types.gen";

export type EditableProfileDefinition = {
  id: string;
  customFieldType:
    | "SHORT_TEXT"
    | "LONG_TEXT"
    | "DECIMAL"
    | "BOOLEAN"
    | "DATE"
    | "HTTPS_URL"
    | "EMAIL"
    | "PHONE"
    | "SINGLE_SELECT"
    | "MULTI_SELECT"
    | null;
  label: string;
  helpText: string | null;
  options: Array<{ id: string; label: string }>;
};

type Props = {
  definition: EditableProfileDefinition;
  disabled?: boolean;
  onChange: (value: CustomValueRequest | null) => void;
  value?: CustomProfileValue | CustomValueRequest;
};

function textValue(value: Props["value"]): string {
  return value && "value" in value && typeof value.value === "string" ? value.value : "";
}

function textEditor(
  definition: EditableProfileDefinition,
  value: Props["value"],
  onChange: Props["onChange"],
  disabled: boolean,
): ReactElement {
  const type = definition.customFieldType;
  if (!type || type === "BOOLEAN" || type === "SINGLE_SELECT" || type === "MULTI_SELECT") {
    throw new Error("Text editor requires a scalar custom definition");
  }
  const htmlType = {
    SHORT_TEXT: "text",
    LONG_TEXT: "text",
    DECIMAL: "text",
    DATE: "date",
    HTTPS_URL: "url",
    EMAIL: "email",
    PHONE: "tel",
  }[type];
  return (
    <TextField
      disabled={disabled}
      fullWidth
      helperText={definition.helpText}
      label={definition.label}
      multiline={type === "LONG_TEXT"}
      minRows={type === "LONG_TEXT" ? 3 : undefined}
      onChange={(event) =>
        onChange(
          event.target.value.length === 0
            ? null
            : { definitionId: definition.id, type, value: event.target.value },
        )
      }
      slotProps={{ htmlInput: { type: htmlType } }}
      value={textValue(value)}
    />
  );
}

function booleanEditor({ definition, disabled, onChange, value }: Props): ReactElement {
  const current = value?.type === "BOOLEAN" ? String(value.value) : "";
  return (
    <TextField
      disabled={disabled}
      fullWidth
      helperText={definition.helpText}
      label={definition.label}
      onChange={(event) => {
        const next = event.target.value;
        onChange(
          next === ""
            ? null
            : { definitionId: definition.id, type: "BOOLEAN", value: next === "true" },
        );
      }}
      select
      value={current}
    >
      <MenuItem value="">Not set</MenuItem>
      <MenuItem value="true">Yes</MenuItem>
      <MenuItem value="false">No</MenuItem>
    </TextField>
  );
}

function singleSelectEditor({ definition, disabled, onChange, value }: Props): ReactElement {
  const current = value?.type === "SINGLE_SELECT" ? value.optionId : "";
  return (
    <TextField
      disabled={disabled}
      fullWidth
      helperText={definition.helpText}
      label={definition.label}
      onChange={(event) =>
        onChange(
          event.target.value === ""
            ? null
            : {
                definitionId: definition.id,
                type: "SINGLE_SELECT",
                optionId: event.target.value,
              },
        )
      }
      select
      value={current}
    >
      <MenuItem value="">Not set</MenuItem>
      {definition.options.map((option) => (
        <MenuItem key={option.id} value={option.id}>
          {option.label}
        </MenuItem>
      ))}
    </TextField>
  );
}

function multiSelectEditor({ definition, disabled, onChange, value }: Props): ReactElement {
  const current = value?.type === "MULTI_SELECT" ? value.optionIds : [];
  const labelId = `profile-field-${definition.id}-label`;
  function change(event: ChangeEvent<HTMLSelectElement>): void {
    const optionIds = Array.from(event.target.selectedOptions, (option) => option.value);
    onChange(
      optionIds.length === 0
        ? null
        : { definitionId: definition.id, type: "MULTI_SELECT", optionIds },
    );
  }
  return (
    <FormControl disabled={disabled} fullWidth>
      <InputLabel id={labelId}>{definition.label}</InputLabel>
      <NativeSelect
        inputProps={{ "aria-label": definition.label, multiple: true }}
        onChange={change}
        value={current}
      >
        {definition.options.map((option) => (
          <option key={option.id} value={option.id}>
            {option.label}
          </option>
        ))}
      </NativeSelect>
    </FormControl>
  );
}

export function ProfileFieldEditor(props: Props): ReactElement {
  const type = props.definition.customFieldType;
  if (!type) throw new Error("Custom field editor requires a custom definition");
  if (type === "BOOLEAN") return booleanEditor(props);
  if (type === "SINGLE_SELECT") return singleSelectEditor(props);
  if (type === "MULTI_SELECT") return multiSelectEditor(props);
  return textEditor(props.definition, props.value, props.onChange, props.disabled ?? false);
}
