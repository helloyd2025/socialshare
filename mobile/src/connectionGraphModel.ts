import type { HandoffPlace, SavedPlace, UserBook } from "./types.ts";
export type GraphNode = {
  key: string;
  kind: "book" | "place" | "snapshot";
  label: string;
  book?: UserBook;
  place?: SavedPlace;
  snapshot?: HandoffPlace;
};
export type GraphEdge = {
  key: string;
  from: string;
  to: string;
  kind: "storage" | "handoff";
  visibility?: HandoffPlace["visibility"];
};
export function placeGraph(books: UserBook[], places: SavedPlace[]) {
  const nodes: GraphNode[] = [
    ...books.map((book) => ({
      key: `book:${book.id}`,
      kind: "book" as const,
      label: book.title,
      book,
    })),
    ...places.map((place) => ({
      key: `place:${place.id}`,
      kind: "place" as const,
      label: place.place.label,
      place,
    })),
  ];
  const edges: GraphEdge[] = [];
  for (const book of books) {
    const from = `book:${book.id}`;
    const storage = places.find(
      (p) =>
        p.storageLocationId != null && p.storageLocationId === book.locationId,
    );
    if (storage)
      edges.push({
        key: `${from}:storage`,
        from,
        to: `place:${storage.id}`,
        kind: "storage",
      });
    // Prefer identity: moving a source must never detach its graph edge.
    const source =
      book.handoffSourcePlaceId != null
        ? places.find((p) => p.id === book.handoffSourcePlaceId)
        : book.handoffSourcePlace &&
          places.find(
            (p) =>
              p.place.visibility === "PUBLIC" &&
              p.place.lat === book.handoffSourcePlace!.lat &&
              p.place.lon === book.handoffSourcePlace!.lon &&
              p.place.address === book.handoffSourcePlace!.address,
          );
    if (source)
      edges.push({
        key: `${from}:handoff`,
        from,
        to: `place:${source.id}`,
        kind: "handoff",
        visibility: book.handoffPlace?.visibility,
      });
    else if (book.handoffPlace) {
      const key = `snapshot:${book.id}`;
      nodes.push({
        key,
        kind: "snapshot",
        label: book.handoffPlace.label,
        snapshot: book.handoffPlace,
      });
      edges.push({
        key: `${from}:handoff`,
        from,
        to: key,
        kind: "handoff",
        visibility: book.handoffPlace.visibility,
      });
    }
  }
  return { nodes, edges };
}
export function graphSelection(
  graph: ReturnType<typeof placeGraph>,
  query: string,
  kind: string,
) {
  const edges = graph.edges.filter((e) => kind === "ALL" || e.kind === kind);
  const term = query.trim().toLocaleLowerCase();
  if (!term) return { nodes: graph.nodes, edges };
  const matched = new Set(
    graph.nodes
      .filter((n) => n.label.toLocaleLowerCase().includes(term))
      .map((n) => n.key),
  );
  const connections = edges.filter(
    (e) => matched.has(e.from) || matched.has(e.to),
  );
  const keys = new Set([
    ...matched,
    ...connections.flatMap((e) => [e.from, e.to]),
  ]);
  return {
    nodes: graph.nodes.filter((n) => keys.has(n.key)),
    edges: connections,
  };
}
