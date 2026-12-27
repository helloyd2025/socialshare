import {
  validPoint,
  type MapCanvasProps,
  type Point,
} from "./locationModel.ts";
import {
  leafletScript,
  leafletStyle,
  leafletLicense,
} from "./generated/leafletAssets.ts";

export type NativeMapEvent =
  | { type: "ready" | "tileError" | "tileReady" }
  | { type: "select" | "center"; point: Point };

export function readNativeMapEvent(data: string): NativeMapEvent | null {
  if (data.length > 1024) return null;
  try {
    const event = JSON.parse(data);
    if (!event || typeof event !== "object" || Array.isArray(event))
      return null;
    if (["ready", "tileError", "tileReady"].includes(event.type))
      return { type: event.type };
    if (
      ["select", "center"].includes(event.type) &&
      event.point &&
      validPoint(event.point)
    )
      return {
        type: event.type,
        point: { lat: event.point.lat, lon: event.point.lon },
      };
  } catch {
    /* Ignore malformed WebView messages. */
  }
  return null;
}

export function nativeMapState(props: MapCanvasProps) {
  if (
    !validPoint(props.center) ||
    (props.selected && !validPoint(props.selected))
  )
    throw new Error("Invalid map coordinates");
  const area = props.area;
  if (
    area &&
    (!validPoint({ lat: area.south, lon: area.west }) ||
      !validPoint({ lat: area.north, lon: area.east }) ||
      area.south >= area.north ||
      area.west >= area.east)
  )
    throw new Error("Invalid map area");
  return {
    center: { lat: props.center.lat, lon: props.center.lon },
    selected: props.selected
      ? { lat: props.selected.lat, lon: props.selected.lon }
      : null,
    area: area
      ? {
          south: area.south,
          north: area.north,
          west: area.west,
          east: area.east,
        }
      : null,
    locked: Boolean(props.disabled || props.readOnly),
  };
}

export function nativeMapUpdate(props: MapCanvasProps): string {
  return `window.SocialShareMap && window.SocialShareMap.update(${JSON.stringify(nativeMapState(props))});true;`;
}

export function nativeMapDocument(props: MapCanvasProps): string {
  const state = JSON.stringify(nativeMapState(props));
  return `<!doctype html><html lang="ko"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src https://tile.openstreetmap.org data:; connect-src 'none'; base-uri 'none'; form-action 'none'">
<style>${leafletStyle.replace(/<\/style/gi, "<\\/style")}
html,body{margin:0;width:100%;height:100%;overflow:hidden;background:#edf3ef}
#map{width:100%;height:100%}.credit{position:absolute;bottom:0;right:0;z-index:1000;background:#fffffff0;padding:3px 6px;font:11px sans-serif;color:#222}.credit a{color:#234f3e}
</style></head><body><div id="map" role="region" aria-label="위치 선택 지도"></div>
<div class="credit">© <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors</div>
<!-- ${leafletLicense.replace(/--/g, "—")} -->
<script>${leafletScript.replace(/<\/script/gi, "<\\/script")}</script>
<script>
(function(){
  var state=${state}, pin=null, region=null;
  function send(type,point){window.ReactNativeWebView.postMessage(JSON.stringify(point?{type:type,point:point}:{type:type}));}
  var map=L.map('map',{attributionControl:false,zoomControl:true,minZoom:2,maxZoom:19,maxBounds:[[-85.0511,-180],[85.0511,180]],maxBoundsViscosity:1}).setView([state.center.lat,state.center.lon],14);
  map.zoomControl.setPosition('topleft');
  L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png',{maxZoom:19,noWrap:true,keepBuffer:0,updateWhenIdle:true})
    .on('tileerror',function(){send('tileError');})
    .on('tileload',function(){send('tileReady');}).addTo(map);
  function center(){var p=map.getCenter();send('center',{lat:p.lat,lon:p.lng});}
  map.on('moveend',center);
  map.on('click',function(e){if(!state.locked)send('select',{lat:e.latlng.lat,lon:e.latlng.lng});});
  function update(next){
    var move=next.center.lat!==state.center.lat||next.center.lon!==state.center.lon;
    var resizeArea=JSON.stringify(next.area)!==JSON.stringify(state.area);
    state=next;
    if(move)map.setView([state.center.lat,state.center.lon],Math.max(map.getZoom(),14),{animate:false});
    if(pin){pin.remove();pin=null;}if(region){region.remove();region=null;}
    if(state.area){region=L.rectangle([[state.area.south,state.area.west],[state.area.north,state.area.east]],{color:'#304f43',weight:2,fillOpacity:0.15}).addTo(map);if(move||resizeArea)map.fitBounds(region.getBounds(),{padding:[15,15]});}
    else if(state.selected){pin=L.circleMarker([state.selected.lat,state.selected.lon],{radius:9,color:'#fff',weight:3,fillColor:'#304f43',fillOpacity:1}).addTo(map);}
  }
  window.SocialShareMap={update:update};
  state={center:state.center,area:null};update(${state});
  map.invalidateSize();send('ready');center();
})();
</script></body></html>`;
}
