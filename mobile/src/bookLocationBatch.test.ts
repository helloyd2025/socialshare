import { test } from "node:test";
import assert from "node:assert/strict";
import {
  batchCounts,
  batchRequest,
  moveDemoBooks,
  validateMove,
  validateMoveSelection,
} from "./bookLocationBatch.ts";
import { Api } from "./api.ts";
import type { UserBook, SavedPlace } from "./types.ts";
const raw = {
  visibility: "PUBLIC" as const,
  label: "new exact place",
  address: "new private address",
  lat: 38.611234,
  lon: 128.011234,
  availability: "private catalog note",
};
const target: SavedPlace = {
  id: 20,
  place: raw,
  storageLocationId: 200,
  active: true,
};
const base: UserBook = {
  id: 1,
  title: "one",
  isbn13: "1",
  author: "a",
  publisher: "p",
  status: "AVAILABLE",
  shareType: "RENT",
  loanPeriodDays: 14,
  comment: "keep me",
  locationId: 10,
  updated_at: "2030-01-01T12:00:00.123456",
  handoffSourcePlaceId: 1,
  handoffPlace: {
    visibility: "PUBLIC",
    label: "old",
    address: "old",
    lat: 37,
    lon: 127,
    availability: "old public note",
  },
};
const books: UserBook[] = [
  base,
  {
    ...base,
    id: 2,
    handoffPlace: { ...base.handoffPlace!, visibility: "AREA", address: null },
  },
  { ...base, id: 3, handoffPlace: null },
  { ...base, id: 4, status: "HIDDEN" },
];
test("bulk storage movement affects only selected books and keeps per-book public snapshots and sharing policy", () => {
  const next = moveDemoBooks(books, books.slice(0, 2), target, "STORAGE", "");
  for (let i = 0; i < 2; i++) {
    assert.equal(next[i].locationId, 200);
    assert.equal(next[i].handoffPlace, books[i].handoffPlace);
    assert.equal(next[i].handoffSourcePlaceId, 1);
    assert.equal(next[i].comment, "keep me");
    assert.equal(next[i].loanPeriodDays, 14);
  }
  assert.equal(next[2], books[2]);
  assert.equal(next[3], books[3]);
});
test("bulk handoff/both preserves independent scopes, discards public AREA address, keeps unset private and never copies private notes", () => {
  const next = moveDemoBooks(
    books,
    books.slice(0, 3),
    target,
    "BOTH",
    "new broad region",
  );
  assert.equal(next[0].handoffPlace!.address, raw.address);
  assert.equal(next[1].handoffPlace!.visibility, "AREA");
  assert.equal(next[1].handoffPlace!.address, null);
  assert.notEqual(next[1].handoffPlace!.lat, raw.lat);
  assert.equal(next[1].handoffPlace!.label, "new broad region");
  assert.equal(next[2].handoffPlace, null);
  for (const book of next.slice(0, 3)) {
    assert.equal(book.locationId, 200);
    assert.equal(book.handoffSourcePlaceId, 20);
    assert.equal(book.handoffSourcePlace!.address, raw.address);
  }
  assert.equal(
    JSON.stringify(next[1].handoffPlace).includes(raw.address),
    false,
  );
  assert.equal(
    JSON.stringify(next[1].handoffPlace).includes("private catalog note"),
    false,
  );
  assert.equal(next[3], books[3]);
  const handoff = moveDemoBooks(books, [books[0]], target, "HANDOFF", "");
  assert.equal(handoff[0].locationId, 10);
});
test("invalid bulk selection cannot mutate books and requires a valid target and broad label", () => {
  const snapshot = JSON.stringify(books);
  assert.throws(() => validateMove([], target, "STORAGE", ""));
  assert.throws(() => validateMove([base, base], target, "STORAGE", ""));
  assert.throws(() =>
    validateMove([{ ...base, status: "LOANED" }], target, "STORAGE", ""),
  );
  assert.throws(() =>
    validateMove([base], { ...target, active: false }, "STORAGE", ""),
  );
  assert.throws(() => validateMove([books[1]], target, "HANDOFF", ""));
  assert.equal(JSON.stringify(books), snapshot);
});
test("bulk request keeps server revision timestamps and exact target snapshot and only confirms intentional exact disclosure", () => {
  const request = batchRequest(books.slice(0, 3), target, "BOTH", "new region");
  assert.equal(request.books[0].updatedAt, base.updated_at);
  assert.equal(request.expectedTarget, raw);
  assert.equal(request.confirmExactDisclosure, true);
  assert.equal(request.areaLabel, "new region");
  assert.equal(
    batchRequest([base], target, "STORAGE", "").confirmExactDisclosure,
    false,
  );
  assert.throws(() =>
    batchRequest([{ ...base, updated_at: undefined }], target, "STORAGE", ""),
  );
  assert.deepEqual(batchCounts(books.slice(0, 3), "BOTH"), {
    public: 1,
    area: 1,
    unset: 1,
  });
});
test("bulk API sends one atomic request instead of per-book writes", async () => {
  const calls: { url: string; body: unknown }[] = [];
  const api = new Api("https://example.test", async (url, options) => {
    calls.push({ url: String(url), body: JSON.parse(String(options?.body)) });
    return Response.json({ changedBooks: 2 });
  });
  await api.moveBookLocations(
    batchRequest(books.slice(0, 2), target, "BOTH", "new region"),
  );
  assert.equal(calls.length, 1);
  assert.equal(
    new URL(calls[0].url).pathname,
    "/api/v1/user-books/inventory/locations/batch",
  );
});

test("a drop can preview an AREA book before its region label is entered but cannot commit it", () => {
  assert.doesNotThrow(() => validateMoveSelection([books[1]], target));
  assert.throws(() => batchRequest([books[1]], target, "BOTH", ""));
  assert.throws(() => moveDemoBooks(books, [books[1]], target, "BOTH", ""));
});
