import { Alert, Button, CircularProgress, Stack, Typography } from "@mui/material";
import { useCallback, useEffect, useRef, type ReactElement } from "react";

import type { ImportInheritance } from "./api";
import { ImportMapStep } from "./import-map-step";
import { ImportUploadStep } from "./import-upload-step";
import type { FirstRow, UserImportDraftSettings, UserImportPreview } from "./model";
import type { UseUserImportWorkflowResult } from "./use-user-import-workflow";

export type UserImportSetupProps = {
  workflow: UseUserImportWorkflowResult;
  replacementMode: boolean;
  onRequestReplace: () => void;
  onCancelReplacement: () => void;
  onPreview: (preview: UserImportPreview) => void;
};

export function UserImportSetup({ workflow, replacementMode, onRequestReplace,
  onCancelReplacement, onPreview }: UserImportSetupProps): ReactElement {
  const timer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const pendingSettings = useRef<UserImportDraftSettings | null>(null);
  const activeDraftId = workflow.state.status === "draft" ? workflow.state.draft.id : null;

  useEffect(() => () => {
    if (timer.current !== null) clearTimeout(timer.current);
  }, []);

  useEffect(() => {
    pendingSettings.current = null;
    if (timer.current !== null) {
      clearTimeout(timer.current);
      timer.current = null;
    }
  }, [activeDraftId]);

  const saveLater = useCallback((settings: UserImportDraftSettings) => {
    pendingSettings.current = settings;
    if (timer.current !== null) clearTimeout(timer.current);
    timer.current = setTimeout(() => {
      timer.current = null;
      const latest = pendingSettings.current;
      pendingSettings.current = null;
      if (latest) void workflow.saveSettings(latest);
    }, 300);
  }, [workflow]);

  const flushPending = useCallback(async (): Promise<boolean> => {
    if (timer.current !== null) {
      clearTimeout(timer.current);
      timer.current = null;
    }
    const latest = pendingSettings.current;
    pendingSettings.current = null;
    if (latest && !(await workflow.saveSettings(latest))) return false;
    return workflow.flushSettings();
  }, [workflow]);

  async function upload(file: File, firstRow: FirstRow): Promise<void> {
    let inheritFrom: ImportInheritance | undefined;
    if (replacementMode && workflow.state.status === "draft") {
      inheritFrom = { kind: "draft", id: workflow.state.draft.id };
    } else if (replacementMode && workflow.state.status === "preview") {
      inheritFrom = { kind: "preview", id: workflow.state.preview.id };
    }
    if (await workflow.upload(file, firstRow, inheritFrom)) {
      if (replacementMode) onCancelReplacement();
    }
  }

  async function generate(): Promise<void> {
    if (!(await flushPending())) return;
    const preview = await workflow.generatePreview();
    if (preview) onPreview(preview);
  }

  if (workflow.state.status === "loading") {
    return <Stack direction="row" spacing={2} sx={{ alignItems: "center" }}><CircularProgress size={24} />
      <Typography>Loading import workflow…</Typography></Stack>;
  }
  if (workflow.state.status === "error") {
    return <Alert severity="error" action={<Button onClick={() => void workflow.reload()}>Try again</Button>}>
      We couldn’t load the import workflow. Your last safe view has not been changed.
    </Alert>;
  }

  if (replacementMode) {
    const replacement = workflow.state.status === "draft"
      ? { kind: "draft" as const, id: workflow.state.draft.id }
      : workflow.state.status === "preview"
        ? { kind: "preview" as const, id: workflow.state.preview.id }
        : undefined;
    return <ImportUploadStep busy={workflow.mutation === "uploading"} issues={workflow.uploadIssues}
      onCancel={onCancelReplacement} onUpload={upload} replacement={replacement} />;
  }

  if (workflow.state.status === "empty") {
    return <ImportUploadStep busy={workflow.mutation === "uploading"} issues={workflow.uploadIssues} onUpload={upload} />;
  }
  if (workflow.state.status === "draft") {
    return <ImportMapStep busy={workflow.mutation !== "idle"} draft={workflow.state.draft}
      onGenerate={generate} onReplaceCsv={onRequestReplace} onSave={saveLater} />;
  }
  return <Alert severity="info">The import preview is ready for review.</Alert>;
}

