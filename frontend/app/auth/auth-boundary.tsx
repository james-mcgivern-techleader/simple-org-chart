import { Box, CircularProgress } from "@mui/material";
import type { ReactElement, ReactNode } from "react";

import { AppShell } from "../components/app-shell";
import { FirstLoginProfile } from "../features/profile/first-login-profile";
import { SetupHoldingPage } from "../features/setup/setup-holding-page";
import { SetupWizard } from "../features/setup/setup-wizard";
import { AccessDenied } from "./access-denied";
import { LoginPage } from "./login-page";
import { useSession } from "./session-context";

function loginFailed(): boolean {
  return (
    typeof window !== "undefined" && new URLSearchParams(window.location.search).has("loginError")
  );
}

export function AuthBoundary({ children }: { children: ReactNode }): ReactElement {
  const { status, session, csrf, dismissAccessDenied } = useSession();

  if (status === "loading") {
    return (
      <Box sx={{ display: "grid", minHeight: "60vh", placeItems: "center" }}>
        <CircularProgress aria-label="Loading session" />
      </Box>
    );
  }
  if (!session.authenticated) {
    return <LoginPage loginError={loginFailed()} unavailable={status === "error"} />;
  }
  const gatedContent =
    session.setup?.access === "WAITING" ? (
      <SetupHoldingPage />
    ) : session.setup?.access === "OWNER" && session.setup.step !== "COMPLETE" ? (
      <SetupWizard setup={session.setup} />
    ) : !session.profileComplete ? (
      <FirstLoginProfile />
    ) : (
      children
    );
  return (
    <AppShell csrf={csrf} user={session.user}>
      {status === "access-denied" && <AccessDenied onDismiss={dismissAccessDenied} />}
      {gatedContent}
    </AppShell>
  );
}
