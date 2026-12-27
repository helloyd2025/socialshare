import { test } from "node:test";
import assert from "node:assert/strict";
import { createGeocodingProxy } from "../geocodingProxy.mjs";

async function call(
  handler: ReturnType<typeof createGeocodingProxy>,
  url: string,
  method = "GET",
) {
  let status = 0,
    body: any;
  await handler(
    {
      url,
      method,
      headers: {
        authorization: "Bearer private-app-token",
        cookie: "private-cookie",
      },
    },
    {
      writeHead: (value: number) => {
        status = value;
      },
      end: (value: string) => {
        body = JSON.parse(value);
      },
    },
  );
  return { status, body };
}
test("preview geocoding proxy fixes upstream, drops credentials/extra parameters and caches results", async () => {
  const calls: { url: string; init: RequestInit }[] = [];
  const handler = createGeocodingProxy({
    base: "https://example.test/photon",
    gap: 0,
    fetcher: async (url: string, init: RequestInit) => {
      calls.push({ url, init });
      return Response.json({ features: [] });
    },
  });
  assert.equal(
    (
      await call(
        handler,
        "/geocoding/api/?q=서울역&url=https://evil.test&limit=999",
      )
    ).status,
    200,
  );
  await call(handler, "/geocoding/api/?q=서울역");
  assert.equal(calls.length, 1);
  const url = new URL(calls[0].url);
  assert.equal(url.origin, "https://example.test");
  assert.equal(url.pathname, "/photon/api/");
  assert.equal(url.searchParams.get("limit"), "8");
  assert.equal(url.searchParams.has("url"), false);
  assert.equal((calls[0].init.headers as any).authorization, undefined);
  assert.equal((calls[0].init.headers as any).cookie, undefined);
});
test("proxy accepts only supported operations and valid coordinates", async () => {
  let upstream = "";
  const handler = createGeocodingProxy({
    gap: 0,
    fetcher: async (url: string) => {
      upstream = url;
      return Response.json({ features: [] });
    },
  });
  assert.equal((await call(handler, "/geocoding/status")).status, 404);
  assert.equal(
    (await call(handler, "/geocoding/api/?q=서울역", "POST")).status,
    405,
  );
  assert.equal((await call(handler, "/geocoding/api/?q=")).status, 400);
  assert.equal(
    (await call(handler, "/geocoding/reverse?lat=91&lon=127")).status,
    400,
  );
  assert.equal(
    (await call(handler, "/geocoding/reverse?lat=0&lon=0")).status,
    200,
  );
  assert.deepEqual(new URL(upstream).searchParams.getAll("layer"), [
    "house",
    "street",
  ]);
});
test("proxy preserves rate-limit status and never returns upstream error details", async () => {
  const handler = createGeocodingProxy({
    gap: 0,
    fetcher: async () =>
      new Response("private upstream error", { status: 429 }),
  });
  const result = await call(handler, "/geocoding/api/?q=서울역");
  assert.equal(result.status, 429);
  assert.deepEqual(result.body, { code: "GEOCODING_UNAVAILABLE" });
});
