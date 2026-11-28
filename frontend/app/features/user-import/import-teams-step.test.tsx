import { screen, within } from "@testing-library/react";
import { describe, expect, it } from "vitest";

import { renderWithTheme } from "../../test/render";
import { ImportTeamsStep } from "./import-teams-step";

describe("ImportTeamsStep", () => {
  it("renders new teams in server order with the disclosed white default", () => {
    renderWithTheme(
      <ImportTeamsStep
        overallValid
        teams={[
          { name: "Platform", colour: "#ffffff", referencedRowCount: 2 },
          { name: "Operations", colour: "#ffffff", referencedRowCount: 1 },
        ]}
      />,
    );

    expect(screen.getByRole("heading", { name: "Review new teams" })).toBeInTheDocument();
    const rows = within(screen.getByRole("table", { name: "New teams" }))
      .getAllByRole("row")
      .slice(1);
    expect(within(rows[0]).getByText("Platform")).toBeInTheDocument();
    expect(within(rows[1]).getByText("Operations")).toBeInTheDocument();
    expect(screen.getAllByText("White (#ffffff)")).toHaveLength(2);
    expect(screen.getAllByRole("img", { name: "White default colour" })).toHaveLength(2);
    expect(
      screen.getByText(
        "New teams start white. You can change their colours later in Manage teams.",
      ),
    ).toBeInTheDocument();
    expect(screen.getByText("2 rows will reference this team.")).toBeInTheDocument();
    expect(screen.getByText("1 row will reference this team.")).toBeInTheDocument();
  });

  it("uses conditional count wording for an invalid preview", () => {
    renderWithTheme(
      <ImportTeamsStep
        overallValid={false}
        teams={[{ name: "Platform", colour: "#ffffff", referencedRowCount: 2 }]}
      />,
    );

    expect(screen.getByText("2 rows would reference this team.")).toBeInTheDocument();
  });

  it("is read-only", () => {
    renderWithTheme(
      <ImportTeamsStep
        overallValid
        teams={[{ name: "Platform", colour: "#ffffff", referencedRowCount: 2 }]}
      />,
    );

    expect(screen.queryByRole("button")).not.toBeInTheDocument();
    expect(screen.queryByRole("textbox")).not.toBeInTheDocument();
    expect(screen.queryByRole("checkbox")).not.toBeInTheDocument();
  });
});
