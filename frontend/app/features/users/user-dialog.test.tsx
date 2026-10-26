import { act, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { StrictMode } from "react";
import { describe, expect, it, vi } from "vitest";
import { renderWithTheme } from "../../test/render";
import type { ApiRequest } from "../../auth/session";
import type { TeamOptionsState } from "../teams/team-picker";
import type { JobRoleOptionsState } from "../job-roles/job-role-picker";
import type { User } from "./model";
import { REPORTING_CYCLE_MESSAGE } from "../../reporting-cycle";
import {
  ADMINISTRATOR_REQUIRED_MESSAGE,
  SELF_ADMIN_CHANGE_NOT_ALLOWED_MESSAGE,
} from "./administrator-policy";
import { UserDialog } from "./user-dialog";

type SaveStatus =
  | "success"
  | "reporting-cycle"
  | "administrator-required"
  | "self-admin-change-not-allowed"
  | "failure";

const ada = {
  id: "ada",
  fullName: "Ada",
  email: "ada@example.com",
  managerId: null,
  teamId: null,
  jobRoleId: "role",
  supplierName: "External Partners Ltd",
  roles: ["USER"],
} as User;
const administrator = { ...ada, roles: ["USER", "ADMIN"] } as User;
const request = vi.fn<ApiRequest>().mockResolvedValue({ kind: "access-denied" });
const catalogues: { teamsState: TeamOptionsState; jobRolesState: JobRoleOptionsState } = {
  teamsState: { status: "loaded", teams: [] },
  jobRolesState: { status: "loaded", jobRoles: [{ id: "role", name: "Engineer" }] },
};

describe("UserDialog", () => {
  it("populates editing, submits supplier input, prevents email changes, and keeps USER when ADMIN is toggled", async () => {
    const onSubmit = vi.fn().mockResolvedValue("success");
    const onClose = vi.fn();
    renderWithTheme(
      <UserDialog
        mode="edit"
        initialUser={ada}
        onDelete={vi.fn()}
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
      jobRoleId: "role",
      supplierName: "New Supplier",
      roles: ["USER", "ADMIN"],
    });
  });

  it("prevents an administrator from removing their own access without blocking ordinary edits", async () => {
    const onSubmit = vi.fn().mockResolvedValue("success");
    renderWithTheme(
      <UserDialog
        mode="edit"
        initialUser={administrator}
        currentUserId={administrator.id}
        onDelete={vi.fn()}
        {...catalogues}
        request={request}
        onSubmit={onSubmit}
        onClose={vi.fn()}
      />,
    );

    expect(screen.getByRole("checkbox", { name: "ADMIN" })).toBeChecked();
    expect(screen.getByRole("checkbox", { name: "ADMIN" })).toBeDisabled();
    expect(screen.getByText("You cannot remove your own administrator access.")).toBeInTheDocument();
    const name = screen.getByRole("textbox", { name: "Name" });
    expect(name).toBeEnabled();
    expect(screen.getByRole("button", { name: "Save changes" })).toBeEnabled();
    fireEvent.change(name, { target: { value: "Ada Byron" } });
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));
    await waitFor(() => expect(onSubmit).toHaveBeenCalledWith(expect.objectContaining({
      fullName: "Ada Byron",
      roles: ["USER", "ADMIN"],
    })));
  });

  it("keeps another administrator's access editable", () => {
    renderWithTheme(
      <UserDialog
        mode="edit"
        initialUser={administrator}
        currentUserId="another-administrator"
        onDelete={vi.fn()}
        {...catalogues}
        request={request}
        onSubmit={vi.fn()}
        onClose={vi.fn()}
      />,
    );

    expect(screen.getByRole("checkbox", { name: "ADMIN" })).toBeEnabled();
    expect(screen.queryByText("You cannot remove your own administrator access.")).toBeNull();
  });

  it("closes after a successful save in Strict Mode", async () => {
    const onClose = vi.fn();
    renderWithTheme(
      <StrictMode>
        <UserDialog
          mode="edit"
          initialUser={ada}
          onDelete={vi.fn()}
          {...catalogues}
          request={request}
          onSubmit={vi.fn().mockResolvedValue("success")}
          onClose={onClose}
        />
      </StrictMode>,
    );

    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    await waitFor(() => expect(onClose).toHaveBeenCalledOnce());
  });

  it("creates a fresh draft with editable email and required USER role", async () => {
    const onSubmit = vi.fn().mockResolvedValue("success");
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
    const role = screen.getByRole("combobox", { name: "Job role" });
    fireEvent.focus(role);
    fireEvent.change(role, { target: { value: "Eng" } });
    fireEvent.click(await screen.findByRole("option", { name: "Engineer" }));
    fireEvent.click(screen.getByRole("button", { name: "Create" }));
    await waitFor(() =>
      expect(onSubmit).toHaveBeenCalledWith({
        fullName: "Ada",
        email: "ada@example.com",
        managerId: null,
        teamId: null,
        jobRoleId: "role",
        supplierName: null,
        roles: ["USER"],
      }),
    );
  });

  it("disables all saving and close actions while pending and retains draft on failure", async () => {
    let resolve!: (saved: SaveStatus) => void;
    const onSubmit = vi.fn(
      () =>
        new Promise<SaveStatus>((next) => {
          resolve = next;
        }),
    );
    const onClose = vi.fn();
    renderWithTheme(
      <UserDialog
        mode="edit"
        initialUser={ada}
        onDelete={vi.fn()}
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
    expect(screen.getByRole("button", { name: "Delete" })).toBeDisabled();
    expect(screen.getByRole("button", { name: "Cancel" })).toBeDisabled();
    fireEvent.keyDown(screen.getByRole("dialog"), { key: "Escape" });
    expect(onClose).not.toHaveBeenCalled();
    await act(async () => resolve("failure"));
    expect(screen.getByRole("alert")).toHaveTextContent("We couldn’t save this user.");
    expect(screen.getByRole("textbox", { name: "Name" })).toHaveValue("Ada Byron");
    expect(screen.getByRole("button", { name: "Save changes" })).toBeEnabled();
  });

  it("does not close a different page when a pending save resolves after unmount", async () => {
    let resolve!: (saved: SaveStatus) => void;
    const onSubmit = vi.fn(
      () =>
        new Promise<SaveStatus>((next) => {
          resolve = next;
        }),
    );
    const onClose = vi.fn();
    const { unmount } = renderWithTheme(
      <UserDialog
        mode="edit"
        initialUser={ada}
        onDelete={vi.fn()}
        {...catalogues}
        request={request}
        onSubmit={onSubmit}
        onClose={onClose}
      />,
    );

    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));
    expect(onSubmit).toHaveBeenCalledOnce();
    unmount();
    await act(async () => resolve("success"));

    expect(onClose).not.toHaveBeenCalled();
  });

  it("blocks an unresolved role until a valid replacement is selected", async () => {
    const onSubmit = vi.fn().mockResolvedValue("success");
    renderWithTheme(
      <UserDialog
        mode="edit"
        initialUser={{ ...ada, managerId: "manager", teamId: "team", jobRoleId: "missing-role" }}
        onDelete={vi.fn()}
        {...catalogues}
        request={request}
        onSubmit={onSubmit}
        onClose={vi.fn()}
      />,
    );
    await screen.findByText(/couldn’t resolve this manager/i);
    expect(screen.getByRole("button", { name: "Save changes" })).toBeDisabled();
    fireEvent.click(screen.getByRole("button", { name: "Clear team" }));
    const roleAlert = (await screen.findByText(/reload the page or contact an administrator/i))
      .closest("[role='alert']");
    expect(within(roleAlert as HTMLElement).queryByRole("button")).not.toBeInTheDocument();
    const role = screen.getByRole("combobox", { name: "Job role" });
    fireEvent.focus(role);
    fireEvent.change(role, { target: { value: "Eng" } });
    fireEvent.click(await screen.findByRole("option", { name: "Engineer" }));
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));
    await waitFor(() =>
      expect(onSubmit).toHaveBeenCalledWith(
        expect.objectContaining({ managerId: "manager", teamId: null, jobRoleId: "role" }),
      ),
    );
  });

  it("requires a loaded role before saving a provisioned user", async () => {
    const onSubmit = vi.fn().mockResolvedValue("success");
    renderWithTheme(
      <UserDialog
        mode="edit"
        initialUser={{ ...ada, jobRoleId: null }}
        onDelete={vi.fn()}
        {...catalogues}
        request={request}
        onSubmit={onSubmit}
        onClose={vi.fn()}
      />,
    );

    expect(screen.getByRole("button", { name: "Save changes" })).toBeDisabled();
    const role = screen.getByRole("combobox", { name: "Job role" });
    fireEvent.focus(role);
    fireEvent.change(role, { target: { value: "Eng" } });
    fireEvent.click(await screen.findByRole("option", { name: "Engineer" }));
    expect(screen.getByRole("button", { name: "Save changes" })).toBeEnabled();
  });

  it("blocks saving until both catalogues have loaded", () => {
    renderWithTheme(
      <UserDialog
        mode="edit"
        initialUser={ada}
        onDelete={vi.fn()}
        teamsState={{ status: "loading" }}
        jobRolesState={{ status: "error" }}
        request={request}
        onSubmit={vi.fn()}
        onClose={vi.fn()}
      />,
    );
    expect(screen.getByRole("button", { name: "Save changes" })).toBeDisabled();
  });

  it("keeps a reporting-cycle failure open, retains its draft, and clears it on resubmit", async () => {
    let resolveRetry!: (status: SaveStatus) => void;
    const onSubmit = vi.fn()
      .mockResolvedValueOnce("reporting-cycle")
      .mockReturnValueOnce(new Promise<SaveStatus>((resolve) => {
        resolveRetry = resolve;
      }));
    const onClose = vi.fn();
    renderWithTheme(
      <UserDialog
        mode="edit"
        initialUser={ada}
        onDelete={vi.fn()}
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

    expect(await screen.findByRole("alert")).toHaveTextContent(REPORTING_CYCLE_MESSAGE);
    expect(onClose).not.toHaveBeenCalled();
    expect(screen.getByRole("textbox", { name: "Name" })).toHaveValue("Ada Byron");

    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));
    expect(screen.queryByRole("alert")).toBeNull();

    await act(async () => resolveRetry("failure"));
    expect(screen.getByRole("alert")).toHaveTextContent("We couldn’t save this user. Please try again.");
  });

  it.each([
    ["administrator-required", ADMINISTRATOR_REQUIRED_MESSAGE],
    ["self-admin-change-not-allowed", SELF_ADMIN_CHANGE_NOT_ALLOWED_MESSAGE],
  ] as const)("keeps a %s policy failure open with its trusted local message", async (status, message) => {
    const onClose = vi.fn();
    renderWithTheme(
      <UserDialog
        mode="edit"
        initialUser={ada}
        onDelete={vi.fn()}
        {...catalogues}
        request={request}
        onSubmit={vi.fn().mockResolvedValue(status)}
        onClose={onClose}
      />,
    );

    fireEvent.change(screen.getByRole("textbox", { name: "Name" }), {
      target: { value: "Ada Byron" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(message);
    expect(onClose).not.toHaveBeenCalled();
    expect(screen.getByRole("textbox", { name: "Name" })).toHaveValue("Ada Byron");
  });

  it("keeps thrown save failures generic", async () => {
    renderWithTheme(
      <UserDialog
        mode="edit"
        initialUser={ada}
        onDelete={vi.fn()}
        {...catalogues}
        request={request}
        onSubmit={vi.fn().mockRejectedValue(new Error("private detail"))}
        onClose={vi.fn()}
      />,
    );

    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    expect(await screen.findByRole("alert")).toHaveTextContent("We couldn’t save this user. Please try again.");
    expect(screen.queryByText("private detail")).toBeNull();
  });

  it("shows an enabled delete action for another user in edit mode", () => {
    const onDelete = vi.fn();
    renderWithTheme(
      <UserDialog
        mode="edit"
        initialUser={ada}
        currentUserId="another-user"
        {...catalogues}
        request={request}
        onSubmit={vi.fn()}
        onDelete={onDelete}
        onClose={vi.fn()}
      />,
    );

    fireEvent.click(screen.getByRole("button", { name: "Delete" }));

    expect(onDelete).toHaveBeenCalledOnce();
  });

  it("keeps self-delete visible but disabled and omits deletion in create mode", () => {
    const editor = renderWithTheme(
      <UserDialog
        mode="edit"
        initialUser={ada}
        currentUserId={ada.id}
        {...catalogues}
        request={request}
        onSubmit={vi.fn()}
        onDelete={vi.fn()}
        onClose={vi.fn()}
      />,
    );

    expect(screen.getByRole("button", { name: "Delete" })).toBeDisabled();
    editor.unmount();

    renderWithTheme(
      <UserDialog
        mode="create"
        {...catalogues}
        request={request}
        onSubmit={vi.fn()}
        onClose={vi.fn()}
      />,
    );
    expect(screen.queryByRole("button", { name: "Delete" })).toBeNull();
  });
});
