import { test } from "node:test";
import assert from "node:assert/strict";
import { placeGraph, graphSelection } from "./connectionGraphModel.ts";
import type { SavedPlace, UserBook } from "./types.ts";
const point = {
  visibility: "PUBLIC" as const,
  label: "station",
  address: "exact private address",
  lat: 37.561234,
  lon: 126.981234,
};
const places: SavedPlace[] = [
  { id: 1, place: point, storageLocationId: 10 },
  { id: 2, place: { ...point, label: "unused" } },
];
const books: UserBook[] = [
  {
    id: 101,
    title: "precise book",
    author: "a",
    publisher: "p",
    isbn13: "1",
    status: "AVAILABLE",
    shareType: "RENT",
    loanPeriodDays: 14,
    locationId: 10,
    handoffSourcePlaceId: 1,
    handoffSourcePlace: point,
    handoffPlace: point,
  },
  {
    id: 102,
    title: "coarse book",
    author: "a",
    publisher: "p",
    isbn13: "2",
    status: "AVAILABLE",
    shareType: "RENT",
    loanPeriodDays: 14,
    locationId: 10,
    handoffSourcePlaceId: 1,
    handoffSourcePlace: point,
    handoffPlace: {
      ...point,
      visibility: "AREA",
      address: null,
      lat: 37.575,
      lon: 126.975,
    },
  },
];
test("shared position has independent per-book disclosure and two explicit connection roles", () => {
  const graph = placeGraph(books, places);
  assert.equal(graph.edges.length, 4);
  assert.ok(graph.edges.every((e) => e.to === "place:1"));
  assert.deepEqual(
    graph.edges.filter((e) => e.kind === "handoff").map((e) => e.visibility),
    ["PUBLIC", "AREA"],
  );
  assert.ok(graph.nodes.some((n) => n.key === "place:2"));
});
test("source identity survives private coordinate edits and equal coordinates do not merge other IDs", () => {
  const moved = places.map((p) =>
    p.id === 1 ? { ...p, place: { ...p.place, lat: 38, address: "moved" } } : p,
  );
  const graph = placeGraph(books, moved);
  assert.ok(
    graph.edges
      .filter((e) => e.kind === "handoff")
      .every((e) => e.to === "place:1"),
  );
  assert.equal(
    graph.nodes.find((n) => n.key === "book:102")!.book!.handoffPlace!.address,
    null,
  );
});
test("legacy coarse public snapshot never becomes an inferred exact personal source", () => {
  const graph = placeGraph(
    [{ ...books[1], handoffSourcePlaceId: null, handoffSourcePlace: null }],
    places,
  );
  const edge = graph.edges.find((e) => e.kind === "handoff")!;
  assert.equal(edge.to, "snapshot:102");
  assert.equal(graph.nodes.find((n) => n.key === edge.to)!.kind, "snapshot");
});
test("search retains matching nodes and their immediate connections and role filter keeps unused positions", () => {
  const graph = placeGraph(books, places);
  const result = graphSelection(graph, "coarse book", "handoff");
  assert.deepEqual(
    result.nodes.map((n) => n.key),
    ["book:102", "place:1"],
  );
  assert.equal(result.edges.length, 1);
  const storage = graphSelection(graph, "", "storage");
  assert.equal(storage.edges.length, 2);
  assert.ok(storage.nodes.some((n) => n.key === "place:2"));
});
test("missing source ID is shown as a snapshot even when its public coordinates match an unrelated catalog entry", () => {
  const graph = placeGraph(
    [{ ...books[0], handoffSourcePlaceId: 999 }],
    places,
  );
  assert.equal(
    graph.edges.find((e) => e.kind === "handoff")!.to,
    "snapshot:101",
  );
});
