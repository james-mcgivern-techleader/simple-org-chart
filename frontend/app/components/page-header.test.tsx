import { Button } from "@mui/material";
import { screen } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { describe, expect, it } from "vitest";

import { renderWithTheme } from "../test/render";
import { PageHeader } from "./page-header";

describe("PageHeader", () => {
  it("renders the page title, description, home link, and primary action semantically", () => {
    renderWithTheme(
      <MemoryRouter>
        <PageHeader
          title="Manage teams"
          description="View and update the teams in the organisation."
          primaryAction={<Button>Create team</Button>}
        />
      </MemoryRouter>,
    );

    expect(screen.getByRole("heading", { level: 1, name: "Manage teams" })).toBeInTheDocument();
    expect(screen.getByText("View and update the teams in the organisation.")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Back to home" })).toHaveAttribute("href", "/");
    expect(screen.getByRole("button", { name: "Create team" })).toBeInTheDocument();
  });

  it("does not require a primary action", () => {
    renderWithTheme(
      <MemoryRouter>
        <PageHeader title="Read only" description="There is no action for this page." />
      </MemoryRouter>,
    );

    expect(screen.getByRole("heading", { level: 1, name: "Read only" })).toBeInTheDocument();
    expect(screen.queryByRole("button")).toBeNull();
  });
});
