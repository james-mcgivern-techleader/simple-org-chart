import { Box, Button, FormControl, FormControlLabel, FormLabel, Paper, Radio, RadioGroup, Stack, Typography } from "@mui/material";
import { useState, type KeyboardEvent, type ReactElement } from "react";

import type { OrganisationImportDraft, TeamColourDecision, TeamColourResolution } from "./model";

export type TeamColourResolutionStepProps = {
  busy: boolean;
  draft: OrganisationImportDraft;
  onContinue: (decisions: TeamColourDecision[]) => void | Promise<unknown>;
};

function matches(conflict: OrganisationImportDraft["teamColourConflicts"][number], decision: TeamColourDecision): boolean {
  return conflict.teamName === decision.teamName && conflict.currentColour === decision.currentColour
    && conflict.importedColour === decision.importedColour;
}

function savedDecisions(draft: OrganisationImportDraft): Map<number, TeamColourResolution> {
  return new Map(draft.teamColourConflicts.flatMap((conflict, index) => {
    const decision = draft.teamColourDecisions.find((candidate) => matches(conflict, candidate));
    return decision === undefined ? [] : [[index, decision.resolution] as const];
  }));
}

function ColourChoice({ action, colour, swatchId }: { action: string; colour: string; swatchId: string }): ReactElement {
  return <Stack direction="row" spacing={0.75} sx={{ alignItems: "center" }}>
    <Typography component="span">{action} {colour}</Typography>
    <Box aria-hidden data-testid={swatchId} sx={{ backgroundColor: colour, border: "1px solid", borderColor: "divider",
      borderRadius: 0.5, height: "1em", width: "1em" }} />
  </Stack>;
}

export function TeamColourResolutionStep({ busy, draft, onContinue }: TeamColourResolutionStepProps): ReactElement {
  const [decisions, setDecisions] = useState(() => savedDecisions(draft));

  function choose(index: number, resolution: TeamColourResolution): void {
    setDecisions((current) => new Map(current).set(index, resolution));
  }

  function keyboardChoice(event: KeyboardEvent<HTMLInputElement>, index: number): void {
    if (event.key === "ArrowUp" || event.key === "ArrowLeft") {
      event.preventDefault();
      choose(index, "KEEP_CURRENT");
    }
    if (event.key === "ArrowDown" || event.key === "ArrowRight") {
      event.preventDefault();
      choose(index, "USE_IMPORTED");
    }
  }

  const complete = decisions.size === draft.teamColourConflicts.length;
  const resolved = draft.teamColourConflicts.flatMap((conflict, index) => {
    const resolution = decisions.get(index);
    return resolution === undefined ? [] : [{ ...conflict, resolution }];
  });

  return <Paper elevation={0} sx={{ border: "1px solid", borderColor: "divider", p: { xs: 2.5, sm: 4 } }}>
    <Stack spacing={3}>
      <Box>
        <Typography component="h2" variant="h5">Resolve team colours</Typography>
        <Typography color="text.secondary" sx={{ mt: 0.75 }}>
          Choose which colour to keep for every matching team. No colour is selected until you choose it.
        </Typography>
      </Box>
      <Stack direction={{ xs: "column", sm: "row" }} spacing={1.25}>
        <Button disabled={busy} onClick={() => setDecisions(new Map(draft.teamColourConflicts.map((_, index) => [index, "KEEP_CURRENT"]))) }>
          Keep all current
        </Button>
        <Button disabled={busy} onClick={() => setDecisions(new Map(draft.teamColourConflicts.map((_, index) => [index, "USE_IMPORTED"]))) }>
          Use all imported
        </Button>
      </Stack>
      {draft.teamColourConflicts.map((conflict, index) => <FormControl component="fieldset" key={`${conflict.teamName}:${conflict.currentColour}:${conflict.importedColour}`}>
        <FormLabel component="legend">{conflict.teamName} colour decision</FormLabel>
        <RadioGroup aria-label={`${conflict.teamName} colour choices`} onChange={(event) => choose(index, event.target.value as TeamColourResolution)} value={decisions.get(index) ?? ""}>
          <FormControlLabel control={<Radio slotProps={{ input: { onKeyDown: (event) => keyboardChoice(event, index) } }} />}
            label={<ColourChoice action="Keep current" colour={conflict.currentColour} swatchId={`colour-swatch-${conflict.teamName}-current`} />}
            value="KEEP_CURRENT" />
          <FormControlLabel control={<Radio slotProps={{ input: { onKeyDown: (event) => keyboardChoice(event, index) } }} />}
            label={<ColourChoice action="Use imported" colour={conflict.importedColour} swatchId={`colour-swatch-${conflict.teamName}-imported`} />}
            value="USE_IMPORTED" />
        </RadioGroup>
      </FormControl>)}
      <Button disabled={busy || !complete} onClick={() => void onContinue(resolved)} variant="contained">
        {busy ? "Saving choices…" : "Review import"}
      </Button>
    </Stack>
  </Paper>;
}
