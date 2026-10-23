import { fireEvent, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import { TeamPicker } from "./team-picker";

const teams = [
  { id: "team-1", name: "Analytics" },
  { id: "team-2", name: "Platform" },
];

describe("TeamPicker", () => {
  it("renders the controlled team and reports selection changes", () => {
    const onTeamIdChange = vi.fn();
    renderWithTheme(
      <TeamPicker
        disabled={false}
        onTeamIdChange={onTeamIdChange}
        teamId="team-2"
        teamsState={{ status: "loaded", teams }}
      />,
    );

    expect(screen.getByRole("combobox", { name: "Team" })).toHaveValue("Platform");
    fireEvent.click(screen.getByRole("button", { name: "Clear team" }));
    expect(onTeamIdChange).toHaveBeenCalledWith(null);
  });

  it("preserves an unresolved non-null team until the user explicitly clears it", () => {
    const onTeamIdChange = vi.fn();
    renderWithTheme(
      <TeamPicker
        disabled={false}
        onTeamIdChange={onTeamIdChange}
        teamId="missing-team"
        teamsState={{ status: "loaded", teams }}
      />,
    );

    expect(screen.getByRole("alert")).toHaveTextContent(
      "We couldn’t resolve this team. The existing team will be kept unless you clear it.",
    );
    expect(onTeamIdChange).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Clear team" }));
    expect(onTeamIdChange).toHaveBeenCalledWith(null);
  });

  it("disables selection and shows safe copy after a load failure", () => {
    renderWithTheme(
      <TeamPicker
        disabled={false}
        onTeamIdChange={vi.fn()}
        teamId={null}
        teamsState={{ status: "error" }}
      />,
    );

    expect(screen.getByRole("combobox", { name: "Team" })).toBeDisabled();
    expect(screen.getByRole("alert")).toHaveTextContent(
      "We couldn’t load teams. Please try again.",
    );
  });

  it("shows loading state without treating an unresolved team as an error", () => {
    renderWithTheme(
      <TeamPicker
        disabled={false}
        onTeamIdChange={vi.fn()}
        teamId="team-2"
        teamsState={{ status: "loading" }}
      />,
    );

    expect(screen.getByRole("combobox", { name: "Team" })).toHaveValue("");
    expect(screen.queryByRole("alert")).toBeNull();
  });
});
