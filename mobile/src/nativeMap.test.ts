import test from "node:test";
import assert from "node:assert/strict";
import vm from "node:vm";
import {
  nativeMapDocument,
  nativeMapState,
  nativeMapUpdate,
  readNativeMapEvent,
} from "./nativeMapDocument.ts";

const props = {
  center: { lat: 37.5665, lon: 126.978 },
  selected: null,
  onSelect() {},
};

test("native map bridge rejects malformed and out-of-range locations without accepting arbitrary payloads", () => {
  for (const message of [
    "not json",
    "null",
    "[]",
    '{"type":"navigate","url":"file:///private"}',
    '{"type":"select","point":{"lat":91,"lon":0}}',
    '{"type":"center","point":{"lat":"37","lon":126}}',
    "x".repeat(1025),
  ])
    assert.equal(readNativeMapEvent(message), null);
  assert.deepEqual(
    readNativeMapEvent(
      '{"type":"select","point":{"lat":0,"lon":0,"secret":"ignored"}}',
    ),
    { type: "select", point: { lat: 0, lon: 0 } },
  );
});

test("native map serializes only coordinates and lock state and rejects invalid area geometry", () => {
  const state = nativeMapState({
    ...props,
    readOnly: true,
    center: { ...props.center, label: "</script><script>bad()</script>" },
  } as typeof props);
  assert.equal(state.locked, true);
  assert.equal(JSON.stringify(state).includes("script"), false);
  assert.throws(() =>
    nativeMapState({ ...props, center: { lat: NaN, lon: 1 } }),
  );
  assert.throws(() =>
    nativeMapState({
      ...props,
      area: { south: 38, north: 37, west: 126, east: 127 },
    }),
  );
});

function runtime(extra = {}) {
  const html = nativeMapDocument({ ...props, ...extra });
  const scripts = [...html.matchAll(/<script>([\s\S]*?)<\/script>/g)];
  for (const script of scripts) new vm.Script(script[1]);
  const events: unknown[] = [];
  const callbacks: Record<string, (event?: unknown) => void> = {};
  const tiles: Record<string, () => void> = {};
  const pins: unknown[] = [];
  let views = 0;
  let fits = 0;
  const map = {
    setView() {
      views++;
      return map;
    },
    zoomControl: { setPosition() {} },
    getZoom() {
      return 14;
    },
    getCenter() {
      return { lat: 37.57, lng: 126.98 };
    },
    on(event: string, handler: (event?: unknown) => void) {
      callbacks[event] = handler;
      return map;
    },
    fitBounds() {
      fits++;
    },
    invalidateSize() {},
  };
  const layer = {
    on(event: string, handler: () => void) {
      tiles[event] = handler;
      return layer;
    },
    addTo() {
      return layer;
    },
  };
  const context = vm.createContext({
    window: {
      ReactNativeWebView: {
        postMessage(data: string) {
          events.push(JSON.parse(data));
        },
      },
    },
    L: {
      map: () => map,
      tileLayer: () => layer,
      circleMarker(point: unknown) {
        pins.push(point);
        return {
          addTo() {
            return this;
          },
          remove() {},
        };
      },
      rectangle() {
        return {
          addTo() {
            return this;
          },
          remove() {},
          getBounds() {
            return [];
          },
        };
      },
    },
  });
  vm.runInContext(scripts[1][1], context);
  return {
    html,
    events,
    callbacks,
    tiles,
    pins,
    context,
    views: () => views,
    fits: () => fits,
  };
}

test("bundled map emits tap and viewport coordinates, updates its pin without resetting pan, and reflects tile failures", () => {
  const app = runtime();
  assert.deepEqual(app.events, [
    { type: "ready" },
    { type: "center", point: { lat: 37.57, lon: 126.98 } },
  ]);
  app.callbacks.click({ latlng: { lat: 37.5, lng: 126.9 } });
  assert.deepEqual(app.events.at(-1), {
    type: "select",
    point: { lat: 37.5, lon: 126.9 },
  });
  vm.runInContext(
    nativeMapUpdate({ ...props, selected: { lat: 37.5, lon: 126.9 } }),
    app.context,
  );
  assert.equal(app.views(), 1);
  assert.deepEqual(
    app.pins.map((p) => Array.from(p as number[])),
    [[37.5, 126.9]],
  );
  app.tiles.tileerror();
  assert.deepEqual(app.events.at(-1), { type: "tileError" });
  app.tiles.tileload();
  assert.deepEqual(app.events.at(-1), { type: "tileReady" });
  app.callbacks.moveend();
  assert.deepEqual(app.events.at(-1), {
    type: "center",
    point: { lat: 37.57, lon: 126.98 },
  });
});

test("read-only area previews show a region instead of a precise pin and cannot emit a selection", () => {
  const app = runtime({
    readOnly: true,
    selected: props.center,
    area: { south: 37.55, north: 37.6, west: 126.95, east: 127 },
  });
  app.callbacks.click({ latlng: { lat: 37.5, lng: 126.9 } });
  assert.equal(
    app.events.some((e: any) => e.type === "select"),
    false,
  );
  assert.equal(app.pins.length, 0);
  assert.equal(app.fits(), 1);
});

test("native map includes local Leaflet and its license, permits HTTPS map images, and loads no external scripts", () => {
  const { html } = runtime();
  assert.equal(html.includes("<script src="), false);
  assert.match(html, /BSD 2-Clause License/);
  assert.match(html, /OpenStreetMap<\/a> contributors/);
  assert.match(html, /https:\/\/tile\.openstreetmap\.org/);
  assert.match(html, /connect-src 'none'/);
});
