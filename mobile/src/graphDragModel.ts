import type { SavedPlace } from "./types.ts";
export type Point2 = { x: number; y: number };
export type Rect = Point2 & { width: number; height: number };
export type DropTarget = Rect & { place: SavedPlace };
export function contains(r: Rect, p: Point2) {
  return (
    Number.isFinite(p.x) &&
    Number.isFinite(p.y) &&
    p.x >= r.x &&
    p.y >= r.y &&
    p.x < r.x + r.width &&
    p.y < r.y + r.height
  );
}
export function intersect(a: Rect, b: Rect): Rect | null {
  const x = Math.max(a.x, b.x),
    y = Math.max(a.y, b.y),
    right = Math.min(a.x + a.width, b.x + b.width),
    bottom = Math.min(a.y + a.height, b.y + b.height);
  return right > x && bottom > y
    ? { x, y, width: right - x, height: bottom - y }
    : null;
}
export function dragFrame(container: Rect, host: Rect) {
  const viewport = {
    ...container,
    height: Math.max(
      0,
      Math.min(container.height, host.y + host.height - container.y),
    ),
  };
  const clip = intersect(viewport, host);
  return clip ? { viewport, clip } : null;
}
export function graphPoint(
  pointer: Point2,
  viewport: Rect,
  scroll: Point2,
): Point2 {
  return {
    x: pointer.x - viewport.x + scroll.x,
    y: pointer.y - viewport.y + scroll.y,
  };
}
export function dropTarget(
  pointer: Point2,
  viewport: Rect,
  clip: Rect,
  scroll: Point2,
  targets: DropTarget[],
) {
  if (!contains(clip, pointer)) return null;
  const local = graphPoint(pointer, viewport, scroll);
  return (
    targets.find(
      (t) =>
        t.place.active !== false &&
        t.place.place.visibility === "PUBLIC" &&
        !!t.place.place.address?.trim() &&
        contains(t, local),
    )?.place.id ?? null
  );
}
export function edgeScroll(
  pointer: number,
  start: number,
  size: number,
  offset: number,
  content: number,
  viewportSize: number,
) {
  const margin = Math.min(48, size / 3),
    pos = pointer - start;
  if (pos < 0 || pos >= size) return offset;
  const speed =
    pos < margin
      ? -12 * (1 - pos / margin)
      : pos > size - margin
        ? 12 * (1 - (size - pos) / margin)
        : 0;
  return Math.max(
    0,
    Math.min(Math.max(0, content - viewportSize), offset + speed),
  );
}
export const movedEnough = (a: Point2, b: Point2) =>
  Math.hypot(a.x - b.x, a.y - b.y) >= 8;
