import { screen, within } from "@testing-library/react";
import { describe, expect, it } from "vitest";

import type { DirectoryFieldValue } from "../../api/generated/types.gen";
import { renderWithTheme } from "../../test/render";
import { PersonFieldValue } from "./person-field-value";

const definitionId = "018f09e0-7c21-7a12-9c4e-1f41d80e147b";
const optionId = "118f09e0-7c21-7a12-9c4e-1f41d80e147b";

function base(stableKey: string, label: string) {
  return { definitionId, stableKey, label };
}

describe("PersonFieldValue", () => {
  it.each<DirectoryFieldValue>([
    { ...base("bio", "Bio"), type: "text", value: "Builds resilient systems" },
    { ...base("skills", "Skills"), type: "tags", values: ["Java", "PostgreSQL"] },
    { ...base("budget", "Budget"), type: "decimal", value: "1200.50" },
    { ...base("mentor", "Mentor"), type: "boolean", value: true },
    { ...base("startDate", "Start date"), type: "date", value: "2024-02-29" },
    { ...base("email", "Email"), type: "email", value: "ada@example.com" },
    { ...base("phone", "Phone"), type: "phone", value: "+44 20 1234 5678" },
    {
      ...base("specialism", "Specialism"),
      type: "singleSelect",
      value: { id: optionId, label: "Reliability" },
    },
    {
      ...base("regions", "Regions"),
      type: "multiSelect",
      values: [{ id: optionId, label: "Europe" }],
    },
  ])("renders the $type field variant safely", (field) => {
    renderWithTheme(<PersonFieldValue field={field} />);

    const group = screen.getByRole("group", { name: field.label });
    expect(group).toHaveTextContent(field.label);
    expect(group.textContent?.trim().length).toBeGreaterThan(field.label.length);
  });

  it("links only HTTPS URL values in a new isolated browsing context", () => {
    const https = {
      ...base("portfolio", "Portfolio"),
      type: "url" as const,
      value: "https://example.com/ada",
    };
    const rendered = renderWithTheme(<PersonFieldValue field={https} />);

    expect(screen.getByRole("link", { name: "https://example.com/ada" })).toHaveAttribute(
      "rel",
      "noopener noreferrer",
    );
    expect(screen.getByRole("link", { name: "https://example.com/ada" })).toHaveAttribute(
      "target",
      "_blank",
    );

    rendered.rerender(
      <PersonFieldValue field={{ ...https, value: "http://example.com/insecure" }} />,
    );
    expect(screen.queryByRole("link")).not.toBeInTheDocument();
    expect(screen.getByText("http://example.com/insecure")).toBeInTheDocument();
  });

  it("renders labelled HTTPS profile links and leaves unsafe links inert", () => {
    renderWithTheme(
      <PersonFieldValue
        field={{
          ...base("links", "Links"),
          type: "links",
          values: [
            {
              id: optionId,
              label: "LinkedIn",
              type: "LINKEDIN",
              url: "https://linkedin.com/in/ada",
            },
            { id: definitionId, label: "Legacy", type: "OTHER", url: "http://example.com" },
          ],
        }}
      />,
    );

    const group = screen.getByRole("group", { name: "Links" });
    const linkedIn = within(group).getByRole("link", { name: "LinkedIn" });
    expect(linkedIn).toHaveAttribute("href", "https://linkedin.com/in/ada");
    expect(linkedIn).toHaveAttribute("rel", "noopener noreferrer");
    expect(within(group).queryByRole("link", { name: "Legacy" })).not.toBeInTheDocument();
    expect(within(group).getByText("Legacy")).toBeInTheDocument();
  });
});
