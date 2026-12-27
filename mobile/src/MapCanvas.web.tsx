import React, { useEffect, useRef, useState } from "react";
import { Text, View } from "react-native";
import * as L from "leaflet";
import "leaflet/dist/leaflet.css";
import type { MapCanvasProps } from "./locationModel";
import { Button, colors, s } from "./ui";

export default function MapCanvas({
  center,
  selected,
  disabled,
  readOnly,
  area,
  onSelect,
}: MapCanvasProps) {
  const container = useRef<HTMLDivElement>(null);
  const map = useRef<L.Map | null>(null);
  const pin = useRef<L.CircleMarker | null>(null);
  const region = useRef<L.Rectangle | null>(null);
  const callback = useRef(onSelect);
  callback.current = onSelect;
  const locked = useRef(disabled);
  locked.current = disabled || readOnly;
  const [tileError, setTileError] = useState(false);
  useEffect(() => {
    if (!container.current) return;
    const instance = L.map(container.current, {
      scrollWheelZoom: false,
      zoomControl: false,
    }).setView([center.lat, center.lon], 14);
    map.current = instance;
    L.control
      .zoom({ zoomInTitle: "지도 확대", zoomOutTitle: "지도 축소" })
      .addTo(instance);
    const tiles = L.tileLayer(
      "https://tile.openstreetmap.org/{z}/{x}/{y}.png",
      {
        attribution:
          '&copy; <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener noreferrer">OpenStreetMap</a> contributors',
        maxZoom: 19,
      },
    ).addTo(instance);
    tiles.on("tileerror", () => setTileError(true));
    tiles.on("tileload", () => setTileError(false));
    instance.on("click", (event: L.LeafletMouseEvent) => {
      if (!locked.current)
        callback.current({ lat: event.latlng.lat, lon: event.latlng.lng });
    });
    const observer = new ResizeObserver(() => instance.invalidateSize());
    observer.observe(container.current);
    return () => {
      observer.disconnect();
      instance.remove();
      map.current = null;
      pin.current = null;
    };
  }, []);
  useEffect(() => {
    map.current?.setView(
      [center.lat, center.lon],
      Math.max(map.current.getZoom(), 14),
      { animate: false },
    );
  }, [center.lat, center.lon]);
  useEffect(() => {
    if (!map.current) return;
    pin.current?.remove();
    pin.current = null;
    region.current?.remove();
    region.current = null;
    if (area) {
      region.current = L.rectangle(
        [
          [area.south, area.west],
          [area.north, area.east],
        ],
        { color: colors.green, weight: 2, fillOpacity: 0.15 },
      ).addTo(map.current);
      map.current.fitBounds(region.current.getBounds(), { padding: [15, 15] });
    }
    if (selected && !area)
      pin.current = L.circleMarker([selected.lat, selected.lon], {
        radius: 9,
        color: "#fff",
        weight: 3,
        fillColor: colors.green,
        fillOpacity: 1,
      })
        .addTo(map.current)
        .bindTooltip("선택한 위치");
  }, [selected?.lat, selected?.lon, area?.south, area?.west]);
  return (
    <View style={{ gap: 10 }}>
      <div
        ref={container}
        role="region"
        aria-label="위치 선택 지도"
        style={{
          height: 300,
          width: "100%",
          borderRadius: 14,
          background: colors.pale,
          isolation: "isolate",
        }}
      />
      {tileError && (
        <Text accessibilityRole="alert" style={{ color: colors.red }}>
          지도를 불러오지 못했습니다. 네트워크를 확인한 뒤 지도를 다시 열어
          주세요.
        </Text>
      )}
      {!readOnly && (
        <Button
          secondary
          disabled={disabled || tileError}
          onPress={() => {
            const p = map.current?.getCenter();
            if (p) onSelect({ lat: p.lat, lon: p.lng });
          }}
        >
          지도 중심 위치 선택
        </Button>
      )}
    </View>
  );
}
