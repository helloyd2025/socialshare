import { test } from "node:test";
import assert from "node:assert/strict";
import { Api, ApiError } from "./api.ts";
import { actions, canSeeLocation, coordinates, integer } from "./policy.ts";

test("only parties see role-appropriate application and giveaway actions", () => {
  const t = {
    id: 1,
    userBookId: 10,
    ownerId: 1,
    applicantId: 2,
    status: "REQUESTED",
    expiresAt: "2030-01-01T00:00:00Z",
  };
  assert.deepEqual(
    actions("application", t, 1).map((a) => a.key),
    ["APPROVE_LOAN", "REJECT_LOAN"],
  );
  assert.deepEqual(
    actions("application", t, 2).map((a) => a.key),
    ["CANCEL_LOAN"],
  );
  assert.deepEqual(actions("application", t, 3), []);
  assert.deepEqual(actions("application", t, 2, Date.parse(t.expiresAt)), []);
  const g = {
    ...t,
    ownerId: undefined,
    applicantId: undefined,
    giverId: 1,
    receiverId: 2,
    status: "DELIVERED",
  };
  assert.deepEqual(actions("giveaway", g, 1), []);
  assert.deepEqual(
    actions("giveaway", g, 2).map((a) => a.key),
    ["COMPLETION"],
  );
});
test("pickup deadline boundary blocks confirmation and exact location", () => {
  const t = {
    id: 1,
    userBookId: 10,
    ownerId: 1,
    borrowerId: 2,
    status: "APPROVED",
    pickupExpiresAt: "2030-01-01T00:00:00Z",
    meetingConfirmed: true,
  };
  const cutoff = Date.parse(t.pickupExpiresAt);
  assert.equal(canSeeLocation("loan", t, cutoff - 1), true);
  assert.equal(actions("loan", t, 2, cutoff - 1)[0].key, "CONFIRM_LOAN");
  assert.deepEqual(actions("loan", t, 2, cutoff), []);
  assert.equal(canSeeLocation("loan", t, cutoff), false);
  assert.equal(
    canSeeLocation("loan", { ...t, pickupExpiresAt: undefined }, cutoff - 1),
    false,
  );
  assert.deepEqual(
    actions("loan", { ...t, pickupExpiresAt: undefined }, 2, cutoff - 1),
    [],
  );
  assert.equal(
    canSeeLocation("giveaway", { ...t, status: "COMPLETED" }),
    false,
  );
});
test("extension is available only before due date and before first approval", () => {
  const t = {
    id: 1,
    userBookId: 10,
    ownerId: 1,
    borrowerId: 2,
    status: "LOANED",
    dueDate: "2030-01-01T00:00:00Z",
    extensionCount: 0,
  };
  assert.equal(
    actions("loan", t, 2).some((a) => a.key === "EXTEND"),
    true,
  );
  assert.equal(
    actions("loan", { ...t, extensionCount: 1 }, 2).some(
      (a) => a.key === "EXTEND",
    ),
    false,
  );
  assert.equal(
    actions("loan", t, 2, Date.parse(t.dueDate)).some(
      (a) => a.key === "EXTEND",
    ),
    false,
  );
});
test("forms reject blank, non-finite, out-of-range, and fractional inputs", () => {
  for (const [a, b] of [
    ["", "127"],
    ["NaN", "127"],
    ["91", "127"],
    ["37", "-181"],
  ])
    assert.throws(() => coordinates(a, b));
  assert.deepEqual(coordinates("37.5", "127"), { lat: 37.5, lon: 127 });
  for (const value of ["", "1.5", "0", "31", "Infinity"])
    assert.throws(() => integer(value, 1, 30));
  assert.equal(integer("30", 1, 30), 30);
});
test("API uses exact loan contract and never submits removed loanDays or owner_id", async () => {
  let requested = "";
  let init: RequestInit | undefined;
  const api = new Api("https://example.test/", async (url, options) => {
    requested = String(url);
    init = options;
    return new Response(null, { status: 204 });
  });
  api.token = "access-token";
  await api.loanAction(12, "APPROVE_LOAN", 42, "함께 읽어요 & 고마워요");
  const url = new URL(requested);
  assert.equal(url.pathname, "/api/v1/books/12/loan/APPROVE_LOAN");
  assert.equal(url.searchParams.get("loaner_id"), "42");
  assert.equal(url.searchParams.get("comment"), "함께 읽어요 & 고마워요");
  assert.equal(url.searchParams.has("loanDays"), false);
  assert.equal(url.searchParams.has("owner_id"), false);
  assert.equal(
    (init?.headers as Record<string, string>).Authorization,
    "Bearer access-token",
  );
  assert.equal(init?.method, "POST");
  assert.equal(init?.body, undefined);
});
test("2FA uses pre-auth token; refresh sends cookies without access token", async () => {
  const calls: { url: string; init?: RequestInit }[] = [];
  const api = new Api("https://example.test", async (url, init) => {
    calls.push({ url: String(url), init });
    return Response.json({ accessToken: "ok", requiresTwoFactor: false });
  });
  api.token = "access";
  await api.twoFactor("123456", "pre-auth");
  await api.refresh();
  assert.equal(
    (calls[0].init?.headers as any).Authorization,
    "Bearer pre-auth",
  );
  assert.deepEqual(JSON.parse(String(calls[0].init?.body)), { code: "123456" });
  assert.equal((calls[1].init?.headers as any).Authorization, undefined);
  assert.equal(calls[1].init?.credentials, "include");
});
test("giveaway, location, registration confirmation, extension and pagination match server contracts", async () => {
  const calls: { url: string; init?: RequestInit }[] = [];
  const api = new Api("https://example.test", async (url, init) => {
    calls.push({ url: String(url), init });
    return Response.json({ items: [], page: 2, totalPages: 3 });
  });
  await api.requestGiveaway(12, 8, "감사해요");
  await api.confirmRegistration(false);
  await api.transactions("loans", 2);
  await api.exact("giveaways", 7);
  await api.extend(5, 14);
  assert.equal(
    new URL(calls[0].url).pathname,
    "/api/v1/user-books/12/giveaways/requests",
  );
  assert.deepEqual(JSON.parse(String(calls[0].init?.body)), {
    receiverLocationId: 8,
    comment: "감사해요",
  });
  assert.equal(new URL(calls[1].url).searchParams.get("confirm"), "false");
  assert.equal(new URL(calls[2].url).searchParams.get("page"), "2");
  assert.equal(new URL(calls[3].url).pathname, "/api/v1/giveaways/7/location");
  assert.deepEqual(JSON.parse(String(calls[4].init?.body)), {
    requestedDays: 14,
  });
});
test("API errors expose code/request ID while excluding arbitrary server messages", async () => {
  const api = new Api("https://example.test", async () =>
    Response.json(
      {
        code: "STATE_CONFLICT",
        requestId: "req-123",
        message: "internal SQL / secret",
      },
      { status: 409 },
    ),
  );
  await assert.rejects(
    api.inventory(),
    (e) =>
      e instanceof ApiError &&
      e.code === "STATE_CONFLICT" &&
      e.requestId === "req-123" &&
      !e.message.includes("secret"),
  );
  const htmlApi = new Api(
    "https://example.test",
    async () => new Response("<html>proxy</html>", { status: 502 }),
  );
  await assert.rejects(
    htmlApi.inventory(),
    (e) => e instanceof ApiError && e.status === 502,
  );
});
