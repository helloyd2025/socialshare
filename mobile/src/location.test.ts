import { test } from "node:test";
import assert from "node:assert/strict";
import {
  readCurrentPosition,
  validPoint,
  type LocationDriver,
} from "./locationModel.ts";

const driver = (override: Partial<LocationDriver> = {}): LocationDriver => ({
  permission: async () => ({ granted: true }),
  services: async () => true,
  position: async () => ({
    coords: { latitude: 37.5, longitude: 127, accuracy: 42 },
  }),
  ...override,
});
test("current position requests permission before services and returns latitude/longitude without swapping", async () => {
  const calls: string[] = [];
  const value = await readCurrentPosition(
    driver({
      permission: async () => {
        calls.push("permission");
        return { granted: true };
      },
      services: async () => {
        calls.push("services");
        return true;
      },
      position: async () => {
        calls.push("position");
        return { coords: { latitude: 37.5, longitude: 127, accuracy: 42 } };
      },
    }),
  );
  assert.deepEqual(calls, ["permission", "services", "position"]);
  assert.deepEqual(value, { lat: 37.5, lon: 127, accuracy: 42 });
});
test("denied permission never reads location and offers map selection", async () => {
  let reads = 0;
  await assert.rejects(
    readCurrentPosition(
      driver({
        permission: async () => ({ granted: false, canAskAgain: true }),
        position: async () => {
          reads++;
          throw new Error("must not run");
        },
      }),
    ),
    /지도에서/,
  );
  assert.equal(reads, 0);
});
test("permanently denied permission explains device settings", async () => {
  await assert.rejects(
    readCurrentPosition(
      driver({
        permission: async () => ({ granted: false, canAskAgain: false }),
      }),
    ),
    /기기 설정/,
  );
});
test("disabled location services never invokes GPS", async () => {
  let reads = 0;
  await assert.rejects(
    readCurrentPosition(
      driver({
        services: async () => false,
        position: async () => {
          reads++;
          throw new Error("must not run");
        },
      }),
    ),
    /위치 서비스가 꺼져/,
  );
  assert.equal(reads, 0);
});
test("GPS timeout rejects with a map fallback instead of hanging", async () => {
  await assert.rejects(
    readCurrentPosition(driver({ position: () => new Promise(() => {}) }), 5),
    /지도에서/,
  );
});
test("invalid GPS values are rejected and zero coordinates remain valid", async () => {
  for (const p of [
    { latitude: NaN, longitude: 127 },
    { latitude: 91, longitude: 127 },
    { latitude: 37, longitude: -181 },
  ]) {
    await assert.rejects(
      readCurrentPosition(driver({ position: async () => ({ coords: p }) })),
      /올바른 위치/,
    );
  }
  assert.deepEqual(
    await readCurrentPosition(
      driver({
        position: async () => ({ coords: { latitude: 0, longitude: 0 } }),
      }),
    ),
    { lat: 0, lon: 0, accuracy: undefined },
  );
  assert.equal(validPoint({ lat: Infinity, lon: 0 }), false);
});
