import { fireEvent, screen, within } from "@testing-library/react";
import { useState } from "react";
import { describe, expect, it, vi } from "vitest";
import { renderWithTheme } from "../../test/render";
import type { User } from "./model";
import { UsersTable, type SearchField, type SortDirection, type SortField } from "./users-table";

const users: User[] = [
  {
    id: "zoe",
    fullName: "Zoe",
    email: "alpha@example.com",
    managerId: null,
    teamId: null,
    jobRoleId: "missing",
    supplierName: null,
    roles: ["USER"],
  },
  {
    id: "ada",
    fullName: "Ada",
    email: "zoe@example.com",
    managerId: null,
    teamId: "a",
    jobRoleId: "a",
    supplierName: "Zulu Supplier",
    roles: ["USER"],
  },
  {
    id: "grace",
    fullName: "Grace",
    email: "grace@example.com",
    managerId: null,
    teamId: "b",
    jobRoleId: "b",
    supplierName: "Alpha Supplier",
    roles: ["USER"],
  },
];
function Harness({
  onEdit = vi.fn(),
  onDelete = vi.fn(),
  currentUserId = "ada",
}: {
  onEdit?: (user: User) => void;
  onDelete?: (user: User) => void;
  currentUserId?: string;
}) {
  const [sortField, setSortField] = useState<SortField>("fullName");
  const [sortDirection, setSortDirection] = useState<SortDirection>("asc");
  const [searchField, setSearchField] = useState<SearchField>("fullName");
  const [searchQuery, setSearchQuery] = useState("");
  return (
    <UsersTable
      users={users}
      teamNames={
        new Map([
          ["a", "Platform"],
          ["b", "Design"],
        ])
      }
      jobRoleNames={
        new Map([
          ["a", "Engineer 10"],
          ["b", "Engineer 2"],
        ])
      }
      sortField={sortField}
      sortDirection={sortDirection}
      searchField={searchField}
      searchQuery={searchQuery}
      currentUserId={currentUserId}
      onSearchFieldChange={setSearchField}
      onSearchQueryChange={setSearchQuery}
      onDelete={onDelete}
      onEdit={onEdit}
      onSortChange={(field) => {
        setSortField(field);
        setSortDirection(field === sortField && sortDirection === "asc" ? "desc" : "asc");
      }}
    />
  );
}
function names() {
  return screen
    .getAllByRole("row")
    .slice(1)
    .map((row) => within(row).getAllByRole("cell")[0].textContent);
}

describe("UsersTable", () => {
  it("defaults to full name, reverses sorting, and reports the selected user for editing", () => {
    const onEdit = vi.fn();
    renderWithTheme(<Harness onEdit={onEdit} />);
    expect(names()).toEqual(["Ada", "Grace", "Zoe"]);
    fireEvent.click(
      within(screen.getByRole("columnheader", { name: "Full name" })).getByRole("button"),
    );
    expect(names()).toEqual(["Zoe", "Grace", "Ada"]);
    expect(screen.getByRole("columnheader", { name: "Full name" })).toHaveAttribute(
      "aria-sort",
      "descending",
    );
    fireEvent.click(screen.getByRole("button", { name: "Edit Ada" }));
    expect(onEdit).toHaveBeenCalledWith(users[1]);
  });

  it.each(["Team", "Job role", "Supplier"])("keeps missing %s values last in both sort directions", (label) => {
    renderWithTheme(<Harness />);
    const heading = within(screen.getByRole("columnheader", { name: label })).getByRole("button");
    fireEvent.click(heading);
    expect(names()).toEqual(["Grace", "Ada", "Zoe"]);
    fireEvent.click(heading);
    expect(names()).toEqual(["Ada", "Grace", "Zoe"]);
    expect(screen.getByText("Unknown job role")).toBeInTheDocument();
    const zoeRow = screen.getByRole("button", { name: "Edit Zoe" }).closest("tr");
    expect(within(zoeRow!).getAllByRole("cell")[4]).toHaveTextContent("—");
  });

  it("shows row delete actions and disables only the signed-in user's action", () => {
    const onDelete = vi.fn();
    renderWithTheme(<Harness onDelete={onDelete} />);

    expect(screen.getByRole("button", { name: "Delete Ada" })).toBeDisabled();
    const graceDelete = screen.getByRole("button", { name: "Delete Grace" });
    expect(graceDelete).toBeEnabled();
    fireEvent.click(graceDelete);

    expect(onDelete).toHaveBeenCalledWith(users[2]);
  });

  it("filters case-insensitively by each selected field and restores empty results", () => {
    renderWithTheme(<Harness />);
    const search = screen.getByRole("searchbox", { name: "Search users" });
    for (const [field, query, expected] of [
      ["Full name", "ADA", "Ada"],
      ["Email", "alpha@", "Zoe"],
      ["Team", "design", "Grace"],
      ["Job role", "engineer 10", "Ada"],
      ["Supplier", "zulu supplier", "Ada"],
    ]) {
      fireEvent.click(screen.getByRole("radio", { name: field }));
      fireEvent.change(search, { target: { value: query } });
      expect(names()).toEqual([expected]);
    }
    fireEvent.change(search, { target: { value: "absent" } });
    expect(screen.getByText("No users match your search.")).toBeInTheDocument();
    fireEvent.change(search, { target: { value: "" } });
    expect(names()).toEqual(["Ada", "Grace", "Zoe"]);
  });
});
