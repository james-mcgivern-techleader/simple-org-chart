import { FormControlLabel, Switch, Typography } from "@mui/material";
import type { ReactElement } from "react";

import type { OwnerProfileDefinition } from "../../api/generated/types.gen";

export function ProfileVisibilityControl({
  definition,
  disabled = false,
  hidden,
  onHiddenChange,
  populated,
}: {
  definition: OwnerProfileDefinition;
  disabled?: boolean;
  hidden: boolean;
  onHiddenChange: (hidden: boolean) => void;
  populated: boolean;
}): ReactElement | null {
  if (!populated) return null;
  if (!definition.userHideable) {
    return (
      <Typography
        aria-label={`${definition.label}: Always visible`}
        color="text.secondary"
        sx={{ fontWeight: 600 }}
        variant="body2"
      >
        Always visible
      </Typography>
    );
  }
  return (
    <FormControlLabel
      control={
        <Switch
          checked={hidden}
          disabled={disabled}
          onChange={(event) => onHiddenChange(event.target.checked)}
        />
      }
      label={`Hide ${definition.label} from employee directory`}
    />
  );
}
