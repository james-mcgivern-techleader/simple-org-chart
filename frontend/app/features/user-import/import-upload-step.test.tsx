import { fireEvent, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import { ImportUploadStep } from "./import-upload-step";

describe("ImportUploadStep", () => {
  it("defaults to Header row and submits exactly one selected file", () => {
    const onUpload = vi.fn();
    renderWithTheme(<ImportUploadStep busy={false} onUpload={onUpload} />);
    expect(screen.getByRole("radio", { name: "Header row" })).toBeChecked();
    const submit = screen.getByRole("button", { name: "Upload CSV" });
    expect(submit).toBeDisabled();
    const file = new File(["Name\nAda"], "people.csv", { type: "text/csv" });
    fireEvent.change(screen.getByLabelText("CSV file"), { target: { files: [file] } });
    fireEvent.click(submit);
    expect(onUpload).toHaveBeenCalledWith(file, "HEADER");
  });

  it("supports First row is data and disables controls while busy", () => {
    const onUpload = vi.fn();
    const { rerender } = renderWithTheme(<ImportUploadStep busy={false} onUpload={onUpload} />);
    fireEvent.click(screen.getByRole("radio", { name: "First row is data" }));
    const file = new File(["Ada"], "people.csv");
    fireEvent.change(screen.getByLabelText("CSV file"), { target: { files: [file] } });
    fireEvent.click(screen.getByRole("button", { name: "Upload CSV" }));
    expect(onUpload).toHaveBeenCalledWith(file, "DATA");
    rerender(<ImportUploadStep busy onUpload={onUpload} />);
    expect(screen.getByRole("button", { name: "Uploading…" })).toBeDisabled();
  });

  it("warns during replacement and supports cancellation", () => {
    const onCancel = vi.fn();
    renderWithTheme(
      <ImportUploadStep
        busy={false}
        replacement={{ kind: "preview", id: "preview-1" }}
        onCancel={onCancel}
        onUpload={vi.fn()}
      />,
    );
    expect(screen.getByRole("alert")).toHaveTextContent("current import remains available");
    fireEvent.click(screen.getByRole("button", { name: "Cancel replacement" }));
    expect(onCancel).toHaveBeenCalledOnce();
  });

  it("focuses and announces structured upload errors", () => {
    renderWithTheme(
      <ImportUploadStep
        busy={false}
        onUpload={vi.fn()}
        issues={[
          {
            code: "MALFORMED_CSV",
            phase: "FILE",
            recordNumber: null,
            field: null,
            sourceHeader: null,
            sourceColumn: null,
            message: "CSV file is malformed",
          },
        ]}
      />,
    );
    expect(screen.getByRole("alert")).toHaveFocus();
    expect(screen.getByRole("alert")).toHaveTextContent("CSV file is malformed");
  });
});
