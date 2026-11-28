import { fireEvent, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import type { UserImportDraft } from "./model";
import { ImportMapStep } from "./import-map-step";

const id = "018f1f4e-7b2a-7c00-8000-000000000001";
const blankDraft: UserImportDraft = {
  id,
  etag: `"draft:${id}:0"`,
  firstRow: "HEADER",
  parsedRowCount: 2,
  columns: [
    { position: 1, header: "Name", token: "{Name}", samples: ["Ada", "Grace"] },
    { position: 2, header: "Admin", token: "{Admin}", samples: ["false", "true"] },
    { position: 3, header: "Odd{header", token: "#{3}", samples: ["x", "y"] },
  ],
  settings: {
    mappings: {
      fullNameTemplate: null,
      emailTemplate: null,
      jobRoleNameTemplate: null,
      managerEmailTemplate: null,
      teamNameTemplate: null,
      supplierNameTemplate: null,
      isAdminColumn: null,
      fixedIsAdmin: null,
    },
    existingEmailStrategy: "ERROR",
  },
  mappingSamples: {},
  mappingErrors: [],
  clearedMappings: [],
};

describe("ImportMapStep", () => {
  it("starts from blank mappings with explicit required and optional destinations", () => {
    renderWithTheme(
      <ImportMapStep
        busy={false}
        draft={blankDraft}
        onGenerate={vi.fn()}
        onReplaceCsv={vi.fn()}
        onSave={vi.fn()}
      />,
    );
    expect(screen.getByRole("textbox", { name: "Full name (required)" })).toHaveValue("");
    expect(screen.getByRole("checkbox", { name: "Manager email is not mapped" })).toBeChecked();
    expect(screen.getByRole("radio", { name: "Error on existing emails" })).toBeChecked();
    expect(screen.getByRole("button", { name: "Review import" })).toBeDisabled();
  });

  it("saves optional nulls, conflict policy, and fixed administrator values", () => {
    const onSave = vi.fn();
    renderWithTheme(
      <ImportMapStep
        busy={false}
        draft={blankDraft}
        onGenerate={vi.fn()}
        onReplaceCsv={vi.fn()}
        onSave={onSave}
      />,
    );
    fireEvent.click(screen.getByRole("radio", { name: "Fixed administrator value" }));
    fireEvent.click(screen.getByRole("radio", { name: "Administrator: yes" }));
    fireEvent.click(screen.getByRole("radio", { name: "Replace existing users" }));
    expect(onSave).toHaveBeenLastCalledWith(
      expect.objectContaining({
        existingEmailStrategy: "REPLACE",
        mappings: expect.objectContaining({
          fixedIsAdmin: true,
          isAdminColumn: null,
          managerEmailTemplate: null,
        }),
      }),
    );
  });

  it("serializes headed administrator columns without braces and positional fallbacks as tokens", () => {
    const onSave = vi.fn();
    renderWithTheme(
      <ImportMapStep
        busy={false}
        draft={blankDraft}
        onGenerate={vi.fn()}
        onReplaceCsv={vi.fn()}
        onSave={onSave}
      />,
    );
    fireEvent.click(screen.getByRole("radio", { name: "Administrator source column" }));
    fireEvent.mouseDown(screen.getByRole("combobox", { name: "Administrator column" }));
    fireEvent.click(screen.getByRole("option", { name: "Admin" }));
    expect(onSave).toHaveBeenLastCalledWith(
      expect.objectContaining({ mappings: expect.objectContaining({ isAdminColumn: "Admin" }) }),
    );
    fireEvent.mouseDown(screen.getByRole("combobox", { name: "Administrator column" }));
    fireEvent.click(screen.getByRole("option", { name: "Odd{header" }));
    expect(onSave).toHaveBeenLastCalledWith(
      expect.objectContaining({ mappings: expect.objectContaining({ isAdminColumn: "#{3}" }) }),
    );
  });

  it("shows server diagnostics and enables generation only for the accepted complete settings", () => {
    const complete = {
      ...blankDraft,
      settings: {
        mappings: {
          ...blankDraft.settings.mappings,
          fullNameTemplate: "{Name}",
          emailTemplate: "email@example.com",
          jobRoleNameTemplate: "Engineer",
          fixedIsAdmin: false,
        },
        existingEmailStrategy: "SKIP" as const,
      },
      mappingSamples: { FULL_NAME: ["Ada", "Grace"] },
    };
    const onGenerate = vi.fn();
    const { rerender } = renderWithTheme(
      <ImportMapStep
        busy={false}
        draft={complete}
        onGenerate={onGenerate}
        onReplaceCsv={vi.fn()}
        onSave={vi.fn()}
      />,
    );
    expect(screen.getByText("Ada · Grace", { selector: "span" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Review import" })).toBeEnabled();
    fireEvent.click(screen.getByRole("button", { name: "Review import" }));
    expect(onGenerate).toHaveBeenCalledOnce();
    rerender(
      <ImportMapStep
        busy={false}
        draft={{
          ...complete,
          mappingErrors: [
            {
              code: "INVALID_TEMPLATE",
              phase: "MAPPING",
              recordNumber: null,
              field: "EMAIL",
              sourceHeader: null,
              sourceColumn: null,
              message: "Import mapping template is invalid",
            },
          ],
        }}
        onGenerate={onGenerate}
        onReplaceCsv={vi.fn()}
        onSave={vi.fn()}
      />,
    );
    expect(screen.getByRole("alert")).toHaveTextContent("Import mapping template is invalid");
    expect(screen.getByRole("button", { name: "Review import" })).toBeDisabled();
  });

  it("offers source replacement", () => {
    const onReplaceCsv = vi.fn();
    renderWithTheme(
      <ImportMapStep
        busy={false}
        draft={blankDraft}
        onGenerate={vi.fn()}
        onReplaceCsv={onReplaceCsv}
        onSave={vi.fn()}
      />,
    );
    fireEvent.click(screen.getByRole("button", { name: "Replace CSV" }));
    expect(onReplaceCsv).toHaveBeenCalledOnce();
  });
});
