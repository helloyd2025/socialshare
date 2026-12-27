import type { ConfigContext, ExpoConfig } from "expo/config";

export default ({ config }: ConfigContext): ExpoConfig => ({
  ...config,
  name:
    process.env.EXPO_PUBLIC_DEMO_ONLY === "1"
      ? "SocialShare Demo"
      : (config.name ?? "SocialShare"),
  slug: config.slug ?? "socialshare",
  android: {
    ...config.android,
    package:
      process.env.EXPO_PUBLIC_DEMO_ONLY === "1"
        ? "com.social.bookshare.demo"
        : (config.android?.package ?? "com.social.bookshare"),
  },
  plugins: [
    ...(config.plugins ?? []),
    [
      "expo-location",
      {
        locationWhenInUsePermission:
          "책 보관 장소와 주변 도서 검색에 사용할 현재 위치를 가져옵니다.",
        isIosBackgroundLocationEnabled: false,
        isAndroidBackgroundLocationEnabled: false,
        isAndroidForegroundServiceEnabled: false,
      },
    ],
    [
      "react-native-maps",
      {
        ...(process.env.GOOGLE_MAPS_ANDROID_API_KEY
          ? { androidGoogleMapsApiKey: process.env.GOOGLE_MAPS_ANDROID_API_KEY }
          : {}),
      },
    ],
  ],
  extra: {
    ...config.extra,
    androidMapsConfigured: !!process.env.GOOGLE_MAPS_ANDROID_API_KEY,
  },
});
