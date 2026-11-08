import { CssBaseline, ThemeProvider } from "@mui/material";
import type { ReactNode } from "react";
import { Links, Meta, Outlet, Scripts, ScrollRestoration } from "react-router";

import type { Route } from "./+types/root";
import { AuthBoundary } from "./auth/auth-boundary";
import { SessionProvider } from "./auth/session-context";
import { getApplicationConfig } from "./application-config";
import { RootError } from "./root-error";
import { appTheme } from "./theme";

export const meta: Route.MetaFunction = () => [
  { title: getApplicationConfig().branding.title },
  {
    name: "description",
    content: "A practical home for people, reporting lines, and teams.",
  },
];

export function Layout({ children }: { children: ReactNode }) {
  const { branding } = getApplicationConfig();

  return (
    <html lang="en">
      <head>
        <meta charSet="utf-8" />
        <meta name="viewport" content="width=device-width, initial-scale=1" />
        <Meta />
        <Links />
        <link href={branding.faviconUrl} rel="icon" />
        <script src="/app-config.js" />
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
      <SessionProvider>
        <AuthBoundary>
          <Outlet />
        </AuthBoundary>
      </SessionProvider>
    </ThemeProvider>
  );
}

export function ErrorBoundary({ error }: Route.ErrorBoundaryProps) {
  return (
    <ThemeProvider theme={appTheme}>
      <CssBaseline />
      <SessionProvider>
        <AuthBoundary>
          <RootError error={error} />
        </AuthBoundary>
      </SessionProvider>
    </ThemeProvider>
  );
}
