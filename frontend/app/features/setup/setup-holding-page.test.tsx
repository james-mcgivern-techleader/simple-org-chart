import { fireEvent, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import { SetupHoldingPage } from "./setup-holding-page";

const refresh = vi.fn();
let status = "ready";

vi.mock("../../auth/session-context", () => ({
  useSession: () => ({ refresh, status }),
}));

function deferred(): { promise: Promise<void>; resolve: () => void } {
  let resolve!: () => void;
  const promise = new Promise<void>((next) => {
    resolve = next;
  });
  return { promise, resolve };
}

describe("SetupHoldingPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    status = "ready";
  });

  it("shows only the safe holding message", () => {
    renderWithTheme(<SetupHoldingPage />);

    expect(
      screen.getByText("This application is being configured. Please speak to your administrator."),
    ).toBeInTheDocument();
    expect(screen.queryByText(/job role|team|profile|owner/i)).toBeNull();
  });

  it("allows one status refresh at a time", async () => {
    const pending = deferred();
    refresh.mockReturnValue(pending.promise);
    renderWithTheme(<SetupHoldingPage />);

    fireEvent.click(screen.getByRole("button", { name: "Check again" }));
    const checking = screen.getByRole("button", { name: "Checking…" });
    expect(checking).toBeDisabled();
    fireEvent.click(checking);
    expect(refresh).toHaveBeenCalledOnce();

    pending.resolve();
    await waitFor(() => expect(screen.getByRole("button", { name: "Check again" })).toBeEnabled());
  });

  it("remains usable after a refresh error", () => {
    status = "error";
    renderWithTheme(<SetupHoldingPage />);

    expect(screen.getByRole("alert")).toHaveTextContent("We couldn’t check the setup status");
    expect(screen.getByRole("button", { name: "Check again" })).toBeEnabled();
  });
});
