// Runs against the real local API, using the same client as the app.
// Credentials stay in ignored .local files; tokens remain in process memory.
import { Api } from "../mobile/src/api.ts";
import { mkdir, readFile, writeFile } from "node:fs/promises";
import { randomBytes } from "node:crypto";
import assert from "node:assert/strict";
const folder = new URL("../.local/", import.meta.url);
await mkdir(folder, { recursive: true });
const accountFile = new URL("location-account.json", folder);
const stateFile = new URL("location-state.json", folder);
let account;
try {
  account = JSON.parse(await readFile(accountFile, "utf8"));
} catch (e) {
  if (e.code !== "ENOENT") throw e;
  account = {
    email: "location-check@socialshare.local",
    name: "위치 검증 계정",
    password: randomBytes(24).toString("base64url"),
  };
  await writeFile(accountFile, JSON.stringify(account, null, 2));
}
const api = new Api(process.env.LOCAL_API_URL ?? "http://127.0.0.1:8080");
for (let attempt = 0; ; attempt++) {
  try {
    const response = await fetch(`${api.base}/api/v1/saved-places`, {
      signal: AbortSignal.timeout(1000),
    });
    if (response.status === 401) break;
  } catch {}
  if (attempt >= 29) throw new Error("Local API did not become ready");
  await new Promise((resolve) => setTimeout(resolve, 1000));
}
const phase = process.argv[2] ?? "prepare";
if (phase === "prepare") {
  try {
    await api.signup(account.email, account.name, account.password);
  } catch (e) {
    if (e.status !== 409) throw e;
  }
}
api.token = (await api.login(account.email, account.password)).accessToken;
assert.ok(api.token, "Real account login must return an access token");
if (phase === "prepare") {
  const name = "검증용 보관 장소";
  let storage = (await api.places()).find((p) => p.label === name);
  if (!storage)
    storage = await api.createStoragePlace({
      label: name,
      address: "서울특별시 중구 세종대로 110",
      user_lat: 37.5663,
      user_lon: 126.9779,
      is_active: true,
    });
  await api.savePlace(
    {
      id: storage.id,
      label: name,
      address: "서울특별시 용산구 청파로 378",
      user_lat: 37.553887,
      user_lon: 126.969881,
      is_active: true,
    },
    true,
  );
  const known = (await api.savedPlaces()).find(
    (p) => p.storageLocationId === storage.id,
  );
  assert.ok(known, "Storage must be represented in the unified catalog");
  const exact = known.place;
  const first = await api.rememberPlace(exact);
  const repeated = await api.rememberPlace(exact);
  assert.equal(first.id, repeated.id, "Same location must reuse the saved ID");
  const saved = await api.rememberPlace(
    {
      ...exact,
      label: "수정한 검증 장소",
      address: "서울특별시 용산구 청파로 378",
      lat: 37.553887,
      lon: 126.969881,
    },
    first.id,
  );
  const area = await api.rememberPlace({
    visibility: "PUBLIC",
    label: "두 번째 정확한 위치 검증",
    address: "정확한 위치 검증 주소",
    lat: 37.561234,
    lon: 126.981234,
  });
  assert.equal(area.place.address, "정확한 위치 검증 주소");
  assert.equal(area.place.lat, 37.561234);
  const title = "위치 재사용 검증 도서";
  let book = (await api.inventory()).find((b) => b.title === title);
  if (!book) {
    await api.register({
      title,
      author: "SocialShare",
      publisher: "로컬 검증",
      class_nm: "LITERATURE",
      volume: 1,
      locationId: storage.id,
      handoffPlace: saved.place,
      shareType: "RENT",
      loanPeriodDays: 14,
      status: "AVAILABLE",
    });
    await api.confirmRegistration(true);
    book = (await api.inventory()).find((b) => b.title === title);
  }
  assert.ok(book, "A real registered book must exist");
  await api.updateBook({
    id: book.id,
    locationId: storage.id,
    handoffPlace: saved.place,
    shareType: "RENT",
    loanPeriodDays: 14,
    status: "AVAILABLE",
    comment: "저장 위치 재사용 검증",
  });
  const rows = await api.savedPlaces();
  assert.equal(
    rows.filter((p) => p.id === saved.id).length,
    1,
    "Book save must reuse the location",
  );
  await writeFile(
    stateFile,
    JSON.stringify(
      {
        storageId: storage.id,
        savedId: saved.id,
        areaId: area.id,
        bookId: book.id,
      },
      null,
      2,
    ),
  );
}
const state = JSON.parse(await readFile(stateFile, "utf8"));
// A fresh login and fresh reads, without reusing earlier API responses.
api.token = null;
api.token = (await api.login(account.email, account.password)).accessToken;
const places = await api.places(),
  saved = await api.savedPlaces(),
  inventory = await api.inventory();
const storage = places.find((p) => p.id === state.storageId),
  exact = saved.find((p) => p.id === state.savedId),
  area = saved.find((p) => p.id === state.areaId),
  book = inventory.find((b) => b.id === state.bookId);
assert.equal(storage.address, "서울특별시 용산구 청파로 378");
assert.equal(storage.lat, 37.553887);
assert.equal(storage.lon, 126.969881);
assert.equal(exact.place.label, "수정한 검증 장소");
assert.equal(exact.place.lat, 37.553887);
if (area.place.visibility === "AREA") {
  // Historical V9 fixture remains inactive until explicitly repaired.
  assert.equal(area.active, false);
  assert.equal(area.requiresExactLocation, true);
} else {
  assert.equal(area.place.address, "정확한 위치 검증 주소");
  assert.equal(area.place.lat, 37.561234);
}
assert.equal(book.handoffPlace.lat, exact.place.lat);
assert.equal(book.handoffPlace.label, exact.place.label);
const evidence = {
  phase,
  verifiedAt: new Date().toISOString(),
  account: account.email,
  ...state,
  storageUpdated: true,
  savedPlaceUpdated: true,
  deduplicated: true,
  bookReusesSavedPlace: true,
  allNewLocationsExact: true,
  reloginPreserved: true,
};
await writeFile(
  new URL(`location-${phase}-result.json`, folder),
  JSON.stringify(evidence, null, 2),
);
console.log(JSON.stringify(evidence));
