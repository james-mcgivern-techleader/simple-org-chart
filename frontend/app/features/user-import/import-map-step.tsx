import {
  Alert,
  Button,
  FormControl,
  FormControlLabel,
  FormLabel,
  MenuItem,
  Paper,
  Radio,
  RadioGroup,
  Stack,
  TextField,
  Typography,
} from "@mui/material";
import { useEffect, useRef, useState, type ReactElement } from "react";

import type {
  UserImportDraft,
  UserImportDraftSettings,
  UserImportField,
  UserImportMappings,
} from "./model";
import { MappingExpressionField } from "./mapping-expression-field";

export type ImportMapStepProps = {
  draft: UserImportDraft;
  busy: boolean;
  onSave: (settings: UserImportDraftSettings) => void | Promise<unknown>;
  onGenerate: () => void | Promise<unknown>;
  onReplaceCsv: () => void;
  reconciliationKey?: number;
  focusErrorSummary?: boolean;
};

type TemplateKey = Exclude<keyof UserImportMappings, "isAdminColumn" | "fixedIsAdmin">;
const destinations: Array<{
  label: string;
  field: UserImportField;
  key: TemplateKey;
  required: boolean;
}> = [
  { label: "Full name", field: "FULL_NAME", key: "fullNameTemplate", required: true },
  { label: "Email", field: "EMAIL", key: "emailTemplate", required: true },
  { label: "Job role", field: "JOB_ROLE_NAME", key: "jobRoleNameTemplate", required: true },
  { label: "Manager email", field: "MANAGER_EMAIL", key: "managerEmailTemplate", required: false },
  { label: "Team", field: "TEAM_NAME", key: "teamNameTemplate", required: false },
  { label: "Supplier", field: "SUPPLIER_NAME", key: "supplierNameTemplate", required: false },
];

function adminMode(mappings: UserImportMappings): "" | "column" | "fixed" {
  if (mappings.isAdminColumn !== null) return "column";
  if (mappings.fixedIsAdmin !== null) return "fixed";
  return "";
}

function directReference(column: UserImportDraft["columns"][number]): string {
  return column.token.startsWith("#{") ? column.token : (column.header ?? column.token);
}

function complete(settings: UserImportDraftSettings): boolean {
  const { mappings } = settings;
  return (
    mappings.fullNameTemplate !== null &&
    mappings.fullNameTemplate.length > 0 &&
    mappings.emailTemplate !== null &&
    mappings.emailTemplate.length > 0 &&
    mappings.jobRoleNameTemplate !== null &&
    mappings.jobRoleNameTemplate.length > 0 &&
    (mappings.isAdminColumn !== null) !== (mappings.fixedIsAdmin !== null)
  );
}

// eslint-disable-next-line max-lines-per-function -- legacy complexity debt
export function ImportMapStep({
  draft,
  busy,
  onSave,
  onGenerate,
  onReplaceCsv,
  reconciliationKey = 0,
  focusErrorSummary = false,
}: ImportMapStepProps): ReactElement {
  const mappingErrorSummary = useRef<HTMLDivElement>(null);
  const [form, setForm] = useState(() => ({
    draftId: draft.id,
    reconciliationKey,
    settings: draft.settings,
    administratorMode: adminMode(draft.settings.mappings),
  }));
  if (form.draftId !== draft.id || form.reconciliationKey !== reconciliationKey)
    setForm({
      draftId: draft.id,
      reconciliationKey,
      settings: draft.settings,
      administratorMode: adminMode(draft.settings.mappings),
    });
  const settings = form.draftId === draft.id ? form.settings : draft.settings;
  const accepted = JSON.stringify(settings) === JSON.stringify(draft.settings);
  const canGenerate = !busy && accepted && complete(settings) && draft.mappingErrors.length === 0;

  useEffect(() => {
    if (focusErrorSummary && draft.mappingErrors.length > 0) mappingErrorSummary.current?.focus();
  }, [focusErrorSummary, draft.mappingErrors.length]);

  function update(next: UserImportDraftSettings, administratorMode = form.administratorMode): void {
    setForm({ draftId: draft.id, reconciliationKey, settings: next, administratorMode });
    void onSave(next);
  }

  function updateMappings(next: Partial<UserImportMappings>): void {
    update({ ...settings, mappings: { ...settings.mappings, ...next } });
  }

  function errorsFor(field: UserImportField): string[] {
    return draft.mappingErrors
      .filter((issue) => issue.field === field)
      .map((issue) => issue.message);
  }

  const mode =
    form.draftId === draft.id ? form.administratorMode : adminMode(draft.settings.mappings);
  return (
    <Paper
      elevation={0}
      sx={{ border: "1px solid", borderColor: "divider", p: { xs: 2.5, sm: 4 } }}
    >
      <Stack spacing={3.5}>
        <Typography component="h2" variant="h5">
          Map CSV columns
        </Typography>
        {draft.clearedMappings.length > 0 && (
          <Alert severity="warning">
            Some mappings were cleared because they do not exist in the replacement CSV.
          </Alert>
        )}
        {draft.mappingErrors.length > 0 && (
          <Alert ref={mappingErrorSummary} severity="error" tabIndex={-1}>
            <Typography component="p">Fix mapping errors before review.</Typography>
            <ul>
              {draft.mappingErrors.map((issue, index) => (
                <li key={`${issue.code}-${index}`}>{issue.message}</li>
              ))}
            </ul>
          </Alert>
        )}
        {destinations.map((destination) => (
          <MappingExpressionField
            columns={draft.columns}
            destination={destination.label}
            disabled={busy}
            errors={errorsFor(destination.field)}
            key={destination.key}
            onChange={(value) => updateMappings({ [destination.key]: value })}
            required={destination.required}
            samples={draft.mappingSamples[destination.field] ?? []}
            value={settings.mappings[destination.key]}
          />
        ))}
        <FormControl disabled={busy}>
          <FormLabel id="administrator-mode-label">Administrator mapping (required)</FormLabel>
          <RadioGroup
            aria-labelledby="administrator-mode-label"
            onChange={(event) => {
              const nextMode = event.target.value as "column" | "fixed";
              const mappings = {
                ...settings.mappings,
                isAdminColumn: null,
                fixedIsAdmin: nextMode === "fixed" ? false : null,
              };
              update({ ...settings, mappings }, nextMode);
            }}
            value={mode}
          >
            <FormControlLabel
              control={<Radio />}
              label="Administrator source column"
              value="column"
            />
            <FormControlLabel control={<Radio />} label="Fixed administrator value" value="fixed" />
          </RadioGroup>
        </FormControl>
        {mode === "column" && (
          <TextField
            disabled={busy}
            label="Administrator column"
            onChange={(event) =>
              updateMappings({
                isAdminColumn: event.target.value === "" ? null : event.target.value,
                fixedIsAdmin: null,
              })
            }
            select
            value={settings.mappings.isAdminColumn ?? ""}
          >
            <MenuItem value="">
              <em>Select a column</em>
            </MenuItem>
            {draft.columns.map((column) => {
              const reference = directReference(column);
              return (
                <MenuItem key={column.position} value={reference}>
                  {column.header ?? `Column ${column.position}`}
                </MenuItem>
              );
            })}
          </TextField>
        )}
        {mode === "fixed" && (
          <FormControl disabled={busy}>
            <FormLabel id="administrator-fixed-label">Fixed administrator value</FormLabel>
            <RadioGroup
              aria-labelledby="administrator-fixed-label"
              onChange={(event) =>
                updateMappings({
                  isAdminColumn: null,
                  fixedIsAdmin: event.target.value === "true",
                })
              }
              value={String(settings.mappings.fixedIsAdmin)}
            >
              <FormControlLabel control={<Radio />} label="Administrator: yes" value="true" />
              <FormControlLabel control={<Radio />} label="Administrator: no" value="false" />
            </RadioGroup>
          </FormControl>
        )}
        <FormControl disabled={busy}>
          <FormLabel id="existing-email-label">Existing email policy</FormLabel>
          <RadioGroup
            aria-labelledby="existing-email-label"
            onChange={(event) =>
              update({
                ...settings,
                existingEmailStrategy: event.target
                  .value as UserImportDraftSettings["existingEmailStrategy"],
              })
            }
            value={settings.existingEmailStrategy}
          >
            <FormControlLabel control={<Radio />} label="Error on existing emails" value="ERROR" />
            <FormControlLabel control={<Radio />} label="Skip existing users" value="SKIP" />
            <FormControlLabel control={<Radio />} label="Replace existing users" value="REPLACE" />
          </RadioGroup>
        </FormControl>
        <Stack direction="row" spacing={2}>
          <Button disabled={!canGenerate} onClick={() => void onGenerate()} variant="contained">
            Review import
          </Button>
          <Button disabled={busy} onClick={onReplaceCsv}>
            Replace CSV
          </Button>
        </Stack>
      </Stack>
    </Paper>
  );
}
