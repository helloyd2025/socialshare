import React, { useEffect, useRef, useState } from "react";
import { Platform, Text, View } from "react-native";
import MapView, { Marker, Polygon } from "react-native-maps";
import Constants, { ExecutionEnvironment } from "expo-constants";
import { Button, colors, s } from "./ui";
import type { MapCanvasProps } from "./locationModel";
import OpenStreetMapCanvas from "./OpenStreetMapCanvas";

export default function MapCanvas({
  center,
  selected,
  disabled,
  readOnly,
  area,
  onSelect,
}: MapCanvasProps) {
  const map = useRef<MapView>(null);
  const [mapCenter, setMapCenter] = useState(center);
  const [ready, setReady] = useState(false);
  const [slow, setSlow] = useState(false);
  const canRender =
    Platform.OS !== "android" ||
    Constants.executionEnvironment === ExecutionEnvironment.StoreClient ||
    Constants.expoConfig?.extra?.androidMapsConfigured === true;
  useEffect(() => {
    if (!ready) return;
    map.current?.animateToRegion(
      {
        latitude: center.lat,
        longitude: center.lon,
        latitudeDelta: area ? 0.09 : 0.015,
        longitudeDelta: area ? 0.09 : 0.015,
      },
      250,
    );
  }, [center.lat, center.lon, ready]);
  useEffect(() => {
    const timer = setTimeout(() => setSlow(true), 12000);
    return () => clearTimeout(timer);
  }, []);
  if (!canRender)
    return (
      <OpenStreetMapCanvas
        center={center}
        selected={selected}
        disabled={disabled}
        readOnly={readOnly}
        area={area}
        onSelect={onSelect}
      />
    );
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
        <MapView
          ref={map}
          style={{ flex: 1 }}
          initialRegion={{
            latitude: center.lat,
            longitude: center.lon,
            latitudeDelta: 0.025,
            longitudeDelta: 0.025,
          }}
          showsUserLocation={false}
          showsMyLocationButton={false}
          toolbarEnabled={false}
          onMapReady={() => setReady(true)}
          onRegionChangeComplete={(r) =>
            setMapCenter({ lat: r.latitude, lon: r.longitude })
          }
          onPress={(event) => {
            if (!disabled && !readOnly)
              onSelect({
                lat: event.nativeEvent.coordinate.latitude,
                lon: event.nativeEvent.coordinate.longitude,
              });
          }}
        >
          {area && (
            <Polygon
              coordinates={[
                { latitude: area.south, longitude: area.west },
                { latitude: area.north, longitude: area.west },
                { latitude: area.north, longitude: area.east },
                { latitude: area.south, longitude: area.east },
              ]}
              fillColor="#304f4333"
              strokeColor={colors.green}
            />
          )}
          {selected && !area && (
            <Marker
              coordinate={{ latitude: selected.lat, longitude: selected.lon }}
              title="선택한 위치"
              pinColor={colors.green}
              draggable={!disabled && !readOnly}
              onDragEnd={(event) => {
                if (!disabled && !readOnly)
                  onSelect({
                    lat: event.nativeEvent.coordinate.latitude,
                    lon: event.nativeEvent.coordinate.longitude,
                  });
              }}
            />
          )}
        </MapView>
      </View>
      {slow && !ready && (
        <Text accessibilityRole="alert" style={s.muted}>
          지도를 불러오지 못하고 있습니다. 네트워크를 확인하거나 현재 위치
          버튼을 이용해 주세요.
        </Text>
      )}
      {!readOnly && (
        <Button
          secondary
          disabled={disabled || !ready}
          onPress={() => onSelect(mapCenter)}
        >
          지도 중심 위치 선택
        </Button>
      )}
    </View>
  );
}
