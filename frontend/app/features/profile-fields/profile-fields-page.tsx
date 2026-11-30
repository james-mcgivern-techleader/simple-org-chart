import {
  Alert,
  Box,
  Button,
  Chip,
  CircularProgress,
  Paper,
  Stack,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
} from "@mui/material";
import { useState, type ReactElement } from "react";

import type { ProfileFieldDefinitionResponse } from "../../api/generated/types.gen";
import { AdminOnly } from "../../components/admin-only";
import { PageHeader } from "../../components/page-header";
import { ProfileFieldDialog } from "./profile-field-dialog";
import { definitionTypeLabel, newDefinitionDraft, type DefinitionDraft } from "./model";
import { useProfileFields } from "./use-profile-fields";

export function ProfileFieldsPage(): ReactElement {
  return (
    <AdminOnly resourceName="directory fields">
      <ProfileFieldsContent />
    </AdminOnly>
  );
}

function ProfileFieldsContent(): ReactElement {
  const { state, reload, save, remove } = useProfileFields();
  const [editing, setEditing] = useState<ProfileFieldDefinitionResponse | null | undefined>();
  const [newDraft, setNewDraft] = useState<DefinitionDraft | null>(null);
  const definitions = state.status === "loaded" ? state.definitions : [];
  const activeCustomDefinitions = definitions.filter(
    (definition) => definition.active && definition.origin === "CUSTOM",
  ).length;

  return (
    <Stack spacing={3.5}>
      <PageHeader
        title="Directory fields"
        description="Define the global fields available on every person profile and control which populated values employees may hide from the Directory."
        primaryAction={
          <Button
            disabled={state.status !== "loaded" || activeCustomDefinitions >= 100}
            onClick={() => setNewDraft(newDefinitionDraft("SHORT_TEXT", definitions.length))}
            variant="contained"
          >
            Create field
          </Button>
        }
      />
      {state.status === "loading" && (
        <Box sx={{ display: "grid", minHeight: 180, placeItems: "center" }}>
          <CircularProgress aria-label="Loading directory fields" />
        </Box>
      )}
      {state.status === "error" && (
        <Alert action={<Button onClick={reload}>Retry</Button>} severity="error">
          We couldn’t load directory fields.
        </Alert>
      )}
      {state.status === "loaded" && (
        <TableContainer
          component={Paper}
          elevation={0}
          sx={{ border: "1px solid", borderColor: "divider" }}
        >
          <Table aria-label="Directory fields">
            <TableHead>
              <TableRow>
                <TableCell>Field</TableCell>
                <TableCell>Origin</TableCell>
                <TableCell>Type</TableCell>
                <TableCell>Status</TableCell>
                <TableCell>Visibility</TableCell>
                <TableCell align="right">Actions</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {definitions.map((definition) => (
                <TableRow key={definition.id}>
                  <TableCell>{definition.label}</TableCell>
                  <TableCell>{definition.origin === "SYSTEM" ? "System" : "Custom"}</TableCell>
                  <TableCell>{definitionTypeLabel(definition).replaceAll("_", " ")}</TableCell>
                  <TableCell>
                    <Chip
                      color={definition.active ? "success" : "default"}
                      label={definition.active ? "Active" : "Inactive"}
                      size="small"
                    />
                  </TableCell>
                  <TableCell>
                    {definition.userHideable ? "Users may hide" : "Always visible"}
                  </TableCell>
                  <TableCell align="right">
                    <Button
                      aria-label={`Edit ${definition.label}`}
                      onClick={() => setEditing(definition)}
                      size="small"
                    >
                      Edit
                    </Button>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </TableContainer>
      )}
      {(editing !== undefined || newDraft !== null) && (
        <ProfileFieldDialog
          activeCustomDefinitions={activeCustomDefinitions}
          {...(editing ? { definition: editing } : {})}
          {...(newDraft ? { initialDraft: newDraft } : {})}
          onClose={() => {
            setEditing(undefined);
            setNewDraft(null);
          }}
          onDelete={remove}
          onSave={(input) => save(editing ?? null, input)}
        />
      )}
    </Stack>
  );
}
