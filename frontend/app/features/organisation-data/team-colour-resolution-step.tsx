import {
  Box,
  Button,
  FormControl,
  FormControlLabel,
  FormLabel,
  Paper,
  Radio,
  RadioGroup,
  Stack,
  Typography,
} from "@mui/material";
import { useRef, useState, type KeyboardEvent, type ReactElement } from "react";

import type {
  OrganisationExistingEmailStrategy,
  OrganisationImportDraft,
  TeamColourDecision,
  TeamColourResolution,
} from "./model";

export type TeamColourResolutionStepProps = {
  busy: boolean;
  draft: OrganisationImportDraft;
  onContinue: (
    decisions: TeamColourDecision[],
    strategy: OrganisationExistingEmailStrategy,
  ) => void | Promise<unknown>;
};

function matches(
  conflict: OrganisationImportDraft["teamColourConflicts"][number],
  decision: TeamColourDecision,
): boolean {
  return (
    conflict.teamName === decision.teamName &&
    conflict.currentColour === decision.currentColour &&
    conflict.importedColour === decision.importedColour
  );
}

function savedDecisions(draft: OrganisationImportDraft): Map<number, TeamColourResolution> {
  return new Map(
    draft.teamColourConflicts.flatMap((conflict, index) => {
      const decision = draft.teamColourDecisions.find((candidate) => matches(conflict, candidate));
      return decision === undefined ? [] : [[index, decision.resolution] as const];
    }),
  );
}

function ColourChoice({
  action,
  colour,
  swatchId,
}: {
  action: string;
  colour: string;
  swatchId: string;
}): ReactElement {
  return (
    <Stack direction="row" spacing={0.75} sx={{ alignItems: "center" }}>
      <Typography component="span">
        {action} {colour}
      </Typography>
      <Box
        aria-hidden
        data-testid={swatchId}
        sx={{
          backgroundColor: colour,
          border: "1px solid",
          borderColor: "divider",
          borderRadius: 0.5,
          height: "1em",
          width: "1em",
        }}
      />
    </Stack>
  );
}

// eslint-disable-next-line max-lines-per-function -- legacy complexity debt
export function TeamColourResolutionStep({
  busy,
  draft,
  onContinue,
}: TeamColourResolutionStepProps): ReactElement {
  const [strategy, setStrategy] = useState(draft.existingEmailStrategy);
  const [decisions, setDecisions] = useState(() => savedDecisions(draft));
  const radios = useRef(new Map<string, HTMLInputElement>());

  function choose(index: number, resolution: TeamColourResolution): void {
    if (busy) return;
    setDecisions((current) => new Map(current).set(index, resolution));
  }

  function keyboardChoice(
    event: KeyboardEvent<HTMLInputElement>,
    index: number,
    choice: 0 | 1,
  ): void {
    if (busy || !["ArrowUp", "ArrowLeft", "ArrowDown", "ArrowRight"].includes(event.key)) return;
    event.preventDefault();
    const next =
      event.key === "ArrowUp" || event.key === "ArrowLeft"
        ? choice === 0
          ? 1
          : 0
        : choice === 1
          ? 0
          : 1;
    choose(index, next === 0 ? "KEEP_CURRENT" : "USE_IMPORTED");
    radios.current.get(`${index}:${next}`)?.focus();
  }

  const complete = decisions.size === draft.teamColourConflicts.length;
  const resolved = draft.teamColourConflicts.flatMap((conflict, index) => {
    const resolution = decisions.get(index);
    return resolution === undefined ? [] : [{ ...conflict, resolution }];
  });

  return (
    <Paper
      elevation={0}
      sx={{ border: "1px solid", borderColor: "divider", p: { xs: 2.5, sm: 4 } }}
    >
      <Stack spacing={3}>
        <Box>
          <Typography component="h2" variant="h5">
            {draft.teamColourConflicts.length > 0 ? "Resolve team colours" : "Change people policy"}
          </Typography>
          {draft.teamColourConflicts.length > 0 && (
            <Typography color="text.secondary" sx={{ mt: 0.75 }}>
              Choose which colour to keep for every matching team. No colour is selected until you
              choose it.
            </Typography>
          )}
        </Box>
        <FormControl disabled={busy}>
          <FormLabel id="draft-existing-email-strategy-label">
            When an imported email already exists
          </FormLabel>
          <RadioGroup
            aria-labelledby="draft-existing-email-strategy-label"
            value={strategy}
            onChange={(event) =>
              setStrategy(event.target.value as OrganisationExistingEmailStrategy)
            }
          >
            <FormControlLabel control={<Radio />} label="Error on existing emails" value="ERROR" />
            <FormControlLabel
              control={<Radio />}
              label="Skip existing person fields"
              value="SKIP"
            />
            <FormControlLabel
              control={<Radio />}
              label="Replace existing person fields"
              value="REPLACE"
            />
          </RadioGroup>
        </FormControl>
        <Typography color="text.secondary">
          Error blocks matching person emails. Skip and Replace affect person fields only: full
          name, supplier and administrator access. Position structure and occupancy follow the
          position declarations under every policy.
        </Typography>
        {draft.teamColourConflicts.length > 0 && (
          <Stack direction={{ xs: "column", sm: "row" }} spacing={1.25}>
            <Button
              disabled={busy}
              onClick={() =>
                setDecisions(
                  new Map(draft.teamColourConflicts.map((_, index) => [index, "KEEP_CURRENT"])),
                )
              }
            >
              Keep all current
            </Button>
            <Button
              disabled={busy}
              onClick={() =>
                setDecisions(
                  new Map(draft.teamColourConflicts.map((_, index) => [index, "USE_IMPORTED"])),
                )
              }
            >
              Use all imported
            </Button>
          </Stack>
        )}
        {draft.teamColourConflicts.map((conflict, index) => (
          <FormControl
            component="fieldset"
            disabled={busy}
            key={`${conflict.teamName}:${conflict.currentColour}:${conflict.importedColour}`}
          >
            <FormLabel component="legend">{conflict.teamName} colour decision</FormLabel>
            <RadioGroup
              aria-label={`${conflict.teamName} colour choices`}
              onChange={(event) => choose(index, event.target.value as TeamColourResolution)}
              value={decisions.get(index) ?? ""}
            >
              <FormControlLabel
                control={
                  <Radio
                    slotProps={{
                      input: {
                        onKeyDown: (event) => keyboardChoice(event, index, 0),
                        ref: (node) => {
                          if (node) radios.current.set(`${index}:0`, node);
                          else radios.current.delete(`${index}:0`);
                        },
                      },
                    }}
                  />
                }
                label={
                  <ColourChoice
                    action="Keep current"
                    colour={conflict.currentColour}
                    swatchId={`colour-swatch-${conflict.teamName}-current`}
                  />
                }
                value="KEEP_CURRENT"
              />
              <FormControlLabel
                control={
                  <Radio
                    slotProps={{
                      input: {
                        onKeyDown: (event) => keyboardChoice(event, index, 1),
                        ref: (node) => {
                          if (node) radios.current.set(`${index}:1`, node);
                          else radios.current.delete(`${index}:1`);
                        },
                      },
                    }}
                  />
                }
                label={
                  <ColourChoice
                    action="Use imported"
                    colour={conflict.importedColour}
                    swatchId={`colour-swatch-${conflict.teamName}-imported`}
                  />
                }
                value="USE_IMPORTED"
              />
            </RadioGroup>
          </FormControl>
        ))}
        <Button
          disabled={busy || !complete}
          onClick={() => void onContinue(resolved, strategy)}
          variant="contained"
        >
          {busy ? "Saving choices…" : "Review import"}
        </Button>
      </Stack>
    </Paper>
  );
}
