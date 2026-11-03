import { beforeEach, describe, expect, it } from "vitest";

import {
  clearPendingImportConfirmation,
  loadPendingImportConfirmation,
  savePendingImportConfirmation,
} from "./pending-confirmation";

const pending = {
  previewId: "018f1f4e-7b2a-7c00-8000-000000000002",
  etag: '"Abcdefghijklmnopqrstuvwxyz0123456789_-abcde"',
  idempotencyKey: "00000000-0000-4000-8000-000000000021",
};

describe("pending import confirmation storage", () => {
  beforeEach(() => sessionStorage.clear());

  it("round-trips only a canonical preview UUID, strong ETag, and canonical idempotency UUID", () => {
    savePendingImportConfirmation(pending);
    expect(loadPendingImportConfirmation()).toEqual(pending);
    expect(Object.values(JSON.parse(sessionStorage.getItem("user-import.pending-confirmation")!)))
      .toEqual([pending.previewId, pending.etag, pending.idempotencyKey]);
    clearPendingImportConfirmation();
    expect(loadPendingImportConfirmation()).toBeNull();
  });

  it.each([
    "not-json",
    JSON.stringify({ ...pending, previewId: pending.previewId.toUpperCase() }),
    JSON.stringify({ ...pending, etag: `W/${pending.etag}` }),
    JSON.stringify({ ...pending, idempotencyKey: "A0000000-0000-4000-8000-000000000021" }),
    JSON.stringify({ ...pending, csv: "Ada,ada@example.com" }),
  ])("clears corrupted or over-broad stored data %#", (value) => {
    sessionStorage.setItem("user-import.pending-confirmation", value);
    expect(loadPendingImportConfirmation()).toBeNull();
    expect(sessionStorage.getItem("user-import.pending-confirmation")).toBeNull();
  });
});
