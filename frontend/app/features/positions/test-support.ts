import { vi } from "vitest";
import type { AdminPositionOption, Position, PositionOption } from "./model";
export const ids = {
  vacant: "018f09e0-7c21-7a12-9c4e-1f41d80e1481",
  occupied: "018f09e0-7c21-7a12-9c4e-1f41d80e1482",
  role: "018f09e0-7c21-7a12-9c4e-1f41d80e1483",
  otherRole: "018f09e0-7c21-7a12-9c4e-1f41d80e1484",
  team: "018f09e0-7c21-7a12-9c4e-1f41d80e1485",
  user: "018f09e0-7c21-7a12-9c4e-1f41d80e1486",
};
export const person = {
  id: ids.user,
  fullName: "Ada Lovelace",
  email: "ada@example.com",
};
export const positions: Position[] = [
  {
    id: ids.vacant,
    jobRoleId: ids.role,
    teamId: null,
    managerPositionId: null,
    occupant: null,
  },
  {
    id: ids.occupied,
    jobRoleId: ids.otherRole,
    teamId: ids.team,
    managerPositionId: ids.vacant,
    occupant: person,
  },
];
export const jobRolesState = {
  status: "loaded" as const,
  jobRoles: [
    { id: ids.role, name: "Director" },
    { id: ids.otherRole, name: "Engineer" },
  ],
};
export const teamsState = {
  status: "loaded" as const,
  teams: [{ id: ids.team, name: "Platform", colour: "#123456", teamSize: 1 }],
};
export const options: AdminPositionOption[] = [
  { ...positions[0], jobRoleName: "Director", teamName: null },
  { ...positions[1], jobRoleName: "Engineer", teamName: "Platform" },
];
export const pickerOptions: PositionOption[] = [
  { id: ids.vacant, fullName: null, jobRole: "Director", team: null },
  { id: ids.occupied, fullName: person.fullName, jobRole: "Engineer", team: "Platform" },
];
export const session = {
  authenticated: true,
  profileComplete: true,
  user: { ...person, roles: ["USER", "ADMIN"] },
};
export function json(payload: unknown, status = 200): Response {
  return new Response(JSON.stringify(payload), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}
export function deferred<T>() {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((next) => {
    resolve = next;
  });
  return { promise, resolve };
}
export function mockFetch(
  handle?: (path: string, init?: RequestInit) => Response | Promise<Response> | undefined,
  admin = true,
) {
  // eslint-disable-next-line complexity -- shared fixture routes intentionally stay explicit
  const fetch = vi.fn((path: string, init?: RequestInit) => {
    if (path === "/api/session")
      return Promise.resolve(
        json({
          ...session,
          user: {
            ...session.user,
            roles: admin ? ["USER", "ADMIN"] : ["USER"],
          },
        }),
      );
    if (path === "/api/csrf")
      return Promise.resolve(
        json({
          parameterName: "_csrf",
          headerName: "X-CSRF-TOKEN",
          token: "token",
        }),
      );
    const custom = handle?.(path, init);
    if (custom !== undefined) return Promise.resolve(custom);
    if (path === "/api/positions" && (init?.method ?? "GET") === "GET")
      return Promise.resolve(json(positions));
    if (path === "/api/position-options" && (init?.method ?? "GET") === "GET")
      return Promise.resolve(json(pickerOptions));
    if (path === "/api/job-roles") return Promise.resolve(json(jobRolesState.jobRoles));
    if (path === "/api/teams") return Promise.resolve(json(teamsState.teams));
    throw new Error(`Unexpected request ${init?.method} ${path}`);
  });
  vi.stubGlobal("fetch", async (input: RequestInfo | URL, init?: RequestInit) => {
    if (input instanceof Request) {
      const path = new URL(input.url).pathname + new URL(input.url).search;
      return fetch(path, {
        method: input.method,
        signal: input.signal,
        body: input.method === "GET" ? undefined : await input.text(),
      });
    }
    return fetch(String(input), init);
  });
  return fetch;
}
