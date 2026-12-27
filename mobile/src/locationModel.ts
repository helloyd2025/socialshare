export interface Point {
  lat: number;
  lon: number;
}
export interface LocatedPoint extends Point {
  accuracy?: number | null;
}
export interface LocationDriver {
  permission(): Promise<{ granted: boolean; canAskAgain?: boolean }>;
  services(): Promise<boolean>;
  position(): Promise<{
    coords: { latitude: number; longitude: number; accuracy?: number | null };
  }>;
}
export const DEFAULT_MAP_CENTER: Point = { lat: 37.5665, lon: 126.978 };
export function validPoint(value: Point): boolean {
  return (
    Number.isFinite(value.lat) &&
    Number.isFinite(value.lon) &&
    Math.abs(value.lat) <= 90 &&
    Math.abs(value.lon) <= 180
  );
}
export async function withDeadline<T>(
  job: Promise<T>,
  ms: number,
  message: string,
): Promise<T> {
  let timer: ReturnType<typeof setTimeout> | undefined;
  try {
    return await Promise.race([
      job,
      new Promise<never>((_, reject) => {
        timer = setTimeout(() => reject(new Error(message)), ms);
      }),
    ]);
  } finally {
    clearTimeout(timer);
  }
}
// Dependency injection keeps permission, timeout and coordinate validation testable
// without reading the developer's real location or requiring a native test device.
export async function readCurrentPosition(
  driver: LocationDriver,
  timeout = 20000,
): Promise<LocatedPoint> {
  const permission = await driver.permission();
  if (!permission.granted)
    throw new Error(
      permission.canAskAgain === false
        ? "위치 권한이 꺼져 있습니다. 기기 설정에서 허용하거나 지도에서 위치를 선택해 주세요."
        : "위치 권한을 허용하지 않았습니다. 지도에서 위치를 선택할 수 있어요.",
    );
  if (!(await driver.services()))
    throw new Error(
      "기기의 위치 서비스가 꺼져 있습니다. 위치 서비스를 켜거나 지도에서 선택해 주세요.",
    );
  const result = await withDeadline(
    driver.position(),
    timeout,
    "현재 위치를 찾는 데 시간이 걸립니다. 다시 시도하거나 지도에서 선택해 주세요.",
  );
  const point = {
    lat: result.coords.latitude,
    lon: result.coords.longitude,
    accuracy: result.coords.accuracy,
  };
  if (!validPoint(point))
    throw new Error(
      "올바른 위치를 받지 못했습니다. 다시 시도하거나 지도에서 선택해 주세요.",
    );
  return point;
}
export interface MapCanvasProps {
  readOnly?: boolean;
  area?: { south: number; north: number; west: number; east: number } | null;
  center: Point;
  selected: Point | null;
  disabled?: boolean;
  onSelect: (point: Point) => void;
}
