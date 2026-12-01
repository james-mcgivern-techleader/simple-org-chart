import { fireEvent, screen } from "@testing-library/react";
import { useState } from "react";
import { describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import { CommaSeparatedTagField } from "./comma-separated-tag-field";

function TagFieldHarness({
  onValuesChange = vi.fn(),
  resetKey: initialResetKey = '"profile-1"',
  values: initialValues = [],
}: {
  onValuesChange?: (values: string[]) => void;
  resetKey?: string;
  values?: string[];
}) {
  const [values, setValues] = useState(initialValues);
  const [resetKey, setResetKey] = useState(initialResetKey);
  const [rerender, setRerender] = useState(0);
  return (
    <>
      <CommaSeparatedTagField
        label="Skills"
        onValuesChange={(next) => {
          onValuesChange(next);
          setValues(next);
        }}
        resetKey={resetKey}
        values={values}
      />
      <button
        onClick={() => {
          setResetKey('"profile-2"');
          setValues(["PostgreSQL", "React"]);
        }}
        type="button"
      >
        Load next resource
      </button>
      <button onClick={() => setRerender((current) => current + 1)} type="button">
        Rerender {rerender}
      </button>
    </>
  );
}

describe("CommaSeparatedTagField", () => {
  it("preserves a trailing comma and space while typing", () => {
    renderWithTheme(<TagFieldHarness />);

    const skills = screen.getByRole("textbox", { name: "Skills" });
    fireEvent.change(skills, { target: { value: "Java, " } });

    expect(skills).toHaveValue("Java, ");
  });

  it("emits trimmed ordered values while retaining the raw text", () => {
    const onValuesChange = vi.fn();
    renderWithTheme(<TagFieldHarness onValuesChange={onValuesChange} />);

    const skills = screen.getByRole("textbox", { name: "Skills" });
    fireEvent.change(skills, { target: { value: "Java, " } });
    fireEvent.change(skills, { target: { value: "Java,  PostgreSQL" } });

    expect(onValuesChange).toHaveBeenLastCalledWith(["Java", "PostgreSQL"]);
    expect(skills).toHaveValue("Java,  PostgreSQL");
  });

  it("omits empty entries from a comma-separated list", () => {
    const onValuesChange = vi.fn();
    renderWithTheme(<TagFieldHarness onValuesChange={onValuesChange} />);

    fireEvent.change(screen.getByRole("textbox", { name: "Skills" }), {
      target: { value: " Java ,, PostgreSQL, " },
    });

    expect(onValuesChange).toHaveBeenLastCalledWith(["Java", "PostgreSQL"]);
  });

  it("resets raw text when the server resource changes", () => {
    renderWithTheme(<TagFieldHarness resetKey={'"profile-1"'} values={["Java"]} />);

    fireEvent.change(screen.getByRole("textbox", { name: "Skills" }), {
      target: { value: "Java, " },
    });
    fireEvent.click(screen.getByRole("button", { name: "Load next resource" }));

    expect(screen.getByRole("textbox", { name: "Skills" })).toHaveValue("PostgreSQL, React");
  });

  it("does not erase a trailing delimiter during a same-resource parent rerender", () => {
    renderWithTheme(<TagFieldHarness />);

    const skills = screen.getByRole("textbox", { name: "Skills" });
    fireEvent.change(skills, { target: { value: "Java," } });
    fireEvent.click(screen.getByRole("button", { name: "Rerender 0" }));

    expect(skills).toHaveValue("Java,");
  });
});
