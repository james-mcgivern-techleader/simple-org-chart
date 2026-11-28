import { beforeEach, describe, expect, it } from "vitest";

import { createPendingConfirmationStore } from "./pending-confirmation";

const userKey = "user-import.pending-confirmation";
const organisationKey = "organisation-import.pending-confirmation";
const pending = {
  previewId: "018f1f4e-7b2a-7c00-8000-000000000002",
  etag: '"strong-etag"',
  idempotencyKey: "00000000-0000-4000-8000-000000000021",
};

describe("shared pending confirmation storage", () => {
  beforeEach(() => sessionStorage.clear());

  it.each([userKey, organisationKey])("round-trips the exact tuple under %s", (storageKey) => {
    const store = createPendingConfirmationStore(storageKey);
    store.save(pending);
    expect(store.load()).toEqual(pending);
    expect(sessionStorage.getItem(storageKey)).toBe(JSON.stringify(pending));
    store.clear();
    expect(store.load()).toBeNull();
  });

  it.each([
    "not-json",
    JSON.stringify({ ...pending, previewId: "not-a-uuid" }),
    JSON.stringify({ ...pending, previewId: "018f1f4e-7b2a-7c00-0000-00000000000g" }),
    JSON.stringify({ ...pending, etag: `W/${pending.etag}` }),
    JSON.stringify({ ...pending, idempotencyKey: `A${pending.idempotencyKey.slice(1)}` }),
    JSON.stringify({ ...pending, extra: true }),
  ])("removes corrupt persisted state %#", (stored) => {
    const store = createPendingConfirmationStore(userKey);
    sessionStorage.setItem(userKey, stored);
    expect(store.load()).toBeNull();
    expect(sessionStorage.getItem(userKey)).toBeNull();
  });

  it("reuses the API identifier and strong ETag formats for recovery storage", () => {
    const store = createPendingConfirmationStore(userKey);
    const stored = { ...pending, previewId: pending.previewId.toUpperCase(), etag: '""' };
    store.save(stored);
    expect(store.load()).toEqual(stored);
  });

  it("round-trips backend-valid UUIDs with nonstandard version and variant bits", () => {
    const store = createPendingConfirmationStore(userKey);
    const stored = {
      ...pending,
      previewId: "80000000-0000-0000-0000-000000000001",
      idempotencyKey: "80000000-0000-0000-0000-000000000002",
    };
    store.save(stored);
    expect(store.load()).toEqual(stored);
  });

  it("keeps configured storage keys independent and rejects invalid saves", () => {
    const users = createPendingConfirmationStore(userKey);
    const organisation = createPendingConfirmationStore(organisationKey);
    users.save(pending);
    expect(organisation.load()).toBeNull();
    expect(() => organisation.save({ ...pending, etag: `W/${pending.etag}` })).toThrow(
      "Invalid pending import confirmation",
    );
  });
});
