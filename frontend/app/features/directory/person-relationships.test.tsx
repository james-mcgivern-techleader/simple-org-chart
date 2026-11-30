import { fireEvent, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router";
import { describe, expect, it, vi } from "vitest";

import type { ApiRequestResult } from "../../auth/session";
import type { DirectoryPersonSummary } from "../../api/generated/types.gen";
import { renderWithTheme } from "../../test/render";
import { PersonRelationships } from "./person-relationships";

const session = vi.hoisted(() => ({ request: vi.fn() }));

vi.mock("../../auth/session-context", () => ({
  useSession: () => ({ request: session.request }),
}));

const personId = "018f09e0-7c21-7a12-9c4e-1f41d80e147b";

function person(id: string, name: string): DirectoryPersonSummary {
  return {
    friendlyName: name,
    fullName: `${name} Example`,
    jobRole: "Engineer",
    personId: id,
    positionId: id.replace(/^./u, "9"),
    snippet: null,
    team: null,
  };
}

function jsonResult(payload: unknown, status = 200): ApiRequestResult {
  return { kind: "success", response: new Response(JSON.stringify(payload), { status }) };
}

function deferred<T>(): { promise: Promise<T>; resolve: (value: T) => void } {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((resolver) => {
    resolve = resolver;
  });
  return { promise, resolve };
}

describe("PersonRelationships", () => {
  it("links the manager chain, direct reports, and peers to stable person routes", () => {
    renderWithTheme(
      <MemoryRouter initialEntries={[`/directory/people/${personId}?query=Ada&page=2`]}>
        <PersonRelationships
          directReports={{
            items: [person("218f09e0-7c21-7a12-9c4e-1f41d80e147b", "Grace")],
            total: 1,
          }}
          managerChain={{
            items: [person("318f09e0-7c21-7a12-9c4e-1f41d80e147b", "Katherine")],
            total: 1,
          }}
          peers={{ items: [person("418f09e0-7c21-7a12-9c4e-1f41d80e147b", "Alan")], total: 1 }}
          personId={personId}
        />
      </MemoryRouter>,
    );

    expect(screen.getByRole("link", { name: "Katherine" })).toHaveAttribute(
      "href",
      "/directory/people/318f09e0-7c21-7a12-9c4e-1f41d80e147b?query=Ada&page=2",
    );
    expect(screen.getByRole("link", { name: "Grace" })).toHaveAttribute(
      "href",
      "/directory/people/218f09e0-7c21-7a12-9c4e-1f41d80e147b?query=Ada&page=2",
    );
    expect(screen.getByRole("link", { name: "Alan" })).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Manager chain, 1 person" })).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Direct reports, 1 person" })).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Peers, 1 person" })).toBeInTheDocument();
  });

  it("exposes relationship totals without repeating the visible heading", () => {
    renderWithTheme(
      <MemoryRouter initialEntries={[`/directory/people/${personId}`]}>
        <PersonRelationships
          directReports={{
            items: [person("218f09e0-7c21-7a12-9c4e-1f41d80e147b", "Grace")],
            total: 12,
          }}
          managerChain={{
            items: [person("318f09e0-7c21-7a12-9c4e-1f41d80e147b", "Katherine")],
            total: 2,
          }}
          peers={{ items: [person("418f09e0-7c21-7a12-9c4e-1f41d80e147b", "Alan")], total: 4 }}
          personId={personId}
        />
      </MemoryRouter>,
    );

    expect(screen.getByRole("heading", { name: "Manager chain, 2 people" })).toHaveTextContent(
      "Manager chain",
    );
    expect(screen.getByRole("heading", { name: "Direct reports, 12 people" })).toHaveTextContent(
      "Direct reports",
    );
    expect(screen.getByRole("heading", { name: "Peers, 4 people" })).toHaveTextContent("Peers");
  });

  it("keeps the core relationship preview when a later page fails", async () => {
    session.request.mockResolvedValue(jsonResult({}, 503));
    renderWithTheme(
      <MemoryRouter initialEntries={[`/directory/people/${personId}`]}>
        <PersonRelationships
          directReports={{
            items: [person("218f09e0-7c21-7a12-9c4e-1f41d80e147b", "Grace")],
            total: 12,
          }}
          managerChain={{ items: [], total: 0 }}
          peers={{ items: [], total: 0 }}
          personId={personId}
        />
      </MemoryRouter>,
    );

    fireEvent.click(screen.getByRole("button", { name: "Go to direct reports page 2" }));
    expect(await screen.findByText("We couldn’t load this relationship page.")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Grace" })).toBeInTheDocument();
  });

  it("aborts superseded relationship pages and ignores their late responses", async () => {
    const older = deferred<ApiRequestResult>();
    const newer = deferred<ApiRequestResult>();
    session.request.mockReturnValueOnce(older.promise).mockReturnValueOnce(newer.promise);
    renderWithTheme(
      <MemoryRouter initialEntries={[`/directory/people/${personId}`]}>
        <PersonRelationships
          directReports={{
            items: [person("218f09e0-7c21-7a12-9c4e-1f41d80e147b", "Grace")],
            total: 25,
          }}
          managerChain={{ items: [], total: 0 }}
          peers={{ items: [], total: 0 }}
          personId={personId}
        />
      </MemoryRouter>,
    );

    fireEvent.click(screen.getByRole("button", { name: "Go to direct reports page 2" }));
    const olderSignal = session.request.mock.calls[0][1]?.signal;
    fireEvent.click(screen.getByRole("button", { name: "Go to direct reports page 3" }));
    expect(olderSignal?.aborted).toBe(true);

    newer.resolve(
      jsonResult({
        people: [person("418f09e0-7c21-7a12-9c4e-1f41d80e147b", "Alan")],
        page: 2,
        size: 10,
        totalElements: 25,
        totalPages: 3,
      }),
    );
    expect(await screen.findByRole("link", { name: "Alan" })).toBeInTheDocument();
    older.resolve(
      jsonResult({
        people: [person("318f09e0-7c21-7a12-9c4e-1f41d80e147b", "Katherine")],
        page: 1,
        size: 10,
        totalElements: 25,
        totalPages: 3,
      }),
    );
    expect(screen.getByRole("link", { name: "Alan" })).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "Katherine" })).not.toBeInTheDocument();
  });
});
