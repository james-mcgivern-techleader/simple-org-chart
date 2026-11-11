import { fireEvent, screen, within } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { renderWithTheme } from "../../test/render";
import type { User } from "./model";
import { UsersTable } from "./users-table";

const users: User[] = [
  { id: "zoe", fullName: "Zoe", email: "zoe@example.com", managerId: null, teamId: null, jobRoleId: "missing", supplierName: null, roles: ["USER"] },
  { id: "ada", fullName: "Ada", email: "ada@example.com", managerId: null, teamId: "a", jobRoleId: "a", supplierName: "Partner", roles: ["USER"] },
];

function renderTable(overrides: Partial<React.ComponentProps<typeof UsersTable>> = {}) {
  const props: React.ComponentProps<typeof UsersTable> = {
    users,
    teamNames: new Map([["a", "Platform"]]),
    jobRoleNames: new Map([["a", "Engineer"]]),
    sortField: "fullName",
    sortDirection: "asc",
    searchField: "fullName",
    searchQuery: "",
    currentUserId: "ada",
    page: 1,
    rowsPerPage: 25,
    totalElements: 52,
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

function names(): string[] {
  return screen.getAllByRole("row").slice(1).map((row) => within(row).getAllByRole("cell")[0].textContent ?? "");
}

describe("UsersTable", () => {
  it("renders server rows in supplied order and emits table controls", () => {
    const props = renderTable();
    expect(names()).toEqual(["Zoe", "Ada"]);

    fireEvent.click(within(screen.getByRole("columnheader", { name: "Email" })).getByRole("button"));
    fireEvent.click(screen.getByRole("radio", { name: "Email" }));
    const search = screen.getByRole("searchbox", { name: "Search users" });
    expect(search).toHaveAttribute("maxlength", "200");
    fireEvent.change(search, { target: { value: "ada" } });
    fireEvent.click(screen.getByRole("button", { name: "Go to next page" }));
    fireEvent.mouseDown(screen.getByRole("combobox", { name: "Rows per page:" }));
    fireEvent.click(screen.getByRole("option", { name: "50" }));

    expect(props.onSortChange).toHaveBeenCalledWith("email");
    expect(props.onSearchFieldChange).toHaveBeenCalledWith("email");
    expect(props.onSearchQueryChange).toHaveBeenCalledWith("ada");
    expect(props.onPageChange).toHaveBeenCalledWith(2);
    expect(props.onRowsPerPageChange).toHaveBeenCalledWith(50);
    expect(screen.getByText("26–50 of 52")).toBeInTheDocument();
  });

  it("caps pasted search text at the API limit", () => {
    const onSearchQueryChange = vi.fn();
    renderTable({ onSearchQueryChange });
    fireEvent.change(screen.getByRole("searchbox", { name: "Search users" }), {
      target: { value: "x".repeat(201) },
    });
    expect(onSearchQueryChange).toHaveBeenCalledWith("x".repeat(200));
  });

  it("shows row actions and disables only self-delete", () => {
    const onDelete = vi.fn();
    const onEdit = vi.fn();
    renderTable({ onDelete, onEdit });
    fireEvent.click(screen.getByRole("button", { name: "Edit Zoe" }));
    fireEvent.click(screen.getByRole("button", { name: "Delete Zoe" }));
    expect(onEdit).toHaveBeenCalledWith(users[0]);
    expect(onDelete).toHaveBeenCalledWith(users[0]);
    expect(screen.getByRole("button", { name: "Delete Ada" })).toBeDisabled();
    expect(screen.getByText("Unknown job role")).toBeInTheDocument();
  });

  it.each([
    ["", "No users found."],
    ["missing", "No users match your search."],
  ])("distinguishes an empty organisation from an empty search", (searchQuery, message) => {
    renderTable({ users: [], totalElements: 0, page: 0, searchQuery });
    expect(screen.getByText(message)).toBeInTheDocument();
    expect(screen.queryByRole("table", { name: "Users" })).toBeNull();
  });
});
