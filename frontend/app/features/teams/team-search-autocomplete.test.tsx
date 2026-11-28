import { fireEvent, screen } from "@testing-library/react";
import { useState, type FormEvent } from "react";
import { describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { renderWithTheme } from "../../test/render";
import type { TeamSearchOption } from "./model";
import { TeamSearchAutocomplete } from "./team-search-autocomplete";

const teams: TeamSearchOption[] = [
  { id: "0199aabb-5678-7abc-8def-0123456789a1", name: "Platform", colour: "#123abc" },
  { id: "0199aabb-5678-7abc-8def-0123456789a2", name: "Platform Delivery", colour: "#456def" },
];

function jsonResult(payload: unknown): ApiRequestResult {
  return { kind: "success", response: new Response(JSON.stringify(payload), { status: 200 }) };
}

function Controlled({
  request,
  onChange = () => undefined,
}: {
  request: ApiRequest;
  onChange?: (value: TeamSearchOption | null) => void;
}) {
  const [value, setValue] = useState<TeamSearchOption | null>(null);
  return (
    <TeamSearchAutocomplete
      disabled={false}
      request={request}
      value={value}
      onChange={(next) => {
        setValue(next);
        onChange(next);
      }}
    />
  );
}

describe("TeamSearchAutocomplete", () => {
  it("renders team names with accessible colour swatches and clears edited selections", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(teams));
    const onChange = vi.fn<(value: TeamSearchOption | null) => void>();
    renderWithTheme(<Controlled request={request} onChange={onChange} />);
    const input = screen.getByRole("combobox", { name: "Team name" });
    fireEvent.change(input, { target: { value: "Pla" } });
    const option = await screen.findByRole("option", { name: /Platform.*#123abc/i });
    expect(screen.getByRole("img", { name: "Platform colour #123abc" })).toBeInTheDocument();
    fireEvent.click(option);
    expect(onChange).toHaveBeenCalledWith(teams[0]);
    fireEvent.change(input, { target: { value: "Plat" } });
    expect(onChange).toHaveBeenLastCalledWith(null);
  });

  it("selects with Enter without submitting the containing form", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(teams));
    const onChange = vi.fn<(value: TeamSearchOption | null) => void>();
    const onSubmit = vi.fn<(event: FormEvent<HTMLFormElement>) => void>((event) =>
      event.preventDefault(),
    );
    renderWithTheme(
      <form onSubmit={onSubmit}>
        <Controlled request={request} onChange={onChange} />
      </form>,
    );
    const input = screen.getByRole("combobox", { name: "Team name" });
    fireEvent.change(input, { target: { value: "Pla" } });
    await screen.findAllByRole("option");
    fireEvent.keyDown(input, { key: "ArrowDown" });
    fireEvent.keyDown(input, { key: "Enter" });
    expect(onChange).toHaveBeenCalledWith(teams[0]);
    expect(onSubmit).not.toHaveBeenCalled();
  });
});
