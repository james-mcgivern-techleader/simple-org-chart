import { fireEvent, screen, within } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import type { AdminPositionOption } from "../positions/model";
import type { User } from "./model";
import { UsersTable } from "./users-table";

const user: User = {
  id: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
  fullName: "Ada Lovelace",
  email: "ada@example.com",
  positionId: "018f09e0-7c21-7a12-9c4e-1f41d80e147c",
  supplierName: null,
  roles: ["USER"],
};
const managerId = "018f09e0-7c21-7a12-9c4e-1f41d80e147d";
const positions: AdminPositionOption[] = [
  {
    id: user.positionId!,
    managerPositionId: managerId,
    teamId: "018f09e0-7c21-7a12-9c4e-1f41d80e147e",
    jobRoleId: "018f09e0-7c21-7a12-9c4e-1f41d80e147f",
    jobRoleName: "Engineer",
    teamName: "Platform",
    occupant: { id: user.id, fullName: user.fullName, email: user.email },
  },
  {
    id: managerId,
    managerPositionId: null,
    teamId: null,
    jobRoleId: "028f09e0-7c21-7a12-9c4e-1f41d80e147f",
    jobRoleName: "Director",
    teamName: null,
    occupant: { id: managerId, fullName: "Grace Hopper", email: "grace@example.com" },
  },
];

function renderTable(overrides: Partial<React.ComponentProps<typeof UsersTable>> = {}) {
  const props: React.ComponentProps<typeof UsersTable> = {
    users: [user],
    positions,
    sortField: "fullName",
    sortDirection: "asc",
    searchField: "fullName",
    searchQuery: "",
    currentUserId: "another-user",
    page: 0,
    rowsPerPage: 25,
    totalElements: 1,
    onSortChange: vi.fn(),
    onSearchFieldChange: vi.fn(),
    onSearchQueryChange: vi.fn(),
    onPageChange: vi.fn(),
    onRowsPerPageChange: vi.fn(),
    onEdit: vi.fn(),
    onDelete: vi.fn(),
    ...overrides,
  };
  renderWithTheme(<UsersTable {...props} />);
  return props;
}

describe("UsersTable", () => {
  it("exposes sortable full-name and email headings", () => {
    const props = renderTable();
    expect(screen.getByRole("columnheader", { name: "Full name" })).toHaveAttribute(
      "aria-sort",
      "ascending",
    );
    fireEvent.click(screen.getByRole("button", { name: /Full name/ }));
    fireEvent.click(screen.getByRole("button", { name: /Email/ }));
    expect(props.onSortChange).toHaveBeenNthCalledWith(1, "fullName");
    expect(props.onSortChange).toHaveBeenNthCalledWith(2, "email");
  });

  it("announces the active email sort direction", () => {
    renderTable({ sortField: "email", sortDirection: "desc" });
    expect(screen.getByRole("columnheader", { name: "Email" })).toHaveAttribute(
      "aria-sort",
      "descending",
    );
  });

  it("resolves position-owned job role, team, and manager", () => {
    renderTable();
    const cells = within(screen.getByRole("row", { name: /Ada Lovelace/ })).getAllByRole("cell");
    expect(cells.map((cell) => cell.textContent)).toEqual([
      "Ada Lovelace",
      "ada@example.com",
      user.positionId,
      "Grace Hopper — Director",
      "Platform",
      "Engineer",
      "—",
      "",
    ]);
  });

  it("fails safely when a user's position cannot be resolved", () => {
    renderTable({ positions: [] });
    expect(screen.getByText("Unknown position")).toBeInTheDocument();
  });

  it("emits edit and delete actions without changing server order", () => {
    const props = renderTable();
    fireEvent.click(screen.getByRole("button", { name: "Edit Ada Lovelace" }));
    fireEvent.click(screen.getByRole("button", { name: "Delete Ada Lovelace" }));
    expect(props.onEdit).toHaveBeenCalledWith(user);
    expect(props.onDelete).toHaveBeenCalledWith(user);
  });
});
