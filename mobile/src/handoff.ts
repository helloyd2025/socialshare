import type { HandoffPlace } from "./types.ts";
export function normalizeHandoff(place: HandoffPlace): HandoffPlace {
  if (place.visibility === "PUBLIC") return { ...place, area: null };
  const cell = (value: number, min: number, max: number) =>
    Math.round(
      Math.min(max - 0.05, Math.floor((value - min) / 0.05) * 0.05 + min) * 1e6,
    ) / 1e6;
  const south = cell(place.lat, -90, 90),
    west = cell(place.lon, -180, 180);
  return {
    ...place,
    address: null,
    lat: Math.round((south + 0.025) * 1e6) / 1e6,
    lon: Math.round((west + 0.025) * 1e6) / 1e6,
    area: {
      south,
      north: Math.round((south + 0.05) * 1e6) / 1e6,
      west,
      east: Math.round((west + 0.05) * 1e6) / 1e6,
    },
  };
}
export function directionsUrl(label: string, lat: number, lon: number) {
  if (
    !Number.isFinite(lat) ||
    !Number.isFinite(lon) ||
    Math.abs(lat) > 90 ||
    Math.abs(lon) > 180
  )
    throw new Error("지도 좌표를 확인해 주세요.");
  return `https://map.kakao.com/link/to/${encodeURIComponent(label)},${lat},${lon}`;
}
export function publicWebUrl(value?: string) {
  try {
    const url = new URL(value ?? "");
    return ["http:", "https:"].includes(url.protocol) &&
      !url.username &&
      !url.password
      ? url.toString()
      : null;
  } catch {
    return null;
  }
}
