import { CssBaseline, ThemeProvider } from "@mui/material";
import type { ReactNode } from "react";
import { Links, Meta, Outlet, Scripts, ScrollRestoration } from "react-router";

import type { Route } from "./+types/root";
import { AppShell } from "./components/app-shell";
import { RootError } from "./root-error";
import { appTheme } from "./theme";

export const meta: Route.MetaFunction = () => [
  { title: "Simple Org Chart" },
  {
    name: "description",
    content: "A practical home for people, reporting lines, and teams.",
  },
];

export function Layout({ children }: { children: ReactNode }) {
  return (
    <html lang="en">
      <head>
        <meta charSet="utf-8" />
        <meta name="viewport" content="width=device-width, initial-scale=1" />
        <Meta />
        <Links />
      </head>
      <body>
        {children}
        <ScrollRestoration />
        <Scripts />
      </body>
    </html>
  );
}

export default function App() {
  return (
    <ThemeProvider theme={appTheme}>
      <CssBaseline />
      <AppShell>
        <Outlet />
      </AppShell>
    </ThemeProvider>
  );
}

export function ErrorBoundary({ error }: Route.ErrorBoundaryProps) {
  return (
    <ThemeProvider theme={appTheme}>
      <CssBaseline />
      <AppShell>
        <RootError error={error} />
      </AppShell>
    </ThemeProvider>
  );
}
