import { screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";

import { AppShell } from "../components/app-shell";
import { renderWithTheme } from "../test/render";
import HomeRoute from "./home";

describe("HomeRoute", () => {
  it("renders the product frame and non-interactive foundation message", () => {
    renderWithTheme(
      <AppShell>
        <HomeRoute />
      </AppShell>,
    );

    const banner = screen.getByRole("banner");
    expect(banner).toHaveTextContent("Simple Org Chart");
    expect(banner).toHaveTextContent("Foundation");

    const main = screen.getByRole("main");
    expect(main).toHaveTextContent("Organisation clarity");
    expect(
      screen.getByRole("heading", { level: 1, name: "See the shape of your team" }),
    ).toBeInTheDocument();
    expect(main).toHaveTextContent(
      "A practical home for people, reporting lines, and teams.",
    );
    expect(main).toHaveTextContent("People");
    expect(main).toHaveTextContent("Teams");
    expect(main).toHaveTextContent("Structure");
    expect(screen.queryByRole("link")).toBeNull();
    expect(screen.queryByRole("button")).toBeNull();
  });
});
