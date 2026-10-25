import { act, fireEvent, screen, waitFor } from "@testing-library/react";
import { StrictMode } from "react";
import { describe, expect, it, vi } from "vitest";
import { renderWithTheme } from "../../test/render";
import type { ApiRequest } from "../../auth/session";
import type { TeamOptionsState } from "../teams/team-picker";
import type { JobRoleOptionsState } from "../job-roles/job-role-picker";
import type { User } from "./model";
import { UserDialog } from "./user-dialog";

const ada = {
  id: "ada",
  fullName: "Ada",
  email: "ada@example.com",
  managerId: null,
  teamId: null,
  jobRoleId: null,
  supplierName: "External Partners Ltd",
  roles: ["USER"],
} as User;
const request = vi.fn<ApiRequest>().mockResolvedValue({ kind: "access-denied" });
const catalogues: { teamsState: TeamOptionsState; jobRolesState: JobRoleOptionsState } = {
  teamsState: { status: "loaded", teams: [] },
  jobRolesState: { status: "loaded", jobRoles: [] },
};

describe("UserDialog", () => {
  it("populates editing, submits supplier input, prevents email changes, and keeps USER when ADMIN is toggled", async () => {
    const onSubmit = vi.fn().mockResolvedValue(true);
    const onClose = vi.fn();
    renderWithTheme(
      <UserDialog
        mode="edit"
        initialUser={ada}
        {...catalogues}
        request={request}
        onSubmit={onSubmit}
        onClose={onClose}
      />,
    );
    expect(screen.getByRole("textbox", { name: "Name" })).toHaveValue("Ada");
    expect(screen.getByRole("textbox", { name: "Supplier name" })).toHaveValue("External Partners Ltd");
    expect(screen.getByRole("textbox", { name: "Supplier name" })).toHaveAttribute("maxlength", "200");
    expect(screen.getByRole("textbox", { name: "Email" })).toBeDisabled();
    fireEvent.change(screen.getByRole("textbox", { name: "Supplier name" }), {
      target: { value: "New Supplier" },
    });
    expect(screen.getByRole("checkbox", { name: "USER" })).toBeDisabled();
    fireEvent.click(screen.getByRole("checkbox", { name: "ADMIN" }));
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));
    await waitFor(() => expect(onClose).toHaveBeenCalledOnce());
    expect(onSubmit).toHaveBeenCalledWith({
      fullName: "Ada",
      email: "ada@example.com",
      managerId: null,
      teamId: null,
      jobRoleId: null,
      supplierName: "New Supplier",
      roles: ["USER", "ADMIN"],
    });
  });

  it("closes after a successful save in Strict Mode", async () => {
    const onClose = vi.fn();
    renderWithTheme(
      <StrictMode>
        <UserDialog
          mode="edit"
          initialUser={ada}
          {...catalogues}
          request={request}
          onSubmit={vi.fn().mockResolvedValue(true)}
          onClose={onClose}
        />
      </StrictMode>,
    );

    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    await waitFor(() => expect(onClose).toHaveBeenCalledOnce());
  });

  it("creates a fresh draft with editable email and required USER role", async () => {
    const onSubmit = vi.fn().mockResolvedValue(true);
    renderWithTheme(
      <UserDialog
        mode="create"
        {...catalogues}
        request={request}
        onSubmit={onSubmit}
        onClose={vi.fn()}
      />,
    );
    expect(screen.getByRole("textbox", { name: "Email" })).toBeEnabled();
    expect(screen.getByRole("textbox", { name: "Supplier name" })).toHaveValue("");
    expect(screen.getByRole("textbox", { name: "Supplier name" })).toHaveAttribute("maxlength", "200");
    fireEvent.change(screen.getByRole("textbox", { name: "Name" }), { target: { value: "Ada" } });
    fireEvent.change(screen.getByRole("textbox", { name: "Email" }), {
      target: { value: "ada@example.com" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Create" }));
    await waitFor(() =>
      expect(onSubmit).toHaveBeenCalledWith({
        fullName: "Ada",
        email: "ada@example.com",
        managerId: null,
        teamId: null,
        jobRoleId: null,
        supplierName: null,
        roles: ["USER"],
      }),
    );
  });

  it("disables all saving and close actions while pending and retains draft on failure", async () => {
    let resolve!: (saved: boolean) => void;
    const onSubmit = vi.fn(
      () =>
        new Promise<boolean>((next) => {
          resolve = next;
        }),
    );
    const onClose = vi.fn();
    renderWithTheme(
      <UserDialog
        mode="edit"
        initialUser={ada}
        {...catalogues}
        request={request}
        onSubmit={onSubmit}
        onClose={onClose}
      />,
    );
    fireEvent.change(screen.getByRole("textbox", { name: "Name" }), {
      target: { value: "Ada Byron" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));
    expect(screen.getByRole("button", { name: "Saving…" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Cancel" })).toBeDisabled();
    fireEvent.keyDown(screen.getByRole("dialog"), { key: "Escape" });
    expect(onClose).not.toHaveBeenCalled();
    await act(async () => resolve(false));
    expect(screen.getByRole("alert")).toHaveTextContent("We couldn’t save this user.");
    expect(screen.getByRole("textbox", { name: "Name" })).toHaveValue("Ada Byron");
    expect(screen.getByRole("button", { name: "Save changes" })).toBeEnabled();
  });

  it("does not close a different page when a pending save resolves after unmount", async () => {
    let resolve!: (saved: boolean) => void;
    const onSubmit = vi.fn(
      () =>
        new Promise<boolean>((next) => {
          resolve = next;
        }),
    );
    const onClose = vi.fn();
    const { unmount } = renderWithTheme(
      <UserDialog
        mode="edit"
        initialUser={ada}
        {...catalogues}
        request={request}
        onSubmit={onSubmit}
        onClose={onClose}
      />,
    );

    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));
    expect(onSubmit).toHaveBeenCalledOnce();
    unmount();
    await act(async () => resolve(true));

    expect(onClose).not.toHaveBeenCalled();
  });

  it("preserves unresolved references until explicitly cleared", async () => {
    const onSubmit = vi.fn().mockResolvedValue(true);
    renderWithTheme(
      <UserDialog
        mode="edit"
        initialUser={{ ...ada, managerId: "manager", teamId: "team", jobRoleId: "role" }}
        {...catalogues}
        request={request}
        onSubmit={onSubmit}
        onClose={vi.fn()}
      />,
    );
    await screen.findByText(/couldn’t resolve this manager/i);
    expect(screen.getByRole("button", { name: "Save changes" })).toBeDisabled();
    fireEvent.click(screen.getByRole("button", { name: "Clear team" }));
    fireEvent.click(screen.getByRole("button", { name: "Clear job role" }));
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));
    await waitFor(() =>
      expect(onSubmit).toHaveBeenCalledWith(
        expect.objectContaining({ managerId: "manager", teamId: null, jobRoleId: null }),
      ),
    );
  });

  it("blocks saving until both catalogues have loaded", () => {
    renderWithTheme(
      <UserDialog
        mode="edit"
        initialUser={ada}
        teamsState={{ status: "loading" }}
        jobRolesState={{ status: "error" }}
        request={request}
        onSubmit={vi.fn()}
        onClose={vi.fn()}
      />,
    );
    expect(screen.getByRole("button", { name: "Save changes" })).toBeDisabled();
  });
});
