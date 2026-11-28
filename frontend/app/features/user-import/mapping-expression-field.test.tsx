import { fireEvent, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import { MappingExpressionField } from "./mapping-expression-field";

const columns = [
  { position: 1, header: "First", token: "{First}", samples: ["Ada"] },
  { position: 2, header: null, token: "#{2}", samples: ["Lovelace"] },
];

describe("MappingExpressionField", () => {
  it("inserts only server-provided tokens at the caret and preserves literal text", () => {
    const onChange = vi.fn();
    renderWithTheme(
      <MappingExpressionField
        columns={columns}
        destination="Full name"
        errors={[]}
        onChange={onChange}
        required
        samples={["Ada Lovelace"]}
        value="Dr  person"
      />,
    );
    const input = screen.getByRole("textbox", { name: "Full name (required)" }) as HTMLInputElement;
    input.setSelectionRange(3, 3);
    fireEvent.click(screen.getByRole("button", { name: "Insert {First} into Full name" }));
    expect(onChange).toHaveBeenCalledWith("Dr {First} person");
    expect(screen.getByText("Ada Lovelace", { selector: "span" })).toBeInTheDocument();
  });

  it("serializes optional Not mapped as null", () => {
    const onChange = vi.fn();
    renderWithTheme(
      <MappingExpressionField
        columns={columns}
        destination="Team"
        errors={[]}
        onChange={onChange}
        required={false}
        samples={[]}
        value="{First}"
      />,
    );
    fireEvent.click(screen.getByRole("checkbox", { name: "Team is not mapped" }));
    expect(onChange).toHaveBeenCalledWith(null);
  });

  it("associates diagnostics and samples with the input", () => {
    renderWithTheme(
      <MappingExpressionField
        columns={columns}
        destination="Email"
        errors={["Unknown header"]}
        onChange={vi.fn()}
        required
        samples={["ada@example.com"]}
        value="{Missing}"
      />,
    );
    const input = screen.getByRole("textbox", { name: "Email (required)" });
    expect(input).toHaveAccessibleDescription(expect.stringContaining("Unknown header"));
    expect(input).toHaveAccessibleDescription(expect.stringContaining("ada@example.com"));
  });
});
