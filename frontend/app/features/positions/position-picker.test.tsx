import { act, fireEvent, renderHook, screen, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { renderWithTheme } from "../../test/render";
import { PositionPicker, usePositionOptions } from "./position-picker";
import type { PositionOption } from "./model";

const options: PositionOption[] = [
  {
    id: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
    managerPositionId: null,
    teamId: null,
    jobRoleId: "018f09e0-7c21-7a12-9c4e-1f41d80e147d",
    jobRoleName: "Engineering Director",
    teamName: null,
    occupant: {
      id: "018f09e0-7c21-7a12-9c4e-1f41d80e147e",
      fullName: "Ada Lovelace",
      email: "ada@example.com",
    },
  },
  {
    id: "018f09e0-7c21-7a12-9c4e-1f41d80e147c",
    managerPositionId: null,
    teamId: null,
    jobRoleId: "018f09e0-7c21-7a12-9c4e-1f41d80e147f",
    jobRoleName: "Principal Engineer",
    teamName: null,
    occupant: null,
  },
];

function json(payload: unknown): ApiRequestResult {
  return { kind: "success", response: new Response(JSON.stringify(payload), { status: 200 }) };
}

function deferred<T>() {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((next) => {
    resolve = next;
  });
  return { promise, resolve };
}

const jobRolesState = {
  status: "loaded" as const,
  jobRoles: options.map((option) => ({ id: option.jobRoleId, name: option.jobRoleName })),
};
const teamsState = { status: "loaded" as const, teams: [] };

describe("PositionPicker", () => {
  it.each(["assignment", "manager"] as const)(
    "distinguishes same-role vacancies by team and manager in %s mode",
    (mode) => {
      const otherManager = {
        ...options[0],
        id: "018f09e0-7c21-7a12-9c4e-1f41d80e1480",
        occupant: {
          ...options[0].occupant!,
          id: "018f09e0-7c21-7a12-9c4e-1f41d80e1481",
          fullName: "Grace Hopper",
          email: "grace@example.com",
        },
      };
      const vacancies = [
        {
          ...options[1],
          teamId: "018f09e0-7c21-7a12-9c4e-1f41d80e1482",
          teamName: "Platform",
          managerPositionId: options[0].id,
        },
        {
          ...options[1],
          id: "018f09e0-7c21-7a12-9c4e-1f41d80e1483",
          teamId: "018f09e0-7c21-7a12-9c4e-1f41d80e1484",
          teamName: "Finance",
          managerPositionId: otherManager.id,
        },
        {
          ...options[1],
          id: "018f09e0-7c21-7a12-9c4e-1f41d80e1485",
          teamId: "018f09e0-7c21-7a12-9c4e-1f41d80e1482",
          teamName: "Platform",
          managerPositionId: otherManager.id,
        },
      ];
      const onChange = vi.fn();
      const props = {
        disabled: false,
        label: "Position",
        mode,
        allowVacantManagers: true,
        onPositionIdChange: onChange,
        positionsState: {
          status: "loaded" as const,
          positions: [options[0], otherManager, ...vacancies],
        },
      };
      const { rerender } = renderWithTheme(<PositionPicker {...props} positionId={null} />);
      fireEvent.mouseDown(screen.getByRole("combobox", { name: "Position" }));
      expect(
        screen.getByRole("option", {
          name: /Vacant — Principal Engineer.*Team: Platform.*Manager: Ada Lovelace/,
        }),
      ).toBeInTheDocument();
      expect(
        screen.getByRole("option", {
          name: /Vacant — Principal Engineer.*Team: Finance.*Manager: Grace Hopper/,
        }),
      ).toBeInTheDocument();
      fireEvent.click(
        screen.getByRole("option", {
          name: /Vacant — Principal Engineer.*Team: Platform.*Manager: Grace Hopper/,
        }),
      );
      expect(onChange).toHaveBeenCalledWith(vacancies[2].id);
      rerender(<PositionPicker {...props} positionId={vacancies[2].id} />);
      expect(screen.getByRole("combobox", { name: "Position" })).toHaveValue(
        "Vacant — Principal Engineer — Team: Platform — Manager: Grace Hopper — Engineering Director",
      );
    },
  );

  it("distinguishes same-name occupied managers by email and keeps exact selection identity", () => {
    const duplicate = {
      ...options[0],
      id: "018f09e0-7c21-7a12-9c4e-1f41d80e1480",
      occupant: {
        ...options[0].occupant!,
        id: "018f09e0-7c21-7a12-9c4e-1f41d80e1481",
        email: "other.ada@example.com",
      },
    };
    const onChange = vi.fn();
    renderWithTheme(
      <PositionPicker
        disabled={false}
        label="Manager position"
        mode="manager"
        onPositionIdChange={onChange}
        positionId={null}
        positionsState={{ status: "loaded", positions: [options[0], duplicate] }}
      />,
    );
    fireEvent.mouseDown(screen.getByRole("combobox", { name: "Manager position" }));
    expect(
      screen.getByRole("option", { name: /Ada Lovelace.*\(ada@example.com\)/ }),
    ).toBeInTheDocument();
    fireEvent.click(screen.getByRole("option", { name: /Ada Lovelace.*other.ada@example.com/ }));
    expect(onChange).toHaveBeenCalledWith(duplicate.id);
  });

  it("keeps otherwise identical vacancy labels deterministic across catalogue order and manager filtering", () => {
    const duplicate = { ...options[1], id: "018f09e0-7c21-7a12-9c4e-1f41d80e1480" };
    const onChange = vi.fn();
    const props = {
      disabled: false,
      label: "Position",
      mode: "manager" as const,
      allowVacantManagers: true,
      onPositionIdChange: onChange,
      positionId: duplicate.id,
    };
    const { rerender } = renderWithTheme(
      <PositionPicker
        {...props}
        positionsState={{ status: "loaded", positions: [duplicate, options[1]] }}
      />,
    );
    expect(screen.getByRole("combobox", { name: "Position" })).toHaveValue(
      "Vacant — Principal Engineer — Position 2",
    );
    rerender(
      <PositionPicker
        {...props}
        currentPositionId={options[1].id}
        positionsState={{ status: "loaded", positions: [options[1], duplicate] }}
      />,
    );
    expect(screen.getByRole("combobox", { name: "Position" })).toHaveValue(
      "Vacant — Principal Engineer — Position 2",
    );
    rerender(
      <PositionPicker
        {...props}
        positionId={null}
        currentPositionId={options[1].id}
        positionsState={{ status: "loaded", positions: [options[1], duplicate] }}
      />,
    );
    fireEvent.mouseDown(screen.getByRole("combobox", { name: "Position" }));
    fireEvent.click(
      screen.getByRole("option", { name: "Vacant — Principal Engineer — Position 2" }),
    );
    expect(onChange).toHaveBeenCalledWith(duplicate.id);
  });

  it("reloads pessimistically, aborts the superseded request, and ignores its completion", async () => {
    const stale = deferred<ApiRequestResult>();
    const request = vi
      .fn<ApiRequest>()
      .mockReturnValueOnce(stale.promise)
      .mockResolvedValueOnce(
        json(
          options.map(({ id, managerPositionId, teamId, jobRoleId, occupant }) => ({
            id,
            managerPositionId,
            teamId,
            jobRoleId,
            occupant,
          })),
        ),
      );
    const hook = renderHook(() => usePositionOptions(request, jobRolesState, teamsState));
    expect(hook.result.current.state).toEqual({ status: "loading" });
    const staleSignal = request.mock.calls[0][1]?.signal;

    act(() => hook.result.current.reload());
    expect(staleSignal?.aborted).toBe(true);
    expect(hook.result.current.state).toEqual({ status: "loading" });
    await waitFor(() =>
      expect(hook.result.current.state).toEqual({ status: "loaded", positions: options }),
    );

    await act(async () => stale.resolve(json([])));
    expect(hook.result.current.state).toEqual({ status: "loaded", positions: options });
  });

  it("fails the catalogue atomically when a position reference cannot be resolved", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(
      json([
        {
          ...options[0],
          jobRoleName: undefined,
          teamName: undefined,
          jobRoleId: "098f09e0-7c21-7a12-9c4e-1f41d80e147f",
        },
      ]),
    );
    const { result } = renderHook(() => usePositionOptions(request, jobRolesState, teamsState));
    await waitFor(() => expect(result.current.state).toEqual({ status: "error" }));
  });

  it("requires a vacant position for a new person and disables occupied targets", () => {
    const onChange = vi.fn();
    renderWithTheme(
      <PositionPicker
        disabled={false}
        label="Position"
        mode="assignment"
        onPositionIdChange={onChange}
        positionId={null}
        positionsState={{ status: "loaded", positions: options }}
        required
      />,
    );
    fireEvent.mouseDown(screen.getByRole("combobox", { name: "Position" }));
    expect(
      screen.getByRole("option", { name: "Ada Lovelace — Engineering Director" }),
    ).toHaveAttribute("aria-disabled", "true");
    fireEvent.click(screen.getByRole("option", { name: "Vacant — Principal Engineer" }));
    expect(onChange).toHaveBeenCalledWith(options[1].id);
  });

  it("shows only occupied managers with occupant and role in self-service", () => {
    renderWithTheme(
      <PositionPicker
        disabled={false}
        label="Manager position"
        mode="manager"
        onPositionIdChange={vi.fn()}
        positionId={null}
        positionsState={{ status: "loaded", positions: options }}
      />,
    );
    fireEvent.mouseDown(screen.getByRole("combobox", { name: "Manager position" }));
    expect(
      screen.getByRole("option", { name: "Ada Lovelace — Engineering Director" }),
    ).toBeEnabled();
    expect(screen.queryByRole("option", { name: /Vacant/ })).toBeNull();
  });

  it("does not offer the current position as its own manager", () => {
    renderWithTheme(
      <PositionPicker
        currentPositionId={options[0].id}
        disabled={false}
        label="Manager position"
        mode="manager"
        onPositionIdChange={vi.fn()}
        positionId={null}
        positionsState={{ status: "loaded", positions: options }}
      />,
    );
    fireEvent.mouseDown(screen.getByRole("combobox", { name: "Manager position" }));
    expect(
      screen.queryByRole("option", { name: "Ada Lovelace — Engineering Director" }),
    ).toBeNull();
  });

  it("permits the current occupied position during edit and fails safely for catalogue errors", () => {
    const { rerender } = renderWithTheme(
      <PositionPicker
        currentPositionId={options[0].id}
        disabled={false}
        label="Position"
        mode="assignment"
        onPositionIdChange={vi.fn()}
        positionId={options[0].id}
        positionsState={{ status: "loaded", positions: options }}
        required
      />,
    );
    expect(screen.getByRole("combobox", { name: "Position" })).toHaveValue(
      "Ada Lovelace — Engineering Director",
    );
    rerender(
      <PositionPicker
        disabled={false}
        label="Position"
        mode="assignment"
        onPositionIdChange={vi.fn()}
        positionId={null}
        positionsState={{ status: "error" }}
        required
      />,
    );
    expect(screen.getByRole("alert")).toHaveTextContent("couldn’t load positions");
    expect(screen.getByRole("combobox", { name: "Position" })).toBeDisabled();
  });
});
