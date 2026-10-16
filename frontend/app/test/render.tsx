import { CssBaseline, ThemeProvider } from "@mui/material";
import { render, type RenderResult } from "@testing-library/react";
import type { ReactElement } from "react";

import { appTheme } from "../theme";

export function renderWithTheme(ui: ReactElement): RenderResult {
  return render(
    <ThemeProvider theme={appTheme}>
      <CssBaseline />
      {ui}
    </ThemeProvider>,
  );
}
