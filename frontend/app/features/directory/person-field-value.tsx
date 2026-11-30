import { Chip, Link, Stack, Typography } from "@mui/material";
import type { ReactElement, ReactNode } from "react";

import type { DirectoryFieldValue } from "../../api/generated/types.gen";

function isHttps(value: string): boolean {
  try {
    return new URL(value).protocol === "https:";
  } catch {
    return false;
  }
}

function externalLink(label: string, url: string): ReactNode {
  return isHttps(url) ? (
    <Link href={url} rel="noopener noreferrer" target="_blank">
      {label}
    </Link>
  ) : (
    <Typography component="span" variant="body2">
      {label}
    </Typography>
  );
}

function valueContent(field: DirectoryFieldValue): ReactNode {
  switch (field.type) {
    case "boolean":
      return field.value ? "Yes" : "No";
    case "date":
    case "decimal":
    case "email":
    case "phone":
    case "text":
      return field.value;
    case "url":
      return externalLink(field.value, field.value);
    case "singleSelect":
      return field.value.label;
    case "multiSelect":
      return field.values.map((value) => value.label).join(", ");
    case "tags":
      return (
        <Stack direction="row" sx={{ flexWrap: "wrap", gap: 0.75 }}>
          {field.values.map((value) => (
            <Chip key={value} label={value} size="small" />
          ))}
        </Stack>
      );
    case "links":
      return (
        <Stack spacing={0.5}>
          {field.values.map((value) => (
            <span key={value.id}>{externalLink(value.label, value.url)}</span>
          ))}
        </Stack>
      );
  }
}

export function PersonFieldValue({ field }: { field: DirectoryFieldValue }): ReactElement {
  return (
    <Stack aria-label={field.label} role="group" spacing={0.5}>
      <Typography color="text.secondary" component="div" variant="caption">
        {field.label}
      </Typography>
      <Typography component="div" sx={{ overflowWrap: "anywhere" }} variant="body2">
        {valueContent(field)}
      </Typography>
    </Stack>
  );
}
