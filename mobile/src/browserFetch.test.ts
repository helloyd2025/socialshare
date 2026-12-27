import { test } from "node:test";
import assert from "node:assert/strict";
import { Api } from "./api.ts";
import { Geocoder } from "./geocoding.ts";

test("API and geocoding clients invoke fetch without a class-instance receiver", async () => {
  // Browser Web IDL functions can reject an unrelated receiver with an illegal
  // invocation error; Node's fetch does not reveal this integration mistake.
  let calls = 0;
  const fetcher = async function (this: unknown) {
    assert.equal(this, undefined);
    calls++;
    return Response.json({ features: [] });
  };
  await new Api("https://example.test", fetcher).inventory();
  await new Geocoder("https://example.test", fetcher, 0).search("서울역");
  assert.equal(calls, 2);
});
