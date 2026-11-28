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

// eslint-disable-next-line max-lines-per-function -- legacy complexity debt
export function UserImportSetup({
  workflow,
  replacementMode,
  onRequestReplace,
  onCancelReplacement,
  onPreview,
}: UserImportSetupProps): ReactElement {
  const timer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const pendingSettings = useRef<UserImportDraftSettings | null>(null);
  const activeDraftId = workflow.state.status === "draft" ? workflow.state.draft.id : null;

  useEffect(
    () => () => {
      if (timer.current !== null) clearTimeout(timer.current);
    },
    [],
  );

  useEffect(() => {
    pendingSettings.current = null;
    if (timer.current !== null) {
      clearTimeout(timer.current);
      timer.current = null;
    }
  }, [activeDraftId]);

  const saveLater = useCallback(
    (settings: UserImportDraftSettings) => {
      pendingSettings.current = settings;
      if (timer.current !== null) clearTimeout(timer.current);
      timer.current = setTimeout(() => {
        timer.current = null;
        const latest = pendingSettings.current;
        pendingSettings.current = null;
        if (latest)
          void workflow.saveSettings(latest).then((saved) => {
            if (!saved && pendingSettings.current === null) pendingSettings.current = latest;
          });
      }, 300);
    },
    [workflow],
  );

  const flushPending = useCallback(async (): Promise<boolean> => {
    if (timer.current !== null) {
      clearTimeout(timer.current);
      timer.current = null;
    }
    const latest = pendingSettings.current;
    pendingSettings.current = null;
    if (latest && !(await workflow.saveSettings(latest))) {
      if (pendingSettings.current === null) pendingSettings.current = latest;
      return false;
    }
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

  async function requestReplace(): Promise<void> {
    if (await flushPending()) onRequestReplace();
  }

  if (workflow.state.status === "loading") {
    return (
      <Stack direction="row" spacing={2} sx={{ alignItems: "center" }}>
        <CircularProgress size={24} />
        <Typography>Loading import workflow…</Typography>
      </Stack>
    );
  }
  if (workflow.state.status === "error") {
    return (
      <Alert
        severity="error"
        action={<Button onClick={() => void workflow.reload()}>Try again</Button>}
      >
        We couldn’t load the import workflow. Your last safe view has not been changed.
      </Alert>
    );
  }

  let content: ReactElement;
  if (replacementMode) {
    const replacement =
      workflow.state.status === "draft"
        ? { kind: "draft" as const, id: workflow.state.draft.id }
        : workflow.state.status === "preview"
          ? { kind: "preview" as const, id: workflow.state.preview.id }
          : undefined;
    content = (
      <ImportUploadStep
        busy={workflow.mutation === "uploading"}
        issues={workflow.uploadIssues}
        onCancel={onCancelReplacement}
        onUpload={upload}
        replacement={replacement}
      />
    );
  } else if (workflow.state.status === "empty") {
    content = (
      <ImportUploadStep
        busy={workflow.mutation === "uploading"}
        issues={workflow.uploadIssues}
        onUpload={upload}
      />
    );
  } else if (workflow.state.status === "draft") {
    content = (
      <ImportMapStep
        busy={workflow.mutation !== "idle" && workflow.mutation !== "saving"}
        draft={workflow.state.draft}
        focusErrorSummary={workflow.error === "mapping-rejected"}
        onGenerate={generate}
        onReplaceCsv={() => void requestReplace()}
        onSave={saveLater}
        reconciliationKey={workflow.reconciliationKey}
      />
    );
  } else {
    content = <Alert severity="info">The import preview is ready for review.</Alert>;
  }
  if (workflow.error !== "failure") return content;
  return (
    <Stack spacing={2}>
      <Alert
        severity="error"
        action={
          !replacementMode && workflow.state.status === "draft" ? (
            <Button
              onClick={() => void (pendingSettings.current ? flushPending() : workflow.reload())}
            >
              Try again
            </Button>
          ) : undefined
        }
      >
        The last action could not be completed.{" "}
        {replacementMode ? "Use Upload CSV to try the replacement again." : "Try again."}
      </Alert>
      {content}
    </Stack>
  );
}
