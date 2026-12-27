import { Api } from "../mobile/src/api.ts";
import { readFile, writeFile } from "node:fs/promises";
import assert from "node:assert/strict";
const account = JSON.parse(await readFile(new URL("../.local/location-account.json", import.meta.url), "utf8"));
async function login() {
  const api = new Api("http://127.0.0.1:8080");
  api.token = (await api.login(account.email, account.password)).accessToken;
  return api;
}
const api = await login();
const before = await api.savedPlaces();
const exact = { visibility: "PUBLIC", label: "V11 exact source verification", address: "V11 private exact address", lat: 37.501234, lon: 127.501234 };
let saved, book;
const checks = {};
try {
  await assert.rejects(() => api.request("/my-places", "POST", { active: true, place: { ...exact, visibility: "AREA" } }), e => e.status === 400);
  checks.coarsePersonalCreationRejected = true;
  saved = await api.rememberPlace(exact);
  assert.equal(saved.place.lat, exact.lat);
  assert.equal((await api.rememberPlace({ ...exact, label: "keep alias" })).id, saved.id);
  assert.equal((await api.savedPlaces()).find(p => p.id === saved.id).place.label, exact.label);
  const storage = await api.resolveStoragePlace(saved.id);
  assert.equal((await api.resolveStoragePlace(saved.id)).id, storage.id);
  checks.exactSourceReusable = true;
  await api.register({ title: `V11 disclosure verification ${Date.now()}`, author: "SocialShare", publisher: "local verification", class_nm: "LITERATURE", volume: 1, locationId: storage.id, handoffPlace: { ...exact, label: "public region", visibility: "AREA" }, shareType: "RENT", loanPeriodDays: 14, status: "AVAILABLE" });
  await api.confirmRegistration(true);
  book = (await api.inventory()).find(b => b.locationId === storage.id);
  assert.ok(book);
  function checkArea(b) {
    assert.equal(b.handoffPlace.visibility, "AREA");
    assert.equal(b.handoffPlace.address, null);
    assert.notEqual(b.handoffPlace.lat, exact.lat);
    assert.equal(b.handoffSourcePlace.address, exact.address);
    assert.equal(b.handoffSourcePlace.lat, exact.lat);
    assert.equal(b.handoffSourcePlace.lon, exact.lon);
  }
  checkArea(book);
  const publicRows = await api.request(`/books/${book.isbn13}/locations?user_lat=${exact.lat}&user_lon=${exact.lon}&page_size=1`);
  assert.equal(publicRows[0].handoffPlace.visibility, "AREA");
  assert.equal(publicRows[0].handoffPlace.address, null);
  assert.notEqual(publicRows[0].handoffPlace.lat, exact.lat);
  assert.equal(JSON.stringify(publicRows).includes(exact.address), false);
  assert.equal(JSON.stringify(publicRows).includes("handoffSourcePlace"), false);
  checks.publicSearchExcludesExactSource = true;
  assert.equal((await api.savedPlaces()).filter(p => p.place.address === exact.address).length, 1);
  checks.areaDisclosureRetainsPrivateExactSource = true;
  await api.updateBook({ id: book.id, shareType: "RENT", loanPeriodDays: 14, status: "AVAILABLE", handoffPlace: exact });
  const preciseBook = (await api.inventory()).find(b => b.id === book.id);
  assert.equal(preciseBook.handoffPlace.lat, exact.lat);
  assert.equal(preciseBook.handoffPlace.address, exact.address);
  await api.updateBook({ id: book.id, shareType: "RENT", loanPeriodDays: 14, status: "AVAILABLE", handoffPlace: { ...exact, visibility: "AREA", label: "public region" } });
  checks.bookDisclosureChangesWithoutLosingSource = true;
  const again = await login();
  checkArea((await again.inventory()).find(b => b.id === book.id));
  assert.equal((await again.savedPlaces()).find(p => p.id === saved.id).place.lat, exact.lat);
  checks.reloginPreservesPrivateExactCoordinates = true;
  await assert.rejects(() => api.deleteSavedPlace(saved.id), e => e.status === 409);
  checks.linkedSourceDeletionBlocked = true;
  const moved = await api.rememberPlace({ ...exact, lat: 37.511234, label: "V11 moved exact source" }, saved.id);
  assert.equal(moved.place.lat, 37.511234);
  const afterMove = (await api.inventory()).find(b => b.id === book.id);
  assert.equal(afterMove.handoffSourcePlace.lat, 37.511234);
  assert.deepEqual(afterMove.handoffPlace, book.handoffPlace);
  checks.privateEditDoesNotMovePublicSnapshot = true;
  const pending = (await api.savedPlaces()).filter(p => p.requiresExactLocation);
  assert.ok(pending.every(p => !p.active && !p.place.address));
  checks.legacyCoarseRowsRemainInactive = true;
} finally {
  if (book) await api.deleteBook(book.id);
  if (saved) await api.deleteSavedPlace(saved.id);
}
assert.deepEqual((await api.savedPlaces()).map(p => p.id).sort(), before.map(p => p.id).sort());
checks.originalLocationIdsPreserved = true;
const evidence = { verifiedAt: new Date().toISOString(), checks };
await writeFile(new URL("../.local/exact-location-policy-result.json", import.meta.url), JSON.stringify(evidence, null, 2));
console.log(JSON.stringify(evidence));
