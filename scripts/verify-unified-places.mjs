import { Api } from "../mobile/src/api.ts";
import { readFile, writeFile } from "node:fs/promises";
import assert from "node:assert/strict";
const account = JSON.parse(
  await readFile(
    new URL("../.local/location-account.json", import.meta.url),
    "utf8",
  ),
);
const api = new Api("http://127.0.0.1:8080");
api.token = (await api.login(account.email, account.password)).accessToken;
for (const stale of await api.savedPlaces()) {
  if (
    stale.place.label === "수정한 통합 위치" &&
    stale.place.address === "통합 위치 검증용 주소" &&
    stale.place.lat === 37.511234 &&
    !stale.referenced
  )
    await api.deleteSavedPlace(stale.id);
}
const before = await api.savedPlaces();
const originalBook = (await api.inventory()).find((b) => b.id === 1);
assert.ok(originalBook);
const attached = before.find(
  (p) => p.storageLocationId === originalBook.locationId,
);
assert.ok(attached);
assert.equal(attached.storedBookCount, 1);
assert.equal(attached.referenced, true);
assert.equal(
  before.filter((p) => p.storageLocationId === originalBook.locationId).length,
  1,
);
await assert.rejects(
  () => api.request(`/my-places/${attached.id}`, "PATCH", { place: { ...attached.place, visibility: "AREA" }, active: true }),
  (e) => e.status === 400,
);
await assert.rejects(
  () => api.deleteSavedPlace(attached.id),
  (e) => e.status === 409,
);
const value = {
  visibility: "PUBLIC",
  label: "통합 위치 검증",
  address: "통합 위치 검증용 주소",
  lat: 37.501234,
  lon: 127.501234,
};
const created = await api.rememberPlace(value);
assert.equal(created.storageLocationId, null);
const duplicate = await api.rememberPlace({
  ...value,
  label: "자동 저장은 이름을 덮어쓰지 않음",
});
assert.equal(duplicate.id, created.id);
assert.equal(duplicate.place.label, value.label);
const storage = await api.resolveStoragePlace(created.id);
assert.equal((await api.resolveStoragePlace(created.id)).id, storage.id);
await api.register({
  title: "통합 위치 ID 등록 검증",
  author: "SocialShare",
  publisher: "로컬 검증",
  class_nm: "LITERATURE",
  volume: 1,
  locationId: storage.id,
  handoffPlace: created.place,
  shareType: "RENT",
  loanPeriodDays: 14,
  status: "AVAILABLE",
});
await api.confirmRegistration(true);
const registered = (await api.inventory()).find(
  (b) => b.title === "통합 위치 ID 등록 검증",
);
assert.ok(registered);
assert.equal(registered.locationId, storage.id);
await api.deleteBook(registered.id);
await api.rememberPlace(
  { ...value, label: "수정한 통합 위치", lat: 37.511234 },
  created.id,
  false,
);
await assert.rejects(
  () => api.resolveStoragePlace(created.id),
  (e) => e.status === 409,
);
const precise = (await api.savedPlaces()).find((p) => p.id === created.id);
assert.equal(precise.active, false);
assert.equal(precise.place.lat, 37.511234);
await assert.rejects(() => api.request(`/my-places/${created.id}`, "PATCH", { place: { ...value, visibility: "AREA" }, active: true }), e => e.status === 400);
assert.equal((await api.savedPlaces()).find(p => p.id === created.id).place.lat, 37.511234);
await api.deleteSavedPlace(created.id);
const after = await api.savedPlaces();
assert.deepEqual(after.map((p) => p.id).sort(), before.map((p) => p.id).sort());
const book = (await api.inventory()).find((b) => b.id === originalBook.id);
assert.equal(book.locationId, originalBook.locationId);
assert.deepEqual(book.handoffPlace, originalBook.handoffPlace);
const evidence = {
  verifiedAt: new Date().toISOString(),
  catalogCount: after.length,
  bookId: book.id,
  storageId: book.locationId,
  legacyIdsPreserved: true,
  duplicateReused: true,
  automaticRenameBlocked: true,
  storageIdReused: true,
  registrationByLocationId: true,
  inactiveAndAreaStorageBlocked: true,
  referencedDeleteAndCoarseningBlocked: true,
  coarsePersonalChangesRejected: true,
  publicSnapshotUnchanged: true,
};
await writeFile(
  new URL("../.local/unified-place-result.json", import.meta.url),
  JSON.stringify(evidence, null, 2),
);
console.log(JSON.stringify(evidence));
