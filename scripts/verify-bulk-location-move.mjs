import { Api } from "../mobile/src/api.ts";
import { batchRequest } from "../mobile/src/bookLocationBatch.ts";
import { readFile,writeFile } from "node:fs/promises";
import { randomUUID } from "node:crypto";
import assert from "node:assert/strict";
const folder=new URL("../.local/",import.meta.url);
const ownerAccount=JSON.parse(await readFile(new URL("location-account.json",folder),"utf8"));
const otherAccount=JSON.parse(await readFile(new URL("privacy-reader-account.json",folder),"utf8"));
async function login(account){const api=new Api("http://127.0.0.1:8080");api.token=(await api.login(account.email,account.password)).accessToken;return api;}
let owner=await login(ownerAccount),reader=await login(otherAccount);
const baseline=(await owner.savedPlaces()).map(p=>p.id).sort(),tag=randomUUID();
const ownPlaces=[],foreignPlaces=[],ownBooks=[],foreignBooks=[],checks={};
async function createPlace(api,label,lat,lon,list){const p=await api.rememberPlace({visibility:"PUBLIC",label,address:`${label} exact address ${tag}`,lat,lon});list.push(p);return p;}
async function createBook(api,place,visibility,list){
 const storage=await api.resolveStoragePlace(place.id),title=`Bulk ${visibility??"UNSET"} ${tag} ${list.length}`;
 await api.register({title,author:"SocialShare",publisher:"test",class_nm:"LITERATURE",volume:1,locationId:storage.id,...(visibility?{handoffPlace:{...place.place,visibility,label:visibility==="AREA"?"old broad area":place.place.label}}:{}),shareType:"RENT",loanPeriodDays:14,status:"AVAILABLE"});
 await api.confirmRegistration(true);const b=(await api.inventory()).find(b=>b.title===title);assert.ok(b);list.push(b);return b;
}
async function get(ids){const inv=await owner.inventory();return ids.map(id=>inv.find(b=>b.id===id));}
async function request(ids,target,mode,area=""){return batchRequest(await get(ids),target,mode,area);}
async function coarseHidden(book,target){
 const rows=await reader.request(`/books/${book.isbn13}/locations?user_lat=37.57&user_lon=126.98&page_size=1`);
 const row=rows[0],wire=JSON.stringify(row);assert.equal(row.userBookId,book.id);assert.equal(row.handoffPlace.visibility,"AREA");assert.equal(row.handoffPlace.address,null);
 for(const secret of [target.place.address,String(target.place.lat),String(target.place.lon),"handoffSourcePlace"])assert.equal(wire.includes(secret),false);
}
try{
 const source=await createPlace(owner,"bulk source",37.561234,126.981234,ownPlaces);
 const dest=await createPlace(owner,"bulk storage destination",37.611234,127.011234,ownPlaces);
 const meet=await createPlace(owner,"bulk meeting destination",38.611234,128.011234,ownPlaces);
 const precise=await createBook(owner,source,"PUBLIC",ownBooks),coarse=await createBook(owner,source,"AREA",ownBooks),unset=await createBook(owner,source,null,ownBooks),untouched=await createBook(owner,source,"PUBLIC",ownBooks);
 const foreign=await createPlace(reader,"bulk foreign",36.561234,126.981234,foreignPlaces);const foreignBook=await createBook(reader,foreign,"PUBLIC",foreignBooks);
 const ids=[precise.id,coarse.id];
 let body=await request(ids,dest,"STORAGE");
 let stale=structuredClone(body);stale.books[1].updatedAt="2000-01-01T00:00:00";
 await assert.rejects(()=>owner.moveBookLocations(stale),e=>e.status===409);
 stale=structuredClone(body);stale.expectedTarget.address="outdated target";
 await assert.rejects(()=>owner.moveBookLocations(stale),e=>e.status===409);
 const mixed={...body,books:[body.books[0],{id:foreignBook.id,updatedAt:foreignBook.updated_at}]};
 await assert.rejects(()=>owner.moveBookLocations(mixed),e=>e.status===403);
 await assert.rejects(()=>owner.moveBookLocations({...body,targetPlaceId:foreign.id,expectedTarget:foreign.place}),e=>e.status===403);
 for(const b of await get(ids))assert.equal(b.locationId,precise.locationId);
 assert.equal((await owner.savedPlaces()).find(p=>p.id===dest.id).storageLocationId,null);
 checks.staleAndForeignBatchRejectedWithoutPartialMove=true;
 const result=await owner.moveBookLocations(body);assert.equal(result.changedBooks,2);
 let [a,b]=await get(ids);assert.equal(a.locationId,b.locationId);assert.notEqual(a.locationId,precise.locationId);assert.deepEqual(a.handoffPlace,precise.handoffPlace);assert.deepEqual(b.handoffPlace,coarse.handoffPlace);
 assert.equal((await get([untouched.id]))[0].locationId,untouched.locationId);checks.onlySelectedStorageConnectionsMoved=true;
 body=await request(ids,meet,"HANDOFF","new broad area");
 await assert.rejects(()=>owner.moveBookLocations({...body,confirmExactDisclosure:false}),e=>e.status===400);
 await owner.moveBookLocations(body);
 [a,b]=await get(ids);assert.equal(a.locationId,result.targetPlaceId===dest.id?(await owner.savedPlaces()).find(p=>p.id===dest.id).storageLocationId:0);assert.equal(a.handoffSourcePlaceId,meet.id);assert.equal(b.handoffSourcePlaceId,meet.id);
 assert.equal(a.handoffPlace.visibility,"PUBLIC");assert.equal(a.handoffPlace.address,meet.place.address);assert.equal(b.handoffPlace.visibility,"AREA");await coarseHidden(coarse,meet);checks.handoffMovePreservesIndependentScopesAndStorage=true;
 body=await request([...ids,unset.id],dest,"BOTH","destination broad region");await owner.moveBookLocations(body);
 const rows=await get([...ids,unset.id]);for(const row of rows){assert.equal(row.handoffSourcePlaceId,dest.id);assert.equal(row.locationId,rows[0].locationId);}assert.equal(rows[2].handoffPlace,null);checks.bothMoveDoesNotPublishUnsetBooks=true;
 assert.deepEqual((await get([untouched.id]))[0].handoffPlace,untouched.handoffPlace);
 owner=await login(ownerAccount);reader=await login(otherAccount);await coarseHidden(coarse,dest);
 const fresh=await get(ids);assert.equal(fresh[0].handoffPlace.visibility,"PUBLIC");assert.equal(fresh[1].handoffPlace.visibility,"AREA");assert.equal(fresh[1].handoffSourcePlace.address,dest.place.address);checks.reloginPreservesBatchAndAreaPrivacy=true;
}finally{
 for(const b of ownBooks)await owner.deleteBook(b.id);for(const b of foreignBooks)await reader.deleteBook(b.id);
 for(const p of ownPlaces)await owner.deleteSavedPlace(p.id);for(const p of foreignPlaces)await reader.deleteSavedPlace(p.id);
}
assert.deepEqual((await owner.savedPlaces()).map(p=>p.id).sort(),baseline);
const evidence={verifiedAt:new Date().toISOString(),checks,fixtureCleanup:true};await writeFile(new URL("bulk-location-move-result.json",folder),JSON.stringify(evidence,null,2));console.log(JSON.stringify(evidence));
