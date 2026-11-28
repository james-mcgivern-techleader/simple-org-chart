import { fireEvent, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import { OrganisationImportUpload } from "./organisation-import-upload";

describe("OrganisationImportUpload", () => {
  it("defaults to ERROR and submits the sole selected file without browser metadata validation", () => {
    const onUpload = vi.fn();
    renderWithTheme(<OrganisationImportUpload busy={false} onUpload={onUpload} />);

    expect(
      screen.getByText(
        /position structure and occupancy follow the position declarations under every policy/i,
      ),
    ).toBeInTheDocument();
    expect(screen.getByRole("radio", { name: "Error on existing emails" })).toBeChecked();
    const file = new File(["{}"], "portable-data", { type: "text/plain" });
    fireEvent.change(screen.getByLabelText("JSON file"), { target: { files: [file] } });
    fireEvent.click(screen.getByRole("button", { name: "Upload JSON" }));

    expect(onUpload).toHaveBeenCalledWith(file, "ERROR");
  });

  it("warns that a replacement affects only the in-progress workflow and keeps fatal issues visible", () => {
    renderWithTheme(
      <OrganisationImportUpload
        busy={false}
        replacement
        onUpload={vi.fn()}
        issues={[
          {
            code: "MALFORMED_JSON",
            location: null,
            message: "The JSON document is malformed.",
          },
        ]}
      />,
    );

    expect(screen.getByRole("alert", { name: "Replace import workflow" })).toHaveTextContent(
      "replaces the in-progress workflow, not your organisation data",
    );
    expect(screen.getByRole("alert", { name: "Upload errors" })).toHaveTextContent(
      "The JSON document is malformed.",
    );
  });

  it("disables every replacement control while another workflow mutation is in progress", () => {
    const onCancelReplacement = vi.fn();
    renderWithTheme(
      <OrganisationImportUpload
        busy
        replacement
        onCancelReplacement={onCancelReplacement}
        onUpload={vi.fn()}
      />,
    );

    expect(screen.getByLabelText("JSON file")).toBeDisabled();
    expect(screen.getByRole("radio", { name: "Error on existing emails" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Uploading…" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Cancel replacement" })).toBeDisabled();
  });

  it("resets local file and strategy state when the authoritative workflow identity changes", () => {
    const page = renderWithTheme(
      <OrganisationImportUpload busy={false} key="draft-1" onUpload={vi.fn()} />,
    );
    fireEvent.change(screen.getByLabelText("JSON file"), {
      target: { files: [new File(["{}"], "first.json")] },
    });
    fireEvent.click(screen.getByRole("radio", { name: "Replace existing person fields" }));
    expect(screen.getByRole("button", { name: "Upload JSON" })).toBeEnabled();

    page.rerender(<OrganisationImportUpload busy={false} key="preview-2" onUpload={vi.fn()} />);
    expect(screen.getByRole("radio", { name: "Error on existing emails" })).toBeChecked();
    expect(screen.getByRole("button", { name: "Upload JSON" })).toBeDisabled();
  });
});
