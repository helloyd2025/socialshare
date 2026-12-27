import { readCurrentPosition } from "./locationModel";
import type { Point } from "./locationModel";
import { geocoder } from "./geocodingClient";

export function currentPosition() {
  return readCurrentPosition({
    // getCurrentPosition itself presents the browser permission dialog. Avoid a
    // separate permissions API dependency and duplicate GPS reads on the web.
    permission: async () => ({ granted: true }),
    services: async () =>
      typeof navigator !== "undefined" && !!navigator.geolocation,
    position: () =>
      new Promise((resolve, reject) =>
        navigator.geolocation.getCurrentPosition(
          resolve,
          (error) =>
            reject(
              new Error(
                error.code === 1
                  ? "위치 권한을 허용하지 않았습니다. 브라우저 설정에서 허용하거나 지도에서 선택해 주세요."
                  : error.code === 3
                    ? "현재 위치 확인 시간이 지났습니다. 다시 시도하거나 지도에서 선택해 주세요."
                    : "현재 위치를 가져오지 못했습니다. 기기 설정을 확인하거나 지도에서 선택해 주세요.",
              ),
            ),
          { enableHighAccuracy: false, timeout: 20000, maximumAge: 0 },
        ),
      ),
  });
}
export async function addressFor(point: Point): Promise<string | undefined> {
  return geocoder.reverse(point);
}
