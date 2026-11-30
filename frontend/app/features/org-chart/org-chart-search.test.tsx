import { fireEvent, screen, waitFor } from "@testing-library/react";
import { useState } from "react";
import { describe, expect, it, vi } from "vitest";

import type { ApiRequest } from "../../auth/session";
import type { DirectoryPersonSummary } from "../../api/generated/types.gen";
import { renderWithTheme } from "../../test/render";
import type { TeamSearchOption } from "../teams/model";
import {
  OrgChartSearch,
  type OrgChartSearchMode,
  type OrgChartSearchSelection,
} from "./org-chart-search";

const option: DirectoryPersonSummary = {
  personId: "10000000-0000-7000-8000-000000000001",
  positionId: "20000000-0000-7000-8000-000000000001",
  friendlyName: "Margaret Hamilton",
  fullName: "Margaret Hamilton",
  jobRole: "Engineering Lead",
  team: "Platform",
  snippet: null,
};
const teamOption: TeamSearchOption = {
  id: "0199aabb-5678-7abc-8def-0123456789ab",
  name: "Marketing",
  colour: "#123456",
};

function renderSearch(
  disabled = false,
  initialValue: OrgChartSearchSelection | null = null,
  initialMode: OrgChartSearchMode = "user",
) {
  const onSearch = vi.fn();
  const onModeChange = vi.fn();
  const request = vi.fn<ApiRequest>().mockImplementation(async (input) => ({
    kind: "success",
    response: new Response(
      JSON.stringify(
        String(input).startsWith("/api/teams/search")
          ? [teamOption]
          : { page: 0, people: [option], size: 20, totalElements: 1, totalPages: 1 },
      ),
    ),
  }));
  function ControlledSearch() {
    const [value, setValue] = useState(initialValue);
    const [mode, setMode] = useState(initialMode);
    return (
      <OrgChartSearch
        contextKey="test"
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
  fireEvent.click(
    await screen.findByRole("option", { name: /Margaret Hamilton.*Engineering Lead.*Platform/i }),
  );
}

describe("OrgChartSearch", () => {
  it("commits a real selected user exactly once without a Search button", async () => {
    const { onSearch } = renderSearch();
    expect(screen.queryByRole("button", { name: "Search" })).toBeNull();
    fireEvent.change(screen.getByRole("combobox"), { target: { value: "Marg" } });
    fireEvent.keyDown(screen.getByRole("combobox"), { key: "Enter" });
    expect(onSearch).not.toHaveBeenCalled();
    fireEvent.click(
      await screen.findByRole("option", {
        name: /Margaret Hamilton.*Engineering Lead.*Platform/i,
      }),
    );
    expect(onSearch).toHaveBeenCalledExactlyOnceWith({ kind: "user", option });
  });

  it("commits a keyboard-selected user exactly once", async () => {
    const { onSearch } = renderSearch();
    const input = screen.getByRole("combobox");
    fireEvent.change(input, { target: { value: "Marg" } });
    await screen.findByRole("option");
    fireEvent.keyDown(input, { key: "ArrowDown" });
    fireEvent.keyDown(input, { key: "Enter" });
    expect(input).toHaveValue("Margaret Hamilton");
    expect(onSearch).toHaveBeenCalledExactlyOnceWith({ kind: "user", option });
    fireEvent.keyDown(input, { key: "Enter" });
    expect(onSearch).toHaveBeenCalledTimes(1);
  });

  it.each(["editing", "clearing"])("does not commit after %s a selection", async (action) => {
    const { onSearch } = renderSearch();
    await selectOption();
    onSearch.mockClear();
    if (action === "editing") {
      fireEvent.change(screen.getByRole("combobox"), { target: { value: "Marga" } });
    } else {
      fireEvent.focus(screen.getByRole("combobox"));
      fireEvent.click(screen.getByRole("button", { name: "Clear" }));
    }
    fireEvent.keyDown(screen.getByRole("combobox"), { key: "Enter" });
    expect(onSearch).not.toHaveBeenCalled();
  });

  it("disables the selected control while navigating", () => {
    const { onSearch } = renderSearch(true, { kind: "user", option });
    expect(screen.getByRole("combobox")).toBeDisabled();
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
    const { onModeChange, onSearch, request } = renderSearch();
    fireEvent.change(screen.getByRole("combobox"), { target: { value: "Mar" } });
    await screen.findByRole("option", { name: /Margaret Hamilton.*Engineering Lead.*Platform/i });
    expect(screen.queryByText(/@/)).not.toBeInTheDocument();
    expect(request).toHaveBeenCalledWith(
      "/api/directory/people?query=Mar&page=0&size=20",
      expect.anything(),
    );
    request.mockClear();

    fireEvent.click(screen.getByRole("radio", { name: "Team" }));

    expect(onModeChange).toHaveBeenCalledExactlyOnceWith("team");
    expect(screen.getByRole("combobox", { name: "Team name" })).toHaveValue("Mar");
    await waitFor(() =>
      expect(request).toHaveBeenCalledWith("/api/teams/search?query=Mar", expect.anything()),
    );
    fireEvent.click(screen.getByRole("button", { name: "Open" }));
    expect(await screen.findByRole("option", { name: /Marketing.*#123456/i })).toBeInTheDocument();
    expect(onSearch).not.toHaveBeenCalled();
  });

  it("commits a selected team as a discriminated selection", async () => {
    const { onSearch } = renderSearch(false, null, "team");
    fireEvent.change(screen.getByRole("combobox"), { target: { value: "Mar" } });
    fireEvent.click(await screen.findByRole("option", { name: /Marketing.*#123456/i }));
    expect(onSearch).toHaveBeenCalledExactlyOnceWith({ kind: "team", option: teamOption });
  });
});
