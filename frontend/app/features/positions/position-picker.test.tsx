import { act, fireEvent, renderHook, screen, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { renderWithTheme } from "../../test/render";
import { PositionPicker, usePositionOptions } from "./position-picker";
import type { PositionOption } from "./model";

const options: PositionOption[] = [
  {
    id: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
    fullName: "Ada Lovelace",
    jobRole: "Engineering Director",
    team: "Leadership",
  },
  {
    id: "018f09e0-7c21-7a12-9c4e-1f41d80e147c",
    fullName: null,
    jobRole: "Principal Engineer",
    team: null,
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

describe("PositionPicker", () => {
  it("distinguishes same-name managers without email and keeps exact position identity", () => {
    const duplicate = {
      ...options[0],
      id: "018f09e0-7c21-7a12-9c4e-1f41d80e1480",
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
    expect(screen.queryByText(/@/)).not.toBeInTheDocument();
    expect(
      screen.getByRole("option", {
        name: "Ada Lovelace — Engineering Director — Team: Leadership — Position 0e147b",
      }),
    ).toBeInTheDocument();
    fireEvent.click(
      screen.getByRole("option", {
        name: "Ada Lovelace — Engineering Director — Team: Leadership — Position 0e1480",
      }),
    );
    expect(onChange).toHaveBeenCalledWith(duplicate.id);
  });

  it("extends the stable position discriminator when six-character UUID suffixes collide", () => {
    const first = {
      ...options[0],
      id: "018f09e0-7c21-7a12-9c4e-1f41aa0e147b",
    };
    const second = {
      ...options[0],
      id: "018f09e0-7c21-7a12-9c4e-1f41bb0e147b",
    };
    const onChange = vi.fn();
    renderWithTheme(
      <PositionPicker
        disabled={false}
        label="Manager position"
        mode="manager"
        onPositionIdChange={onChange}
        positionId={null}
        positionsState={{ status: "loaded", positions: [first, second] }}
      />,
    );

    fireEvent.mouseDown(screen.getByRole("combobox", { name: "Manager position" }));
    const firstOption = screen.getByRole("option", {
      name: "Ada Lovelace — Engineering Director — Team: Leadership — Position a0e147b",
    });
    expect(
      screen.getByRole("option", {
        name: "Ada Lovelace — Engineering Director — Team: Leadership — Position b0e147b",
      }),
    ).toBeInTheDocument();
    fireEvent.click(firstOption);
    expect(onChange).toHaveBeenCalledWith(first.id);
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
      "Vacant — Principal Engineer — Position 0e1480",
    );
    rerender(
      <PositionPicker
        {...props}
        currentPositionId={options[1].id}
        positionsState={{ status: "loaded", positions: [options[1], duplicate] }}
      />,
    );
    expect(screen.getByRole("combobox", { name: "Position" })).toHaveValue(
      "Vacant — Principal Engineer — Position 0e1480",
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
      screen.getByRole("option", { name: "Vacant — Principal Engineer — Position 0e1480" }),
    );
    expect(onChange).toHaveBeenCalledWith(duplicate.id);
  });

  it("reloads pessimistically, aborts the superseded request, and ignores its completion", async () => {
    const stale = deferred<ApiRequestResult>();
    const request = vi
      .fn<ApiRequest>()
      .mockReturnValueOnce(stale.promise)
      .mockResolvedValueOnce(json(options));
    const hook = renderHook(() => usePositionOptions(request));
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

  it("fails the catalogue atomically when a structural option is malformed", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(
      json([
        {
          ...options[0],
          jobRole: undefined,
        },
      ]),
    );
    const { result } = renderHook(() => usePositionOptions(request));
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
      screen.getByRole("option", {
        name: "Ada Lovelace — Engineering Director — Team: Leadership — Position 0e147b",
      }),
    ).toHaveAttribute("aria-disabled", "true");
    fireEvent.click(
      screen.getByRole("option", { name: "Vacant — Principal Engineer — Position 0e147c" }),
    );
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
      screen.getByRole("option", {
        name: "Ada Lovelace — Engineering Director — Team: Leadership — Position 0e147b",
      }),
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
      screen.queryByRole("option", {
        name: "Ada Lovelace — Engineering Director — Team: Leadership — Position 0e147b",
      }),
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
      "Ada Lovelace — Engineering Director — Team: Leadership — Position 0e147b",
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
