import { screen } from "@testing-library/react";
import { createRoutesStub, Outlet } from "react-router";
import { describe, expect, it } from "vitest";

import { AppShell } from "../components/app-shell";
import { renderWithTheme } from "../test/render";
import { NotFoundRoute } from "./not-found";

function RootStub() {
  return (
    <AppShell>
      <Outlet />
    </AppShell>
  );
}

describe("NotFoundRoute", () => {
  it("renders a themed recovery route for an unknown client URL", () => {
    const RoutesStub = createRoutesStub([
      {
        path: "/",
        Component: RootStub,
        children: [{ path: "*", Component: NotFoundRoute }],
      },
    ]);

    renderWithTheme(<RoutesStub initialEntries={["/missing/page"]} />);

    expect(screen.getByRole("banner")).toHaveTextContent("Simple Org Chart");
    expect(
      screen.getByRole("heading", { level: 1, name: "Page not found" }),
    ).toBeInTheDocument();
    expect(
      screen.getByText("The page you’re looking for doesn’t exist or has moved."),
    ).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Return home" })).toHaveAttribute(
      "href",
      "/",
    );
  });
});
