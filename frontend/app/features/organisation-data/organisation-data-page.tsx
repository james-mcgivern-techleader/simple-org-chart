import { Alert, Box, Button, CircularProgress, Paper, Stack, Typography } from "@mui/material";
import { useCallback, useEffect, useRef, useState, type ReactElement } from "react";

import { useSession } from "../../auth/session-context";
import { PageHeader } from "../../components/page-header";
import { exportOrganisation } from "./api";
import { OrganisationImportStepper } from "./organisation-import-stepper";
import { OrganisationImportUpload } from "./organisation-import-upload";
import { TeamColourResolutionStep } from "./team-colour-resolution-step";
import { useOrganisationImportWorkflow } from "./use-organisation-import-workflow";

function EntrySections({ exporting, exportError, importBusy, onExport, onChooseFile }: { exporting: boolean; exportError: boolean; importBusy: boolean;
  onExport: () => void; onChooseFile: () => void }): ReactElement {
  return <Stack spacing={2.5}>
    <Paper component="section" elevation={0} sx={{ border: "1px solid", borderColor: "divider", p: { xs: 2.5, sm: 4 } }}>
      <Stack spacing={1.5}>
        <Typography component="h2" variant="h5">Download organisation JSON</Typography>
        <Typography color="text.secondary">Download teams, job roles, and people as a portable JSON document. Login identities are excluded, so people may need relinking after import.</Typography>
        <Box><Button disabled={exporting} onClick={onExport} variant="outlined">{exporting ? "Exporting…" : "Export JSON"}</Button></Box>
        {exportError && <Alert severity="error">We couldn’t export organisation data. Try again.</Alert>}
      </Stack>
    </Paper>
    <Paper component="section" elevation={0} sx={{ border: "1px solid", borderColor: "divider", p: { xs: 2.5, sm: 4 } }}>
      <Stack spacing={1.5}>
        <Typography component="h2" variant="h5">Import organisation JSON</Typography>
        <Typography color="text.secondary">Import merges organisation data without deleting omitted records.</Typography>
        <Box><Button disabled={importBusy} onClick={onChooseFile} variant="contained">Choose JSON file</Button></Box>
      </Stack>
    </Paper>
  </Stack>;
}

function GenerationFailure({ onReload, onRetry }: { onReload: () => void; onRetry: () => void }): ReactElement {
  return <Alert severity="error" action={<Stack direction="row" spacing={1}><Button onClick={onRetry}>Retry review</Button>
    <Button onClick={onReload}>Reload draft</Button></Stack>}>
    We couldn’t prepare the import review. Retry with the current draft or reload it.
  </Alert>;
}

export function OrganisationDataPage(): ReactElement {
  const { request } = useSession();
  const workflow = useOrganisationImportWorkflow();
  const [exporting, setExporting] = useState(false);
  const [exportError, setExportError] = useState(false);
  const [replacementMode, setReplacementMode] = useState(false);
  const generationAttempted = useRef<string | null>(null);
  const [generation, setGeneration] = useState<{ draftId: string; status: "generating" | "failed" } | null>(null);
  const draft = workflow.state.status === "draft" ? workflow.state.draft : null;
  const hasExistingWorkflow = workflow.state.status === "draft" || workflow.state.status === "preview";
  const workflowIdentity = workflow.state.status === "draft" ? `draft:${workflow.state.draft.id}:${workflow.state.draft.etag}`
    : workflow.state.status === "preview" ? `preview:${workflow.state.preview.id}:${workflow.state.preview.etag}`
      : workflow.state.status;
  const generatePreview = useCallback(async (draftId: string): Promise<void> => {
    generationAttempted.current = draftId;
    setGeneration({ draftId, status: "generating" });
    if (await workflow.generatePreview() === null) setGeneration({ draftId, status: "failed" });
  }, [workflow]);

  useEffect(() => {
    if (draft === null || !draft.resolutionsComplete || generationAttempted.current === draft.id) return;
    void generatePreview(draft.id);
  }, [draft, generatePreview]);

  async function download(): Promise<void> {
    if (exporting) return;
    setExporting(true);
    setExportError(false);
    const result = await exportOrganisation(request);
    if (result.status !== "success") {
      setExportError(true);
      setExporting(false);
      return;
    }
    const url = URL.createObjectURL(result.blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = result.filename;
    document.body.append(link);
    link.click();
    link.remove();
    URL.revokeObjectURL(url);
    setExporting(false);
  }

  async function upload(file: File, strategy: "ERROR" | "SKIP" | "REPLACE"): Promise<void> {
    if (await workflow.upload(file, strategy)) setReplacementMode(false);
  }

  async function continueWithColours(decisions: Parameters<typeof workflow.saveResolutions>[1]): Promise<void> {
    if (await workflow.saveResolutions(draft?.existingEmailStrategy ?? "ERROR", decisions)) {
      await generatePreview(draft?.id ?? "");
    }
  }

  let importContent: ReactElement;
  if (workflow.state.status === "loading") {
    importContent = <Stack direction="row" spacing={2} sx={{ alignItems: "center" }}><CircularProgress size={24} />
      <Typography>Loading organisation import workflow…</Typography></Stack>;
  } else if (workflow.state.status === "error") {
    importContent = <Alert severity="error" action={<Button onClick={() => void workflow.reload()}>Try again</Button>}>
      We couldn’t load the organisation import workflow. Your last safe view has not been changed.
    </Alert>;
  } else if (replacementMode || workflow.state.status === "empty") {
    importContent = <>
      <OrganisationImportStepper currentStep="upload" />
      <OrganisationImportUpload busy={workflow.mutation !== "idle"} issues={workflow.uploadIssues}
        onCancelReplacement={replacementMode ? () => setReplacementMode(false) : undefined}
        onUpload={upload} key={workflowIdentity} replacement={replacementMode} />
    </>;
  } else if (draft !== null && !draft.resolutionsComplete) {
    importContent = <>
      <OrganisationImportStepper currentStep="colours" />
      {workflow.error === "failure" && <Alert severity="error" action={<Button onClick={() => void workflow.reload()}>
        Reload draft
      </Button>}>
        The colour choices could not be saved because this draft may have changed. Reload the draft and choose again.
      </Alert>}
      {generation?.draftId === draft.id && generation.status === "failed" && <GenerationFailure
        onReload={() => void workflow.reload()} onRetry={() => void generatePreview(draft.id)} />}
      <TeamColourResolutionStep busy={workflow.mutation !== "idle"} draft={draft} key={`${draft.id}:${draft.etag}`}
        onContinue={continueWithColours} />
    </>;
  } else if (draft !== null) {
    importContent = generation?.draftId === draft.id && generation.status === "failed"
      ? <GenerationFailure onReload={() => void workflow.reload()} onRetry={() => void generatePreview(draft.id)} />
      : <Stack direction="row" spacing={2} sx={{ alignItems: "center" }}><CircularProgress size={24} />
        <Typography>Preparing import review…</Typography></Stack>;
  } else {
    importContent = <Alert severity="info">The import preview is ready for review.</Alert>;
  }

  return <Stack spacing={3.5}>
    <PageHeader backLabel="Back to home" backTo="/" description="Export portable organisation data or safely prepare a non-destructive JSON merge." title="Organisation data" />
    <EntrySections exporting={exporting} exportError={exportError} importBusy={workflow.mutation !== "idle"}
      onChooseFile={() => setReplacementMode(hasExistingWorkflow)} onExport={() => void download()} />
    <Box aria-label="Current organisation import step" aria-live="polite" component="section">
      <Stack spacing={3}>{importContent}</Stack>
    </Box>
  </Stack>;
}
