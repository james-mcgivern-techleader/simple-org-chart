import { screen, within } from "@testing-library/react";
import { describe, expect, it } from "vitest";

import { renderWithTheme } from "../../test/render";
import { ImportJobRolesStep } from "./import-job-roles-step";

describe("ImportJobRolesStep", () => {
  it("renders new job roles in server order with referenced-row counts", () => {
    renderWithTheme(
      <ImportJobRolesStep
        jobRoles={[
          { name: "Engineer", referencedRowCount: 3 },
          { name: "Product manager", referencedRowCount: 1 },
        ]}
        overallValid
      />,
    );

    expect(screen.getByRole("heading", { name: "Review new job roles" })).toBeInTheDocument();
    const rows = within(screen.getByRole("table", { name: "New job roles" }))
      .getAllByRole("row")
      .slice(1);
    expect(within(rows[0]).getByText("Engineer")).toBeInTheDocument();
    expect(within(rows[1]).getByText("Product manager")).toBeInTheDocument();
    expect(screen.getByText("3 rows will reference this job role.")).toBeInTheDocument();
    expect(screen.getByText("1 row will reference this job role.")).toBeInTheDocument();
  });

  it("uses conditional count wording for an invalid preview", () => {
    renderWithTheme(
      <ImportJobRolesStep
        jobRoles={[{ name: "Engineer", referencedRowCount: 3 }]}
        overallValid={false}
      />,
    );

    expect(screen.getByText("3 rows would reference this job role.")).toBeInTheDocument();
  });

  it("is read-only", () => {
    renderWithTheme(
      <ImportJobRolesStep jobRoles={[{ name: "Engineer", referencedRowCount: 3 }]} overallValid />,
    );

    expect(screen.queryByRole("button")).not.toBeInTheDocument();
    expect(screen.queryByRole("textbox")).not.toBeInTheDocument();
    expect(screen.queryByRole("checkbox")).not.toBeInTheDocument();
  });
});
