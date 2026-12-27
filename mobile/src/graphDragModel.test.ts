import { test } from "node:test";
import assert from "node:assert/strict";
import {
  contains,
  intersect,
  dragFrame,
  graphPoint,
  dropTarget,
  edgeScroll,
  movedEnough,
  type DropTarget,
} from "./graphDragModel.ts";
const viewport = { x: 40, y: 200, width: 300, height: 470 },
  clip = { x: 40, y: 200, width: 300, height: 370 };
const place = {
  id: 8,
  active: true,
  place: {
    visibility: "PUBLIC" as const,
    label: "target",
    address: "exact",
    lat: 37,
    lon: 127,
  },
};
const targets: DropTarget[] = [
  { x: 438, y: 64, width: 204, height: 132, place },
];
test("drop uses viewport and both scroll offsets; a desktop or touch drag resolves the same exact target", () => {
  const pointer = { x: 40 + 438 - 250 + 50, y: 200 + 64 - 20 + 60 };
  assert.deepEqual(graphPoint(pointer, viewport, { x: 250, y: 20 }), {
    x: 488,
    y: 124,
  });
  assert.equal(
    dropTarget(pointer, viewport, clip, { x: 250, y: 20 }, targets),
    8,
  );
  assert.equal(
    dropTarget(pointer, viewport, clip, { x: 0, y: 20 }, targets),
    null,
  );
});
test("dropping outside the graph or over inactive/coarse/unknown nodes cannot produce a target", () => {
  assert.equal(
    dropTarget({ x: 350, y: 290 }, viewport, clip, { x: 250, y: 0 }, targets),
    null,
  );
  const p = { x: 290, y: 300 };
  for (const changed of [
    { ...place, active: false },
    { ...place, place: { ...place.place, visibility: "AREA" as const } },
    { ...place, place: { ...place.place, address: "" } },
  ])
    assert.equal(
      dropTarget(p, viewport, clip, { x: 250, y: 0 }, [
        { ...targets[0], place: changed },
      ]),
      null,
    );
  assert.equal(
    dropTarget({ x: NaN, y: 300 }, viewport, clip, { x: 250, y: 0 }, targets),
    null,
  );
});
test("edge scrolling pans mobile graphs toward hidden targets and clamps at all content boundaries", () => {
  let offset = 0;
  for (let i = 0; i < 60; i++)
    offset = edgeScroll(298, 0, 300, offset, 656, 300);
  assert.equal(offset, 356);
  assert.equal(edgeScroll(2, 0, 300, 0, 656, 300), 0);
  assert.equal(edgeScroll(150, 0, 300, 80, 656, 300), 80);
  assert.equal(edgeScroll(340, 0, 300, 80, 656, 300), 80);
  assert.equal(edgeScroll(298, 0, 300, 0, 200, 300), 0);
  assert.ok(edgeScroll(2, 0, 300, 80, 656, 300) < 80);
});
test("mobile canvas shrinks below the navigation clip so all rows remain reachable during a drag", () => {
  const frame = dragFrame(viewport, { x: 0, y: 84, width: 390, height: 582 })!;
  assert.equal(frame.viewport.height, 466);
  assert.equal(frame.clip.y, 200);
  assert.equal(frame.clip.height, 466);
  const top = dragFrame(
    { x: 40, y: 40, width: 300, height: 470 },
    { x: 0, y: 84, width: 390, height: 582 },
  )!;
  assert.equal(top.viewport.y, 40);
  assert.equal(top.clip.y, 84);
  assert.equal(
    dragFrame(viewport, { x: 800, y: 0, width: 100, height: 100 }),
    null,
  );
  assert.equal(
    intersect(viewport, { x: 900, y: 900, width: 10, height: 10 }),
    null,
  );
});
test("tap and cancelled/no-motion gestures are distinct from an actual drag", () => {
  assert.equal(movedEnough({ x: 10, y: 10 }, { x: 13, y: 12 }), false);
  assert.equal(movedEnough({ x: 10, y: 10 }, { x: 18, y: 10 }), true);
  assert.equal(contains(clip, { x: clip.x + clip.width, y: clip.y }), false);
});
