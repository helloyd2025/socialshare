import { test } from "node:test";
import assert from "node:assert/strict";
import { Geocoder, formatAddress, parsePlaces } from "./geocoding.ts";

const station = {
  type: "Feature",
  geometry: { type: "Point", coordinates: [126.9698806, 37.5538871] },
  properties: {
    name: "서울역",
    city: "서울특별시",
    district: "청파동",
    street: "청파로",
    housenumber: "378",
    country: "대한민국",
    countrycode: "KR",
  },
};
const response = () =>
  Response.json({ type: "FeatureCollection", features: [station] });
test("place results preserve Korean address fields and convert GeoJSON longitude/latitude correctly", () => {
  const [place] = parsePlaces({ features: [station, station] });
  assert.equal(place.title, "서울역");
  assert.equal(place.address, "서울특별시 청파동 청파로 378");
  assert.equal(place.lat, 37.5538871);
  assert.equal(place.lon, 126.9698806);
  assert.equal(parsePlaces({ features: [station, station] }).length, 1);
  assert.equal(
    formatAddress({
      state: "서울특별시",
      city: "서울특별시",
      street: "세종대로",
      housenumber: "110",
    }),
    "서울특별시 세종대로 110",
  );
});
test("geocoding ignores malformed geometry and never makes an address out of just a place name", () => {
  assert.deepEqual(
    parsePlaces({
      features: [
        { ...station, geometry: { type: "Point", coordinates: [999, 37] } },
        { ...station, geometry: { type: "Polygon", coordinates: [] } },
      ],
    }),
    [],
  );
  assert.equal(formatAddress({ name: "서울역" }), undefined);
  assert.throws(
    () => parsePlaces({ error: "not a feature collection" }),
    /검색 결과/,
  );
});
test("search sends a user-triggered encoded query, omits credentials and caches repeated searches", async () => {
  const calls: { url: string; init?: RequestInit }[] = [];
  const client = new Geocoder(
    "https://example.test/geocoding",
    async (url, init) => {
      calls.push({ url: String(url), init });
      return response();
    },
    0,
  );
  const first = await client.search(" 서울역 & 카페 ");
  assert.deepEqual(await client.search("서울역 & 카페"), first);
  assert.equal(calls.length, 1);
  const url = new URL(calls[0].url);
  assert.equal(url.pathname, "/geocoding/api/");
  assert.equal(url.searchParams.get("q"), "서울역 & 카페");
  assert.equal(calls[0].init?.credentials, "omit");
  assert.equal(
    (calls[0].init?.headers as Record<string, string>).Authorization,
    undefined,
  );
  await assert.rejects(client.search(" "), /1~200/);
  await assert.rejects(client.search("x".repeat(201)), /1~200/);
});
test("reverse geocoding sends the chosen coordinates and returns its address", async () => {
  let request = "";
  const client = new Geocoder(
    "https://example.test",
    async (url) => {
      request = String(url);
      return response();
    },
    0,
  );
  assert.equal(
    await client.reverse({ lat: 37.5538871, lon: 126.9698806 }),
    "서울특별시 청파동 청파로 378",
  );
  const url = new URL(request);
  assert.equal(url.pathname, "/reverse");
  assert.equal(url.searchParams.get("lat"), "37.5538871");
  assert.equal(url.searchParams.get("lon"), "126.9698806");
  assert.equal(url.searchParams.get("radius"), "0.1");
  assert.deepEqual(url.searchParams.getAll("layer"), ["house", "street"]);
  await assert.rejects(client.reverse({ lat: NaN, lon: 127 }), /올바른 위치/);
});
test("empty search and reverse results are handled without inventing an address", async () => {
  const client = new Geocoder(
    "https://example.test",
    async () => Response.json({ features: [] }),
    0,
  );
  assert.deepEqual(await client.search("없는 장소"), []);
  assert.equal(await client.reverse({ lat: 0, lon: 0 }), undefined);
});
test("rate-limit and timeout failures are actionable; failed requests do not poison the queue", async () => {
  let count = 0;
  const client = new Geocoder(
    "https://example.test",
    async () =>
      ++count === 1 ? new Response(null, { status: 429 }) : response(),
    0,
  );
  await assert.rejects(client.search("서울역"), /요청이 많습니다/);
  assert.equal((await client.search("서울역"))[0].title, "서울역");
  const slow = new Geocoder(
    "https://example.test",
    (_url, init) =>
      new Promise((_resolve, reject) =>
        init?.signal?.addEventListener("abort", () =>
          reject(new Error("aborted")),
        ),
      ),
    0,
    5,
  );
  await assert.rejects(slow.search("서울역"), /네트워크/);
});
test("lookup requests are serialized with a gap; duplicate in-flight queries share cached results", async () => {
  const calls: number[] = [];
  const client = new Geocoder(
    "https://example.test",
    async () => {
      calls.push(Date.now());
      return response();
    },
    25,
  );
  await Promise.all([
    client.search("서울역"),
    client.search("서울역"),
    client.search("서울시청"),
  ]);
  assert.equal(calls.length, 2);
  assert.ok(calls[1] - calls[0] >= 24);
});
