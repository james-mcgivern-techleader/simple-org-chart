import { screen, within } from "@testing-library/react";
import { describe, expect, it } from "vitest";

import { renderWithTheme } from "../../test/render";
import { ImportStepper } from "./import-stepper";

describe("ImportStepper", () => {
  it("describes conditional completed, current, and upcoming steps without navigation controls", () => {
    renderWithTheme(
      <ImportStepper confirmAvailable currentStep="teams" includeJobRoles includeTeams />,
    );

    const items = screen.getAllByRole("listitem");
    expect(items).toHaveLength(7);
    expect(items.filter((item) => item.getAttribute("aria-current") === "step")).toHaveLength(1);
    expect(items.map((item) => item.textContent)).toEqual([
      "UploadCompleted",
      "MapCompleted",
      "TeamsCurrent",
      "Job rolesUpcoming",
      "UsersUpcoming",
      "ConfirmUpcoming",
      "SummaryUpcoming",
    ]);
    expect(screen.queryByRole("link")).not.toBeInTheDocument();
    expect(screen.queryByRole("button")).not.toBeInTheDocument();
  });

  it("omits empty catalogue steps and names unavailable completion steps", () => {
    renderWithTheme(
      <ImportStepper
        confirmAvailable={false}
        currentStep="users"
        includeJobRoles={false}
        includeTeams={false}
      />,
    );

    const progress = screen.getByRole("navigation", { name: "Import progress" });
    expect(within(progress).queryByText("Teams")).not.toBeInTheDocument();
    expect(within(progress).queryByText("Job roles")).not.toBeInTheDocument();
    expect(within(progress).getByText("Users").closest("li")).toHaveAttribute(
      "aria-current",
      "step",
    );
    expect(within(progress).getByText("Confirm").closest("li")).toHaveTextContent("Unavailable");
    expect(within(progress).getByText("Summary").closest("li")).toHaveTextContent("Upcoming");
  });

  it("marks a confirmed Summary current even though Confirm is no longer available", () => {
    renderWithTheme(
      <ImportStepper confirmAvailable={false} currentStep="summary" includeJobRoles includeTeams />,
    );

    expect(screen.getByText("Summary").closest("li")).toHaveAttribute("aria-current", "step");
    expect(screen.getByText("Summary").closest("li")).toHaveTextContent("Current");
  });
});
