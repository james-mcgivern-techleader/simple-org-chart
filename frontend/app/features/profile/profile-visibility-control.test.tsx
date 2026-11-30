import { fireEvent, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import { ProfileVisibilityControl } from "./profile-visibility-control";
import { profileDefinitions } from "./test-profile-document";

describe("ProfileVisibilityControl", () => {
  it("does not offer privacy for an empty value", () => {
    renderWithTheme(
      <ProfileVisibilityControl
        definition={profileDefinitions[2]}
        hidden={false}
        onHiddenChange={vi.fn()}
        populated={false}
      />,
    );
    expect(screen.queryByRole("switch")).toBeNull();
    expect(screen.queryByText("Always visible")).toBeNull();
  });

  it("shows Always visible for a populated locked field", () => {
    renderWithTheme(
      <ProfileVisibilityControl
        definition={profileDefinitions[0]}
        hidden={false}
        onHiddenChange={vi.fn()}
        populated
      />,
    );
    expect(screen.getByText("Always visible")).toBeInTheDocument();
    expect(screen.queryByRole("switch")).toBeNull();
  });

  it("lets the owner hide only a populated hideable value from the employee directory", () => {
    const onHiddenChange = vi.fn();
    renderWithTheme(
      <ProfileVisibilityControl
        definition={profileDefinitions[2]}
        hidden={false}
        onHiddenChange={onHiddenChange}
        populated
      />,
    );
    const control = screen.getByRole("switch", {
      name: "Hide Short text from employee directory",
    });
    expect(control).not.toBeChecked();
    fireEvent.click(control);
    expect(onHiddenChange).toHaveBeenCalledWith(true);
  });
});
