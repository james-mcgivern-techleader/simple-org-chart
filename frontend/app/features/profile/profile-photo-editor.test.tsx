import { fireEvent, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { renderWithTheme } from "../../test/render";
import { ProfilePhotoEditor } from "./profile-photo-editor";

const createObjectURL = vi.fn<(blob: Blob) => string>();
const revokeObjectURL = vi.fn<(url: string) => void>();

describe("ProfilePhotoEditor", () => {
  beforeEach(() => {
    createObjectURL
      .mockReset()
      .mockReturnValueOnce("blob:first")
      .mockReturnValueOnce("blob:second");
    revokeObjectURL.mockReset();
    vi.stubGlobal(
      "URL",
      class extends URL {
        static createObjectURL = createObjectURL;
        static revokeObjectURL = revokeObjectURL;
      },
    );
  });

  afterEach(() => vi.unstubAllGlobals());

  it("shows initials, previews replacements, and revokes every local object URL", () => {
    const view = renderWithTheme(
      <ProfilePhotoEditor
        fullName="Ada Lovelace"
        onRemove={vi.fn().mockResolvedValue(true)}
        onUpload={vi.fn().mockResolvedValue(true)}
        photoUrl={null}
      />,
    );
    expect(screen.getByText("AL")).toBeInTheDocument();
    const input = screen.getByLabelText("Choose profile photo");
    const first = new File(["first"], "first.png", { type: "image/png" });
    const second = new File(["second"], "second.jpg", { type: "image/jpeg" });

    fireEvent.change(input, { target: { files: [first] } });
    expect(screen.getByRole("img", { name: "Profile photo preview" })).toHaveAttribute(
      "src",
      "blob:first",
    );
    fireEvent.change(input, { target: { files: [second] } });
    expect(revokeObjectURL).toHaveBeenCalledWith("blob:first");
    expect(screen.getByRole("img", { name: "Profile photo preview" })).toHaveAttribute(
      "src",
      "blob:second",
    );

    view.unmount();
    expect(revokeObjectURL).toHaveBeenCalledWith("blob:second");
  });

  it("uploads and removes independently with progress and safe errors", async () => {
    let finishUpload!: (value: boolean) => void;
    const onUpload = vi.fn(
      () =>
        new Promise<boolean>((resolve) => {
          finishUpload = resolve;
        }),
    );
    const onRemove = vi.fn().mockResolvedValue(false);
    renderWithTheme(
      <ProfilePhotoEditor
        fullName="Ada Lovelace"
        onRemove={onRemove}
        onUpload={onUpload}
        photoUrl="/api/profile/photo"
      />,
    );
    const file = new File(["photo"], "photo.png", { type: "image/png" });
    fireEvent.change(screen.getByLabelText("Choose profile photo"), {
      target: { files: [file] },
    });
    fireEvent.click(screen.getByRole("button", { name: "Upload selected photo" }));
    expect(screen.getByRole("progressbar", { name: "Updating profile photo" })).toBeInTheDocument();
    expect(onUpload).toHaveBeenCalledWith(file);
    finishUpload(false);
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "We couldn’t upload your photo. Please choose a valid JPEG or PNG and try again.",
    );

    fireEvent.click(screen.getByRole("button", { name: "Remove photo" }));
    await waitFor(() => expect(onRemove).toHaveBeenCalledOnce());
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "We couldn’t remove your photo. Please try again.",
    );
  });
});
