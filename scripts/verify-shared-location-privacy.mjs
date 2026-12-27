import { Api } from "../mobile/src/api.ts";
import { readFile, writeFile } from "node:fs/promises";
import { randomUUID } from "node:crypto";
import assert from "node:assert/strict";
const root = new URL("../.local/", import.meta.url);
const account = JSON.parse(await readFile(new URL("location-account.json",root),"utf8"));
async function login(account) {
 const api=new Api("http://127.0.0.1:8080"); api.token=(await api.login(account.email,account.password)).accessToken; return api;
}
let reader;
try { reader=JSON.parse(await readFile(new URL("privacy-reader-account.json",root),"utf8")); }
catch(error) {
 if(error.code!=="ENOENT") throw error;
 reader={email:`privacy-reader-${randomUUID()}@socialshare.local`,name:"위치 공개 검증 열람자",password:randomUUID()+"Aa1!"};
 await new Api("http://127.0.0.1:8080").signup(reader.email,reader.name,reader.password);
 await writeFile(new URL("privacy-reader-account.json",root),JSON.stringify(reader));
}
let owner=await login(account), other=await login(reader);
const baseline=await owner.savedPlaces(), tag=randomUUID();
const exact={visibility:"PUBLIC",label:"공유 위치 독립성 검증",address:`정확한 테스트 주소 ${tag}`,lat:37.561234,lon:126.981234};
const moved={...exact,address:`수정한 비공개 테스트 주소 ${tag}`,lat:37.611234,lon:127.011234};
const createdBooks=[]; let saved; const checks={};
async function inventory(api,id) { return (await api.inventory()).find(b=>b.id===id); }
async function publicView(book) { return (await other.request(`/books/${book.isbn13}/locations?user_lat=37.57&user_lon=126.98&page_size=1`))[0]; }
async function hidden(book) {
 const row=await publicView(book), wire=JSON.stringify(row);
 assert.equal(row.userBookId,book.id); assert.equal(row.handoffPlace.visibility,"AREA"); assert.equal(row.handoffPlace.address,null);
 for(const secret of [exact.address,moved.address,"handoffSourcePlace","handoffSourcePlaceId",String(exact.lat),String(exact.lon),String(moved.lat),String(moved.lon)]) assert.equal(wire.includes(secret),false,`Unexpected disclosure: ${secret}`);
}
try {
 saved=await owner.rememberPlace(exact); const storage=await owner.resolveStoragePlace(saved.id);
 for(const visibility of ["PUBLIC","AREA"]) {
  const title=`같은 위치 독립성 ${visibility} ${tag}`;
  await owner.register({title,author:"SocialShare",publisher:"테스트",class_nm:"LITERATURE",volume:1,locationId:storage.id,handoffPlace:{...exact,visibility,label:visibility==="AREA"?"공개 지역 이름":exact.label},shareType:"RENT",loanPeriodDays:14,status:"AVAILABLE"});
  await owner.confirmRegistration(true);
  const book=(await owner.inventory()).find(b=>b.title===title); assert.ok(book);createdBooks.push(book);
 }
 const [precise,coarse]=createdBooks;
 assert.equal(precise.handoffSourcePlaceId,saved.id);assert.equal(coarse.handoffSourcePlaceId,saved.id);
 assert.equal(precise.locationId,coarse.locationId);
 assert.equal(precise.handoffPlace.visibility,"PUBLIC");assert.equal(coarse.handoffPlace.visibility,"AREA");
 assert.equal((await owner.savedPlaces()).filter(p=>p.place.address===exact.address).length,1);
 checks.oneSourceTwoBooksIndependentScopes=true;
 assert.equal((await publicView(precise)).handoffPlace.address,exact.address);await hidden(coarse);
 checks.otherAccountSeesExactOnlyForPublicBook=true;
 await owner.rememberPlace(moved,saved.id);
 for(const book of createdBooks) { const row=await inventory(owner,book.id);assert.equal(row.handoffSourcePlaceId,saved.id);assert.equal(row.handoffSourcePlace.address,moved.address);assert.equal(row.handoffSourcePlace.lat,moved.lat);assert.deepEqual(row.handoffPlace,book.handoffPlace); }
 await hidden(coarse);checks.privateSourceEditPreservesBothScopesAndPublicSnapshots=true;
 owner=await login(account);other=await login(reader);
 const again=await inventory(owner,coarse.id);assert.equal(again.handoffSourcePlace.address,moved.address);assert.equal(again.handoffSourcePlaceId,saved.id);await hidden(coarse);
 checks.reloginDoesNotExposeCoarseBookExactAddress=true;
 await owner.updateBook({id:precise.id,shareType:"RENT",loanPeriodDays:14,status:"AVAILABLE",handoffPlace:{...moved,visibility:"AREA",label:"변경한 공개 지역"}});
 assert.deepEqual((await inventory(owner,coarse.id)).handoffPlace,coarse.handoffPlace);await hidden(coarse);
 await owner.updateBook({id:precise.id,shareType:"RENT",loanPeriodDays:14,status:"AVAILABLE",handoffPlace:moved});
 assert.equal((await inventory(owner,precise.id)).handoffSourcePlaceId,saved.id);
 assert.deepEqual((await inventory(owner,coarse.id)).handoffPlace,coarse.handoffPlace);
 assert.equal((await publicView(precise)).handoffPlace.address,moved.address);await hidden(coarse);
 checks.changingOneBookScopeDoesNotChangeSibling=true;
 assert.equal((await other.savedPlaces()).some(p=>p.id===saved.id),false);
 await assert.rejects(()=>other.request(`/my-places/${saved.id}`,"PATCH",{place:moved,active:true}),error=>error.status===403);
 checks.otherAccountCannotReadOrEditPrivateSource=true;
 owner=await login(account);other=await login(reader);await hidden(coarse);
 checks.finalReloginStillPrivate=true;
} finally {
 for(const book of createdBooks) await owner.deleteBook(book.id);
 if(saved) await owner.deleteSavedPlace(saved.id);
}
assert.deepEqual((await owner.savedPlaces()).map(p=>p.id).sort(),baseline.map(p=>p.id).sort());
const evidence={verifiedAt:new Date().toISOString(),checks,fixtureCleanup:true};
await writeFile(new URL("shared-location-privacy-result.json",root),JSON.stringify(evidence,null,2));console.log(JSON.stringify(evidence));
