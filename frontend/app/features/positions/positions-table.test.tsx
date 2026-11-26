import { fireEvent, screen, within } from "@testing-library/react";
import { expect, it, vi } from "vitest";
import { renderWithTheme } from "../../test/render";
import { PositionsTable } from "./positions-table";
import { options } from "./test-support";
it("shows explicit vacancies, manager labels, team and occupant identity with targeted actions", () => {
  const edit = vi.fn();
  const fill = vi.fn();
  renderWithTheme(
    <PositionsTable
      positions={options}
      onEdit={edit}
      onFill={fill}
      onDelete={vi.fn()}
    />,
  );
  const rows = within(screen.getByRole("table", { name: "Positions" }))
    .getAllByRole("row")
    .slice(1);
  expect(rows[0]).toHaveTextContent("Director");
  expect(rows[0]).toHaveTextContent("No team");
  expect(rows[0]).toHaveTextContent("Vacant");
  expect(rows[1]).toHaveTextContent("Vacant — Director");
  expect(rows[1]).toHaveTextContent("Platform");
  expect(rows[1]).toHaveTextContent("Ada Lovelace");
  expect(rows[1]).toHaveTextContent("ada@example.com");
  expect(within(rows[1]).queryByRole("button", { name: /Fill/ })).toBeNull();
  fireEvent.click(screen.getByRole("button", { name: "Edit Engineer" }));
  expect(edit).toHaveBeenCalledWith(options[1]);
  fireEvent.click(screen.getByRole("button", { name: "Fill Director" }));
  expect(fill).toHaveBeenCalledWith(options[0]);
});
