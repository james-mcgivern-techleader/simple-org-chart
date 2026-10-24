import { fireEvent, screen, waitFor } from "@testing-library/react";
import { useState } from "react";
import { describe, expect, it, vi } from "vitest";

import type { ApiRequest } from "../../auth/session";
import { renderWithTheme } from "../../test/render";
import type { TeamSearchOption } from "../teams/model";
import type { UserSearchOption } from "../users/model";
import {
  OrgChartSearch,
  type OrgChartSearchMode,
  type OrgChartSearchSelection,
} from "./org-chart-search";

const option: UserSearchOption = {
  id: "child-1", fullName: "Margaret Hamilton", email: "margaret@example.com",
  jobRoleId: "role-lead", jobRoleName: "Engineering Lead",
};
const teamOption: TeamSearchOption = { id: "team-1", name: "Marketing", colour: "#123456" };

function renderSearch(
  disabled = false,
  initialValue: OrgChartSearchSelection | null = null,
  initialMode: OrgChartSearchMode = "user",
) {
  const onSearch = vi.fn();
  const onModeChange = vi.fn();
  const request = vi.fn<ApiRequest>().mockImplementation(async (input) => ({
    kind: "success",
    response: new Response(JSON.stringify(String(input).startsWith("/api/teams/search") ? [teamOption] : [option])),
  }));
  function ControlledSearch() {
    const [value, setValue] = useState(initialValue);
    const [mode, setMode] = useState(initialMode);
    return (
      <OrgChartSearch
        disabled={disabled}
        mode={mode}
        onModeChange={(nextMode) => {
          onModeChange(nextMode);
          setMode(nextMode);
        }}
        onSearch={onSearch}
        request={request}
        value={value}
        onValueChange={setValue}
      />
    );
  }
  renderWithTheme(<ControlledSearch />);
  return { onModeChange, onSearch, request };
}

async function selectOption() {
  fireEvent.change(screen.getByRole("combobox"), { target: { value: "Marg" } });
  fireEvent.click(await screen.findByRole("option", { name: /margaret@example.com.*Engineering Lead/i }));
}

describe("OrgChartSearch", () => {
  it("requires a real selected suggestion and submits it exactly once on Search", async () => {
    const { onSearch } = renderSearch();
    const search = screen.getByRole("button", { name: "Search" });
    expect(search).toBeDisabled();
    fireEvent.change(screen.getByRole("combobox"), { target: { value: "Marg" } });
    expect(search).toBeDisabled();
    fireEvent.keyDown(screen.getByRole("combobox"), { key: "Enter" });
    expect(onSearch).not.toHaveBeenCalled();
    fireEvent.click(await screen.findByRole("option", { name: /margaret@example.com/i }));
    expect(search).toBeEnabled();
    expect(onSearch).not.toHaveBeenCalled();
    fireEvent.click(search);
    expect(onSearch).toHaveBeenCalledExactlyOnceWith({ kind: "user", option });
  });

  it("uses Enter to select first and only submits on a subsequent explicit Enter", async () => {
    const { onSearch } = renderSearch();
    const input = screen.getByRole("combobox");
    fireEvent.change(input, { target: { value: "Marg" } });
    await screen.findByRole("option");
    fireEvent.keyDown(input, { key: "ArrowDown" });
    fireEvent.keyDown(input, { key: "Enter" });
    expect(input).toHaveValue("Margaret Hamilton");
    expect(onSearch).not.toHaveBeenCalled();
    fireEvent.keyDown(input, { key: "Enter" });
    expect(onSearch).toHaveBeenCalledExactlyOnceWith({ kind: "user", option });
  });

  it.each(["editing", "clearing"])("disables submission after %s a selection", async (action) => {
    const { onSearch } = renderSearch();
    await selectOption();
    if (action === "editing") {
      fireEvent.change(screen.getByRole("combobox"), { target: { value: "Marga" } });
    } else {
      fireEvent.focus(screen.getByRole("combobox"));
      fireEvent.click(screen.getByRole("button", { name: "Clear" }));
    }
    expect(screen.getByRole("button", { name: "Search" })).toBeDisabled();
    fireEvent.keyDown(screen.getByRole("combobox"), { key: "Enter" });
    expect(onSearch).not.toHaveBeenCalled();
  });

  it("disables the selected control and all submission paths while navigating", () => {
    const { onSearch } = renderSearch(true, { kind: "user", option });
    expect(screen.getByRole("combobox")).toBeDisabled();
    const search = screen.getByRole("button", { name: "Search" });
    expect(search).toBeDisabled();
    fireEvent.click(search);
    fireEvent.keyDown(screen.getByRole("combobox"), { key: "Enter" });
    expect(onSearch).not.toHaveBeenCalled();
  });

  it("exposes an accessible user/team mode choice and defaults to user search", () => {
    renderSearch();
    expect(screen.getByRole("radiogroup", { name: "Search by" })).toBeInTheDocument();
    expect(screen.getByRole("radio", { name: "User" })).toBeChecked();
    expect(screen.getByRole("radio", { name: "Team" })).not.toBeChecked();
    expect(screen.getByRole("combobox", { name: "User name" })).toBeInTheDocument();
  });

  it("preserves free text, clears selection, and immediately searches the new domain when mode changes", async () => {
    const { onModeChange, request } = renderSearch();
    fireEvent.change(screen.getByRole("combobox"), { target: { value: "Mar" } });
    await screen.findByRole("option", { name: /margaret@example.com/i });
    request.mockClear();

    fireEvent.click(screen.getByRole("radio", { name: "Team" }));

    expect(onModeChange).toHaveBeenCalledExactlyOnceWith("team");
    expect(screen.getByRole("combobox", { name: "Team name" })).toHaveValue("Mar");
    await waitFor(() => expect(request).toHaveBeenCalledWith("/api/teams/search?query=Mar", expect.anything()));
    fireEvent.click(screen.getByRole("button", { name: "Open" }));
    expect(await screen.findByRole("option", { name: /Marketing.*#123456/i })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Search" })).toBeDisabled();
  });

  it("submits a selected team as a discriminated selection", async () => {
    const { onSearch } = renderSearch(false, null, "team");
    fireEvent.change(screen.getByRole("combobox"), { target: { value: "Mar" } });
    fireEvent.click(await screen.findByRole("option", { name: /Marketing.*#123456/i }));
    fireEvent.click(screen.getByRole("button", { name: "Search" }));
    expect(onSearch).toHaveBeenCalledExactlyOnceWith({ kind: "team", option: teamOption });
  });
});
