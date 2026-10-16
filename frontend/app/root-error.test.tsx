import { screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";

import { RootError } from "./root-error";
import { renderWithTheme } from "./test/render";

describe("RootError", () => {
  it("shows safe fallback copy without exposing exception details", () => {
    renderWithTheme(<RootError error={new Error("database password leaked")} />);

    expect(
      screen.getByRole("heading", { level: 1, name: "Something went wrong" }),
    ).toBeInTheDocument();
    expect(
      screen.getByText("The application could not display this page."),
    ).toBeInTheDocument();
    expect(screen.queryByText("database password leaked")).toBeNull();
  });
});
