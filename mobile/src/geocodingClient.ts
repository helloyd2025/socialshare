import { Geocoder } from "./geocoding";
import { Platform } from "react-native";
export const geocoder = new Geocoder(
  process.env.EXPO_PUBLIC_GEOCODING_URL ||
    (Platform.OS === "web" && typeof window !== "undefined"
      ? `${window.location.origin}/geocoding`
      : "https://photon.komoot.io"),
);
