import { screen, within } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { describe, expect, it } from "vitest";

import type { DirectoryPersonSummary } from "../../api/generated/types.gen";
import { renderWithTheme } from "../../test/render";
import { PersonCard } from "./person-card";

function person(overrides: Partial<DirectoryPersonSummary> = {}): DirectoryPersonSummary {
  return {
    friendlyName: "Ada",
    fullName: "Ada Lovelace",
    jobRole: "Principal Engineer",
    personId: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
    positionId: "118f09e0-7c21-7a12-9c4e-1f41d80e147b",
    snippet: "Distributed systems",
    team: "Platform",
    ...overrides,
  };
}

describe("PersonCard", () => {
  it("links the permitted summary with a photo and useful visible facts", () => {
    renderWithTheme(
      <MemoryRouter>
        <PersonCard
          person={person({
            photoUrl: "/api/directory/people/018f09e0-7c21-7a12-9c4e-1f41d80e147b/photo",
          })}
        />
      </MemoryRouter>,
    );

    const link = screen.getByRole("link", { name: /Ada/ });
    expect(link).toHaveAttribute("href", "/directory/people/018f09e0-7c21-7a12-9c4e-1f41d80e147b");
    expect(within(link).getByRole("img", { name: "Ada" })).toHaveAttribute(
      "src",
      "/api/directory/people/018f09e0-7c21-7a12-9c4e-1f41d80e147b/photo",
    );
    expect(link).toHaveTextContent("Principal Engineer");
    expect(link).toHaveTextContent("Platform");
    expect(link).toHaveTextContent("Distributed systems");
  });

  it("uses initials and omits absent hidden facts without placeholders", () => {
    renderWithTheme(
      <MemoryRouter>
        <PersonCard person={person({ friendlyName: "", snippet: null, team: null })} />
      </MemoryRouter>,
    );

    const link = screen.getByRole("link", { name: /Ada Lovelace/ });
    expect(link).toHaveTextContent("AL");
    expect(link).not.toHaveTextContent("Team");
    expect(link).not.toHaveTextContent("Not provided");
    expect(link).not.toHaveTextContent("Hidden");
  });
});
