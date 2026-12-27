import * as Location from "expo-location";
import { Platform } from "react-native";
import { readCurrentPosition, withDeadline, type Point } from "./locationModel";
import { geocoder } from "./geocodingClient";

export async function currentPosition() {
  try {
    return await readCurrentPosition({
      permission: () => Location.requestForegroundPermissionsAsync(),
      services: () => Location.hasServicesEnabledAsync(),
      position: () =>
        Location.getCurrentPositionAsync({
          accuracy: Location.Accuracy.Balanced,
        }),
    });
  } catch (e) {
    if (e instanceof Error && /지도에서/.test(e.message)) throw e;
    throw new Error(
      "현재 위치를 가져오지 못했습니다. 위치 권한과 기기 설정을 확인하거나 지도에서 선택해 주세요.",
    );
  }
}
export async function addressFor(point: Point): Promise<string | undefined> {
  // Prefer the OS geocoder when already authorized, then use the common service.
  // Map selection must work without asking for device GPS permission.
  if (Platform.OS === "web") return geocoder.reverse(point);
  try {
    if ((await Location.getForegroundPermissionsAsync()).granted) {
      const [address] = await withDeadline(
        Location.reverseGeocodeAsync({
          latitude: point.lat,
          longitude: point.lon,
        }),
        5000,
        "Address lookup timed out",
      );
      if (address?.formattedAddress) return address.formattedAddress;
      if (address) {
        const parts = [
          address.region,
          address.city,
          address.district,
          address.street,
          address.streetNumber,
        ];
        const result = [...new Set(parts.filter(Boolean))].join(" ");
        if (result) return result;
      }
    }
  } catch {
    /* The network provider below also supports permission-free pins. */
  }
  return geocoder.reverse(point);
}
