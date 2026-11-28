import { act, fireEvent, screen, waitFor } from "@testing-library/react";
import { useState, type FormEvent } from "react";
import { describe, expect, it, vi } from "vitest";

import type { ApiRequest, ApiRequestResult } from "../../auth/session";
import { renderWithTheme } from "../../test/render";
import type { UserSearchOption } from "./model";
import { UserSearchAutocomplete } from "./user-search-autocomplete";

const duplicateNames: UserSearchOption[] = [
  {
    id: "018f09e0-7c21-7a12-9c4e-1f41d80e147b",
    fullName: "Sam Lee",
    email: "sam.one@example.com",
    positionId: "018f09e0-7c21-7a12-9c4e-1f41d80e147d",
  },
  {
    id: "018f09e0-7c21-7a12-9c4e-1f41d80e147c",
    fullName: "Sam Lee",
    email: "sam.two@example.com",
    positionId: null,
  },
];

function jsonResult(payload: unknown, status = 200): ApiRequestResult {
  return {
    kind: "success",
    response: new Response(JSON.stringify(payload), {
      status,
      headers: { "Content-Type": "application/json" },
    }),
  };
}

function deferred<T>(): { promise: Promise<T>; resolve: (value: T) => void } {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((resolver) => {
    resolve = resolver;
  });
  return { promise, resolve };
}

function ControlledAutocomplete({
  request,
  onChange = () => undefined,
}: {
  request: ApiRequest;
  onChange?: (value: UserSearchOption | null) => void;
}) {
  const [value, setValue] = useState<UserSearchOption | null>(null);
  return (
    <UserSearchAutocomplete
      disabled={false}
      onChange={(nextValue) => {
        setValue(nextValue);
        onChange(nextValue);
      }}
      request={request}
      value={value}
    />
  );
}

function userInput(): HTMLInputElement {
  return screen.getByRole("combobox", { name: "User name" });
}

describe("UserSearchAutocomplete", () => {
  it("shows transferable initial text and reports edits", () => {
    const onInputValueChange = vi.fn<(value: string) => void>();
    renderWithTheme(
      <UserSearchAutocomplete
        disabled={false}
        initialInputValue="Alice"
        onChange={() => undefined}
        onInputValueChange={onInputValueChange}
        request={vi.fn<ApiRequest>()}
        value={null}
      />,
    );

    expect(userInput()).toHaveValue("Alice");
    fireEvent.change(userInput(), { target: { value: "Alice B" } });
    expect(onInputValueChange).toHaveBeenCalledWith("Alice B");
  });

  it("distinguishes duplicate names with email context without claiming a positioned user has no role", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(duplicateNames));
    renderWithTheme(<ControlledAutocomplete request={request} />);

    fireEvent.change(userInput(), { target: { value: "Sam" } });

    expect(await screen.findByRole("option", { name: /sam.one@example.com/i })).toBeInTheDocument();
    expect(screen.getByRole("option", { name: /sam.two@example.com/i })).toBeInTheDocument();
    expect(screen.queryByText(/No job role/i)).toBeNull();
  });

  it("uses a controlled value and clears it when the selected text is edited", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(duplicateNames));
    const onChange = vi.fn<(value: UserSearchOption | null) => void>();
    renderWithTheme(<ControlledAutocomplete onChange={onChange} request={request} />);

    fireEvent.change(userInput(), { target: { value: "Sam" } });
    const option = await screen.findByRole("option", { name: /sam.one@example.com/i });
    fireEvent.mouseDown(option);
    fireEvent.click(option);
    expect(onChange).toHaveBeenCalledWith(duplicateNames[0]);
    expect(userInput()).toHaveValue("Sam Lee");

    fireEvent.change(userInput(), { target: { value: "Sam Le" } });
    expect(onChange).toHaveBeenLastCalledWith(null);
    expect(userInput()).toHaveValue("Sam Le");
  });

  it("supports keyboard selection without implicitly submitting a containing form", async () => {
    const request = vi.fn<ApiRequest>().mockResolvedValue(jsonResult(duplicateNames));
    const onChange = vi.fn<(value: UserSearchOption | null) => void>();
    const onSubmit = vi.fn<(event: FormEvent<HTMLFormElement>) => void>((event) =>
      event.preventDefault(),
    );
    renderWithTheme(
      <form onSubmit={onSubmit}>
        <ControlledAutocomplete onChange={onChange} request={request} />
      </form>,
    );

    fireEvent.change(userInput(), { target: { value: "Sam" } });
    await screen.findAllByRole("option");
    fireEvent.keyDown(userInput(), { key: "ArrowDown" });
    fireEvent.keyDown(userInput(), { key: "Enter" });

    expect(onChange).toHaveBeenCalledWith(duplicateNames[0]);
    expect(onSubmit).not.toHaveBeenCalled();
  });

  it("shows empty results and retries a failed search", async () => {
    const pending = deferred<ApiRequestResult>();
    const request = vi
      .fn<ApiRequest>()
      .mockResolvedValueOnce(jsonResult({}, 500))
      .mockReturnValueOnce(pending.promise);
    renderWithTheme(<ControlledAutocomplete request={request} />);

    fireEvent.change(userInput(), { target: { value: "Sam" } });
    expect(await screen.findByRole("alert")).toHaveTextContent("We couldn’t search for users");
    fireEvent.click(screen.getByRole("button", { name: "Retry user search" }));
    expect(await screen.findByRole("progressbar", { name: "Searching users" })).toBeInTheDocument();
    await act(async () => pending.resolve(jsonResult([])));
    await waitFor(() => expect(screen.getByText("No users found")).toBeInTheDocument());
  });
});
