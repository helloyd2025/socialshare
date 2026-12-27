import React, { useEffect, useRef, useState } from "react";
import { Linking, Text, View } from "react-native";
import { WebView } from "react-native-webview";
import type { MapCanvasProps } from "./locationModel";
import {
  nativeMapDocument,
  nativeMapUpdate,
  readNativeMapEvent,
} from "./nativeMapDocument";
import { Button, colors, s } from "./ui";

export default function OpenStreetMapCanvas(props: MapCanvasProps) {
  const webview = useRef<WebView<object>>(null);
  const latest = useRef(props);
  latest.current = props;
  const [source] = useState(() => ({ html: nativeMapDocument(props) }));
  const [ready, setReady] = useState(false);
  const [tileError, setTileError] = useState(false);
  const [slow, setSlow] = useState(false);
  const [mapCenter, setMapCenter] = useState(props.center);
  useEffect(() => {
    if (ready) webview.current?.injectJavaScript(nativeMapUpdate(props));
  }, [
    ready,
    props.center.lat,
    props.center.lon,
    props.selected?.lat,
    props.selected?.lon,
    props.disabled,
    props.readOnly,
    props.area?.south,
    props.area?.north,
    props.area?.west,
    props.area?.east,
  ]);
  useEffect(() => {
    const timer = setTimeout(() => setSlow(true), 12000);
    return () => clearTimeout(timer);
  }, []);
  return (
    <View style={{ gap: 10 }}>
      <View
        style={{
          height: 300,
          borderRadius: 14,
          overflow: "hidden",
          backgroundColor: colors.pale,
        }}
      >
        <WebView<object>
          ref={webview}
          source={source}
          originWhitelist={["*"]}
          applicationNameForUserAgent="SocialShare/1.0 (+https://github.com/helloyd2025/socialshare)"
          javaScriptEnabled
          cacheEnabled
          sharedCookiesEnabled={false}
          thirdPartyCookiesEnabled={false}
          geolocationEnabled={false}
          allowFileAccess={false}
          allowFileAccessFromFileURLs={false}
          allowUniversalAccessFromFileURLs={false}
          mixedContentMode="never"
          javaScriptCanOpenWindowsAutomatically={false}
          setSupportMultipleWindows={false}
          scrollEnabled={false}
          nestedScrollEnabled
          onShouldStartLoadWithRequest={({ url }) => {
            if (url === "about:blank" || url.startsWith("about:blank#"))
              return true;
            if (url === "https://www.openstreetmap.org/copyright")
              void Linking.openURL(url);
            return false;
          }}
          onError={() => {
            setReady(false);
            setTileError(true);
          }}
          onMessage={({ nativeEvent }) => {
            const event = readNativeMapEvent(nativeEvent.data);
            if (!event) return;
            if (event.type === "ready") setReady(true);
            if (event.type === "tileError") setTileError(true);
            if (event.type === "tileReady") setTileError(false);
            if (event.type === "center") setMapCenter(event.point);
            if (
              event.type === "select" &&
              !latest.current.disabled &&
              !latest.current.readOnly
            )
              latest.current.onSelect(event.point);
          }}
        />
      </View>
      {(tileError || (slow && !ready)) && (
        <Text accessibilityRole="alert" style={s.muted}>
          지도를 불러오지 못했습니다. 인터넷 연결을 확인하고 지도를 다시 열어
          주세요.
        </Text>
      )}
      {!props.readOnly && (
        <Button
          secondary
          disabled={props.disabled || !ready || tileError}
          onPress={() => props.onSelect(mapCenter)}
        >
          지도 중심 위치 선택
        </Button>
      )}
      <Text style={s.muted}>
        지도: OpenStreetMap · 지도 표시에 인터넷이 필요하며 지도 영역 정보가
        제공자에게 전달됩니다.
      </Text>
    </View>
  );
}
