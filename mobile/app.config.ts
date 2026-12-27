import type { ConfigContext, ExpoConfig } from "expo/config";
import { withGradleProperties } from "expo/config-plugins";

export default ({ config }: ConfigContext): ExpoConfig =>
  withGradleProperties(
    {
      ...config,
      name:
        process.env.EXPO_PUBLIC_DEMO_ONLY === "1"
          ? "SocialShare Demo"
          : (config.name ?? "SocialShare"),
      slug: config.slug ?? "socialshare",
      version:
        process.env.EXPO_PUBLIC_DEMO_ONLY === "1" ? "1.0.2" : config.version,
      android: {
        ...config.android,
        ...(process.env.EXPO_PUBLIC_DEMO_ONLY === "1"
          ? { versionCode: 3 }
          : {}),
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
              ? {
                  androidGoogleMapsApiKey:
                    process.env.GOOGLE_MAPS_ANDROID_API_KEY,
                }
              : {}),
          },
        ],
      ],
      extra: {
        ...config.extra,
        androidMapsConfigured: !!process.env.GOOGLE_MAPS_ANDROID_API_KEY,
      },
    },
    (nativeConfig) => {
      if (process.env.EXPO_PUBLIC_DEMO_ONLY === "1") {
        // SDK 58 enables R8 by default. Keep reflection-based AndroidX startup/Room
        // classes intact in the standalone demo, which is verified on a real device.
        const keys = [
          "android.enableMinifyInReleaseBuilds",
          "android.enableShrinkResourcesInReleaseBuilds",
        ];
        nativeConfig.modResults = nativeConfig.modResults.filter(
          (item) => item.type !== "property" || !keys.includes(item.key),
        );
        for (const key of keys)
          nativeConfig.modResults.push({
            type: "property",
            key,
            value: "false",
          });
      }
      return nativeConfig;
    },
  );
