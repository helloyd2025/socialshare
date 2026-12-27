import { test } from "node:test";
import assert from "node:assert/strict";
import { normalizeHandoff, directionsUrl, publicWebUrl } from "./handoff.ts";
import { actions } from "./policy.ts";
import { Api } from "./api.ts";
test("private areas discard exact addresses and use stable server-compatible cells", () => {
  const a = normalizeHandoff({
    visibility: "AREA",
    label: "지역",
    address: "private",
    lat: 37.561234,
    lon: 126.981234,
  });
  const b = normalizeHandoff({
    visibility: "AREA",
    label: "지역",
    lat: 37.569,
    lon: 126.989,
  });
  assert.equal(a.address, null);
  assert.equal(a.lat, b.lat);
  assert.equal(a.lon, b.lon);
  assert.ok(a.area);
  assert.ok(Math.abs(a.lat - 37.575) < 1e-9);
  assert.ok(Math.abs(a.lon - 126.975) < 1e-9);
});
test("pickup/delivery require agreement while either party may cancel an approved loan", () => {
  const t = {
    id: 1,
    userBookId: 2,
    ownerId: 1,
    borrowerId: 2,
    status: "APPROVED",
    pickupExpiresAt: "2030-01-01T00:00:00Z",
  };
  assert.deepEqual(
    actions("loan", t, 2).map((a) => a.key),
    ["CANCEL_APPROVED_LOAN"],
  );
  assert.equal(
    actions("loan", { ...t, meetingConfirmed: true }, 2)[0].key,
    "CONFIRM_LOAN",
  );
  assert.equal(actions("loan", t, 1)[0].key, "CANCEL_APPROVED_LOAN");
  assert.equal(
    actions("giveaway", { ...t, giverId: 1, receiverId: 2 }, 1).some(
      (a) => a.key === "DELIVERY",
    ),
    false,
  );
});
test("library routes encode labels and reject unsafe external website schemes", () => {
  assert.ok(
    directionsUrl("도서관 / 입구", 37.5, 127).startsWith(
      "https://map.kakao.com/link/to/",
    ),
  );
  assert.ok(directionsUrl("도서관 / 입구", 37.5, 127).includes("%2F"));
  assert.equal(publicWebUrl("javascript:alert(1)"), null);
  assert.equal(
    publicWebUrl("https://library.example/"),
    "https://library.example/",
  );
});
test("meeting proposal explicitly shares and confirmation carries revision; approved cancellation is separate", async () => {
  const calls: { url: string; options?: RequestInit }[] = [];
  const api = new Api("https://example.test", async (url, options) => {
    calls.push({ url: String(url), options });
    return Response.json({ revision: 2 });
  });
  await api.proposeMeeting("loans", 7, {
    label: "station",
    address: "public",
    lat: 37,
    lon: 127,
  });
  await api.confirmMeeting("loans", 7, 2);
  await api.cancelApprovedLoan(7);
  assert.equal(
    JSON.parse(String(calls[0].options?.body)).shareWithParticipant,
    true,
  );
  assert.equal(calls[0].options?.method, "PUT");
  assert.deepEqual(JSON.parse(String(calls[1].options?.body)), { revision: 2 });
  assert.equal(new URL(calls[2].url).pathname, "/api/v1/loans/7/cancel");
});

test("saved locations round-trip through private API and storage updates include paired coordinates", async () => {
  const calls: { url: string; options?: RequestInit }[] = [];
  const api = new Api("https://example.test", async (url, options) => {
    calls.push({ url: String(url), options });
    return Response.json({ id: 7 });
  });
  api.token = "test-session";
  const exact = normalizeHandoff({
    visibility: "PUBLIC",
    label: "지역",
    address: "private-exact",
    lat: 37.561234,
    lon: 126.981234,
  });
  await api.rememberPlace(exact);
  await api.savedPlaces();
  await api.rememberPlace({ ...exact, label: "바뀐 이름" }, 7);
  await api.deleteSavedPlace(7);
  await api.savePlace(
    {
      id: 3,
      label: "보관 장소",
      address: "변경 주소",
      user_lat: 37.5,
      user_lon: 127.5,
      is_active: true,
    },
    true,
  );
  assert.deepEqual(
    calls.map((c) => [c.options?.method, new URL(c.url).pathname]),
    [
      ["POST", "/api/v1/my-places"],
      ["GET", "/api/v1/my-places"],
      ["PATCH", "/api/v1/my-places/7"],
      ["DELETE", "/api/v1/my-places/7"],
      ["PATCH", "/api/v1/locations/user/inventory/update"],
    ],
  );
  const saved = JSON.parse(String(calls[0].options?.body)).place;
  assert.equal(saved.address, "private-exact");
  assert.equal(saved.lat, 37.561234);
  assert.throws(() => api.rememberPlace({ ...exact, visibility: "AREA" }));
  assert.equal(
    new Headers(calls[0].options?.headers).get("Authorization"),
    "Bearer test-session",
  );
  assert.equal(JSON.parse(String(calls[4].options?.body)).user_lon, 127.5);
});
